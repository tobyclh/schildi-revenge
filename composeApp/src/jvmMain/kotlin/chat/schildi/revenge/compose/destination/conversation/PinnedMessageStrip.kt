package chat.schildi.revenge.compose.destination.conversation

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import chat.schildi.resources.toStringHolder
import chat.schildi.revenge.Destination
import chat.schildi.revenge.Dimens
import chat.schildi.revenge.LocalDestinationState
import chat.schildi.revenge.MessageFormatDefaults
import chat.schildi.revenge.actions.AppMessage
import chat.schildi.revenge.actions.FocusRole
import chat.schildi.revenge.actions.InteractionAction
import chat.schildi.revenge.actions.LocalKeyboardActionHandler
import chat.schildi.revenge.model.conversation.ConversationViewModel
import chat.schildi.revenge.model.conversation.messageMetadata
import chat.schildi.revenge.plaintext.EventTextFormat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.toThreadId
import io.element.android.libraries.matrix.api.room.CreateTimelineParams
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.EventThreadInfo
import io.element.android.libraries.matrix.api.timeline.item.event.EventTimelineItem
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import shire.res.generated.resources.Res
import shire.res.generated.resources.pin_loading
import shire.res.generated.resources.pin_unavailable
import kotlin.uuid.Uuid

internal data class PinPosition(val ids: List<EventId>, val index: Int) {
    fun updated(newIds: List<EventId>): PinPosition {
        if (newIds == ids) return this
        val selected = newIds.indexOf(ids.getOrNull(index))
        return PinPosition(newIds, when {
            newIds.isEmpty() || newIds.first() !in ids -> 0
            selected >= 0 -> selected
            else -> index.coerceAtMost(newIds.lastIndex)
        })
    }
}

@Composable
internal fun PinnedMessageStrip(viewModel: ConversationViewModel) {
    val pins by viewModel.pins.state.collectAsState()
    val ids = pins.newestFirst
    if (ids.isEmpty()) return
    val previews by viewModel.pinnedEvents.collectAsState(null)
    val timeline by viewModel.activeTimelineState.collectAsState()
    val events = remember(ids, previews, timeline) {
        val live = timeline?.items.orEmpty().asSequence().filterIsInstance<MatrixTimelineItem.Event>()
            .filter { it.eventId in ids }.associateBy { it.eventId }
        ids.map { live[it]?.event ?: previews?.get(it) }
    }
    var position by remember(viewModel) { mutableStateOf(PinPosition(ids, 0)) }
    val current = position.updated(ids)
    SideEffect(current) { position = current }
    val threshold = with(LocalDensity.current) { 48.dp.toPx() }
    key(viewModel, ids) {
        val pager = rememberPagerState(initialPage = current.index) { ids.size }
        var start by remember { mutableStateOf(current.index) }
        val drag = rememberDraggableState { delta ->
            val width = pager.layoutInfo.pageSize
            val moved = (pager.currentPage + pager.currentPageOffsetFraction - start) * width
            pager.dispatchRawDelta((moved - delta).coerceIn(-width.toFloat(), width.toFloat()) - moved)
        }
        val colors = MaterialTheme.colorScheme
        HorizontalPager(
            state = pager,
            userScrollEnabled = false,
            modifier = Modifier.fillMaxWidth()
                .background(colors.primary.copy(alpha = 0.08f).compositeOver(colors.surface))
                .draggable(
                    state = drag,
                    orientation = Orientation.Horizontal,
                    enabled = ids.size > 1,
                    onDragStarted = {
                        pager.stopScroll()
                        start = pager.currentPage
                    },
                    onDragStopped = { velocity ->
                        val moved = (pager.currentPage + pager.currentPageOffsetFraction - start) * pager.layoutInfo.pageSize
                        val target = when {
                            moved > threshold || velocity < -threshold * 10 -> start + 1
                            moved < -threshold || velocity > threshold * 10 -> start - 1
                            else -> start
                        }.coerceIn(ids.indices)
                        position = PinPosition(ids, target)
                        pager.animateScrollToPage(target)
                    },
                ),
        ) { index ->
            PinPage(viewModel, ids[index], events[index], previews == null, index, ids.size)
        }
    }
}

@Composable
private fun PinPage(
    viewModel: ConversationViewModel,
    eventId: EventId,
    event: EventTimelineItem?,
    loading: Boolean,
    index: Int,
    count: Int,
) {
    val destination = LocalDestinationState.current
    val handler = LocalKeyboardActionHandler.current
    val scope = rememberCoroutineScope()
    val primary = InteractionAction.Invoke {
        val thread = event?.threadInfo()
        val root = when (thread) {
            is EventThreadInfo.ThreadResponse -> thread.threadRootId
            is EventThreadInfo.ThreadRoot -> eventId.toThreadId()
            null -> null
        }
        if (root != null) {
            destination?.navigate(Destination.Conversation(
                viewModel.sessionId,
                viewModel.roomId,
                CreateTimelineParams.Threaded(root),
                threadJump = Destination.ThreadJump(
                    eventId.takeIf { thread is EventThreadInfo.ThreadResponse },
                    Uuid.random().toString(),
                ),
            ))
        } else {
            scope.launch {
                if (event == null || !viewModel.jumpToPin(eventId, Uuid.random().toString())) {
                    handler.publishMessage(AppMessage(Res.string.pin_unavailable.toStringHolder(), isError = true))
                }
            }
        }
        true
    }
    WithPinMenu(viewModel.pins, eventId, primary, FocusRole.AUX_ITEM, canPinThread = false) { clickable ->
        Row(
            clickable.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = Dimens.windowPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("📌")
            val preview = if (event == null) {
                stringResource(if (loading) Res.string.pin_loading else Res.string.pin_unavailable)
            } else {
                val metadata = remember(event.content) {
                    event.content.messageMetadata(style = MessageFormatDefaults.parseStyleForStrippedFormatting)
                }
                EventTextFormat.eventToText(event.content, metadata, event.senderProfile, event.sender, stripNewlines = true)
            }
            Text(
                preview,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "(${index + 1}/$count)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
