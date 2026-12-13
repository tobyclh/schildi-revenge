package chat.schildi.revenge.compose.media

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource
import shire.res.generated.resources.Res
import shire.res.generated.resources.action_play_voice_message
import shire.res.generated.resources.action_stop_voice_playback
import shire.res.generated.resources.voice_playback_failed

@Composable
internal fun VoicePlaybackButton(playbackKey: Any, enabled: Boolean = true, play: suspend () -> Unit) {
    var playing by remember(playbackKey) { mutableStateOf(false) }
    var failed by remember(playbackKey) { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { playing = false }
    LaunchedEffect(playbackKey, playing, enabled) {
        if (!playing) return@LaunchedEffect
        if (!enabled) {
            playing = false
            return@LaunchedEffect
        }
        try {
            play()
            playing = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w("Voice playback failed", e)
            failed = true
            playing = false
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            enabled = enabled,
            onClick = {
                failed = false
                playing = !playing
            },
        ) {
            if (playing) {
                Icon(Icons.Default.Stop, stringResource(Res.string.action_stop_voice_playback))
            } else {
                Icon(Icons.Default.PlayArrow, stringResource(Res.string.action_play_voice_message))
            }
        }
        if (failed) {
            Text(
                stringResource(Res.string.voice_playback_failed),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
