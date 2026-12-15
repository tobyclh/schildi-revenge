package chat.schildi.revenge.model.conversation

import chat.schildi.revenge.MessageFormatDefaults
import com.beeper.android.messageformat.MatrixBodyParseResult
import com.beeper.android.messageformat.MatrixBodyPreFormatStyle
import com.beeper.android.messageformat.MatrixHtmlParser
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.CanMentionRoom
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.LocationMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageFormat
import io.element.android.libraries.matrix.api.timeline.item.event.MessageTypeWithAttachment
import io.element.android.libraries.matrix.api.timeline.item.event.TextLikeMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class MessageMetadata(
    val preFormattedContent: MatrixBodyParseResult? = null,
    val isGifVideo: Boolean = false,
)

data class ScTimelineItem(
    val item: MatrixTimelineItem,
    val messageMetadata: MessageMetadata? = null,
)

/**
 * Potentially expensive message parsing included!
 * Avoid in UI thread if possible (but exceptions are probably ok).
 */
fun MatrixTimelineItem.toScTimelineItem(
    parser: MatrixHtmlParser,
    style: MatrixBodyPreFormatStyle,
    cache: ParsedBodies? = null,
): ScTimelineItem {
    return when (this) {
        is MatrixTimelineItem.Event -> {
            val metadata = event.content.messageMetadata(parser, style, cache)
            val video = (event.content as? MessageContent)?.type as? VideoMessageType
            // The SDK drops the bridge's custom fields when mapping VideoInfo.
            val gif = video?.info?.mimetype == "video/mp4" &&
                (video.info?.size ?: 0) in 1L..MAX_GIF_VIDEO_BYTES &&
                isGifVideo(event.timelineItemDebugInfoProvider().originalJson)
            ScTimelineItem(this, if (gif) metadata.copy(isGifVideo = true) else metadata)
        }
        is MatrixTimelineItem.Virtual,
        MatrixTimelineItem.Other -> ScTimelineItem(this)
    }
}

/**
 * Potentially expensive message parsing included!
 * Avoid in UI thread if possible (but exceptions are probably ok).
 */
fun EventContent.messageMetadata(
    parser: MatrixHtmlParser = MessageFormatDefaults.parser,
    style: MatrixBodyPreFormatStyle = MessageFormatDefaults.parseStyle,
    cache: ParsedBodies? = null,
): MessageMetadata {
    val (formattedBody, plaintext, allowEmpty) = when (val type = (this as? MessageContent)?.type) {
        is TextLikeMessageType -> Triple(type.formatted, type.body, true)
        is MessageTypeWithAttachment -> Triple(type.formattedCaption, type.caption, false)
        is LocationMessageType -> Triple(null, type.body, false)
        else -> Triple(null, null, false)
    }
    val allowRoomMention = (this as? CanMentionRoom)?.isRoomMention ?: true
    // Only the default parser and style share the conversation cache.
    val bodies = cache?.takeIf { parser === MessageFormatDefaults.parser && style === MessageFormatDefaults.parseStyle }
    val preFormattedContent = when {
        formattedBody?.format == MessageFormat.HTML -> {
            bodies?.parse(formattedBody.body, true, allowRoomMention)
                ?: parser.parseHtml(formattedBody.body, style, allowRoomMention)
        }
        plaintext != null && (allowEmpty || plaintext.isNotBlank()) -> {
            bodies?.parse(plaintext, false, allowRoomMention)
                ?: parser.parsePlaintext(plaintext, style, allowRoomMention)
        }
        else -> null
    }
    return MessageMetadata(preFormattedContent)
}

internal const val MAX_GIF_VIDEO_BYTES = 16L * 1024 * 1024

internal fun isGifVideo(json: String?): Boolean {
    if (json == null) return false
    val event = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject
    val content = event?.get("content") as? JsonObject
    val info = content?.get("info") as? JsonObject ?: return false
    return info["fi.mau.gif"] == JsonPrimitive(true) &&
        info["fi.mau.autoplay"] != JsonPrimitive(false) &&
        info["fi.mau.loop"] != JsonPrimitive(false)
}

/** Confined to one conversation's sequential formatting flow. Only parsed bodies survive a batch. */
class ParsedBodies {
    private data class Key(val body: String, val html: Boolean, val roomMention: Boolean)
    private var previous = mutableMapOf<Key, MatrixBodyParseResult>()
    private var current = mutableMapOf<Key, MatrixBodyParseResult>()
    private var characters = 0

    fun beginBatch() {
        previous = current
        current = mutableMapOf()
        characters = 0
    }

    fun parse(body: String, html: Boolean, roomMention: Boolean): MatrixBodyParseResult {
        val key = Key(body, html, roomMention)
        current[key]?.let { return it }
        val result = previous[key] ?: with(MessageFormatDefaults) {
            if (html) parser.parseHtml(body, parseStyle, roomMention)
            else parser.parsePlaintext(body, parseStyle, roomMention)
        }
        if (current.size < 512 && characters + body.length <= 256 * 1024) {
            current[key] = result
            characters += body.length
        }
        return result
    }
}
