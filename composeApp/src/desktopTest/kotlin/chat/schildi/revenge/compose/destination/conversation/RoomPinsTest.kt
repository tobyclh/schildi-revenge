package chat.schildi.revenge.compose.destination.conversation

import chat.schildi.revenge.config.keybindings.Action
import chat.schildi.revenge.model.conversation.PinState
import io.element.android.libraries.matrix.api.core.EventId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RoomPinsTest {
    private val ids = (1..11).map { EventId("\$pin$it") }

    @Test
    fun externalPinsKeepTheirRoomOrderAndOnlyTheNewestTenAreShown() {
        val pins = PinState(ids, canChange = true)
        assertEquals(ids.takeLast(10).reversed(), pins.newestFirst)
        assertEquals(Action.Event.Unpin, pins.action(ids.first()))
    }

    @Test
    fun incomingPinAlwaysResetsSelection() {
        val current = PinPosition(ids.take(10).reversed(), 5)
        assertEquals(0, current.updated(PinState(ids).newestFirst).index)
    }

    @Test
    fun unpinKeepsTheSelectedMessageOrChoosesItsNearestNeighbour() {
        val current = PinPosition(ids.take(4), 2)
        assertEquals(1, current.updated(ids.subList(1, 4)).index)
        assertEquals(2, current.updated(current.ids - ids[2]).index)
        assertEquals(1, current.updated(ids.take(2)).index)
        assertEquals(0, current.updated(emptyList()).index)
    }

    @Test
    fun actionsRequirePermissionAndASyncedMessageButUnavailablePinsCanBeRemoved() {
        val pins = PinState(ids.take(1), canChange = true)
        assertNull(pins.copy(canChange = false).action(ids.first()))
        assertNull(pins.action(null))
        assertNull(pins.action(ids[1], canPin = false))
        assertEquals(Action.Event.Pin, pins.action(ids[1]))
        assertEquals(Action.Event.Unpin, pins.action(ids.first(), canPin = false))
    }
}
