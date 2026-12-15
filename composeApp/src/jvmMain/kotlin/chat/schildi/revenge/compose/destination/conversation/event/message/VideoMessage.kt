package chat.schildi.revenge.compose.destination.conversation.event.message

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.schildi.revenge.Dimens
import chat.schildi.revenge.UiState
import chat.schildi.revenge.compose.components.LocalSessionId
import chat.schildi.revenge.compose.media.GifVideo
import chat.schildi.revenge.model.LocalMediaPolicy
import chat.schildi.revenge.model.conversation.MAX_GIF_VIDEO_BYTES
import chat.schildi.revenge.model.conversation.MessageMetadata
import com.beeper.android.messageformat.MatrixBodyParseResult
import com.beeper.android.messageformat.MatrixFormatInteractionState
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.timeline.item.EventThreadInfo
import io.element.android.libraries.matrix.api.timeline.item.event.InReplyTo
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import io.element.android.libraries.matrixmedia.api.MediaRequestData

val VideoThumbnailRequestKind = MediaRequestData.Kind.Thumbnail(1000)

@Composable
fun VideoMessage(
    eventId: EventId?,
    video: VideoMessageType,
    messageMetadata: MessageMetadata?,
    isOwn: Boolean,
    timestamp: TimestampOverlayContent?,
    inReplyTo: InReplyTo?,
    threadInfo: EventThreadInfo?,
    interactionState: MatrixFormatInteractionState?,
    modifier: Modifier = Modifier,
) {
    VideoMessage(
        eventId = eventId,
        gifSource = video.source.takeIf { messageMetadata?.isGifVideo == true },
        source = video.info?.thumbnailSource ?: video.source,
        blurhash = video.info?.blurhash,
        width = video.info?.width,
        height = video.info?.height,
        messageMetadata = messageMetadata,
        isOwn = isOwn,
        timestamp = timestamp,
        inReplyTo = inReplyTo,
        threadInfo = threadInfo,
        interactionState = interactionState,
        modifier = modifier,
    )
}

@Composable
fun VideoMessage(
    eventId: EventId?,
    source: MediaSource,
    gifSource: MediaSource? = null,
    blurhash: String? = null,
    width: Long? = null,
    height: Long? = null,
    messageMetadata: MessageMetadata?,
    isOwn: Boolean,
    timestamp: TimestampOverlayContent?,
    inReplyTo: InReplyTo?,
    threadInfo: EventThreadInfo?,
    interactionState: MatrixFormatInteractionState?,
    modifier: Modifier = Modifier,
) {
    val captionLayoutResult = remember { mutableStateOf<TextLayoutResult?>(null) }
    MessageBubble(
        isOwn = isOwn,
        timestamp = timestamp,
        modifier = modifier,
        padding = PaddingValues(Dimens.Conversation.imageBubbleInnerPadding),
        contentTextLayoutResult = captionLayoutResult.value,
        isMediaOverlay = true,
        allowTimestampOverlay = messageMetadata?.preFormattedContent?.allowTimestampOverlay() != false,
    ) {
        inReplyTo?.let {
            ReplyContent(
                it,
                threadInfo,
                Modifier.padding(Dimens.Conversation.messageBubbleInnerPadding),
            )
        }
        val topRadius = if (inReplyTo == null) Dimens.Conversation.messageBubbleCornerRadius else 0.dp
        val bottomRadius = if (messageMetadata?.preFormattedContent == null)
            Dimens.Conversation.messageBubbleCornerRadius
        else
            0.dp
        val shape = RoundedCornerShape(
            topStart = topRadius,
            topEnd = topRadius,
            bottomStart = bottomRadius,
            bottomEnd = bottomRadius,
        )
        VideoMessageContent(
            eventId = eventId,
            gifSource = gifSource,
            model = MediaRequestData(source, VideoThumbnailRequestKind),
            blurhash = blurhash,
            width = width,
            height = height,
            minWidth = Dimens.Conversation.imageMinWidth,
            minHeight = Dimens.Conversation.imageMinHeight,
            maxWidth = Dimens.Conversation.imageMaxWidth,
            maxHeight = when (LocalMessageRenderContext.current) {
                MessageRenderContext.NORMAL -> Dimens.Conversation.imageMaxHeight
                MessageRenderContext.IN_REPLY_TO -> Dimens.Conversation.imageRepliedToMaxHeight
                MessageRenderContext.COMPOSER_IN_REPLY_TO -> Dimens.Conversation.imageComposerRepliedToMaxHeight
            },
            caption = messageMetadata?.preFormattedContent,
            interactionState = interactionState,
            shape = shape,
            onCaptionTextLayout = { captionLayoutResult.value = it }
        )
    }
}

@Composable
fun ColumnScope.VideoMessageContent(
    eventId: EventId?,
    model: Any,
    gifSource: MediaSource? = null,
    blurhash: String? = null,
    width: Long? = null,
    height: Long? = null,
    minWidth: Dp,
    minHeight: Dp,
    maxWidth: Dp,
    maxHeight: Dp,
    caption: MatrixBodyParseResult? = null,
    interactionState: MatrixFormatInteractionState? = null,
    shape: Shape = Dimens.Conversation.messageBubbleShape,
    onCaptionTextLayout: (TextLayoutResult?) -> Unit = {},
) {
    ImageMessageContent(
        eventId = eventId,
        model = model,
        blurhash = blurhash,
        width = width,
        height = height,
        minWidth = minWidth,
        minHeight = minHeight,
        maxWidth = maxWidth,
        maxHeight = maxHeight,
        caption = caption,
        interactionState = interactionState,
        shape = shape,
        onCaptionTextLayout = onCaptionTextLayout,
    ) {
        when {
            !LocalMediaPolicy.current.shouldShow(eventId) -> BlockedMediaOverlay()
            gifSource != null && LocalMessageRenderContext.current == MessageRenderContext.NORMAL ->
                key(gifSource, LocalSessionId.current) {
                    InlineGifVideo(gifSource, Modifier.matchParentSize().clip(shape))
                }
            else -> VideoContentOverlay()
        }
    }
}

@Composable
fun VideoContentOverlay(modifier: Modifier = Modifier) {
    Icon(
        Icons.Default.PlayArrow,
        null,
        modifier.size(32.dp).background(MaterialTheme.colorScheme.onSurface, CircleShape).padding(4.dp),
        tint = MaterialTheme.colorScheme.surface,
    )
}

@Composable
private fun InlineGifVideo(source: MediaSource, modifier: Modifier) {
    val client = UiState.matrixClients.collectAsState().value[LocalSessionId.current]
    val bytes by produceState<ByteArray?>(null, client, source) {
        value = client?.matrixMediaLoader?.loadMediaContent(source)?.getOrNull()
            ?.takeIf { it.size in 1L..MAX_GIF_VIDEO_BYTES }
    }
    bytes?.let { GifVideo(it, modifier) { VideoContentOverlay() } } ?: VideoContentOverlay()
}
