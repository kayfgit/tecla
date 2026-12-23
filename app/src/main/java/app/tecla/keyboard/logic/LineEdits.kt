package app.tecla.keyboard.logic

/** Text around the cursor with the selection from [start] to [end] (equal when nothing is selected). */
data class EditorText(val text: String, val start: Int, val end: Int) {
    val hasSelection: Boolean get() = start != end
}

/** Replaces [from]..[to] with [replacement], then selects [selStart]..[selEnd]. */
data class TextChange(val from: Int, val to: Int, val replacement: String, val selStart: Int, val selEnd: Int) {
    fun applyTo(text: String): String = text.replaceRange(from, to, replacement)
}

/** Whole-line and case edits for the edit panel. Each returns null when there is nothing to do. */
object LineEdits {
    /** The lines the selection touches, without the last line break. */
    fun lines(t: EditorText): IntRange {
        // A selection that ends right after a line break does not include the next line.
        val last = if (t.hasSelection && t.text[t.end - 1] == '\n') t.end - 1 else t.end
        val from = t.text.lastIndexOf('\n', t.start - 1).let { if (t.start == 0) 0 else it + 1 }
        val to = t.text.indexOf('\n', last).let { if (it < 0) t.text.length else it }
        return from until to
    }

    fun deleteLine(t: EditorText): TextChange? {
        if (t.text.isEmpty()) return null
        val from = lines(t).first
        val to = lines(t).last + 1
        return when {
            to < t.text.length -> TextChange(from, to + 1, "", from, from)
            from > 0 -> TextChange(from - 1, to, "", from - 1, from - 1)
            from == to -> null
            else -> TextChange(from, to, "", from, from)
        }
    }

    fun duplicateLine(t: EditorText): TextChange {
        val from = lines(t).first
        val to = lines(t).last + 1
        val copy = "\n" + t.text.substring(from, to)
        return TextChange(to, to, copy, t.start + copy.length, t.end + copy.length)
    }

    fun moveUp(t: EditorText): TextChange? {
        val from = lines(t).first
        val to = lines(t).last + 1
        if (from == 0) return null
        val above = if (from == 1) 0 else t.text.lastIndexOf('\n', from - 2) + 1
        val shift = from - above
        val swapped = t.text.substring(from, to) + "\n" + t.text.substring(above, from - 1)
        return TextChange(above, to, swapped, t.start - shift, minOf(t.end, to) - shift)
    }

    fun moveDown(t: EditorText): TextChange? {
        val from = lines(t).first
        val to = lines(t).last + 1
        if (to >= t.text.length) return null
        val below = t.text.indexOf('\n', to + 1).let { if (it < 0) t.text.length else it }
        val shift = below - to
        val swapped = t.text.substring(to + 1, below) + "\n" + t.text.substring(from, to)
        return TextChange(from, below, swapped, t.start + shift, minOf(t.end, to) + shift)
    }

    /** Opens a new line under the current one with the same indentation, without splitting the current one. */
    fun newLineBelow(t: EditorText): TextChange {
        val from = lines(t).first
        val to = lines(t).last + 1
        val indent = t.text.substring(from, to).takeWhile { it == ' ' || it == '\t' }
        val cursor = to + 1 + indent.length
        return TextChange(to, to, "\n" + indent, cursor, cursor)
    }

    /** Cycles the selection (or the word at the cursor) through word → Word → WORD. */
    fun cycleCase(t: EditorText): TextChange? {
        val range = if (t.hasSelection) t.start until t.end else TextEdits.wordAround(t.text, t.start)
        val old = t.text.substring(range)
        if (old.none { it.isLetter() }) return null
        // Per character, so the length never changes (ß stays ß).
        val lower = old.map { it.lowercaseChar() }.joinToString("")
        val upper = old.map { it.uppercaseChar() }.joinToString("")
        val first = old.indexOfFirst { it.isLetter() }
        val new = when (old) {
            lower -> lower.replaceRange(first, first + 1, upper[first].toString())
            upper -> lower
            else -> upper
        }
        return TextChange(range.first, range.last + 1, new, t.start, t.end)
    }

    /** The next larger selection: word → sentence → line → everything. Null if everything is selected. */
    fun grow(t: EditorText): IntRange? {
        val all = t.text.indices
        return sequenceOf(TextEdits.wordAround(t.text, t.start), sentence(t), lines(t), all).firstOrNull {
            it.first <= t.start && it.last + 1 >= t.end && it.count() > t.end - t.start
        }
    }

    private fun sentence(t: EditorText): IntRange {
        var from = t.start
        while (from > 0 && t.text[from - 1] != '\n' && !endsSentence(t.text, from - 1)) from--
        while (from < t.start && t.text[from].isWhitespace()) from++
        var to = t.end
        if (t.hasSelection && endsSentence(t.text, to - 1)) return from until to
        while (to < t.text.length && t.text[to] != '\n') {
            to++
            if (endsSentence(t.text, to - 1)) break
        }
        return from until to
    }

    private fun endsSentence(text: String, i: Int) = text[i] in ".!?…" && (i + 1 == text.length || text[i + 1].isWhitespace())
}
