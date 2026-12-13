package chat.schildi.revenge.compose.composer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import chat.schildi.revenge.Dimens
import chat.schildi.revenge.DurationFormat
import chat.schildi.revenge.compose.media.VoiceCapture
import chat.schildi.revenge.compose.media.finish
import chat.schildi.revenge.compose.media.rememberMicrophonePermissionRequest
import chat.schildi.revenge.compose.media.startVoiceCapture
import chat.schildi.revenge.model.ComposerViewModel
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import shire.res.generated.resources.Res
import shire.res.generated.resources.action_cancel
import shire.res.generated.resources.action_stop_voice_recording
import shire.res.generated.resources.voice_recording_failed
import shire.res.generated.resources.voice_recording_finishing
import shire.res.generated.resources.voice_recording_in_progress
import shire.res.generated.resources.voice_recording_permission_denied
import shire.res.generated.resources.voice_recording_starting
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

internal class VoiceRecorder {
    var request by mutableStateOf<CompletableDeferred<Boolean>?>(null)
        private set
    var elapsed by mutableStateOf<Duration?>(null)
    var waveform by mutableStateOf(emptyList<Float>())
    var finishing by mutableStateOf(false)
        private set
    var error by mutableStateOf<StringResource?>(null)

    fun start() {
        if (request != null) return
        error = null
        request = CompletableDeferred()
    }

    fun stop(keepRecording: Boolean) {
        if (request?.complete(keepRecording) == true) finishing = keepRecording
    }

    fun reset() {
        request = null
        elapsed = null
        waveform = emptyList()
        finishing = false
    }
}

@Composable
internal fun rememberVoiceRecordingAction(recorder: VoiceRecorder): () -> Unit {
    val requestPermission = rememberMicrophonePermissionRequest { granted ->
        if (granted) recorder.start() else recorder.error = Res.string.voice_recording_permission_denied
    }
    return { if (requestPermission()) recorder.start() }
}

@Composable
internal fun rememberVoiceRecorder(viewModel: ComposerViewModel): VoiceRecorder {
    val recorder = remember(viewModel) { VoiceRecorder() }
    val request = recorder.request
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { recorder.reset() }
    LaunchedEffect(recorder, request) {
        request ?: return@LaunchedEffect
        var capture: VoiceCapture? = null
        var transferred = false
        try {
            withContext(Dispatchers.IO) { capture = startVoiceCapture() }
            val activeCapture = checkNotNull(capture)
            val started = TimeSource.Monotonic.markNow()
            val samples = mutableListOf<Float>()
            recorder.elapsed = Duration.ZERO
            while (!request.isCompleted) {
                if (withTimeoutOrNull(80) { request.await() } != null) break
                samples.add(withContext(Dispatchers.IO) { activeCapture.readPeak() })
                recorder.elapsed = started.elapsedNow()
                recorder.waveform = samples.takeLast(64)
            }
            if (request.await()) {
                val recording = withContext(Dispatchers.IO) {
                    samples.add(activeCapture.readPeak())
                    activeCapture.finish(samples)
                }
                transferred = viewModel.attachVoiceRecording(recording)
                if (!transferred) recorder.error = Res.string.voice_recording_failed
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w("Voice recording failed", e)
            recorder.error = Res.string.voice_recording_failed
        } finally {
            try {
                withContext(NonCancellable + Dispatchers.IO) {
                    capture?.let {
                        try {
                            it.release()
                        } catch (e: Exception) {
                            Logger.w("Failed to release microphone", e)
                        } finally {
                            if (!transferred) it.file.parentFile?.deleteRecursively()
                        }
                    }
                }
            } finally {
                if (recorder.request === request) recorder.reset()
            }
        }
    }
    return recorder
}

@Composable
internal fun VoiceRecordingControls(recorder: VoiceRecorder, modifier: Modifier = Modifier) {
    Column(modifier) {
        VoiceWaveform(
            recorder.waveform,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.windowPadding),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { recorder.stop(keepRecording = false) }, enabled = !recorder.finishing) {
                Icon(Icons.Default.Clear, stringResource(Res.string.action_cancel))
            }
            val elapsed = recorder.elapsed
            Text(
                when {
                    recorder.finishing -> stringResource(Res.string.voice_recording_finishing)
                    elapsed == null -> stringResource(Res.string.voice_recording_starting)
                    else -> stringResource(Res.string.voice_recording_in_progress, DurationFormat.formatMediaDuration(elapsed))
                },
                Modifier.weight(1f),
                color = MaterialTheme.colorScheme.error,
            )
            IconButton(
                onClick = { recorder.stop(keepRecording = true) },
                enabled = elapsed != null && elapsed >= 160.milliseconds && !recorder.finishing,
            ) {
                Icon(Icons.Default.Stop, stringResource(Res.string.action_stop_voice_recording))
            }
        }
    }
}
