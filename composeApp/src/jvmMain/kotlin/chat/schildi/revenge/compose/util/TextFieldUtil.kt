package chat.schildi.revenge.compose.util

import androidx.compose.ui.text.TextRange
import com.beeper.android.messageformat.composer.MatrixMarkdownTextFieldState

// The pinned messageformat composer keeps its Compose TextFieldState internal.
@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
internal fun MatrixMarkdownTextFieldState.hasImeComposition(): Boolean =
    textFieldState.composition != null

internal fun MatrixMarkdownTextFieldState.insertAtCursor(text: String) = edit {
    val start = selection.min
    replace(start, selection.max, text)
    selection = TextRange(start + text.length)
}
