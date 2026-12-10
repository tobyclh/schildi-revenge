package chat.schildi.revenge.compose.util

import androidx.compose.ui.text.TextRange
import com.beeper.android.messageformat.composer.MatrixMarkdownTextFieldState

// The pinned messageformat composer keeps its Compose TextFieldState internal.
@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
internal fun MatrixMarkdownTextFieldState.hasImeComposition(): Boolean =
    textFieldState.composition != null

fun MatrixMarkdownTextFieldState.insertAtCursor(insert: String) = edit {
    val start = selection.min
    replace(selection.min, selection.max, insert)
    selection = TextRange(start + insert.length)
}
