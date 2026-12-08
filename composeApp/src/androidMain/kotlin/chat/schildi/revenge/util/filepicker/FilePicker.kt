package chat.schildi.revenge.util.filepicker

import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import chat.schildi.revenge.RevengeApplication
import chat.schildi.revenge.WindowId
import chat.schildi.revenge.actions.fileProviderAuthority
import chat.schildi.revenge.androidWindowManager
import chat.schildi.revenge.util.StartupCacheCleaner
import chat.schildi.revenge.util.toSafeFilename
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.uuid.Uuid

actual object FilePicker {
    actual val supportsMediaSources = true

    actual suspend fun requestFilePicker(
        title: String,
        windowId: WindowId,
        source: AttachmentSource,
    ): Result<FilePickerResult?> {
        return try {
            when (source) {
                AttachmentSource.FILE, AttachmentSource.GALLERY -> {
                    val uri = requestUri(windowId, source)
                    if (uri == null) Result.success(null) else copyUriToCache(uri)
                }
                AttachmentSource.CAMERA_PHOTO -> capture(windowId, source, "photo.jpg", "image/jpeg")
                AttachmentSource.CAMERA_VIDEO -> capture(windowId, source, "video.mp4", "video/mp4")
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }

    private suspend fun requestUri(
        windowId: WindowId,
        source: AttachmentSource,
        outputUri: Uri? = null,
    ): Uri? = withContext(Dispatchers.Main.immediate) {
        val activity = androidWindowManager.getActivity(windowId)
            ?: error("The window is not attached to an Android activity")
        activity.filePickerLauncher.request(source, outputUri)
    }

    private suspend fun capture(
        windowId: WindowId,
        source: AttachmentSource,
        filename: String,
        mimeType: String,
    ): Result<FilePickerResult?> = withContext(Dispatchers.IO) {
        val importDir = ComposerAttachmentCache.createImportDir()
        val destination = File(importDir, filename)
        var keepFile = false
        try {
            val application = RevengeApplication.instance
            val uri = FileProvider.getUriForFile(application, application.fileProviderAuthority, destination)
            if (requestUri(windowId, source, uri) == null) {
                return@withContext Result.success(null)
            }
            check(destination.length() > 0) { "The camera did not save the capture" }
            keepFile = true
            Result.success(FilePickerResult(destination, mimeType, isAppOwned = true))
        } finally {
            if (!keepFile) importDir.deleteRecursively()
        }
    }

    internal suspend fun copyUriToCache(uri: Uri): Result<FilePickerResult> = withContext(Dispatchers.IO) {
        val application = RevengeApplication.instance
        val resolver = application.contentResolver
        val displayName = resolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameColumn >= 0 && cursor.moveToFirst()) cursor.getString(nameColumn) else null
        }
        val mimeType = resolver.getType(uri)
        val filename = safeFilename(displayName, mimeType)
        val importDir = ComposerAttachmentCache.createImportDir()
        val destination = File(importDir, filename)

        try {
            val input = resolver.openInputStream(uri)
                ?: error("The selected document could not be opened")
            input.use { source ->
                destination.outputStream().use(source::copyTo)
            }
            Result.success(
                FilePickerResult(
                    file = destination,
                    mimeType = mimeType,
                    isAppOwned = true,
                )
            )
        } catch (throwable: Throwable) {
            importDir.deleteRecursively()
            Result.failure(throwable)
        }
    }

    private fun safeFilename(displayName: String?, mimeType: String?): String {
        val candidate = displayName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.takeIf(String::isNotEmpty)
            ?.toSafeFilename(fallback = "attachment")
            ?: "attachment"
        val existingExtension = candidate.substringAfterLast('.', missingDelimiterValue = "")
            .takeIf(String::isNotEmpty)
        val inferredExtension = mimeType
            ?.let(MimeTypeMap.getSingleton()::getExtensionFromMimeType)
            ?.takeIf(String::isNotEmpty)
        val extension = existingExtension ?: inferredExtension
        val suffix = extension?.let { ".$it" }.orEmpty()
        val stem = if (existingExtension == null) candidate else candidate.dropLast(existingExtension.length + 1)
        return (stem + suffix).toSafeFilename(
            fallback = "attachment$suffix",
        )
    }
}

internal object ComposerAttachmentCache {
    private val baseDir: File
        get() = File(RevengeApplication.instance.cacheDir, "composerAttachments")
    private val startupCleaner = StartupCacheCleaner {
        baseDir.deleteRecursively()
    }

    suspend fun createImportDir(): File {
        startupCleaner.awaitClear()
        return File(baseDir, Uuid.random().toString()).also {
            check(it.mkdirs()) { "Failed to create composer attachment cache directory" }
        }
    }

    fun clearAsync(scope: CoroutineScope) {
        startupCleaner.clearAsync(scope)
    }
}

internal class AndroidFilePickerLauncher(activity: ComponentActivity) {
    private data class PendingRequest(
        val source: AttachmentSource,
        val outputUri: Uri?,
        val continuation: CancellableContinuation<Uri?>,
    )

    // ActivityResult callbacks, requests and close all run on the activity's main thread.
    private var pendingRequest: PendingRequest? = null
    private val documentLauncher = activity.registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        takePendingRequest(AttachmentSource.FILE)?.continuation?.resume(uri)
    }
    private val galleryLauncher = activity.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        takePendingRequest(AttachmentSource.GALLERY)?.continuation?.resume(uri)
    }
    private val photoLauncher = activity.registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        finishCapture(AttachmentSource.CAMERA_PHOTO, saved)
    }
    private val videoLauncher = activity.registerForActivityResult(ActivityResultContracts.CaptureVideo()) { saved ->
        finishCapture(AttachmentSource.CAMERA_VIDEO, saved)
    }

    suspend fun request(source: AttachmentSource, outputUri: Uri?): Uri? = suspendCancellableCoroutine { continuation ->
        check(pendingRequest == null) { "An attachment picker is already open for this window" }
        pendingRequest = PendingRequest(source, outputUri, continuation)
        try {
            when (source) {
                AttachmentSource.FILE -> documentLauncher.launch("*/*")
                AttachmentSource.GALLERY -> galleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
                AttachmentSource.CAMERA_PHOTO -> photoLauncher.launch(requireNotNull(outputUri))
                AttachmentSource.CAMERA_VIDEO -> videoLauncher.launch(requireNotNull(outputUri))
            }
        } catch (throwable: Throwable) {
            pendingRequest = null
            continuation.resumeWith(Result.failure(throwable))
        }
    }

    fun close() {
        val request = pendingRequest
        pendingRequest = null
        request?.continuation?.cancel(CancellationException("The attachment picker activity was destroyed"))
    }

    private fun finishCapture(source: AttachmentSource, saved: Boolean) {
        val request = takePendingRequest(source) ?: return
        request.continuation.resume(request.outputUri.takeIf { saved })
    }

    private fun takePendingRequest(source: AttachmentSource): PendingRequest? {
        val request = pendingRequest?.takeIf { it.source == source } ?: return null
        pendingRequest = null
        return request
    }
}
