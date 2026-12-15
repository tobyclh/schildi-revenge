package chat.schildi.revenge

import android.app.ActivityManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.toSize
import chat.schildi.lib.preferences.ScPrefs
import chat.schildi.revenge.actions.KeyboardActionHandler
import chat.schildi.revenge.actions.LocalKeyboardActionHandler
import chat.schildi.revenge.actions.onAndroidPreviewKeyEvent
import chat.schildi.revenge.compose.WindowContent
import chat.schildi.revenge.compose.components.LocalSystemBack
import chat.schildi.revenge.compose.components.PlatformBackHandler
import chat.schildi.revenge.compose.components.rememberScaledDensity
import chat.schildi.revenge.compose.media.LocalImageLoaderHolder
import chat.schildi.revenge.model.DraftAttachmentSource
import chat.schildi.revenge.model.DraftKey
import chat.schildi.revenge.model.IncomingShare
import chat.schildi.revenge.model.PendingShare
import chat.schildi.revenge.model.SharedFile
import chat.schildi.revenge.preferences.value
import chat.schildi.revenge.util.filepicker.AndroidFilePickerLauncher
import chat.schildi.revenge.util.filepicker.FilePicker
import chat.schildi.theme.scColorScheme
import co.touchlab.kermit.Logger
import com.beeper.android.messageformat.markdown.MatrixMarkdownContent
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

