package chat.schildi.revenge.actions

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import androidx.compose.ui.platform.ClipEntry
import chat.schildi.revenge.util.filepicker.FilePicker
import chat.schildi.revenge.util.filepicker.FilePickerResult
import coil3.PlatformContext

actual fun platformTextClipEntry(content: String): ClipEntry = ClipEntry(ClipData.newPlainText(null, content))

internal actual fun platformClipboardText(context: PlatformContext): String? =
    context.primaryClip()?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()

internal actual fun platformClipboardAttachment(
    context: PlatformContext,
): (suspend () -> Result<FilePickerResult>)? {
    val clip = context.primaryClip()?.takeIf { it.itemCount == 1 } ?: return null
    val uri = clip.getItemAt(0).uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT } ?: return null
    return { FilePicker.copyUriToCache(uri) }
}

private fun PlatformContext.primaryClip(): ClipData? = try {
    getSystemService(ClipboardManager::class.java)?.primaryClip
} catch (_: SecurityException) {
    null
}
