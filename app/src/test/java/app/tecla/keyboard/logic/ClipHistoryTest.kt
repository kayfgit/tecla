package app.tecla.keyboard.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipHistoryTest {
    @Test
    fun `newest first, without repeats, up to the limit`() {
        val clips = ClipHistory(2)
        for (text in listOf("a", "b", "a", " ", "c")) clips.add(text)
        assertEquals(listOf("c", "a"), clips.items)
        clips.max = 0
        assertEquals(emptyList<String>(), clips.items)
        clips.add("d")
        assertEquals(emptyList<String>(), clips.items)
    }
}
