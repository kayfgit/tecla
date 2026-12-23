package app.tecla.keyboard.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class CursorRoomTest {
    private fun left(room: CursorRoom, steps: Int = 99) = room.take(-1, 0, steps)
    private fun right(room: CursorRoom, steps: Int = 99) = room.take(1, 0, steps)
    private fun up(room: CursorRoom, steps: Int = 99) = room.take(0, -1, steps)
    private fun down(room: CursorRoom, steps: Int = 99) = room.take(0, 1, steps)

    @Test
    fun `there is room for the letters and lines around the cursor`() {
        fun room() = CursorRoom.around("one\ntwo\nth", "ree\nfour")
        assertEquals(10, left(room()))
        assertEquals(8, right(room()))
        assertEquals(2, up(room()))
        assertEquals(1, down(room()))
    }

    @Test
    fun `the first line still goes up to the start, and an edge has no room`() {
        assertEquals(1, up(CursorRoom.around("one", "")))
        assertEquals(0, down(CursorRoom.around("one", "")))
        assertEquals(0, right(CursorRoom.around("one", "")))
        assertEquals(0, up(CursorRoom.around("", "one")))
        assertEquals(1, left(CursorRoom.around("", "one", least = 1)))
    }

    @Test
    fun `steps use up the room`() {
        val room = CursorRoom.around("\nabc\n", "")
        assertEquals(1, left(room, 1))
        assertEquals("one line break may have been crossed", 1, up(room))
        assertEquals("unknown after changing lines", 0, left(room))
    }

    @Test
    fun `an emoji counts as one step at most`() {
        assertEquals(1, left(CursorRoom.around("👩‍💻", "")))
        assertEquals(2, left(CursorRoom.around("ok👩‍💻", "")))
    }

    @Test
    fun `right to left text is mirrored`() {
        assertEquals(1, left(CursorRoom.around("", "שלום")))
        assertEquals(0, right(CursorRoom.around("", "שלום")))
        assertEquals(0, left(CursorRoom.around("", "one\nשלום")))
    }
}
