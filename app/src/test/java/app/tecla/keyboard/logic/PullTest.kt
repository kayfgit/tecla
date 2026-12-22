package app.tecla.keyboard.logic

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PullTest {
    private fun lexicon(language: String) = Lexicon(File("src/main/assets/words/$language.txt").readLines().filter { it.isNotEmpty() })
    private val english = lexicon("en")

    private fun pull(
        typed: String,
        lexicon: Lexicon? = english,
        nearby: List<String> = emptyList(),
        learned: Map<String, Int> = emptyMap()
    ) = Pull.candidates(typed, nearby, learned, lexicon, limit = 5)

    @Test
    fun `finishes a word from its beginning`() {
        assertEquals("keyboard", pull("keyb").first())
        assertEquals("tomorrow", pull("tom", learned = mapOf("tomorrow" to 9)).first())
    }

    @Test
    fun `finishes a word from some of its letters`() {
        assertEquals("keyboard", pull("kbrd").first())
        assertTrue("because" in pull("bcs"))
        assertTrue("tomorrow" in pull("tmrw"))
    }

    @Test
    fun `restores accents and apostrophes`() {
        assertEquals("don't", pull("dont").first())
        assertEquals("I'm", pull("im").first())
        val portuguese = lexicon("pt")
        assertEquals("você", pull("voce", portuguese).first())
        assertEquals("não", pull("nao", portuguese).first())
        assertEquals("también", pull("tambien", lexicon("es")).first())
    }

    @Test
    fun `fixes one slip`() {
        assertEquals("the", pull("teh").first())
        assertEquals("people", pull("poeple").first())
        assertEquals("definitely", pull("definately").first())
        assertFalse("key" in pull("keyb"))
    }

    @Test
    fun `words already in the text come first, with no word list at all`() {
        assertEquals(listOf("TeclaImeService"), pull("tis", lexicon = null, nearby = listOf("TeclaImeService", "other")))
        assertEquals("Kowalczyk", pull("kow", nearby = listOf("Kowalczyk")).first())
    }

    @Test
    fun `keeps the capitals that were typed`() {
        assertEquals("Keyboard", pull("Keyb").first())
        assertEquals("KEYBOARD", pull("KEYB").first())
    }

    @Test
    fun `never offers what is already there, and nothing for no letters`() {
        assertFalse("hello" in pull("hello"))
        assertEquals(emptyList<String>(), pull(""))
        assertEquals(emptyList<String>(), pull("zzqxj"))
    }

    @Test
    fun `nearby words are closest first and skip the one being typed`() {
        val text = "alpha beta gam delta"
        assertEquals(listOf("delta", "beta", "alpha"), Pull.nearbyWords(text, 14))
    }

    @Test
    fun `the best choice is straight up and the others alternate`() {
        assertEquals(listOf(0, 1, -1, 2, -2), (0..4).map { Pull.offsetOf(it) })
        assertEquals(0, Pull.pick(3f, 60f, 5))
        assertEquals(1, Pull.pick(55f, 60f, 5))
        assertEquals(4, Pull.pick(-500f, 60f, 5))
        assertEquals(0, Pull.pick(-500f, 60f, 1))
    }
}
