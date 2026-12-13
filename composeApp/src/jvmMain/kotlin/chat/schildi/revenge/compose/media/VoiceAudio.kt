package chat.schildi.revenge.compose.media

import androidx.compose.runtime.Composable
import chat.schildi.revenge.model.Attachment
import chat.schildi.revenge.model.VoiceTrim
import chat.schildi.revenge.util.MediaInfoUtil
import io.element.android.libraries.matrix.api.media.AudioInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.math.ceil
import kotlin.time.Duration.Companion.milliseconds

internal interface VoiceCapture {
    val file: File
    val mimeType: String
    fun readPeak(): Float
    fun stop()
    fun release()
}

internal expect fun startVoiceCapture(): VoiceCapture

@Composable
internal expect fun rememberMicrophonePermissionRequest(onResult: (Boolean) -> Unit): () -> Boolean

internal expect suspend fun playVoiceFile(file: File)
internal expect suspend fun trimVoiceFile(source: File, output: File, trim: VoiceTrim)

internal fun VoiceCapture.finish(waveform: List<Float>): Attachment.Voice {
    stop()
    return Attachment.Voice(file, voiceAudioInfo(file, mimeType), waveform.toList())
}

internal fun Attachment.Voice.canSendSelection(): Boolean {
    val selection = trim ?: return true
    val durationMs = audioInfo.duration?.inWholeMilliseconds ?: return false
    return selection.startMs >= 0 && selection.endMs <= durationMs &&
        selection.lengthMs >= minOf(100L, durationMs)
}

/** The caller owns a new file only when a selection was rendered. */
internal suspend fun Attachment.Voice.renderSelection(): Attachment.Voice {
    val selection = trim ?: return this
    check(canSendSelection()) { "Invalid voice trim range" }
    var outputDirectory: File? = null
    try {
        return withContext(Dispatchers.IO) {
            val cacheDirectory = checkNotNull(file.parentFile?.parentFile)
            val directory = createTempDirectory(cacheDirectory.toPath(), "voice-trim-").toFile()
            outputDirectory = directory
            val output = File(directory, file.name)
            trimVoiceFile(file, output, selection)
            val durationMs = checkNotNull(audioInfo.duration).inWholeMilliseconds
            val from = (selection.startMs * waveform.size / durationMs).toInt()
            val until = ceil(selection.endMs * waveform.size.toDouble() / durationMs).toInt()
                .coerceAtMost(waveform.size)
            Attachment.Voice(output, voiceAudioInfo(output, audioInfo.mimetype), waveform.subList(from, until))
        }
    } catch (e: Exception) {
        outputDirectory?.deleteRecursively()
        throw e
    }
}

internal fun peakBuckets(samples: List<Float>, count: Int): List<Float> {
    if (count <= 0) return emptyList()
    if (samples.size <= count) return samples
    return List(count) { index ->
        val start = index * samples.size / count
        val end = (index + 1) * samples.size / count
        samples.subList(start, end).max()
    }
}

private fun voiceAudioInfo(file: File, mimeType: String?): AudioInfo {
    val durationMs = MediaInfoUtil.probeAudio(file).durationMs
    check(file.length() > 0 && durationMs != null && durationMs > 0) { "Empty voice recording" }
    return AudioInfo(durationMs.milliseconds, file.length(), mimeType)
}
