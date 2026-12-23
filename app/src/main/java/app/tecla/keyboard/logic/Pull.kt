package app.tecla.keyboard.logic

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/** The words of one language, most common first, prepared for matching. [home] is whether the phone is set to it. */
class Lexicon(val words: List<String>, val home: Boolean = false) {
    /** The part looked at to tell which language is being written. */
    val common: List<String> = words.subList(0, minOf(words.size, 12000))
    val folded: List<String> = words.map { Pull.fold(it) }

    /** The places of the words by their first and last letter, 26 x 26, most common first. */
    private val byEnds: Array<IntArray> = run {
        fun slot(word: String): Int {
            if (word.length < 2) return -1
            val first = word.first() - 'a'
            val last = word.last() - 'a'
            return if (first in 0..25 && last in 0..25) first * 26 + last else -1
        }
        val counts = IntArray(26 * 26)
        for (word in folded) slot(word).let { if (it >= 0) counts[it]++ }
        val places = Array(26 * 26) { IntArray(counts[it]) }
        counts.fill(0)
        folded.forEachIndexed { i, word -> slot(word).let { if (it >= 0) places[it][counts[it]++] = i } }
        places
    }

    /** Places in [words] of those from letter [first] to letter [last] (0 = a). */
    fun between(first: Int, last: Int): IntArray = byEnds[first * 26 + last]

    /** The place of a [word] in lowercase, or null if it is not in the list. */
    fun rankOf(word: String): Int? {
        val folded = Pull.fold(word)
        if (folded.length < 2 || folded.first() !in 'a'..'z' || folded.last() !in 'a'..'z') return null
        return between(folded.first() - 'a', folded.last() - 'a').firstOrNull { words[it].equals(word, ignoreCase = true) }
    }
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
            .replace("œ", "oe")
            .replace("æ", "ae")
            .replace("ß", "ss")
    }

    /**
     * The best [limit] words for [typed]. [nearby] are the words already in the text, closest first;
     * [learned] are the user's own words with their counts; [lexicons] are the
     * starter lists, one per language; words of the languages the user writes in come first.
     */
    fun candidates(typed: String, nearby: List<String>, learned: Map<String, Int>, lexicons: List<Lexicon>, limit: Int): List<String> {
        val query = fold(typed)
        if (query.isEmpty()) return emptyList()
        val scores = HashMap<String, Float>()

        fun offer(word: String, folded: String, usage: Float, accents: Float = ACCENTS) {
            // Every kind of match starts with the first letter typed, or the second if they were swapped.
            if (folded.isEmpty() ||
                (folded.length < 3 && folded != query) ||
                (folded[0] != query[0] && folded[0] != query.getOrNull(1))
            ) {
                return
            }
            if (word == typed || (word.equals(typed, ignoreCase = true) && word.none { it.isUpperCase() })) return
            val match = if (folded == query) accents else match(query, folded)
            if (match <= 0f) return
            val score = match + usage
            if (score > (scores[word] ?: 0f)) scores[word] = score
        }

        val fits = languageFits(lexicons, nearby, learned)
        val lower = typed.lowercase()
        val bestKnowing = lexicons.indices.filter { lower in lexicons[it].words }.maxOfOrNull { fits[it] } ?: -1f
        lexicons.forEachIndexed { l, lex ->
            val scale = MAX_USAGE / ln(lex.words.size + 1f)
            val top = MAX_USAGE - OTHER_LANGUAGE * (1 - fits[l])
            // What was typed is already a word in a likelier language: "the" does not become French "thé".
            val accents = if (bestKnowing > fits[l]) FOREIGN_ACCENTS else ACCENTS
            for (i in lex.words.indices) offer(lex.words[i], lex.folded[i], top - scale * ln(i + 1f), accents)
        }
        for ((word, count) in learned) offer(word, fold(word), minOf(MAX_USAGE + 40f, 130f + 15f * ln(count.toFloat())))
        nearby.distinct().forEachIndexed { i, word -> offer(word, fold(word), maxOf(150f, 210f - i)) }

        val seen = HashSet<String>()
        return scores.entries.sortedWith(compareByDescending<Map.Entry<String, Float>> { it.value }.thenBy { it.key })
            .map { matchCase(typed, it.key) }
            .filter { it != typed && seen.add(it.lowercase()) }
            .take(limit)
    }

    /**
     * How likely each language is right now, from 0 to 1: from the words around the cursor, the words
     * the user has typed before and the languages of the phone.
     */
    private fun languageFits(lexicons: List<Lexicon>, nearby: List<String>, learned: Map<String, Int>): List<Float> {
        val near = nearby.take(NEARBY_WORDS).mapTo(HashSet()) { it.lowercase() }
        val scores = lexicons.map { lex ->
            val nearHits = lex.common.count { it in near }
            val learnedHits = lex.common.count { it in learned }
            nearHits + minOf(5f, learnedHits / 10f) + if (lex.home) 2f else 0f
        }
        val best = scores.maxOrNull() ?: 0f
        return scores.map { if (best == 0f) 1f else it / best }
    }

    /** How well [query] fits [word] (both folded), or 0 if it does not. */
    private fun match(query: String, word: String): Float {
        if (word.isEmpty() || query.length > word.length + 1) return 0f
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

    /** The score of a word that only lacks its accents, and of one from a less likely language. */
    private const val ACCENTS = 1000f
    private const val FOREIGN_ACCENTS = 450f

    /** How far words of an unlikely language move back. */
    private const val OTHER_LANGUAGE = 150f
    private const val NEARBY_WORDS = 60
}
