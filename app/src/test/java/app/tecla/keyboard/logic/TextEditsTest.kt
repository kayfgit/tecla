package app.tecla.keyboard.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class TextEditsTest {
    @Test
    fun `word before deletes the last word`() {
        assertEquals(5, TextEdits.wordLengthBefore("hello world"))
    }

    @Test
    fun `word before includes trailing spaces`() {
        assertEquals(8, TextEdits.wordLengthBefore("hello world   "))
    }

    @Test
    fun `word before treats a symbol run as one word`() {
        assertEquals(3, TextEdits.wordLengthBefore("wow!!!"))
    }

    @Test
    fun `word before keeps contractions together`() {
        assertEquals(5, TextEdits.wordLengthBefore("I don't"))
    }

    @Test
    fun `word before deletes a lone line break first`() {
        assertEquals(1, TextEdits.wordLengthBefore("line\n"))
    }

    @Test
    fun `word before stops at a line break`() {
        assertEquals(2, TextEdits.wordLengthBefore("one\n  "))
    }

    @Test
    fun `word before on empty text is zero`() {
        assertEquals(0, TextEdits.wordLengthBefore(""))
    }

    @Test
    fun `word after deletes the next word with leading spaces`() {
        assertEquals(6, TextEdits.wordLengthAfter(" hello world"))
    }

    @Test
    fun `word after deletes a lone line break first`() {
        assertEquals(1, TextEdits.wordLengthAfter("\nnext"))
    }

    @Test
    fun `several words before are summed`() {
        assertEquals(9, TextEdits.wordsLengthBefore("one two three", 2))
    }

    @Test
    fun `several words before stop at the start of the text`() {
        assertEquals(3, TextEdits.wordsLengthBefore("one", 5))
    }

    @Test
    fun `several words after are summed`() {
        assertEquals(7, TextEdits.wordsLengthAfter("one two three", 2))
    }

    @Test
    fun `line before deletes to the line start`() {
        assertEquals(11, TextEdits.lineLengthBefore("first\nsecond line"))
    }

    @Test
    fun `line before with no line break deletes everything`() {
        assertEquals(5, TextEdits.lineLengthBefore("hello"))
    }

    @Test
    fun `line before at a line start deletes the break`() {
        assertEquals(1, TextEdits.lineLengthBefore("first\n"))
    }

    @Test
    fun `word deletes treat every kind of space like a space`() {
        for (space in listOf("\u00a0", "\u202f", "\u3000")) {
            assertEquals(4, TextEdits.wordLengthBefore("a 100$space"))
            assertEquals(3, TextEdits.wordLengthAfter("${space}km more"))
        }
    }

    @Test
    fun `words with combining marks are deleted whole`() {
        for (word in listOf("cafe\u0301", "हिन्दी", "می\u200cخواهم")) {
            assertEquals(word.length, TextEdits.wordLengthBefore("x $word"))
            assertEquals(word.length, TextEdits.wordLengthAfter("$word x"))
        }
    }

    @Test
    fun `emoji are never cut in the middle`() {
        for (emoji in listOf("❤\ufe0f", "👩\u200d💻", "👍🏽")) {
            assertEquals(emoji.length, TextEdits.wordLengthBefore("hi$emoji"))
            assertEquals(emoji.length, TextEdits.wordLengthAfter("${emoji}hi"))
        }
    }
}
