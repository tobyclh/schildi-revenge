package chat.schildi.revenge.actions

import androidx.compose.ui.platform.ClipEntry
import chat.schildi.revenge.util.filepicker.FilePickerResult
import coil3.PlatformContext
import kotlinx.coroutines.CancellationException

expect fun platformTextClipEntry(content: String): ClipEntry

internal expect fun platformClipboardText(context: PlatformContext): String?

internal expect fun platformClipboardAttachment(
    context: PlatformContext,
): (suspend () -> Result<FilePickerResult>)?

internal suspend fun importClipboardAttachment(
    importFile: suspend () -> Result<FilePickerResult>,
    useFile: suspend (FilePickerResult) -> ActionResult,
): ActionResult {
    var importedFile: FilePickerResult? = null
    var accepted = false
    return try {
        val file = importFile().getOrThrow()
        importedFile = file
        useFile(file).also { accepted = it is ActionResult.Success }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.toActionResult()
    } finally {
        if (!accepted) {
            importedFile?.takeIf { it.isAppOwned }?.file?.parentFile?.deleteRecursively()
        }
    }
}
