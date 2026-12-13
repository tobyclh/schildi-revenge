package chat.schildi.revenge.compose.composer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import chat.schildi.revenge.Dimens
import chat.schildi.revenge.DurationFormat
import chat.schildi.revenge.compose.components.drawWaveform
import chat.schildi.revenge.compose.media.VoicePlaybackButton
import chat.schildi.revenge.compose.media.canSendSelection
import chat.schildi.revenge.compose.media.peakBuckets
import chat.schildi.revenge.compose.media.playVoiceFile
import chat.schildi.revenge.compose.media.renderSelection
import chat.schildi.revenge.model.Attachment
import chat.schildi.revenge.model.VoiceTrim
import kotlinx.collections.immutable.toImmutableList
import org.jetbrains.compose.resources.stringResource
import shire.res.generated.resources.Res
import shire.res.generated.resources.action_clear_attachment
import shire.res.generated.resources.voice_trim_recording
import shire.res.generated.resources.voice_waveform
import kotlin.math.roundToLong
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun VoiceDraftControls(
    attachment: Attachment.Voice,
    sending: Boolean,
    onTrimChange: (VoiceTrim?) -> Unit,
    onDiscard: () -> Unit,
    onSend: () -> Unit,
) {
    val totalMs = attachment.audioInfo.duration?.inWholeMilliseconds ?: 0L
    val selection = attachment.trim ?: VoiceTrim(0L, totalMs)
    val valid = attachment.canSendSelection()
    Column(Modifier.fillMaxWidth()) {
        if (totalMs > 0L) {
            Column(Modifier.fillMaxWidth().padding(horizontal = Dimens.windowPadding)) {
                VoiceWaveform(
                    attachment.waveform,
                    modifier = Modifier.fillMaxWidth(),
                    selected = selection.startMs.toFloat() / totalMs..selection.endMs.toFloat() / totalMs,
                )
                val trimLabel = stringResource(Res.string.voice_trim_recording)
                RangeSlider(
                    value = selection.startMs.toFloat()..selection.endMs.toFloat(),
                    onValueChange = { range ->
                        val start = range.start.roundToLong().coerceIn(0L, totalMs)
                        val end = range.endInclusive.roundToLong().coerceIn(start, totalMs)
                        onTrimChange(VoiceTrim(start, end).takeUnless { start == 0L && end == totalMs })
                    },
                    enabled = !sending,
                    valueRange = 0f..totalMs.toFloat(),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = trimLabel },
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(formatTrimTime(selection.startMs), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(formatTrimTime(selection.endMs), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDiscard, enabled = !sending) {
                Icon(Icons.Default.Clear, stringResource(Res.string.action_clear_attachment))
            }
            VoicePlaybackButton(attachment.file to attachment.trim, enabled = valid && !sending) {
                val preview = attachment.renderSelection()
                try {
                    playVoiceFile(preview.file)
                } finally {
                    if (preview !== attachment) preview.file.parentFile?.deleteRecursively()
                }
            }
            Text(formatTrimTime(selection.lengthMs), Modifier.weight(1f))
            if (sending) {
                CircularProgressIndicator(Modifier.padding(horizontal = 8.dp).size(32.dp))
            } else {
                SendButton(enabled = valid, onClick = onSend)
            }
        }
    }
}

@Composable
internal fun VoiceWaveform(
    samples: List<Float>,
    modifier: Modifier = Modifier,
    selected: ClosedFloatingPointRange<Float>? = null,
) {
    val label = stringResource(Res.string.voice_waveform)
    val active = SolidColor(MaterialTheme.colorScheme.primary)
    val inactive = SolidColor(MaterialTheme.colorScheme.outlineVariant)
    Canvas(modifier.height(36.dp).semantics { contentDescription = label }) {
        val barCount = (size.width / 5.dp.toPx()).toInt().coerceAtLeast(1)
        val data = peakBuckets(samples.ifEmpty { listOf(0f) }, barCount)
            .map { sqrt(it.coerceIn(0f, 1f)) }
            .toImmutableList()
        val step = size.width.toDp() / if (selected == null) barCount else data.size
        val width = minOf(2.dp, step * 0.55f)
        val gap = step - width
        if (selected == null) {
            drawWaveform(data, size, active, lineWidth = width, linePadding = gap)
        } else {
            drawWaveform(data, size, inactive, lineWidth = width, linePadding = gap)
            clipRect(left = size.width * selected.start, right = size.width * selected.endInclusive) {
                drawWaveform(data, size, active, lineWidth = width, linePadding = gap)
            }
        }
    }
}

private fun formatTrimTime(milliseconds: Long): String =
    "${DurationFormat.formatMediaDuration(milliseconds.milliseconds)}.${milliseconds / 100 % 10}"
