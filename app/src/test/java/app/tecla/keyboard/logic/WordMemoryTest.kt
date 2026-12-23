package app.tecla.keyboard.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordMemoryTest {
    @Test
    fun `a word is known once it was typed twice`() {
        val memory = WordMemory()
        memory.learn("tecla")
        assertTrue(memory.known.isEmpty())
        memory.learn("tecla")
        assertEquals(mapOf("tecla" to 2), memory.known)
    }

    @Test
    fun `codes, passwords and numbers are never learned`() {
        val memory = WordMemory()
        for (secret in listOf("hunter2", "123456", "a_b_c", "ab", "x".repeat(40))) memory.learn(secret, 5)
        assertEquals(0, memory.size)
    }

    @Test
    fun `what is saved can be loaded again, and broken lines are skipped`() {
        val memory = WordMemory()
        memory.learn("você", 3)
        memory.learn("don't", 2)
        val copy = WordMemory()
        copy.load(memory.save() + "\nbroken\nalso broken x\n")
        assertEquals(memory.known, copy.known)
    }

    @Test
    fun `the rarest words are forgotten when it is full`() {
        val memory = WordMemory(max = 10)
        memory.learn("favorite", 50)
        for (c in 'a'..'k') memory.learn("word$c")
        assertTrue(memory.size <= 10)
        assertEquals(50, memory.known["favorite"])
    }

    @Test
    fun `finds the word that was just finished`() {
        assertEquals("world", WordMemory.finishedWord("hello world"))
        assertEquals(null, WordMemory.finishedWord("hello "))
        assertEquals(null, WordMemory.finishedWord("pin 1234"))
    }

    @Test
    fun `a capital only counts in the middle of a sentence`() {
        assertEquals("hello", WordMemory.finishedWord("Hello"))
        assertEquals("then", WordMemory.finishedWord("Done. Then"))
        assertEquals("Maria", WordMemory.finishedWord("ask Maria"))
        assertEquals("NASA", WordMemory.finishedWord("NASA"))
    }

    @Test
    fun `two-letter words are only learned from the word lists`() {
        val memory = WordMemory()
        memory.learn("hi", 3)
        assertEquals(emptyMap<String, Int>(), memory.known)
        memory.learn("hi", 3, listed = true)
        assertEquals(mapOf("hi" to 3), WordMemory().apply { load(memory.save()) }.known)
    }
}
