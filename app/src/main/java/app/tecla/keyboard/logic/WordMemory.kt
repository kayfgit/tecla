package app.tecla.keyboard.logic

/** The words the user types, with how often: the keyboard's own, private dictionary. */
class WordMemory(private val max: Int = 5000) {
    private val counts = HashMap<String, Int>()

    /** Words typed at least twice, so a one-off typo is never offered. */
    val known: Map<String, Int> get() = counts.filterValues { it >= MIN_COUNT }

    val size: Int get() = counts.size

    /** [listed] is whether the word is in a word list; only then can it have two letters. */
    fun learn(word: String, times: Int = 1, listed: Boolean = false) {
        if (!(if (listed) isPlain(word) else isLearnable(word))) return
        counts[word] = (counts[word] ?: 0) + times
        if (counts.size > max) forgetRarest()
    }

    fun clear() = counts.clear()

    private fun forgetRarest() {
        val drop = counts.entries.sortedBy { it.value }.take(max / 10 + 1).map { it.key }
        counts.keys.removeAll(drop.toSet())
    }

    /** One "word count" pair per line. */
    fun save(): String = counts.entries.joinToString("\n") { "${it.key} ${it.value}" }

    fun load(saved: String) {
        for (line in saved.lineSequence()) {
            val count = line.substringAfterLast(' ', "").toIntOrNull() ?: continue
            val word = line.substringBeforeLast(' ')
            if (isPlain(word) && count > 0) counts[word] = (counts[word] ?: 0) + count
        }
    }

    companion object {
        const val MIN_COUNT = 2

        /** Only plain words: anything with digits or symbols could be a code, a password or a number. */
        fun isLearnable(word: String): Boolean = word.length >= 3 && isPlain(word)

        private fun isPlain(word: String): Boolean =
            word.length in 2..32 && word.all { it.isLetter() || it == '\'' || it == '’' || it.isMark() }

        private fun Char.isMark() = category == CharCategory.NON_SPACING_MARK || category == CharCategory.COMBINING_SPACING_MARK

        /** The word just finished at the end of [before], as it should be learned, or null if there is none. */
        fun finishedWord(before: CharSequence): String? {
            val length = TextEdits.wordAround(before, before.length).count()
            if (length == 0) return null
            val word = before.substring(before.length - length)
            if (!isLearnable(word)) return null
            // A capital at the start of a sentence says nothing about the word itself.
            val previous = before.substring(0, before.length - length).trimEnd(' ', '\t', '"', '“', '¿', '¡').lastOrNull()
            val startsSentence = previous == null || previous in ".!?…\n"
            val onlyFirstIsCapital = word[0].isUpperCase() && word.drop(1).none { it.isUpperCase() }
            return if (startsSentence && onlyFirstIsCapital) word.replaceFirstChar { it.lowercaseChar() } else word
        }
    }
}
