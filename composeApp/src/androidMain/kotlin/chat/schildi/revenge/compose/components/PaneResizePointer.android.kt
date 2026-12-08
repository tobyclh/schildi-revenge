package chat.schildi.revenge.compose.components

import android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon

internal actual fun Modifier.horizontalResizePointerIcon(): Modifier =
    pointerHoverIcon(PointerIcon(TYPE_HORIZONTAL_DOUBLE_ARROW))
