package app.tecla.keyboard.logic

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** A word that is not from a list, with how likely it is (see [GlideDecoder.prior]). */
data class OwnWord(val word: String, val folded: String, val prior: Float) {
    constructor(word: String, prior: Float) : this(word, Pull.fold(word), prior)
}

/** Everything a swipe is judged by besides its line. */
class GlideContext(
    val lexicons: List<Lexicon>,
    /** How much to hold back the words of each language (0 = not at all). */
    val languages: List<Float>,
    /** The user's words and those already in the text. */
    val own: List<OwnWord> = emptyList(),
    /** For each word that was wrong before, what was right and how often. */
    val corrections: Map<String, Map<String, Int>> = emptyMap(),
    /** Words that were just deleted here, in lowercase: the same swipe now means something else. */
    val rejected: Set<String> = emptySet()
)

data class ScoredWord(val word: String, val score: Float)

/**
 * Finds the words a finger may have meant by sliding over the letters. The line is compared with the
 * line each word would make on this layout: first quickly with every word that starts and ends near
 * the right keys, then the closest ones again with room for cut corners and uneven speed. How common
 * a word is, and in which language, decides between words that fit about as well.
 */
class GlideDecoder(private val keys: GlideKeys, aim: Aim = Aim()) {
    // The finger's line and the line of a word, as evenly spread points.
    private val gx = FloatArray(POINTS)
    private val gy = FloatArray(POINTS)
    private val quickX = FloatArray(QUICK_POINTS)
    private val quickY = FloatArray(QUICK_POINTS)
    private val tx = FloatArray(POINTS)
    private val ty = FloatArray(POINTS)

    // The corners of the line of a word: its letters, and where an open line comes from or goes to.
    private val cornerX = FloatArray(MAX_CORNERS)
    private val cornerY = FloatArray(MAX_CORNERS)
    private var corners = 0
    private val row = FloatArray(POINTS + 1)

    // Where this user's finger starts and ends at each letter.
    private val startX = FloatArray(GlideKeys.LETTERS) { keys.x(it) + aim.expected(it, end = false).first }
    private val startY = FloatArray(GlideKeys.LETTERS) { keys.y(it) + aim.expected(it, end = false).second }
    private val endX = FloatArray(GlideKeys.LETTERS) { keys.x(it) + aim.expected(it, end = true).first }
    private val endY = FloatArray(GlideKeys.LETTERS) { keys.y(it) + aim.expected(it, end = true).second }

    /** The most that this user's aim can change the length of a word's line. */
    private val aimed = (0 until GlideKeys.LETTERS).filter { keys.has(it) }.maxOfOrNull {
        distance(startX[it] - keys.x(it), startY[it] - keys.y(it)) + distance(endX[it] - keys.x(it), endY[it] - keys.y(it))
    }?.times(2) ?: 0f

    /** From point [i] of the line to a letter. */
    private fun gap(i: Int, letter: Int) = distance(gx[i] - keys.x(letter), gy[i] - keys.y(letter))

    private class Match(val word: String, val folded: String, val prior: Float, var score: Float)

