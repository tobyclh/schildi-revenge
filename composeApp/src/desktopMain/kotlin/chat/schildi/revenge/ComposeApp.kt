package chat.schildi.revenge

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import chat.schildi.revenge.preferences.RevengePrefs
import chat.schildi.lib.preferences.ScPrefs
import chat.schildi.lib.util.SystemInfo
import chat.schildi.revenge.preferences.value
import chat.schildi.revenge.actions.KeyboardActionHandler
import chat.schildi.revenge.actions.LocalKeyboardActionHandler
import chat.schildi.revenge.compose.WindowContent
import chat.schildi.revenge.compose.components.LocalWindowDiagnostics
import chat.schildi.revenge.compose.components.WindowDiagnostics
import chat.schildi.revenge.compose.components.rememberScaledDensity
import chat.schildi.revenge.compose.media.LocalImageLoaderHolder
import chat.schildi.revenge.dbus.TrayWatcher
import chat.schildi.revenge.model.verification.RevengeDeviceVerificationProvider
import chat.schildi.revenge.notification.SyncingNotificationProcessor
import chat.schildi.revenge.notification.DesktopNotifier
import coil3.PlatformContext
import co.touchlab.kermit.Logger
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.painterResource
import shire.res.generated.resources.Res
import shire.res.generated.resources.ic_launcher
import java.awt.AWTEvent
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.awt.Toolkit
import java.awt.event.KeyEvent as AwtKeyEvent
import java.awt.event.AWTEventListener
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.SwingUtilities

