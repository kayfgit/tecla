package app.tecla.keyboard.logic

import kotlin.math.min

/** One word of a phrase: what it may be, best first, and its part of the line. */
class PhraseWord(val choices: List<String>, val path: GlidePath)

/**
 * Reads a line that may hold several words without a space between them. Resting on a letter may be the
 * end of a word, or only looking for the next letter: every way to divide the line at the rests is
 * tried, and the one whose words fit best wins. [restMs] is how long a rest is, or 0 for one word only.
 */
class PhraseDecoder(
    private val decoder: GlideDecoder,
    private val keys: GlideKeys,
    private val context: GlideContext,
    private val restMs: Long
) {
    private class Reading(val score: Float, val words: List<PhraseWord>)

    /** The best way to read the line up to each rest, by its point; that part of the line no longer changes. */
    private val settled = HashMap<Int, Reading?>()

    /** The words of [path], which may have grown since the last time but is still the same line. */
    fun decode(path: GlidePath, limit: Int): List<PhraseWord> {
        val rests = if (restMs > 0) path.rests(restMs, keys.unit * REST_RADIUS).toMutableList() else mutableListOf()
        // Shifting a little while resting on the last letter does not start another word.
        while (rests.isNotEmpty() && path.reachFrom(rests.last().index) < keys.unit * NEXT_LETTER) rests.removeAt(rests.size - 1)
        val best = ArrayList<Reading?>()
        best += Reading(0f, emptyList())
        for (to in 1..rests.size) best += settled.getOrPut(rests[to - 1].index) { read(path, rests, best, to, limit) }
        return read(path, rests, best, rests.size + 1, limit)?.words.orEmpty()
    }

    /** The best way to read the line up to rest number [to] (or its end), where [best] has that for the rests before. */
    private fun read(path: GlidePath, rests: List<Rest>, best: List<Reading?>, to: Int, limit: Int): Reading? {
        fun cut(i: Int) = if (i == 0) {
            0
        } else if (i <= rests.size) {
            rests[i - 1].index
        } else {
            path.size - 1
        }
        // Waiting at the start is only a word if there is one of that letter, like "I".
        val letter = to == 1 && rests.isNotEmpty() && rests[0].atStart && !path.openStart
        var top = Float.NEGATIVE_INFINITY
        var topFrom = -1
        var topPart: GlidePath? = null
        var topWords: List<ScoredWord> = emptyList()
        var complete = true
        // The shortest last word first: longer ones cost more to look for and seldom do better.
        for (from in to - 1 downTo maxOf(0, to - MOST_RESTS - 1)) {
            val before = best[from] ?: continue
            val part = path.part(cut(from), cut(to), from > 0 || path.openStart, to > rests.size && path.openEnd)
            if (part.size < 2) continue
            // Resting inside a word is less likely the longer it is. (At its start, it says nothing.)
            val within = rests.subList(from, to - 1).filter { !it.atStart }
            val hesitation = HESITATION * within.sumOf { min(MOST_HESITATION, it.ms / restMs.toFloat()).toDouble() }.toFloat()
            val others = before.score - min(MOST_PER_WORD, hesitation) - if (from > 0) ANOTHER_WORD else 0f
            val least = top - others
            val words = if (letter) decoder.decodeLetter(part, context, limit) else decoder.decode(part, context, limit, least)
            val score = others + (words.firstOrNull() ?: continue).score
            if (score > top) {
                top = score
                topFrom = from
                topPart = part
                topWords = words
                complete = letter || least == Float.NEGATIVE_INFINITY
            }
        }
        val part = topPart ?: return null
        // Only words that could win were looked at; now find what else it may have been.
        if (!complete) topWords = decoder.decode(part, context, limit)
        return Reading(top, best[topFrom]!!.words + PhraseWord(topWords.map { it.word }, part))
    }

    companion object {
        /** How still the finger is while it rests, in key widths. */
        const val REST_RADIUS = 0.3f

        /** How far the finger has to go on after a rest, in key widths. */
        private const val NEXT_LETTER = 0.6f

        /** The most rests within one word. */
        private const val MOST_RESTS = 6

        // What a rest inside a word costs, at most this many times over, the most for one word (some people
        // rest on every letter), and what each further word costs
        // (less than nothing, as every word costs something already). Found by trying on simulated swipes.
        private const val HESITATION = 2.5f
        private const val MOST_HESITATION = 2.5f
        private const val MOST_PER_WORD = 9f
        private const val ANOTHER_WORD = -0.5f
    }
}
