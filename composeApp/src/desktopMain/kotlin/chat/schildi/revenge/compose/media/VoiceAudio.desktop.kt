package chat.schildi.revenge.compose.media

import androidx.compose.runtime.Composable
import chat.schildi.lib.util.SystemInfo
import chat.schildi.revenge.model.VoiceTrim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.io.IOException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.math.abs

@Composable
internal actual fun rememberMicrophonePermissionRequest(onResult: (Boolean) -> Unit): () -> Boolean =
    { true }

internal actual fun startVoiceCapture(): VoiceCapture {
    val directory = createTempDirectory("schildi-voice-").toFile()
    try {
        return if (SystemInfo.isLinux()) {
            startPulseCapture(File(directory, "voice-message.ogg"))
        } else {
            startJavaSoundCapture(File(directory, "voice-message.wav"))
        }
    } catch (e: Exception) {
        directory.deleteRecursively()
        throw e
    }
}

private fun startPulseCapture(file: File): VoiceCapture {
    val process = ProcessBuilder(
        "ffmpeg", "-hide_banner", "-loglevel", "error", "-f", "pulse", "-i", "default",
        "-map", "0:a", "-ac", "1", "-c:a", "libopus", "-application", "voip", "-b:a", "32k",
        file.absolutePath,
        "-map", "0:a", "-ac", "1", "-ar", "8000", "-f", "s16le", "-flush_packets", "1", "pipe:1",
    ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    val peak = PcmPeak()
    thread(name = "voice-meter", isDaemon = true) {
        try {
            process.inputStream.use { input ->
                val buffer = ByteArray(800)
                while (true) {
                    val size = input.readNBytes(buffer, 0, buffer.size)
                    if (size == 0) break
                    peak.add(buffer, 0, size)
                }
            }
        } catch (_: IOException) {
            // Stopping or discarding the recording closes the meter pipe.
        }
    }
    return object : VoiceCapture {
        override val file = file
        override val mimeType = "audio/ogg"

        override fun readPeak() = peak.read()

        override fun stop() {
            process.outputStream.use { it.write("q\n".toByteArray()) }
            check(process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0) { "Voice capture failed" }
        }

        override fun release() {
            process.destroyForcibly().waitFor(2, TimeUnit.SECONDS)
        }
    }
}

private fun startJavaSoundCapture(file: File): VoiceCapture {
    val format = AudioFormat(16_000f, 16, 1, true, false)
    val line = AudioSystem.getTargetDataLine(format)
    try {
        line.open(format)
        line.start()
        val peak = PcmPeak()
        val write = FutureTask {
            val stream = AudioInputStream(line)
            object : AudioInputStream(stream, stream.format, stream.frameLength) {
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    val size = super.read(buffer, offset, length)
                    if (size > 0) peak.add(buffer, offset, size)
                    return size
                }
            }.use { AudioSystem.write(it, AudioFileFormat.Type.WAVE, file) }
        }
        thread(name = "voice-capture", isDaemon = true) { write.run() }
        return object : VoiceCapture {
            override val file = file
            override val mimeType = "audio/wav"

            override fun readPeak() = peak.read()

            override fun stop() {
                line.close()
                write.get(5, TimeUnit.SECONDS)
            }

            override fun release() {
                line.close()
                write.cancel(true)
            }
        }
    } catch (e: Exception) {
        line.close()
        throw e
    }
}

internal actual suspend fun playVoiceFile(file: File) = runInterruptible(Dispatchers.IO) {
    val process = ProcessBuilder(
        "ffplay", "-hide_banner", "-loglevel", "error", "-protocol_whitelist", "file",
        "-format_whitelist", "ogg,wav,mov,mp3,matroska,webm,aac,flac",
        "-nodisp", "-autoexit", "-i", file.absolutePath,
    ).discardOutput().start()
    try {
        check(process.waitFor() == 0) { "Voice playback failed" }
    } finally {
        process.destroyForcibly()
    }
}

internal actual suspend fun trimVoiceFile(source: File, output: File, trim: VoiceTrim) = runInterruptible(Dispatchers.IO) {
    val codec = if (source.extension == "ogg") {
        listOf("-c:a", "libopus", "-application", "voip", "-b:a", "32k")
    } else {
        listOf("-c:a", "pcm_s16le")
    }
    val process = ProcessBuilder(
        listOf(
            "ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error",
            "-ss", (trim.startMs / 1000.0).toString(), "-i", source.absolutePath,
            "-t", (trim.lengthMs / 1000.0).toString(), "-map", "0:a:0",
        ) + codec + output.absolutePath
    ).discardOutput().start()
    try {
        check(process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0) { "Voice trim failed" }
    } finally {
        process.destroyForcibly()
    }
}

private class PcmPeak {
    private val peak = AtomicInteger()

    fun add(buffer: ByteArray, offset: Int, size: Int) {
        var maximum = 0
        for (index in offset until offset + size - 1 step 2) {
            val sample = (buffer[index + 1].toInt() shl 8) or (buffer[index].toInt() and 0xff)
            maximum = maxOf(maximum, abs(sample))
        }
        peak.accumulateAndGet(maximum, ::maxOf)
    }

    fun read() = peak.getAndSet(0) / 32768f
}

private fun ProcessBuilder.discardOutput() =
    redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD)
