package chat.schildi.revenge.compose.composer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import chat.schildi.revenge.actions.LocalKeyboardActionHandler
import chat.schildi.revenge.actions.isHardwareEnter

@Composable
internal actual fun Modifier.interceptHardwareComposerEnter(): Modifier {
    val keyHandler = LocalKeyboardActionHandler.current
    // The IME can consume physical Enter before it reaches the activity's key bindings.
    return onPreInterceptKeyBeforeSoftKeyboard { event ->
        val nativeEvent = event.nativeKeyEvent
        nativeEvent.isHardwareEnter && keyHandler.onPreviewKeyEvent(event, suppressRepeat = nativeEvent.repeatCount > 0)
    }
}
