package app.tecla.keyboard.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlideTest {
    private fun line(vararg points: Pair<Float, Float>) = GlidePath().apply { for ((x, y) in points) add(x, y) }

    private fun starts(path: GlidePath, onFirstKey: Boolean = false, corner: Boolean = true) =
        Glide.starts(path, onFirstKey, corner, 60f, 40f)

    @Test
    fun `a corner swipe is not a word until it goes far`() {
        assertFalse(starts(line(0f to 0f, 30f to -30f)))
        assertTrue(starts(line(0f to 0f, 50f to -50f)))
        assertFalse("still on the key", starts(line(0f to 0f, 50f to -50f), onFirstKey = true))
    }

    @Test
    fun `without a corner that way the next key is enough`() {
        assertTrue(starts(line(0f to 0f, 41f to 0f), corner = false))
        assertFalse(starts(line(0f to 0f, 20f to 0f), corner = false))
    }

    @Test
    fun `turning is a word too`() {
        assertTrue(starts(line(0f to 0f, 41f to 0f, 41f to 41f)))
    }

    @Test
    fun `flat swipes do not aim at a corner`() {
        assertFalse(Glide.aimsAtCorner(40f, -5f))
        assertTrue(Glide.aimsAtCorner(40f, -30f))
        assertTrue(Glide.aimsAtCorner(0f, 30f))
    }

    @Test
    fun `a quick straight flick is still a corner`() {
        val straight = line(0f to 0f, 30f to -35f, 60f to -70f)
        assertTrue(Glide.isFlick(straight, 80, 40f))
        assertFalse("slow", Glide.isFlick(straight, 250, 40f))
        assertFalse("bent", Glide.isFlick(line(0f to 0f, 60f to 0f, 60f to -60f), 80, 40f))
        assertFalse("far", Glide.isFlick(line(0f to 0f, 150f to -60f), 80, 40f))
    }

    @Test
    fun `a space goes before a word where one is needed`() {
        val cases = mapOf(
            "" to "", "word" to " ", "a " to "", "line\n" to "", "so," to " ", "(" to "", " \"" to "", "d\"" to " ",
            "l'" to ""
        )
        for ((before, lead) in cases) assertEquals(before, lead, GlidedWord.leadAfter(before.takeLast(2)))
    }
}
