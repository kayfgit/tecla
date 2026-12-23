package app.tecla.keyboard.logic

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** The line a finger drew over the keys, as it is being drawn. */
class GlidePath {
    var size = 0
        private set
    var xs = FloatArray(128)
        private set
    var ys = FloatArray(128)
        private set

    /** The length of the line so far. */
    var length = 0f
        private set

    fun add(x: Float, y: Float) {
        if (size > 0) {
            val step = hypot(x - xs[size - 1], y - ys[size - 1])
            if (step == 0f) return
            length += step
        }
        if (size == xs.size) {
            xs = xs.copyOf(size * 2)
            ys = ys.copyOf(size * 2)
        }
        xs[size] = x
        ys[size] = y
        size++
    }

    /** The straight distance from the start to the end. */
    val reach: Float get() = if (size == 0) 0f else hypot(xs[size - 1] - xs[0], ys[size - 1] - ys[0])
}

/** Where the letters are: the center of each key from a to z ([has] tells which exist), and how wide a finger-sized key is. */
class GlideKeys(centers: Map<Char, Pair<Float, Float>>, val unit: Float) {
    private val x = FloatArray(26)
    private val y = FloatArray(26)
    private val known = BooleanArray(26)

    init {
        for ((c, center) in centers) {
            if (c !in 'a'..'z') continue
            x[c - 'a'] = center.first / unit
            y[c - 'a'] = center.second / unit
            known[c - 'a'] = true
        }
    }

    fun has(letter: Int) = known[letter]

    /** In key widths, like everything the decoder measures. */
    fun x(letter: Int) = x[letter]
    fun y(letter: Int) = y[letter]
}

/** A word that is not from a list: how likely it is is up to [prior]. */
data class OwnWord(val word: String, val folded: String, val prior: Float) {
    constructor(word: String, prior: Float) : this(word, Pull.fold(word), prior)
}

/**
 * Finds the words a finger may have meant by sliding over the letters. The line is compared with the
 * line each word would make on this layout: first quickly with every word that starts and ends near
 * the right keys, then the closest ones again with room for cut corners and uneven speed. How common
 * a word is, and in which language, decides between words that fit about as well.
 */
class GlideDecoder(private val keys: GlideKeys) {
    private val gx = FloatArray(POINTS)
    private val gy = FloatArray(POINTS)
    private val quickX = FloatArray(QUICK_POINTS)
    private val quickY = FloatArray(QUICK_POINTS)
    private val tx = FloatArray(POINTS)
    private val ty = FloatArray(POINTS)
    private val letters = IntArray(MAX_LETTERS)
    private var letterCount = 0
    private val row = FloatArray(POINTS + 1)

    private class Match(val word: String, val folded: String, val prior: Float, var score: Float)

    /**
     * The best [limit] words for [path], best first. [languages] is how much to hold back the words of
     * each of [lexicons] (see [languagePriors]), and [own] are the user's words and those already in the
     * text, with how likely each is (see [prior]).
     */
    fun decode(path: GlidePath, lexicons: List<Lexicon>, languages: List<Float>, own: List<OwnWord>, limit: Int): List<String> {
        if (path.size < 2) return emptyList()
        val length = path.length / keys.unit
        resample(path, quickX, quickY)
        resample(path, gx, gy)
        val starts = near(gx[0], gy[0], START_REACH)
        val ends = near(gx[POINTS - 1], gy[POINTS - 1], END_REACH)
        val best = ArrayList<Match>(KEEP + 1)

        fun consider(word: String, folded: String, prior: Float) {
            val worst = if (best.size < KEEP) Float.NEGATIVE_INFINITY else best.last().score
            if (prior <= worst || !prepare(folded)) return
            val total = templateLength()
            if (total > length * 1.6f + 1.5f || total < length * 0.6f - 1f) return
            layTemplate(total, QUICK_POINTS)
            val score = prior - SHAPE_WEIGHT * meanDistance((prior - worst) / SHAPE_WEIGHT)
            if (score <= worst) return
            var i = best.size
            while (i > 0 && best[i - 1].score < score) i--
            best.add(i, Match(word, folded, prior, score))
            if (best.size > KEEP) best.removeAt(KEEP)
        }

        lexicons.forEachIndexed { l, lexicon ->
            for (s in starts) {
                for (e in ends) {
                    for (i in lexicon.between(s, e)) {
                        consider(lexicon.words[i], lexicon.folded[i], languages[l] + prior(i.toFloat()))
                    }
                }
            }
        }
        for ((word, folded, prior) in own) {
            if (folded.length < 2 || folded.first() - 'a' !in starts || folded.last() - 'a' !in ends) continue
            consider(word, folded, prior)
        }

        for (m in best) {
            prepare(m.folded)
            layTemplate(templateLength(), POINTS)
            m.score = m.prior - SHAPE_WEIGHT * warpedDistance() - endCost()
        }
        best.sortByDescending { it.score }
        val seen = HashSet<String>()
        return best.asSequence().filter { seen.add(it.word.lowercase()) }.take(limit).map { it.word }.toList()
    }

    /** The letters whose keys are within [reach] of a point, and always the closest one. */
    private fun near(x: Float, y: Float, reach: Float): List<Int> {
        val present = (0 until 26).filter { keys.has(it) }
        fun distance(letter: Int) = hypot(keys.x(letter) - x, keys.y(letter) - y)
        val closest = present.minByOrNull { distance(it) }
        return present.filter { it == closest || distance(it) < reach }
    }

