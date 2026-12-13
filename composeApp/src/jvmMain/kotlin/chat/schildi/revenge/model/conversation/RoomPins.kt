package chat.schildi.revenge.model.conversation

import chat.schildi.revenge.actions.ActionResult
import chat.schildi.revenge.actions.toActionResult
import chat.schildi.revenge.config.keybindings.Action
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.powerlevels.use
import io.element.android.libraries.matrix.api.timeline.item.event.EventTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.PollContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.getString
import shire.res.generated.resources.Res
import shire.res.generated.resources.pin_limit
import shire.res.generated.resources.pin_not_allowed
import shire.res.generated.resources.pin_sync_timeout

const val MAX_ROOM_PINS = 10

val EventTimelineItem.canPinContent: Boolean
    get() = content is MessageContent || content is PollContent || content is StickerContent

data class PinState(val ids: List<EventId> = emptyList(), val canChange: Boolean = false) {
    val newestFirst = ids.asReversed().distinct().take(MAX_ROOM_PINS)

    fun action(eventId: EventId?, canPin: Boolean = true): Action.Event? = when {
        !canChange || eventId == null -> null
        eventId in ids -> Action.Event.Unpin
        canPin -> Action.Event.Pin
        else -> null
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RoomPins(
    private val room: StateFlow<JoinedRoom?>,
    canChange: Flow<Boolean>,
    scope: CoroutineScope,
) {
    val state = combine(
        room.flatMapLatest { it?.roomInfoFlow ?: flowOf(null) },
        canChange,
    ) { info, allowed ->
        PinState(info?.pinnedEventIds.orEmpty(), allowed && info != null)
    }.stateIn(scope, SharingStarted.Eagerly, PinState())

    suspend fun change(eventId: EventId, pin: Boolean): ActionResult {
        val joined = room.value ?: return ActionResult.Inapplicable
        val lock = locks[joined.roomId.hashCode().ushr(1) % locks.size]
        return lock.withLock {
            if (!joined.roomPermissions().use(false) { it.canOwnUserPinUnpin() }) {
                return@withLock ActionResult.Failure(getString(Res.string.pin_not_allowed))
            }
            val ids = joined.info().pinnedEventIds
            if ((eventId in ids) == pin) return@withLock ActionResult.Success()
            if (pin && ids.size >= MAX_ROOM_PINS) {
                return@withLock ActionResult.Failure(getString(Res.string.pin_limit, MAX_ROOM_PINS))
            }
            val result = if (pin) joined.liveTimeline.pinEvent(eventId) else joined.liveTimeline.unpinEvent(eventId)
            if (result.getOrNull() == true) {
                val synced = withTimeoutOrNull(10_000) {
                    joined.roomInfoFlow.first { (eventId in it.pinnedEventIds) == pin }
                }
                if (synced == null) return@withLock ActionResult.Failure(getString(Res.string.pin_sync_timeout))
            }
            result.toActionResult()
        }
    }

    private companion object {
        val locks = Array(64) { Mutex() }
    }
}
