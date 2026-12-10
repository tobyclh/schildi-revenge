package chat.schildi.revenge.actions

import android.view.KeyCharacterMap
import android.view.KeyEvent.KEYCODE_ENTER
import android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key

internal actual val KeyEvent.layoutAwareKey: Key
    get() = if (key == Key.NumPadEnter) Key.Enter else key

internal val android.view.KeyEvent.isHardwareEnter: Boolean
    get() = deviceId != KeyCharacterMap.VIRTUAL_KEYBOARD &&
        (keyCode == KEYCODE_ENTER || keyCode == KEYCODE_NUMPAD_ENTER)

internal fun KeyboardActionHandler.onAndroidPreviewKeyEvent(event: KeyEvent): Boolean {
    val native = event.nativeKeyEvent
    return onPreviewKeyEvent(
        event,
        suppressRepeat = native.isHardwareEnter && native.repeatCount > 0,
        enterDownTime = native.downTime.takeIf { native.keyCode == KEYCODE_ENTER || native.keyCode == KEYCODE_NUMPAD_ENTER },
    )
}
