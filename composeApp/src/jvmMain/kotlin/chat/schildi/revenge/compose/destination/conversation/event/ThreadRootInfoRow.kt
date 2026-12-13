package chat.schildi.revenge.compose.destination.conversation.event

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import chat.schildi.revenge.DateTimeFormat
import chat.schildi.revenge.Destination
import chat.schildi.revenge.Dimens
import chat.schildi.revenge.actions.FocusRole
import chat.schildi.revenge.actions.InteractionAction
import chat.schildi.revenge.compose.components.AvatarImage
import chat.schildi.revenge.compose.destination.conversation.WithPinMenu
import chat.schildi.revenge.model.conversation.ConversationViewModel
import chat.schildi.theme.LocalMessageStyle
import chat.schildi.theme.scExposures
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.toThreadId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.room.CreateTimelineParams
import io.element.android.libraries.matrix.api.timeline.item.EventThreadInfo
import io.element.android.libraries.matrix.api.timeline.item.event.getAvatarUrl
import io.element.android.libraries.matrix.api.timeline.item.event.getDisambiguatedDisplayName
import io.element.android.libraries.matrix.api.timeline.item.event.getDisplayName
import kotlinx.coroutines.flow.flowOf
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import shire.res.generated.resources.Res
import shire.res.generated.resources.action_thread
import shire.res.generated.resources.n_replies
import shire.res.generated.resources.thread_unread_replies_count

@Composable
fun ColumnScope.ThreadRootInfoRow(
    threadInfo: EventThreadInfo.ThreadRoot,
    viewModel: ConversationViewModel,
    eventId: EventId?,
    messageIsOwn: Boolean,
    modifier: Modifier = Modifier,
) {
    val threadId = eventId?.toThreadId()
    val total = threadInfo.summary.numberOfReplies
    val unreadCount by remember(viewModel, threadId, threadInfo.summary) {
        threadId?.takeIf { total > 0 }?.let { viewModel.threadUnreadCount(it) } ?: flowOf(0L)
    }.collectAsState(0L)
    val alignment = if (messageIsOwn) Alignment.End else Alignment.Start
    WithPinMenu(
        viewModel.pins,
        eventId,
        primary = InteractionAction.Navigate {
            Destination.Conversation(
                sessionId = viewModel.sessionId,
                roomId = viewModel.roomId,
                timelineParams = threadId?.let { CreateTimelineParams.Threaded(it) },
            )
        },
        role = FocusRole.NESTED_AUX_ITEM,
        modifier = modifier
            .padding(
                top = Dimens.Conversation.threadInfoPaddingVertical,
                start = if (messageIsOwn) LocalMessageStyle.current.otherSideMarginOutgoing else LocalMessageStyle.current.avatarReservation,
                end = if (messageIsOwn) 0.dp else LocalMessageStyle.current.otherSideMargin,
            )
            .align(alignment),
    ) { clickable ->
        ThreadSummaryRow(threadInfo, unreadCount, total, clickable)
    }
}

@Composable
private fun ThreadSummaryRow(
    threadInfo: EventThreadInfo.ThreadRoot,
    unreadCount: Long,
    total: Long,
    modifier: Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = Dimens.Conversation.threadInfoPaddingHorizontal),
        horizontalArrangement = Dimens.horizontalArrangementSmall,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val unread = unreadCount.coerceAtMost(total)
        Text(
            when {
                unread > 0 -> stringResource(Res.string.thread_unread_replies_count, unread, total)
                total == 0L -> stringResource(Res.string.action_thread)
                else -> pluralStringResource(
                    Res.plurals.n_replies,
                    total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                    total,
                )
            },
            color = MaterialTheme.scExposures.threadHint,
            style = MaterialTheme.typography.labelMedium,
        )
        threadInfo.summary.latestEvent.dataOrNull()?.let { latestEvent ->
            latestEvent.senderProfile.getAvatarUrl()?.let { latestSenderAvatar ->
                AvatarImage(
                    source = MediaSource(latestSenderAvatar),
                    size = Dimens.Conversation.receiptSize,
                    contentDescription = latestEvent.senderProfile.getDisambiguatedDisplayName(latestEvent.senderId),
                    displayName = latestEvent.senderProfile.getDisplayName() ?: "",
                )
            }
            Text(
                DateTimeFormat.formatTimestampAsDateOrTime(latestEvent.timestamp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}
