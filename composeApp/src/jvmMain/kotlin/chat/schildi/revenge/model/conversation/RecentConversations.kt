package chat.schildi.revenge.model.conversation

import chat.schildi.matrixsdk.ScTimelineFilterSettings
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.TextLikeMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.getDisambiguatedDisplayName
import java.lang.ref.WeakReference

internal data class ConversationKey(val session: SessionId, val room: RoomId, val thread: ThreadId?)
internal data class PreviewVersion(val timestamp: Long, val latestHash: Int, val filters: ScTimelineFilterSettings)
internal data class PreviewLine(val id: EventId, val sender: String, val text: String)

internal fun List<PreviewLine>.windowEndingAt(target: EventId?): List<PreviewLine>? {
    val start = if (target == null) 0 else indexOfFirst { it.id == target }
    return if (start < 0) null else drop(start).take(6)
}

// Copy only bounded strings. Timeline items contain callbacks that keep native handles alive.
internal fun previewLines(items: List<MatrixTimelineItem>): List<PreviewLine> =
    items.asReversed().asSequence().take(50).mapNotNull {
        val event = (it as? MatrixTimelineItem.Event)?.event ?: return@mapNotNull null
        val id = event.eventId ?: return@mapNotNull null
        if (!event.isRemote || id.value.length > 255 || event.forwarder != null) return@mapNotNull null
        val type = (event.content as? MessageContent)?.type as? TextLikeMessageType ?: return@mapNotNull null
        // Never reveal spoilers or collapsed details through a plain-text fallback.
        val html = type.formatted?.body
        if (html != null && (html.contains("data-mx-spoiler", true) || html.contains("<details", true))) {
            return@mapNotNull null
        }
        val body = type.body.take(1024).takeIf { it.isNotBlank() } ?: return@mapNotNull null
        PreviewLine(id, event.senderProfile.getDisambiguatedDisplayName(event.sender).take(96), body)
    }.toList()

internal class RecentConversations(private val now: () -> Long = System::nanoTime) {
    private class Entry(
        val owner: WeakReference<Any>,
        val version: PreviewVersion,
        val saved: Long,
        val lines: List<PreviewLine>,
    )

    // 20 rooms x 50 rows x 1375 UTF-16 characters is under 2.7 MiB of text.
    private val entries = LinkedHashMap<ConversationKey, Entry>(20, 0.75f, true)

    @Synchronized
    fun save(key: ConversationKey, owner: Any, version: PreviewVersion, lines: List<PreviewLine>) {
        entries.remove(key)
        if (lines.isEmpty()) return
        entries[key] = Entry(WeakReference(owner), version, now(), lines.take(50))
        if (entries.size > 20) entries.remove(entries.keys.first())
    }

    @Synchronized
    fun get(key: ConversationKey, owner: Any, version: PreviewVersion): List<PreviewLine>? {
        val entry = entries[key] ?: return null
        if (entry.owner.get() !== owner || version != entry.version || now() - entry.saved >= 60_000_000_000L) {
            entries.remove(key)
            return null
        }
        return entry.lines
    }

    @Synchronized
    fun remove(key: ConversationKey) {
        entries.remove(key)
    }

    @Synchronized
    fun retainClients(clients: Map<SessionId, Any>) {
        entries.entries.removeAll { (key, entry) ->
            entry.owner.get()?.let { it === clients[key.session] } != true
        }
    }
}

internal val recentConversations = RecentConversations()