@OptIn(ExperimentalComposeUiApi::class)
object ComposeApp {
    fun main(startInTray: Boolean, initialCommand: String? = null) {
        SdkLoader.ensureLoaded()
        TrayWatcher.start()
        SyncingNotificationProcessor.observeNotifications()
        RevengeDeviceVerificationProvider.observe()
        application(exitProcessOnExit = false) {
            // Blocking initialization
            remember {
                UiState.initializeWith(
                    exitApplication = { this@application.exitApplication() },
                    startInTray = startInTray,
                )
            }
            LaunchedEffect(Unit) {
                RevengePrefs.prefetch()
                DesktopNotifier.initialize()
                AwtUriOpenHandler.install()
                if (initialCommand != null) {
                    UiState.headlessKeyboardActionHandler?.executeCommandFromIpc(initialCommand)
                }
            }
            val minimized = UiState.minimizedToTray.collectAsState().value
            key(UiState.trayIconRecreationCounter.collectAsState().value) {
                TrayIcon(isMinimized = minimized, setMinimized = UiState::setMinimized)
            }
            key(UiState.forceRecreationCounter.collectAsState().value) {
                if (!minimized) {
                    val windows = platformWindowManager.windows.collectAsState().value
                    windows.forEach { windowState ->
                        key(windowState.windowId) {
                            val destinationState = windowState.destinationHolder.state.collectAsState().value
                            val title = destinationState.titleOverride?.render()
                                ?: destinationState.destination.title?.render()
                                ?: DEFAULT_WINDOW_APP_TITLE.render()
                            val initialWidth = ScPrefs.INITIAL_WINDOW_WIDTH.value()
                            val initialHeight = ScPrefs.INITIAL_WINDOW_HEIGHT.value()
                            val composeWindowState = rememberWindowState(
                                size = DpSize(
                                    initialWidth.dp,
                                    initialHeight.dp,
                                )
                            )
                            val hideDecoration = remember {
                                runBlocking {
                                    RevengePrefs.getSetting(ScPrefs.HIDE_WINDOW_DECORATION)
                                }
                            }
                            val scope = rememberCoroutineScope()
                            val keyHandler = remember {
                                KeyboardActionHandler(PlatformContext.INSTANCE, scope, windowState.windowId)
                            }
                            val browserBack = remember { BrowserBackShortcut() }
                            Window(
                                state = composeWindowState,
                                onCloseRequest = {
                                    UiState.closeWindow(windowState.windowId)
                                },
                                title = title,
                                icon = painterResource(Res.drawable.ic_launcher),
                                onPreviewKeyEvent = { event ->
                                    browserBack.handle(event, keyHandler.singleColumnBackAction) ||
                                        keyHandler.handlePaneShortcut(event) { replayPrefix(event) } ||
                                        keyHandler.onPreviewKeyEvent(event)
                                },
                                onKeyEvent = keyHandler::onKeyEvent,
                                transparent = hideDecoration,
                                decoration = if (hideDecoration)
                                    WindowDecoration.Undecorated()
                                else
                                    WindowDecoration.SystemDefault,
                            ) {
                                // LocalFocusManager and LocalClipboard are not set outside the Window composable
                                val focusManager = LocalFocusManager.current
                                val clipboard = LocalClipboard.current
                                val uriHandler = LocalUriHandler.current
                                LaunchedEffect(keyHandler, focusManager) { keyHandler.focusManager = focusManager }
                                LaunchedEffect(keyHandler, clipboard) { keyHandler.clipboard = clipboard }
                                LaunchedEffect(keyHandler, uriHandler) { keyHandler.uriHandler = uriHandler }

                                // Scaling settings
                                val rootDensity = LocalDensity.current
                                val localDensity = rememberScaledDensity()

                                DisposableEffect(window) {
                                    val awtFocusManager = KeyboardFocusManager.getCurrentKeyboardFocusManager()
                                    val paneShortcuts = PaneShortcutDispatcher(window, keyHandler)
                                    awtFocusManager.addKeyEventDispatcher(paneShortcuts)
                                    val listener = object : WindowAdapter() {
                                        override fun windowGainedFocus(e: WindowEvent) {
                                            keyHandler.onWindowFocusChanged(true)
                                        }

                                        override fun windowLostFocus(e: WindowEvent) {
                                            browserBack.reset()
                                            keyHandler.onWindowFocusChanged(false)
                                        }
                                    }

                                    window.addWindowFocusListener(listener)
                                    val mouseBackListener = if (SystemInfo.isLinux()) {
                                        AWTEventListener { event ->
                                            if (event is MouseEvent && event.id == MouseEvent.MOUSE_PRESSED &&
                                                event.button == X11_BROWSER_BACK_BUTTON &&
                                                SwingUtilities.getWindowAncestor(event.component) === window
                                            ) {
                                                keyHandler.singleColumnBackAction?.let { back ->
                                                    event.consume()
                                                    back()
                                                }
                                            }
                                        }.also {
                                            Toolkit.getDefaultToolkit().addAWTEventListener(it, AWTEvent.MOUSE_EVENT_MASK)
                                        }
                                    } else {
                                        null
                                    }

                                    onDispose {
                                        awtFocusManager.removeKeyEventDispatcher(paneShortcuts)
                                        window.removeWindowFocusListener(listener)
                                        mouseBackListener?.let { Toolkit.getDefaultToolkit().removeAWTEventListener(it) }
                                        keyHandler.onWindowFocusChanged(false)
                                    }
                                }
                                LaunchedEffect(keyHandler, composeWindowState.size) {
                                    keyHandler.windowCoordinates = rootDensity.run {
                                        composeWindowState.size.toSize().toRect()
                                    }
                                }
                                CompositionLocalProvider(
                                    LocalImageLoaderHolder provides UiState.appGraph.imageLoaderHolder,
                                    LocalKeyboardActionHandler provides keyHandler,
                                    LocalDensity provides localDensity,
                                    LocalWindowDiagnostics provides remember(window) { WindowDiagnostics.from(window) },
                                ) {
                                    key(UiState.currentLocale.collectAsState().value) {
                                        WindowContent(windowState.destinationHolder)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// AWT input methods run before Compose's window key handlers. Catch the pane keys
// while the composer still owns the original hardware event.
@OptIn(InternalComposeUiApi::class)
private class PaneShortcutDispatcher(
    private val window: java.awt.Window,
    private val handler: KeyboardActionHandler,
) : KeyEventDispatcher {
    private val log = Logger.withTag("PaneShortcut")
    private var consumedLetter: Int? = null

    override fun dispatchKeyEvent(event: AwtKeyEvent): Boolean {
        if (event.component !== window && SwingUtilities.getWindowAncestor(event.component) !== window) {
            consumedLetter = null
            return false
        }

        if (event.id == AwtKeyEvent.KEY_TYPED) {
            return when (consumedLetter) {
                AwtKeyEvent.VK_B -> event.keyChar.lowercaseChar() == 'b' || event.keyChar == '\u0002'
                AwtKeyEvent.VK_W -> event.keyChar.lowercaseChar() == 'w' || event.keyChar == '\u0017'
                else -> false
            }
        }

        consumedLetter = null
        if (event.id == AwtKeyEvent.KEY_PRESSED &&
            (event.keyCode == AwtKeyEvent.VK_B || event.extendedKeyCode == AwtKeyEvent.VK_B) &&
            event.modifiersEx != 0
        ) {
            log.d { "Pane prefix before text input: key=${event.keyCode}, ctrl=${event.isControlDown}, shift=${event.isShiftDown}, alt=${event.isAltDown}, meta=${event.isMetaDown}" }
        }
        val composeEvent = KeyEvent(
            key = Key(nativeKeyCode = event.keyCode, nativeKeyLocation = event.keyLocation),
            type = if (event.id == AwtKeyEvent.KEY_PRESSED) KeyEventType.KeyDown else KeyEventType.KeyUp,
            codePoint = event.keyChar.code,
            isCtrlPressed = event.isControlDown,
            isMetaPressed = event.isMetaDown,
            isAltPressed = event.isAltDown,
            isShiftPressed = event.isShiftDown,
            nativeEvent = event,
        )
        val consumed = handler.handlePaneShortcut(composeEvent) { replayPrefix(event) }
        if (consumed && event.id == AwtKeyEvent.KEY_PRESSED) {
            consumedLetter = event.keyCode
        }
        return consumed
    }
}

private fun replayPrefix(event: KeyEvent) {
    event.awtEventOrNull?.let(::replayPrefix)
}

private fun replayPrefix(original: AwtKeyEvent) {
    val focusManager = KeyboardFocusManager.getCurrentKeyboardFocusManager()
    val component = original.component
    if (focusManager.focusOwner !== component) return
    for (id in listOf(AwtKeyEvent.KEY_PRESSED, AwtKeyEvent.KEY_RELEASED)) {
        focusManager.redispatchEvent(component, AwtKeyEvent(
            component, id, original.`when`, original.modifiersEx,
            original.keyCode, original.keyChar, original.keyLocation,
        ))
    }
}

// AWT skips the two vertical wheel buttons when numbering X11 button 8.
private const val X11_BROWSER_BACK_BUTTON = 6

private class BrowserBackShortcut {
    private var isPressed = false

    fun reset() {
        isPressed = false
    }

    fun handle(event: KeyEvent, back: (() -> Unit)?): Boolean {
        if (event.key != Key.DirectionLeft) return false
        return when (event.type) {
            KeyEventType.KeyDown -> {
                if (isPressed) return true
                if (back == null || !event.isAltPressed ||
                    event.isCtrlPressed || event.isMetaPressed || event.isShiftPressed
                ) {
                    return false
                }
                isPressed = true
                back()
                true
            }
            KeyEventType.KeyUp -> {
                val handled = isPressed
                reset()
                handled
            }
            else -> false
        }
    }
}
