package chat.schildi.revenge.util.filepicker

import chat.schildi.revenge.WindowId
import java.io.File

data class FilePickerResult(
    val file: File,
    val mimeType: String? = null,
    val isAppOwned: Boolean = false,
)

enum class AttachmentSource {
    FILE,
    GALLERY,
    CAMERA_PHOTO,
    CAMERA_VIDEO,
}

expect object FilePicker {
    val supportsMediaSources: Boolean

    suspend fun requestFilePicker(
        title: String,
        windowId: WindowId,
        source: AttachmentSource = AttachmentSource.FILE,
    ): Result<FilePickerResult?>
}