    /** Puts the letters of [folded] in [letters], double ones once. Returns whether all of them are on the keyboard. */
    private fun prepare(folded: String): Boolean {
        letterCount = 0
        for (c in folded) {
            val letter = c - 'a'
            if (letter !in 0..25 || !keys.has(letter)) return false
            if (letterCount > 0 && letters[letterCount - 1] == letter) continue
            if (letterCount == MAX_LETTERS) return false
            letters[letterCount++] = letter
        }
        return letterCount >= 2
    }

    private fun distance(a: Int, b: Int) = hypot(keys.x(a) - keys.x(b), keys.y(a) - keys.y(b))

    private fun templateLength(): Float {
        var sum = 0f
        for (i in 1 until letterCount) sum += distance(letters[i - 1], letters[i])
        return sum
    }

    /** Spreads [count] points evenly over the line through the letters. */
    private fun layTemplate(total: Float, count: Int) {
        val step = total / (count - 1)
        var segment = 1
        var from = 0f
        var segmentLength = distance(letters[0], letters[1])
        for (p in 0 until count) {
            val at = p * step
            while (at > from + segmentLength && segment < letterCount - 1) {
                from += segmentLength
                segment++
                segmentLength = distance(letters[segment - 1], letters[segment])
            }
            val a = letters[segment - 1]
            val b = letters[segment]
            val f = min(1f, (at - from) / segmentLength)
            tx[p] = keys.x(a) + (keys.x(b) - keys.x(a)) * f
            ty[p] = keys.y(a) + (keys.y(b) - keys.y(a)) * f
        }
    }

    /** Fills [toX] and [toY] with points spread evenly over the finger's line. */
    private fun resample(path: GlidePath, toX: FloatArray, toY: FloatArray) {
        val u = keys.unit
        val step = path.length / (toX.size - 1)
        var i = 1
        var from = 0f
        var segmentLength = hypot(path.xs[1] - path.xs[0], path.ys[1] - path.ys[0])
        for (p in toX.indices) {
            val at = p * step
            while (at > from + segmentLength && i < path.size - 1) {
                from += segmentLength
                i++
                segmentLength = hypot(path.xs[i] - path.xs[i - 1], path.ys[i] - path.ys[i - 1])
            }
            val f = min(1f, (at - from) / segmentLength)
            toX[p] = (path.xs[i - 1] + (path.xs[i] - path.xs[i - 1]) * f) / u
            toY[p] = (path.ys[i - 1] + (path.ys[i] - path.ys[i - 1]) * f) / u
        }
    }

    private fun square(i: Int, j: Int): Float {
        val dx = gx[i] - tx[j]
        val dy = gy[i] - ty[j]
        return dx * dx + dy * dy
    }

    /** The mean squared distance between the lines, point by point; gives up once it passes [most]. */
    private fun meanDistance(most: Float): Float {
        val stop = most * QUICK_POINTS
        var sum = 0f
        for (i in 0 until QUICK_POINTS) {
            val dx = quickX[i] - tx[i]
            val dy = quickY[i] - ty[i]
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

    /** The first and last letter are the ones aimed at most carefully. */
    private fun endCost() = END_WEIGHT * (square(0, 0) + square(POINTS - 1, POINTS - 1))

    companion object {
        /** How many points the lines are compared at, first quickly and then closely. */
        private const val QUICK_POINTS = 12
        private const val POINTS = 32

        /** How many words are looked at again more closely. */
        private const val KEEP = 80
        private const val MAX_LETTERS = 32

        /** How far, in points, one line may run ahead of the other, and what each step ahead costs. */
        private const val BAND = 8
        private const val SKIP = 0.25f

        /** How far from the first and last letter the finger may start and stop, in key widths. */
        private const val START_REACH = 1.3f
        private const val END_REACH = 1.6f

        // How much each thing counts, found by trying many values on simulated swipes.
        private const val SHAPE_WEIGHT = 9f
        private const val END_WEIGHT = 2f
        private const val RANK_WEIGHT = 0.8f

        /** How likely the word at place [rank] of a list is, compared to others. */
        fun prior(rank: Float) = -RANK_WEIGHT * ln(rank + 3f)

        /** How likely a word is that the user typed [count] times. */
        fun learnedPrior(count: Int) = prior(3000f / count)

        /** A word that is in the text already but in no list, such as a name. */
        val NEARBY_PRIOR = prior(1500f)

        /** The most a word of an unlikely language is held back, and one of a language the phone is not set to. */
        private const val OTHER_LANGUAGE = -3.2f
        private const val NOT_HOME = -0.7f
        private const val EVIDENCE = 0.25f
        private const val EVIDENCE_WORDS = 12
        private const val UNKNOWN_RANK = 60000f

        /**
         * How much to hold back the words of each language (0 = not at all), going by the words
         * [nearby] in the text, closest first, and the languages of the phone.
         */
        fun languagePriors(lexicons: List<Lexicon>, nearby: List<String>): List<Float> {
            val words = nearby.take(EVIDENCE_WORDS).map { it.lowercase() }
            val scores = lexicons.map { lexicon ->
                val home = if (lexicon.home) 0f else NOT_HOME
                home + EVIDENCE * words.sumOf { word -> prior(lexicon.rankOf(word)?.toFloat() ?: UNKNOWN_RANK).toDouble() }.toFloat()
            }
            val best = scores.maxOrNull() ?: 0f
            return scores.map { max(OTHER_LANGUAGE, it - best) }
        }
    }
}