    /** The best [limit] words for [path], best first. Those that cannot score more than [least] may be left out. */
    fun decode(path: GlidePath, context: GlideContext, limit: Int, least: Float = Float.NEGATIVE_INFINITY): List<ScoredWord> {
        if (path.size < 2) return emptyList()
        val length = path.length / keys.unit
        resample(path, quickX, quickY)
        resample(path, gx, gy)
        val starts = if (path.openStart) along(0, 1) else near(gx[0], gy[0], startX, startY, START_REACH)
        val ends = if (path.openEnd) along(POINTS - 1, -1) else near(gx[POINTS - 1], gy[POINTS - 1], endX, endY, END_REACH)
        val longest = length * 1.6f + 1.5f
        val shortest = length * 0.6f - 1f
        val best = ArrayList<Match>(KEEP + 1)
        // The line only takes away from how likely a word is; earlier corrections may add to it.
        val leastPrior = least - if (context.corrections.isEmpty()) 0f else MOST_CORRECTION

        fun consider(word: String, folded: String, prior: Float) {
            // Far behind the best so far is as good as lost, even before there are enough words.
            val behind = if (best.isEmpty()) Float.NEGATIVE_INFINITY else best[0].score - FAR_BEHIND
            val worst = max(least - CLOSER, if (best.size < KEEP) behind else max(behind, best.last().score))
            if (prior <= worst || !prepare(folded, path)) return
            val total = cornersLength()
            if (total > longest || total < shortest) return
            val score = prior - SHAPE_WEIGHT * quickDistance(total, (prior - worst) / SHAPE_WEIGHT)
            if (score <= worst) return
            var i = best.size
            while (i > 0 && best[i - 1].score < score) i--
            best.add(i, Match(word, folded, prior, score))
            if (best.size > KEEP) best.removeAt(KEEP)
        }

        context.lexicons.forEachIndexed { l, lexicon ->
            val language = context.languages[l]
            val lengths = keys.lengths(lexicon)
            for (s in starts) {
                for (e in ends) {
                    // Most words are much longer or shorter than the line: skip those without looking closer.
                    val open = (if (path.openStart) gap(0, s) else 0f) + if (path.openEnd) gap(POINTS - 1, e) else 0f
                    val most = longest - open + aimed
                    val fewest = shortest - open - aimed
                    for (i in lexicon.between(s, e)) {
                        val prior = language + if (i < PRIORS.size) PRIORS[i] else prior(i.toFloat())
                        // The rest are even less common.
                        if (prior <= leastPrior || (best.size == KEEP && prior <= best.last().score)) break
                        if (lengths[i].isNaN()) lengths[i] = keys.lengthOf(lexicon.folded[i])
                        if (lengths[i] in fewest..most) consider(lexicon.words[i], lexicon.folded[i], prior)
                    }
                }
            }
        }
        for ((word, folded, prior) in context.own) {
            if (prior <= leastPrior || folded.isEmpty() || folded.first() - 'a' !in starts || folded.last() - 'a' !in ends) continue
            consider(word, folded, prior)
        }

        for (m in best) {
            prepare(m.folded, path)
            layTemplate(cornersLength())
            m.score = m.prior - SHAPE_WEIGHT * warpedDistance() - endCost() - openCost(m.folded, path)
        }
        // Held back but not ruled out: if nothing else comes close, it was deleted for another reason.
        for (m in best) if (m.word.lowercase() in context.rejected) m.score -= REJECTED
        if (context.corrections.isNotEmpty()) applyCorrections(best, context.corrections)
        best.sortByDescending { it.score }
        val seen = HashSet<String>()
        return best.asSequence().filter { seen.add(it.word.lowercase()) }.take(limit).map { ScoredWord(it.word, it.score) }.toList()
    }

    /** The words of a single letter for a finger that stayed on it. */
    fun decodeLetter(path: GlidePath, context: GlideContext, limit: Int): List<ScoredWord> {
        val x = path.xs[0] / keys.unit
        val y = path.ys[0] / keys.unit
        val found = near(x, y, startX, startY, START_REACH).flatMap { letter ->
            val dx = startX[letter] - x
            val dy = startY[letter] - y
            val miss = (SHAPE_WEIGHT + END_WEIGHT) * (dx * dx + dy * dy)
            context.lexicons.flatMapIndexed { l, lexicon ->
                lexicon.between(letter, letter).takeWhile { it < LETTER_WORDS_WITHIN }.filter { lexicon.folded[it].length == 1 }
                    .map { ScoredWord(lexicon.words[it], context.languages[l] + prior(it.toFloat()) - miss) }
            }
        }
        return found.sortedByDescending { it.score }.distinctBy { it.word.lowercase() }.take(limit)
    }

    /** Lifts words that were chosen before over one that is also possible now. */
    private fun applyCorrections(matches: List<Match>, corrections: Map<String, Map<String, Int>>) {
        val lifts = HashMap<String, Float>()
        for (m in matches) {
            corrections[m.word.lowercase()]?.forEach { (right, times) ->
                lifts[right] = max(lifts[right] ?: 0f, min(MOST_CORRECTION, CORRECTION * times))
            }
        }
        for (m in matches) lifts[m.word.lowercase()]?.let { m.score += it }
    }

    /** The letters whose keys are within [reach] of a point, and always the closest one. */
    private fun near(x: Float, y: Float, xs: FloatArray, ys: FloatArray, reach: Float): List<Int> {
        val present = (0 until GlideKeys.LETTERS).filter { keys.has(it) }
        fun miss(letter: Int) = distance(xs[letter] - x, ys[letter] - y)
        val closest = present.minByOrNull { miss(it) }
        return present.filter { it == closest || miss(it) < reach }
    }

    /**
     * The letters along the straight piece of the line that starts at point [from] and goes in the
     * direction [step]: on an open side, the first or last letter is one of these.
     */
    private fun along(from: Int, step: Int): List<Int> {
        var to = from + step
        while (to + step in 0 until POINTS && isStraight(from, to + step, step)) to += step
        // A bit further, as the turn at the letter is rounded.
        repeat(2) { if (to + step in 0 until POINTS) to += step }
        return (0 until GlideKeys.LETTERS).filter { letter ->
            var i = from
            var close = false
            while (keys.has(letter) && !close) {
                close = distance(keys.x(letter) - gx[i], keys.y(letter) - gy[i]) < ALONG_REACH
                if (i == to) break
                i += step
            }
            close
        }
    }