class MainActivity : ComponentActivity() {
    private val log = Logger.withTag("MainActivity")
    internal val filePickerLauncher = AndroidFilePickerLauncher(this)
    internal var windowId: WindowId = Random.nextInt()
        private set
    private var destinationStateHolder: DestinationStateHolder? = null
    private var pendingLink: String? = null

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            val holder = destinationStateHolder
            if (isTaskRoot && holder != null && holder.state.value.destination.category != DestinationCategory.INBOX) {
                holder.navigate(Destination.Inbox, NavigationPreference.REPLACE)
                return
            }
            if (shouldRemoveTaskOnBack()) {
                finishAndRemoveTask()
            } else {
                finish()
            }
        }
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (RoomOpenTrace.logger != null && event.actionMasked == android.view.MotionEvent.ACTION_UP) {
            RoomOpenTrace.touchNanos = System.nanoTime()
        }
        return super.dispatchTouchEvent(event)
    }

    private fun traceDestination(destination: Destination?) {
        if (destination is Destination.Conversation) {
            RoomOpenTrace.begin(destination.sessionId, destination.roomId, "intent")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (android.util.Log.isLoggable("ScOpen", android.util.Log.DEBUG)) {
            RoomOpenTrace.logger = { android.util.Log.i("ScOpen", it) }
        }
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition {
            !UiState.initialClientRestoreComplete.value
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        onBackPressedDispatcher.addCallback(this, backCallback)

        windowId = savedInstanceState?.getInt(EXTRA_WINDOW_ID, windowId) ?: windowId

        val restoredDestinationState = savedInstanceState?.getString(STATE_DESTINATION)?.let {
            runCatching { Json.decodeFromString<DestinationState>(it) }
                .onFailure { log.e("Failed to deserialize saved destination state", it) }
                .getOrNull()
        }
        val destinationStateHolder = restoredDestinationState?.let(::DefaultDestinationStateHolder) ?: run {
            val destination = intent.getStringExtra(EXTRA_DESTINATION)?.let {
                Destination.deserializedFromString(it)
                    .onFailure { log.e("Failed to deserialize initial destination", it) }
                    .getOrNull()
            }
            traceDestination(destination)
            DestinationStateHolder.forInitialDestination(destination ?: Destination.Inbox)
        }
        this.destinationStateHolder = destinationStateHolder
        androidWindowManager.register(windowId, destinationStateHolder, this)

        if (savedInstanceState == null) {
            handleViewIntent(intent)
            handleShareIntent(intent)
        }

        setContent {
            val activeDestination = destinationStateHolder.state.collectAsState().value.destination
            val parentConversation = (activeDestination as? Destination.Conversation)?.parentConversation()
            PlatformBackHandler(enabled = parentConversation != null) {
                val parent = parentConversation ?: return@PlatformBackHandler
                val previousActivity = intent.takeIf { it.hasExtra(EXTRA_PREVIOUS_WINDOW_ID) }
                    ?.getIntExtra(EXTRA_PREVIOUS_WINDOW_ID, 0)
                    ?.let(androidWindowManager::getActivity)
                if (!isTaskRoot && previousActivity != null &&
                    previousActivity.taskId == taskId && previousActivity.isShowingRoom(parent)
                ) {
                    finish()
                } else {
                    destinationStateHolder.navigate(parent, NavigationPreference.REPLACE)
                }
            }

            val blackTheme = ScPrefs.BLACK_THEME.value()
            val navigationBarColor = scColorScheme(blackTheme).surface.copy(alpha = 0.5f).toArgb()
            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
                    navigationBarStyle = SystemBarStyle.dark(navigationBarColor),
                )
            }

            val scope = rememberCoroutineScope()
            val context = LocalContext.current
            val handler = remember(context, scope) {
                KeyboardActionHandler(context, scope, windowId)
            }
            LaunchedEffect(handler) {
                keyHandler = handler
                pendingLink?.let(handler::consumeLink)
                pendingLink = null
            }
            val focusManager = LocalFocusManager.current
            val clipboard = LocalClipboard.current
            val uriHandler = LocalUriHandler.current
            val density = LocalDensity.current
            LaunchedEffect(handler, focusManager) { handler.focusManager = focusManager }
            LaunchedEffect(handler, clipboard) { handler.clipboard = clipboard }
            LaunchedEffect(handler, uriHandler) { handler.uriHandler = uriHandler }

            // Scaling settings
            val localDensity = rememberScaledDensity()
            CompositionLocalProvider(
                LocalImageLoaderHolder provides UiState.appGraph.imageLoaderHolder,
                LocalKeyboardActionHandler provides handler,
                LocalDensity provides localDensity,
                LocalSystemBack provides onBackPressedDispatcher::onBackPressed,
            ) {
                key(UiState.currentLocale.collectAsState().value) {
                    WindowContent(
                        destinationStateHolder,
                        modifier = Modifier
                            .onPreInterceptKeyBeforeSoftKeyboard { handlePaneShortcut(handler, it) }
                            .onSizeChanged {
                                handler.windowCoordinates = density.run { it.toSize().toRect() }
                            },
                    )
                }
            }
        }
    }

    private var keyHandler: KeyboardActionHandler? = null

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val composeEvent = ComposeKeyEvent(event)
        return keyHandler?.let { handler ->
            handlePaneShortcut(handler, composeEvent) || handler.onAndroidPreviewKeyEvent(composeEvent)
        } == true || super.dispatchKeyEvent(event)
    }

    private fun handlePaneShortcut(handler: KeyboardActionHandler, event: ComposeKeyEvent): Boolean =
        handler.handlePaneShortcut(event) {
            dispatchKeyEvent(event.nativeKeyEvent)
            dispatchKeyEvent(KeyEvent.changeAction(event.nativeKeyEvent, KeyEvent.ACTION_UP))
        }

    override fun onResume() {
        super.onResume()
        keyHandler?.onWindowFocusChanged(true)
        androidWindowManager.onResume(this)
        backCallback.isEnabled = isTaskRoot
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewIntent(intent)
        handleShareIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_DESTINATION)?.let {
            Destination.deserializedFromString(it)
                .onSuccess { destination ->
                    traceDestination(destination)
                    destinationStateHolder?.navigate(destination, NavigationPreference.AUTO)
                }
                .onFailure { failure ->
                    log.e("Failed to deserialize new intent destination", failure)
                }
        }
    }

    private fun handleViewIntent(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val link = intent.dataString ?: return

        // Prevent from consuming twice
        intent.action = null
        intent.data = null

        keyHandler?.consumeLink(link) ?: run { pendingLink = link }
    }

    private fun handleShareIntent(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return

        val texts = buildList {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
                ?.takeIf { it.isNotEmpty() }
                ?.let(::add)
            intent.getStringArrayExtra(Intent.EXTRA_TEXT)?.forEach(::add)
        }.filter { it.isNotBlank() }

        val streamUri: Uri? = intent.data ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.getParcelableArrayExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    ?.firstOrNull()
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.firstOrNull()
                ?: (intent.getParcelableArrayExtra(Intent.EXTRA_STREAM) as? Array<*>)?.firstOrNull() as? Uri
                ?: intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        }

        // Prevent from consuming twice
        intent.action = null
        intent.data = null

        if (texts.isEmpty() && streamUri == null) return

        val targetConversation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            intent.getStringExtra(Intent.EXTRA_SHORTCUT_ID)
                ?.let(::resolveShortcutConversation)
        } else {
            null
        }

        GlobalActionsScope.launch(Dispatchers.IO) {
            val file = streamUri?.let { uri ->
                FilePicker.copyUriToCache(uri)
                    .onFailure { log.w("Failed to import shared file $uri", it) }
                    .getOrNull()
                    ?.let { result ->
                        SharedFile.Local(
                            DraftAttachmentSource.Local(
                                result.file.absolutePath,
                                isFileAppOwned = result.isAppOwned,
                            ),
                            mimeType = result.mimeType,
                        )
                    }
            }
            if (texts.isEmpty() && file == null) return@launch

            val text = texts.joinToString("\n").takeIf { it.isNotEmpty() }

            if (targetConversation != null) {
                IncomingShare.applyShare(
                    context = keyHandler?.getActionContext(
                        destinationStateHolder?.state?.value?.destination,
                        destinationStateHolder,
                    ),
                    draftKey = DraftKey(targetConversation.sessionId, targetConversation.roomId, null),
                    share = PendingShare(text?.let { MatrixMarkdownContent(it) }, file),
                )
            } else {
                IncomingShare.set(
                    text = text,
                    file = file,
                )
            }
        }

        destinationStateHolder?.navigate(targetConversation ?: Destination.Inbox) ?: run {
            log.e { "DestinationStateHolder not initialized yet while handling share intent" }
        }
    }

    private fun resolveShortcutConversation(shortcutId: String): Destination.Conversation? {
        val shortcut = runCatching {
            ShortcutManagerCompat.getShortcuts(
                this,
                ShortcutManagerCompat.FLAG_MATCH_DYNAMIC or ShortcutManagerCompat.FLAG_MATCH_CACHED,
            )
        }.onFailure { log.w("Failed to fetch shortcuts", it) }
            .getOrNull()
            ?.firstOrNull { it.id == shortcutId } ?: return null
        return shortcut.intent.getStringExtra(EXTRA_DESTINATION)
            ?.let { Destination.deserializedFromString(it).getOrNull() }
            as? Destination.Conversation
    }

    override fun onPause() {
        keyHandler?.onWindowFocusChanged(false)
        androidWindowManager.onPause(this)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        keyHandler?.onWindowFocusChanged(hasFocus)
    }

    private fun shouldRemoveTaskOnBack(): Boolean {
        if (!isTaskRoot) return false
        val appTasks = runCatching {
            getSystemService(ActivityManager::class.java)?.appTasks
        }.onFailure {
            log.w("Failed to retrieve own app tasks", it)
        }.getOrNull() ?: return false
        return appTasks.size > 1
    }

    private fun isShowingRoom(room: Destination.Conversation): Boolean {
        val destination = destinationStateHolder?.state?.value?.destination
        val conversationPane = (destination as? Destination.InboxConversationMultiPane)
            ?.conversation?.state?.value?.destination ?: destination
        val mainPane = if (conversationPane is Destination.ConversationDetailsMultiPane) {
            if (conversationPane.details.state.value.destination !is Destination.MultiPaneRoomInfoPlaceholder) {
                return false
            }
            conversationPane.conversation.state.value.destination
        } else {
            conversationPane
        }
        val conversation = mainPane as? Destination.Conversation ?: return false
        return !conversation.preferDetailsPane &&
            conversation.sessionId == room.sessionId && conversation.roomId == room.roomId
    }

    override fun onDestroy() {
        filePickerLauncher.close()
        androidWindowManager.unregister(windowId)
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(EXTRA_WINDOW_ID, windowId)
        destinationStateHolder?.let { stateHolder ->
            outState.putString(STATE_DESTINATION, Json.encodeToString(stateHolder.state.value))
        }
        super.onSaveInstanceState(outState)
    }

    companion object {
        private const val STATE_DESTINATION = "destinationState"
        internal const val EXTRA_DESTINATION = "destination"
        internal const val EXTRA_PREVIOUS_WINDOW_ID = "previousWindowId"
        internal const val EXTRA_WINDOW_ID = "windowId"
    }
}
