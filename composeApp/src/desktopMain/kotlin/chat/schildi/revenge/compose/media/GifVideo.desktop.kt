package chat.schildi.revenge.compose.media

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

@Composable
internal actual fun GifVideo(bytes: ByteArray, modifier: Modifier, fallback: @Composable () -> Unit) {
    val frame by produceState<ImageBitmap?>(null, bytes) {
        try {
            streamGifVideo(bytes) { value = it }
        } catch (_: IOException) {
            value = null
        }
    }
    val current = frame ?: return fallback()
    Image(current, contentDescription = null, modifier = modifier)
}

// FFmpeg paces the frames and loops the original clip. BMP provides a size header
// per uncompressed frame, so playback does not depend on Matrix's reported dimensions.
internal suspend fun streamGifVideo(bytes: ByteArray, emit: suspend (ImageBitmap) -> Unit) =
    withContext(Dispatchers.IO) {
        val directory = File("/dev/shm").takeIf { it.canWrite() } ?: File(System.getProperty("java.io.tmpdir"))
        val input = Files.createTempFile(directory.toPath(), "sc-animation-", ".mp4").toFile()
        try {
            input.writeBytes(bytes)
            val process = ProcessBuilder(
                "ffmpeg", "-nostdin", "-v", "error", "-protocol_whitelist", "file",
                "-f", "mov", "-threads", "2", "-re", "-stream_loop", "-1", "-i", input.absolutePath,
                "-map", "0:v:0", "-an", "-vf", "scale=480:480:force_original_aspect_ratio=decrease",
                "-vsync", "0", "-threads", "1", "-c:v", "bmp", "-f", "image2pipe", "pipe:1",
            ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            try {
                coroutineScope {
                    // Killing the decoder unblocks readFully when the row leaves composition.
                    val closer = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                        try { awaitCancellation() } finally { process.destroyForcibly() }
                    }
                    try {
                        DataInputStream(process.inputStream.buffered()).use { stream ->
                            val header = ByteArray(6)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                stream.readFully(header)
                                val size = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).getInt(2)
                                if (size !in 54..(480 * 480 * 4 + 1024)) throw IOException("Invalid frame size")
                                val bmp = header.copyOf(size)
                                stream.readFully(bmp, header.size, size - header.size)
                                emit(Image.makeFromEncoded(bmp).use { it.toComposeImageBitmap() })
                            }
                        }
                    } finally {
                        closer.cancel()
                    }
                }
            } finally {
                process.destroyForcibly().waitFor()
            }
        } finally {
            input.delete()
        }
    }