    private fun isStraight(from: Int, to: Int, step: Int): Boolean {
        val dx = gx[to] - gx[from]
        val dy = gy[to] - gy[from]
        val length = max(0.01f, distance(dx, dy))
        var i = from + step
        while (i != to) {
            if (abs((gx[i] - gx[from]) * dy - (gy[i] - gy[from]) * dx) / length > BEND) return false
            i += step
        }
        return true
    }

    /** Finds the corners of the line of [folded], with double letters once. Returns whether it can be swiped. */
    private fun prepare(folded: String, path: GlidePath): Boolean {
        corners = 0
        if (path.openStart) corner(gx[0], gy[0])
        val firstAt = corners
        var previous = -1
        for (c in folded) {
            val letter = c - 'a'
            if (letter !in 0 until GlideKeys.LETTERS || !keys.has(letter) || corners > MAX_CORNERS - 2) return false
            if (letter == previous) continue
            previous = letter
            corner(keys.x(letter), keys.y(letter))
        }
        if (previous < 0) return false
        if (!path.openStart) {
            val first = folded.first() - 'a'
            cornerX[firstAt] = startX[first]
            cornerY[firstAt] = startY[first]
        }
        if (path.openEnd) {
            corner(gx[POINTS - 1], gy[POINTS - 1])
        } else {
            cornerX[corners - 1] = endX[previous]
            cornerY[corners - 1] = endY[previous]
        }
        return corners >= 2
    }

    private fun corner(x: Float, y: Float) {
        cornerX[corners] = x
        cornerY[corners] = y
        corners++
    }

    private fun side(i: Int) = distance(cornerX[i] - cornerX[i - 1], cornerY[i] - cornerY[i - 1])

    private fun cornersLength(): Float {
        var sum = 0f
        for (i in 1 until corners) sum += side(i)
        return sum
    }

    /** Spreads points evenly over the line through the corners. */
    private fun layTemplate(total: Float) {
        val step = total / (POINTS - 1)
        var i = 1
        var from = 0f
        var length = side(1)
        for (p in 0 until POINTS) {
            val at = p * step
            while (at > from + length && i < corners - 1) {
                from += length
                i++
                length = side(i)
            }
            val f = if (length == 0f) 0f else min(1f, (at - from) / length)
            tx[p] = cornerX[i - 1] + (cornerX[i] - cornerX[i - 1]) * f
            ty[p] = cornerY[i - 1] + (cornerY[i] - cornerY[i - 1]) * f
        }
    }

    /** Fills [toX] and [toY] with points spread evenly over the finger's line. */
    private fun resample(path: GlidePath, toX: FloatArray, toY: FloatArray) {
        val u = keys.unit
        val step = path.length / (toX.size - 1)
        var i = 1
        var from = 0f
        var length = distance(path.xs[1] - path.xs[0], path.ys[1] - path.ys[0])
        for (p in toX.indices) {
            val at = p * step
            while (at > from + length && i < path.size - 1) {
                from += length
                i++
                length = distance(path.xs[i] - path.xs[i - 1], path.ys[i] - path.ys[i - 1])
            }
            val f = min(1f, (at - from) / length)
            toX[p] = (path.xs[i - 1] + (path.xs[i] - path.xs[i - 1]) * f) / u
            toY[p] = (path.ys[i - 1] + (path.ys[i] - path.ys[i - 1]) * f) / u
        }
    }

    private fun square(i: Int, j: Int): Float {
        val dx = gx[i] - tx[j]
        val dy = gy[i] - ty[j]
        return dx * dx + dy * dy
    }

    /**
     * The mean squared distance between the finger's line and the one through the corners, at a few evenly
     * spread points. Stops as soon as it passes [most], which is soon for nearly every word.
     */
    private fun quickDistance(total: Float, most: Float): Float {
        val stop = most * QUICK_POINTS
        val step = total / (QUICK_POINTS - 1)
        var sum = 0f
        var i = 1
        var from = 0f
        var length = side(1)
        for (p in 0 until QUICK_POINTS) {
            val at = p * step
            while (at > from + length && i < corners - 1) {
                from += length
                i++
                length = side(i)
            }
            val f = if (length == 0f) 0f else min(1f, (at - from) / length)
            val dx = quickX[p] - (cornerX[i - 1] + (cornerX[i] - cornerX[i - 1]) * f)
            val dy = quickY[p] - (cornerY[i - 1] + (cornerY[i] - cornerY[i - 1]) * f)
            sum += dx * dx + dy * dy
            if (sum > stop) return Float.POSITIVE_INFINITY
        }
        return sum / QUICK_POINTS
    }

