package app.tecla.keyboard.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LineEditsTest {
    /** Reads "|" as the cursor, or a pair of them as the selection. */
    private fun at(marked: String): EditorText {
        val start = marked.indexOf('|')
        val end = marked.lastIndexOf('|')
        return EditorText(marked.replace("|", ""), start, if (end > start) end - 1 else start)
    }

    private fun show(t: EditorText, change: TextChange?): String? {
        if (change == null) return null
        val text = StringBuilder(change.applyTo(t.text))
        if (change.selEnd != change.selStart) text.insert(change.selEnd, '|')
        return text.insert(change.selStart, '|').toString()
    }

    private fun run(marked: String, edit: (EditorText) -> TextChange?) = show(at(marked), edit(at(marked)))

    @Test
    fun `delete line`() {
        assertEquals("a\n|c", run("a\nb|b\nc", LineEdits::deleteLine))
        assertEquals("a|", run("a\nbb|", LineEdits::deleteLine))
        assertEquals("|", run("a|a", LineEdits::deleteLine))
        assertEquals("|c", run("|a\nb|\nc", LineEdits::deleteLine))
        assertNull(run("|", LineEdits::deleteLine))
    }

    @Test
    fun `duplicate line keeps the cursor in the copy`() {
        assertEquals("ab\na|b\nc", run("a|b\nc", LineEdits::duplicateLine))
        assertEquals("a\nb\n|a\nb|", run("|a\nb|", LineEdits::duplicateLine))
    }

    @Test
    fun `move line up and down`() {
        assertEquals("b|b\na\nc", run("a\nb|b\nc", LineEdits::moveUp))
        assertEquals("a\nc\nb|b", run("a\nb|b\nc", LineEdits::moveDown))
        assertEquals("|\na", run("a\n|", LineEdits::moveUp))
        assertEquals("b|\n", run("\nb|", LineEdits::moveUp))
        assertNull(run("a|a\nb", LineEdits::moveUp))
        assertNull(run("a\nb|", LineEdits::moveDown))
    }

    @Test
    fun `moving down and back up restores the text`() {
        val t = at("one\ntw|o\nthree\nfour")
        val down = LineEdits.moveDown(t)!!
        val up = LineEdits.moveUp(EditorText(down.applyTo(t.text), down.selStart, down.selEnd))!!
        assertEquals(t.text, up.applyTo(down.applyTo(t.text)))
        assertEquals(t.start, up.selStart)
    }

    @Test
    fun `new line below keeps the indentation`() {
        assertEquals("  ab\n  |\nc", run("  a|b\nc", LineEdits::newLineBelow))
    }

    @Test
    fun `case cycles`() {
        assertEquals("say He|llo", run("say he|llo", LineEdits::cycleCase))
        assertEquals("say HE|LLO", run("say He|llo", LineEdits::cycleCase))
        assertEquals("say he|llo", run("say HE|LLO", LineEdits::cycleCase))
        assertEquals("|A b|", run("|a b|", LineEdits::cycleCase))
        assertNull(run("12| ", LineEdits::cycleCase))
    }

    @Test
    fun `selection grows from word to sentence to line to everything`() {
        val text = "First. Hello big world. Last\nnext"
        var t = EditorText(text, 14, 14)
        val seen = mutableListOf<String>()
        while (true) {
            val r = LineEdits.grow(t) ?: break
            seen += text.substring(r)
            t = EditorText(text, r.first, r.last + 1)
        }
        assertEquals(listOf("big", "Hello big world.", "First. Hello big world. Last", text), seen)
    }

    @Test
    fun `every edit is safe at every position`() {
        val text = "ab\n\n c.d\n"
        for (start in 0..text.length) {
            for (end in start..text.length) {
                val t = EditorText(text, start, end)
                val edits = listOf(
                    LineEdits::deleteLine,
                    LineEdits::duplicateLine,
                    LineEdits::moveUp,
                    LineEdits::moveDown,
                    LineEdits::newLineBelow,
                    LineEdits::cycleCase
                )
                for (edit in edits) {
                    val change = edit(t) ?: continue
                    val length = change.applyTo(text).length
                    assert(change.selStart in 0..length && change.selEnd in change.selStart..length) { "$edit at $start..$end: $change" }
                }
                LineEdits.grow(t)
            }
        }
    }
}
