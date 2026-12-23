package app.tecla.keyboard.logic

import java.util.WeakHashMap
import kotlin.math.sqrt

/** The length of ([dx], [dy]). Many times faster than hypot, which guards against numbers no screen has. */
internal fun distance(dx: Float, dy: Float) = sqrt(dx * dx + dy * dy)

/**
 * The line a finger drew over the keys, with the time of each point in ms. A word in the middle of a
 * phrase has an open side: there the line only comes from the word before it or leads on to the space
 * bar, and the first or last letter is somewhere along the way.
 */
class GlidePath(val openStart: Boolean = false) {
    var openEnd = false
    var size = 0
        private set
    var xs = FloatArray(128)
        private set
    var ys = FloatArray(128)
        private set
    var times = LongArray(128)
        private set

    /** The length of the line so far. */
    var length = 0f
        private set

    fun add(x: Float, y: Float, time: Long = 0) {
        if (size > 0) {
            val step = distance(x - xs[size - 1], y - ys[size - 1])
            if (step == 0f) return
            length += step
        }
        if (size == xs.size) {
            xs = xs.copyOf(size * 2)
            ys = ys.copyOf(size * 2)
            times = times.copyOf(size * 2)
        }
        xs[size] = x
        ys[size] = y
        times[size] = time
        size++
    }

    /** The straight distance from the start to the end. */
    val reach: Float get() = if (size == 0) 0f else distance(xs[size - 1] - xs[0], ys[size - 1] - ys[0])

    /** The points from [from] up to and including [to], as a line of its own. */
    fun part(from: Int, to: Int, openStart: Boolean, openEnd: Boolean) = GlidePath(openStart).also {
        for (i in from..to) it.add(xs[i], ys[i], times[i])
        it.openEnd = openEnd
    }

    /** The farthest the line gets from its point [index] after it. */
    fun reachFrom(index: Int): Float = (index until size).maxOfOrNull { distance(xs[it] - xs[index], ys[it] - ys[index]) } ?: 0f

    /** Whether the line goes straight on from its point [index] to the end. */
    fun isStraightFrom(index: Int): Boolean {
        var sum = 0f
        for (i in index + 1 until size) sum += distance(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        return distance(xs[size - 1] - xs[index], ys[size - 1] - ys[index]) >= sum * STRAIGHT
    }

    /**
     * Where the finger rested for at least [ms] before going on, staying within [radius]: the point and
     * how long.
     */
    fun rests(ms: Long, radius: Float): List<Rest> {
        val found = ArrayList<Rest>()
        var i = 0
        while (i < size) {
            var next = i + 1
            while (next < size && distance(xs[next] - xs[i], ys[next] - ys[i]) < radius) next++
            if (next == size) break
            val stay = times[next] - times[i]
            if (stay >= ms) {
                val atStart = distance(xs[i] - xs[0], ys[i] - ys[0]) < radius * 2 && found.isEmpty()
                found += Rest(if (atStart) next - 1 else (i + next - 1) / 2, stay, atStart)
                i = next
            } else {
                i++
            }
        }
        return found
    }

    private companion object {
        const val STRAIGHT = 0.93f
    }
}

/** A finger that stayed around the point [index] for [ms]; [atStart] if it had not gone anywhere yet. */
data class Rest(val index: Int, val ms: Long, val atStart: Boolean = false)

/** Where the letters are: the center of each key from a to z ([has] tells which exist), and how wide a finger-sized key is. */
class GlideKeys(centers: Map<Char, Pair<Float, Float>>, val unit: Float) {
    private val x = FloatArray(LETTERS)
    private val y = FloatArray(LETTERS)
    private val known = BooleanArray(LETTERS)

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

    /** How long the line through the letters of each word is, worked out when first needed. */
    private val lengths = WeakHashMap<Lexicon, FloatArray>()

    fun lengths(lexicon: Lexicon): FloatArray = lengths.getOrPut(lexicon) { FloatArray(lexicon.words.size) { Float.NaN } }

    /** The length of the line through the letters of a [folded] word, or infinity if one of them has no key. */
    fun lengthOf(folded: String): Float {
        var sum = 0f
        var previous = -1
        for (c in folded) {
            val letter = c - 'a'
            if (letter !in 0 until LETTERS || !known[letter]) return Float.POSITIVE_INFINITY
            if (previous >= 0) sum += distance(x[letter] - x[previous], y[letter] - y[previous])
            previous = letter
        }
        return sum
    }

    companion object {
        const val LETTERS = 26
    }
}