    /** The mean squared distance when either line may run ahead of the other a little. */
    private fun warpedDistance(): Float {
        row.fill(Float.POSITIVE_INFINITY)
        row[0] = 0f
        for (i in 1..POINTS) {
            var diagonal = row[0]
            row[0] = Float.POSITIVE_INFINITY
            for (j in 1..POINTS) {
                val above = row[j]
                row[j] = if (abs(i - j) > BAND) {
                    Float.POSITIVE_INFINITY
                } else {
                    square(i - 1, j - 1) + min(diagonal, min(above, row[j - 1]) + SKIP)
                }
                diagonal = above
            }
        }
        return row[POINTS] / POINTS
    }

    /** The first and last letter are the ones aimed at most carefully. (On an open side the lines meet anyway.) */
    private fun endCost() = END_WEIGHT * (square(0, 0) + square(POINTS - 1, POINTS - 1))

    /** On an open side the line only passes the letter, but it should do that closely. */
    private fun openCost(folded: String, path: GlidePath): Float {
        fun miss(letter: Int) = (0 until POINTS).minOf { i ->
            val dx = gx[i] - keys.x(letter)
            val dy = gy[i] - keys.y(letter)
            dx * dx + dy * dy
        }
        var sum = 0f
        if (path.openStart) sum += miss(folded.first() - 'a')
        if (path.openEnd) sum += miss(folded.last() - 'a')
        return OPEN_WEIGHT * sum
    }

    companion object {
        /** How many points the lines are compared at, first quickly and then closely. */
        private const val QUICK_POINTS = 12
        private const val POINTS = 32

        /** How many words are looked at again more closely. */
        private const val KEEP = 50
        private const val FAR_BEHIND = 14f

        /** The most that a word can gain by the closer look. */
        private const val CLOSER = 8f
        private const val MAX_CORNERS = 34

        /** One-letter words are all among the most common ones. */
        private const val LETTER_WORDS_WITHIN = 300

        /** How far, in points, one line may run ahead of the other, and what each step ahead costs. */
        private const val BAND = 8
        private const val SKIP = 0.25f

        /** How far from the first and last letter the finger may start and stop, in key widths. */
        private const val START_REACH = 1.3f
        private const val END_REACH = 1.6f

        /** On an open side: how far from its letter the line may pass, and how much it may bend on the way. */
        private const val ALONG_REACH = 1.1f
        private const val BEND = 0.45f

        // How much each thing counts, found by trying many values on simulated swipes.
        private const val SHAPE_WEIGHT = 9f
        private const val END_WEIGHT = 2f
        private const val OPEN_WEIGHT = 2f
        private const val RANK_WEIGHT = 0.8f

        /** What each earlier correction adds to a word, and the most they add: less than aiming clearly at another key. */
        private const val CORRECTION = 2f
        private const val MOST_CORRECTION = 4f
        private const val REJECTED = 4f

        /** How likely the word at place [rank] of a list is, compared to others. */
        fun prior(rank: Float) = -RANK_WEIGHT * ln(rank + 3f)

        private val PRIORS = FloatArray(30_000) { prior(it.toFloat()) }

        /** How likely a word is that the user typed [count] times. */
        fun learnedPrior(count: Int) = prior(3000f / count)

        /** A word that is in the text already but in no list, such as a name. */
        val NEARBY_PRIOR = prior(1500f)

        /** The most a word of an unlikely language is held back. */
        private const val OTHER_LANGUAGE = -4f
        private const val EVIDENCE = 0.25f
        private const val EVIDENCE_WORDS = 12
        private const val UNKNOWN_RANK = 60000f

        /**
         * How much to hold back the words of each language (0 = not at all): [usual] (see
         * [GlideHabits.languagePriors]) changed by the words [nearby] in the text, closest first.
         */
        fun languagePriors(lexicons: List<Lexicon>, usual: List<Float>, nearby: List<String>): List<Float> {
            val words = nearby.take(EVIDENCE_WORDS).map { it.lowercase() }
            val scores = lexicons.mapIndexed { l, lexicon ->
                usual[l] + EVIDENCE * words.sumOf { word -> prior(lexicon.rankOf(word)?.toFloat() ?: UNKNOWN_RANK).toDouble() }.toFloat()
            }
            val best = scores.maxOrNull() ?: 0f
            return scores.map { max(OTHER_LANGUAGE, it - best) }
        }
    }
}
