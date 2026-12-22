package app.tecla.keyboard.logic

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/** Words with their most common ones first, prepared for matching. */
class Lexicon(val words: List<String>) {
    val folded: List<String> = words.map { Pull.fold(it) }
}

/**
 * Pulling up on the space bar finishes the word being typed. Nothing is ever suggested or changed on
 * its own; this only runs when asked. The letters typed so far can be
 * - the word without its accents or apostrophe: voce → você, dont → don't
 * - its beginning: keyb → keyboard
 * - some of its letters in order: kbrd → keyboard
 * - the word with one slip: teh → the
 */
object Pull {
    /** Lowercase, without accents or apostrophes. */
    fun fold(word: String): String {
        val plain = word.all { it in 'a'..'z' }
        if (plain) return word
        return Normalizer.normalize(word, Normalizer.Form.NFD)
            .filter { it != '\'' && it != '’' && it.category != CharCategory.NON_SPACING_MARK }
            .lowercase()
    }

    /**
     * The best [limit] words for [typed]. [nearby] are the words already in the text, closest first;
     * [learned] are the user's own words with their counts; [lexicon] is the starter list, if any.
     */
    fun candidates(typed: String, nearby: List<String>, learned: Map<String, Int>, lexicon: Lexicon?, limit: Int): List<String> {
        val query = fold(typed)
        if (query.isEmpty()) return emptyList()
        val scores = HashMap<String, Float>()

        fun offer(word: String, folded: String, usage: Float) {
            if (word == typed || (word.equals(typed, ignoreCase = true) && word.none { it.isUpperCase() })) return
            val match = match(query, folded)
            if (match <= 0f) return
            val score = match + usage
            if (score > (scores[word] ?: 0f)) scores[word] = score
        }

        lexicon?.let { lex ->
            val scale = MAX_USAGE / ln(lex.words.size + 1f)
            for (i in lex.words.indices) offer(lex.words[i], lex.folded[i], MAX_USAGE - scale * ln(i + 1f))
        }
        for ((word, count) in learned) offer(word, fold(word), minOf(MAX_USAGE + 40f, 130f + 15f * ln(count.toFloat())))
        nearby.distinct().forEachIndexed { i, word -> offer(word, fold(word), maxOf(150f, 210f - i)) }

        val seen = HashSet<String>()
        return scores.entries.sortedWith(compareByDescending<Map.Entry<String, Float>> { it.value }.thenBy { it.key })
            .map { matchCase(typed, it.key) }
            .filter { it != typed && seen.add(it.lowercase()) }
            .take(limit)
    }

    /** How well [query] fits [word] (both folded), or 0 if it does not. */
    private fun match(query: String, word: String): Float {
        if (word.isEmpty() || query.length > word.length + 1) return 0f
        if (word == query) return 1000f
        if (word.startsWith(query)) return 600f
        if (query.length >= 3 && abs(word.length - query.length) <= 1) {
            if (isSwap(query, word)) return 640f
            // (A word that only lacks the last letter typed is not a slip: keyb is not "key".)
            if (query.length >= 4 && query[0] == word[0] && !query.startsWith(word) && isOneSlip(query, word)) return 500f
        }
        if (query.length >= 2 && query[0] == word[0] && isSubsequence(query, word)) return 350f + 150f * query.length / word.length
        return 0f
    }

    private fun isSubsequence(query: String, word: String): Boolean {
        var q = 0
        for (c in word) if (q < query.length && query[q] == c) q++
        return q == query.length
    }

    /** Two neighboring letters typed in the wrong order. */
    private fun isSwap(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        val i = a.indices.firstOrNull { a[it] != b[it] } ?: return false
        return i + 1 < a.length && a[i] == b[i + 1] && a[i + 1] == b[i] && a.regionMatches(i + 2, b, i + 2, a.length - i - 2)
    }

    /** One letter wrong, missing or extra. */
    private fun isOneSlip(a: String, b: String): Boolean {
        val i = a.commonPrefixWith(b).length
        val skipA = if (a.length >= b.length) 1 else 0
        val skipB = if (b.length >= a.length) 1 else 0
        return a.substring(minOf(a.length, i + skipA)) == b.substring(minOf(b.length, i + skipB))
    }

    /** Gives [word] the capitals of what was [typed]: Keyb → Keyboard, KEYB → KEYBOARD. */
    private fun matchCase(typed: String, word: String): String {
        val letters = typed.filter { it.isLetter() }
        return when {
            letters.length >= 2 && letters.all { it.isUpperCase() } -> word.uppercase()
            letters.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.uppercaseChar() }
            else -> word
        }
    }

    /** The words in [text] other than the one at [cursor], closest to the cursor first. */
    fun nearbyWords(text: String, cursor: Int): List<String> {
        val words = mutableListOf<IntRange>()
        var i = 0
        while (i < text.length) {
            val word = TextEdits.wordAround(text, i)
            if (word.isEmpty() || word.last < i) {
                i++
                continue
            }
            if (cursor !in word.first..word.last + 1 && word.count() >= 3) words += word
            i = word.last + 1
        }
        return words.sortedBy { if (it.first >= cursor) it.first - cursor else cursor - it.last }.map { text.substring(it) }
    }

    /**
     * Where each choice sits above the space bar, in cells from the finger: the best one straight up,
     * the others alternating right and left.
     */
    fun offsetOf(index: Int): Int = if (index % 2 == 1) (index + 1) / 2 else -index / 2

    /** The choice under a finger that moved [dx] sideways, with cells [step] wide and [count] choices. */
    fun pick(dx: Float, step: Float, count: Int): Int {
        val offset = (dx / step).roundToInt()
        return (0 until count).minBy { abs(offsetOf(it) - offset) }
    }

    /** The most a word's frequency can add to its score: less than the gap between kinds of match. */
    private const val MAX_USAGE = 200f
}
