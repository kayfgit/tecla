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

    /** A straight line of [reach] in [ms], at an even speed or slowing down to stop at the end. */
    private fun move(reach: Float, ms: Int, stops: Boolean) = GlidePath().apply {
        for (time in 0..ms step 10) {
            val t = time / ms.toFloat()
            val at = if (stops) t * t * t * (10 - 15 * t + 6 * t * t) else t
            add(reach * at * 0.65f, -reach * at * 0.76f, 1000L + time)
        }
    }

    @Test
    fun `a quick swipe in full swing is for a corner however far it goes`() {
        for (reach in listOf(40f, 90f, 130f, 200f)) {
            for (ms in listOf(60, 120, 200)) {
                assertTrue("$reach in $ms", Glide.isFlick(move(reach, ms, stops = false), 1000L + ms, 250))
            }
        }
        assertFalse("slow", Glide.isFlick(move(90f, 300, stops = false), 1300, 250))
        assertFalse("turned off", Glide.isFlick(move(90f, 100, stops = false), 1100, 0))
        assertFalse("bent", Glide.isFlick(line(0f to 0f, 60f to 0f, 60f to -60f), 80, 250))
    }

    @Test
    fun `a quick swipe that stops on a letter is a word`() {
        for (ms in listOf(150, 200, 240)) assertFalse("$ms", Glide.isFlick(move(90f, ms, stops = true), 1000L + ms, 250))
        // The finger stays a moment before it is lifted.
        assertFalse(Glide.isFlick(move(90f, 120, stops = false), 1170, 250))
    }

    @Test
    fun `rests are found where the finger stayed`() {
        val path = GlidePath().apply {
            add(0f, 0f, 0)
            add(1f, 0f, 400)
            add(50f, 0f, 450)
            add(100f, 0f, 500)
            add(102f, 0f, 850)
            add(150f, 0f, 900)
            add(150f, 1f, 1500)
        }
        assertEquals(listOf(true, false), path.rests(300, 12f).map { it.atStart })
        assertEquals("the end is no rest before going on", 2, path.rests(300, 12f).size)
        assertEquals(emptyList<Rest>(), path.rests(500, 12f))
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
