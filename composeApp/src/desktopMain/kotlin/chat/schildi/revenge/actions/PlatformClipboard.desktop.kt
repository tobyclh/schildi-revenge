package chat.schildi.revenge.actions

import androidx.compose.ui.platform.ClipEntry
import chat.schildi.revenge.util.filepicker.FilePickerResult
import coil3.PlatformContext
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.File

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
actual fun platformTextClipEntry(content: String): ClipEntry = ClipEntry(StringSelection(content))

internal actual fun platformClipboardText(context: PlatformContext): String? =
    clipboardData(DataFlavor.stringFlavor) as? String

internal actual fun platformClipboardAttachment(
    context: PlatformContext,
): (suspend () -> Result<FilePickerResult>)? {
    val files = clipboardData(DataFlavor.javaFileListFlavor) as? List<*> ?: return null
    val file = files.singleOrNull() as? File ?: return null
    return { Result.success(FilePickerResult(file)) }
}

private fun clipboardData(flavor: DataFlavor): Any? = try {
    val contents = Toolkit.getDefaultToolkit().systemClipboard.getContents(null)
    contents?.takeIf { it.isDataFlavorSupported(flavor) }?.getTransferData(flavor)
} catch (_: Exception) {
    // Some desktop clipboard owners disappear or lock the clipboard while it's being read.
    null
}
