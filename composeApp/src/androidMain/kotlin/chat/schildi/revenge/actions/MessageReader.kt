package chat.schildi.revenge.actions

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.Keep
import androidx.core.content.ContextCompat
import chat.schildi.revenge.RevengeApplication
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Executors

internal actual fun messageReader(): MessageReader? =
    if (Build.VERSION.SDK_INT >= 31 && LocalReader.available) LocalReader else null

private object LocalReader : MessageReader {
    private val app = RevengeApplication.instance
    private val home = File(app.noBackupFilesDir, "vox-p6")
    private val binary = File(app.applicationInfo.nativeLibraryDir, "libvox_p6.so")
    val available = binary.canExecute() && File(home, "r2/mellow/residual6.tmod").isFile &&
        File(home, "selective-q4.tmod").isFile && File(home, "q4.voice").isFile
    private val main = Handler(Looper.getMainLooper())
    private val audio = app.getSystemService(AudioManager::class.java)!!
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val worker = Executors.newSingleThreadExecutor()
    override val reading = MutableStateFlow(false)
    @Volatile private var cancelled = false
    @Volatile private var child: Process? = null

    override fun stop() {
        cancelled = true
        child?.destroyForcibly()
    }

    override fun read(body: String) {
        if (!reading.compareAndSet(false, true)) return
        cancelled = false
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes).setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({ if (it < 0) stop() }, main).build()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = stop()
        }
        worker.execute {
            try {
                ContextCompat.registerReceiver(app, receiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_NOT_EXPORTED)
                try {
                    check(audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                    val track = AudioTrack.Builder().setAudioAttributes(attributes)
                        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setSampleRate(24000).build())
                        .setBufferSizeInBytes(24000 * 4 * 4).build()
                    try {
                        stream(body, track)
                    } finally {
                        track.release()
                    }
                } finally {
                    audio.abandonAudioFocusRequest(focus)
                    app.unregisterReceiver(receiver)
                }
            } catch (_: Exception) {
                if (!cancelled) main.post {
                    Toast.makeText(app, "Couldn’t read this message aloud", Toast.LENGTH_SHORT).show()
                }
            } finally {
                reading.value = false
            }
        }
    }

    // Keep this boundary callable by the signed device smoke test with a muted track.
    @Keep
    fun stream(body: String, track: AudioTrack): Long {
        if (cancelled) return 0
        val speech = speechInput(body)
        if (speech.text.isEmpty()) return 0
        val builder = ProcessBuilder(binary.path, "say", "--model", "../../selective-q4.tmod",
            "--voice", "../../q4.voice", "--lang", speech.language, "--device", "vulkan,strict",
            "--max-sessions", "2", "--threads", "6", "--seed", "42", "--chunk-frames", "16",
            "--max-frames", speech.maxFrames.toString(), "--stdin", "--stream")
            .directory(File(home, "r2/run")).redirectError(File("/dev/null"))
        app.assets.open("predictor6.env").bufferedReader().useLines { lines ->
            lines.forEach { builder.environment()[it.substringBefore('=')] = it.substringAfter('=') }
        }
        // First deliveries are 160 + 320 ms. Wait for the next batch, since producing
        // it can take longer than both combined. Keep the queue bounded at four seconds.
        val startupFrames = 12000
        if (Build.VERSION.SDK_INT >= 31) track.setStartThresholdInFrames(startupFrames)
        val process = builder.start()
        child = process
        var frames = 0L
        try {
            if (cancelled) return 0
            process.outputStream.bufferedWriter().use { it.write(speech.text) }
            // The native pipe carries only mono float32. Blocking writes bound the audio backlog.
            val data = ByteArray(8192)
            val buffer = ByteBuffer.allocateDirect(data.size)
            process.inputStream.buffered().use { input ->
                while (!cancelled) {
                    var count = input.read(data)
                    if (count < 0) break
                    while (count % 4 != 0) {
                        val next = input.read()
                        check(next >= 0)
                        data[count++] = next.toByte()
                    }
                    buffer.clear()
                    buffer.put(data, 0, count)
                    buffer.flip()
                    if (frames == 0L) track.play()
                    while (!cancelled && buffer.hasRemaining()) {
                        val written = track.write(buffer, buffer.remaining(), AudioTrack.WRITE_BLOCKING)
                        check(written > 0)
                        frames += written / 4
                    }
                }
            }
            if (!cancelled) {
                check(process.waitFor() == 0 && frames > 0)
                if (Build.VERSION.SDK_INT >= 31 && frames < startupFrames) {
                    track.setStartThresholdInFrames(frames.toInt())
                }
                val deadline = SystemClock.elapsedRealtime() + 6000
                while (!cancelled && (track.playbackHeadPosition.toLong() and 0xffffffffL) < frames) {
                    check(SystemClock.elapsedRealtime() < deadline)
                    Thread.sleep(20)
                }
            }
            return frames
        } finally {
            child = null
            process.destroyForcibly()
            process.waitFor()
            if (cancelled) {
                track.pause()
                track.flush()
            }
        }
    }
}
