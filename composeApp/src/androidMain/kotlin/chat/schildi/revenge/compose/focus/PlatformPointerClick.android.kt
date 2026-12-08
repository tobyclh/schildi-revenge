package chat.schildi.revenge.compose.focus

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput

actual fun Modifier.platformPointerClick(
    enabled: Boolean,
    button: PlatformPointerButton,
    onClick: () -> Unit,
): Modifier {
    if (!enabled || button != PlatformPointerButton.Secondary) return this

    return pointerInput(onClick) {
        awaitEachGesture {
            val down = awaitFirstDown()
            if (down.type != PointerType.Mouse || !currentEvent.buttons.isSecondaryPressed) {
                return@awaitEachGesture
            }
            down.consume()
            waitForUpOrCancellation()?.let { up ->
                up.consume()
                onClick()
            }
        }
    }
}
