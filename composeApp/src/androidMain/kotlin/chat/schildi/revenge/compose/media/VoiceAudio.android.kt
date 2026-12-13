package chat.schildi.revenge.compose.media

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import chat.schildi.revenge.RevengeApplication
import chat.schildi.revenge.model.VoiceTrim
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.io.path.createTempDirectory

@Composable
internal actual fun rememberMicrophonePermissionRequest(onResult: (Boolean) -> Unit): () -> Boolean {
    val context = LocalContext.current
    val permission = Manifest.permission.RECORD_AUDIO
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), onResult)
    return {
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
            true
        } else {
            launcher.launch(permission)
            false
        }
    }
}

@Suppress("DEPRECATION")
internal actual fun startVoiceCapture(): VoiceCapture {
    val context = RevengeApplication.instance
    val opus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    val directory = createTempDirectory(context.cacheDir.toPath(), "voice-").toFile()
    val file = File(directory, if (opus) "voice-message.ogg" else "voice-message.m4a")
    try {
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(if (opus) MediaRecorder.OutputFormat.OGG else MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(if (opus) MediaRecorder.AudioEncoder.OPUS else MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioChannels(1)
            if (opus) recorder.setAudioSamplingRate(48_000)
            recorder.setAudioEncodingBitRate(if (opus) 32_000 else 48_000)
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()
            recorder.start()
        } catch (e: Exception) {
            recorder.release()
            throw e
        }
        return object : VoiceCapture {
            override val file = file
            override val mimeType = if (opus) "audio/ogg" else "audio/mp4"
            override fun readPeak() = (recorder.maxAmplitude / 32768f).coerceIn(0f, 1f)
            override fun stop() = recorder.stop()
            override fun release() = recorder.release()
        }
    } catch (e: Exception) {
        directory.deleteRecursively()
        throw e
    }
}

internal actual suspend fun playVoiceFile(file: File) {
    val player = MediaPlayer()
    try {
        suspendCancellableCoroutine { completion ->
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            player.setOnCompletionListener {
                if (completion.isActive) completion.resume(Unit)
            }
            player.setOnErrorListener { _, what, extra ->
                if (completion.isActive) completion.resumeWithException(IllegalStateException("Playback failed ($what, $extra)"))
                true
            }
            player.setOnPreparedListener {
                if (completion.isActive) {
                    try {
                        it.start()
                    } catch (e: IllegalStateException) {
                        completion.resumeWithException(e)
                    }
                }
            }
            player.setDataSource(file.absolutePath)
            player.prepareAsync()
        }
    } finally {
        player.release()
    }
}

internal actual suspend fun trimVoiceFile(source: File, output: File, trim: VoiceTrim) {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(source.absolutePath)
        val audioTrack = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        val format = extractor.getTrackFormat(audioTrack)
        val container = if (source.extension == "ogg" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
        } else {
            MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
        }
        extractor.selectTrack(audioTrack)
        val startUs = trim.startMs * 1000
        val endUs = trim.endMs * 1000
        extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        while (extractor.sampleTime in 0 until startUs) {
            currentCoroutineContext().ensureActive()
            extractor.advance()
        }
        val firstTimestamp = extractor.sampleTime
        check(firstTimestamp in startUs until endUs) { "Empty voice selection" }
        val muxer = MediaMuxer(output.absolutePath, container)
        try {
            val targetTrack = muxer.addTrack(format)
            muxer.start()
            val buffer = ByteBuffer.allocateDirect(64 * 1024)
            val info = MediaCodec.BufferInfo()
            while (extractor.sampleTime in startUs until endUs) {
                currentCoroutineContext().ensureActive()
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }
                info.set(0, size, extractor.sampleTime - firstTimestamp, flags)
                muxer.writeSampleData(targetTrack, buffer, info)
                extractor.advance()
            }
            muxer.stop()
        } finally {
            muxer.release()
        }
    } finally {
        extractor.release()
    }
}
