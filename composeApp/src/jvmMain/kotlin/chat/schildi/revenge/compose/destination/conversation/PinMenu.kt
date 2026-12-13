package chat.schildi.revenge.compose.destination.conversation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import chat.schildi.resources.toStringHolder
import chat.schildi.revenge.actions.FocusRole
import chat.schildi.revenge.actions.InteractionAction
import chat.schildi.revenge.actions.actionProvider
import chat.schildi.revenge.compose.components.ContextMenuCallbackEntry
import chat.schildi.revenge.compose.components.WithContextMenu
import chat.schildi.revenge.compose.focus.keyFocusable
import chat.schildi.revenge.compose.focus.rememberFocusId
import chat.schildi.revenge.config.keybindings.Action
import chat.schildi.revenge.model.conversation.RoomPins
import io.element.android.libraries.matrix.api.core.EventId
import kotlinx.collections.immutable.toPersistentList
import org.jetbrains.compose.resources.painterResource
import shire.res.generated.resources.Res
import shire.res.generated.resources.action_pin_message
import shire.res.generated.resources.action_pin_thread
import shire.res.generated.resources.action_unpin
import shire.res.generated.resources.keep_24px

@Composable
internal fun RoomPins.menuEntry(
    eventId: EventId?,
    isThread: Boolean,
    canPin: Boolean,
): ContextMenuCallbackEntry? {
    eventId ?: return null
    val action = state.collectAsState().value.action(eventId, canPin) ?: return null
    val label = when {
        action == Action.Event.Unpin -> Res.string.action_unpin
        isThread -> Res.string.action_pin_thread
        else -> Res.string.action_pin_message
    }
    return ContextMenuCallbackEntry(
        label.toStringHolder(),
        painterResource(Res.drawable.keep_24px),
        action = { change(eventId, action == Action.Event.Pin) },
    )
}

@Composable
internal fun WithPinMenu(
    pins: RoomPins,
    eventId: EventId?,
    primary: InteractionAction,
    role: FocusRole,
    modifier: Modifier = Modifier,
    canPinThread: Boolean = true,
    content: @Composable (Modifier) -> Unit,
) {
    val focusId = rememberFocusId()
    val entry = pins.menuEntry(eventId, isThread = true, canPin = canPinThread)
    WithContextMenu(focusId, listOfNotNull(entry).toPersistentList(), modifier) { menu ->
        content(Modifier.keyFocusable(
            role, focusId, actionProvider(primaryAction = primary, secondaryAction = menu),
        ))
    }
}
