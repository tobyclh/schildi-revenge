package chat.schildi.revenge.compose.focus

import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.Modifier

enum class PlatformPointerButton {
    Secondary,
    Tertiary,
}

expect fun Modifier.platformPointerClick(
    enabled: Boolean,
    button: PlatformPointerButton,
    onClick: () -> Unit,
): Modifier

internal fun Modifier.clickableWithLongPress(
    enabled: Boolean = true,
    onLongClick: (() -> Unit)?,
    onClick: () -> Unit,
): Modifier {
    val clickable = combinedClickable(enabled = enabled, onLongClick = onLongClick, onClick = onClick)
    return if (onLongClick == null) {
        clickable
    } else {
        clickable.platformPointerClick(enabled, PlatformPointerButton.Secondary, onLongClick)
    }
}
