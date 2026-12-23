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
    /** What was found between two rests; that part of the line no longer changes. */
    private val known = HashMap<Pair<Int, Int>, List<ScoredWord>>()

    private class Reading(val score: Float, val words: List<PhraseWord>)

    fun decode(path: GlidePath, limit: Int): List<PhraseWord> {
        val rests = if (restMs > 0) path.rests(restMs, keys.unit * REST_RADIUS).toMutableList() else mutableListOf()
        // Shifting a little while resting on the last letter does not start another word.
        while (rests.isNotEmpty() && path.reachFrom(rests.last().index) < keys.unit * NEXT_LETTER) rests.removeAt(rests.size - 1)
        val cuts = listOf(0) + rests.map { it.index } + (path.size - 1)
        val best = arrayOfNulls<Reading>(cuts.size)
        best[0] = Reading(0f, emptyList())
        for (to in 1 until cuts.size) {
            for (from in maxOf(0, to - MOST_RESTS - 1) until to) {
                val before = best[from] ?: continue
                val part = path.part(
                    cuts[from],
                    cuts[to],
                    openStart = if (from == 0) path.openStart else true,
                    openEnd = if (to == cuts.size - 1) path.openEnd else false
                )
                if (part.size < 2) continue
                val words = if (to < cuts.size - 1) {
                    known.getOrPut(cuts[from] to cuts[to]) {
                        // Waiting at the start is only a word if there is one of that letter, like "I".
                        val atStart = to == 1 && rests[0].atStart && !path.openStart
                        if (atStart) decoder.decodeLetter(part, context, limit) else decoder.decode(part, context, limit)
                    }
                } else {
                    decoder.decode(part, context, limit)
                }
                val word = words.firstOrNull() ?: continue
                // Resting inside a word is less likely the longer it is. (At its start, it says nothing.)
                val within = rests.subList(from, to - 1).filter { !it.atStart }
                val hesitation = HESITATION * within.sumOf { min(MOST_HESITATION, it.ms / restMs.toFloat()).toDouble() }.toFloat()
                val score = before.score + word.score - min(MOST_PER_WORD, hesitation) - if (from > 0) ANOTHER_WORD else 0f
                if (score > (best[to]?.score ?: Float.NEGATIVE_INFINITY)) {
                    best[to] = Reading(score, before.words + PhraseWord(words.map { it.word }, part))
                }
            }
        }
        return best.last()?.words.orEmpty()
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
