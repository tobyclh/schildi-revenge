package chat.schildi.revenge

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId

/** Opt-in, single navigation at a time. Never log identifiers or content. */
internal object RoomOpenTrace {
    @Volatile var logger: ((String) -> Unit)? = null
    @Volatile var touchNanos = 0L
    @Volatile private var active: Sample? = null

    class Sample(val session: SessionId, val room: RoomId, val start: Long, val route: String) {
        private val seen = mutableSetOf<String>()

        @Synchronized
        fun mark(stage: String, count: Int = 0) {
            if (active !== this || !seen.add(stage)) return
            val us = (System.nanoTime() - start) / 1000
            logger?.invoke("id=$start route=$route stage=$stage us=$us count=$count")
        }
    }

    fun begin(session: SessionId, room: RoomId, route: String) {
        if (logger == null) return
        val now = System.nanoTime()
        val start = touchNanos.takeIf { route == "inbox" && now - it in 0..500_000_000L } ?: now
        active = Sample(session, room, start, route)
        active?.mark("navigate")
    }

    fun current(session: SessionId, room: RoomId) =
        active?.takeIf { it.session == session && it.room == room }
}

internal fun Modifier.traceRoomDraw(sample: RoomOpenTrace.Sample?, stage: String): Modifier =
    if (sample == null) this else drawWithContent {
        drawContent()
        sample.mark(stage)
    }
