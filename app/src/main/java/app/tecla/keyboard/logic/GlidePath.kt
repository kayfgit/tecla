package app.tecla.keyboard.logic

import kotlin.math.hypot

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
            val step = hypot(x - xs[size - 1], y - ys[size - 1])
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
    val reach: Float get() = if (size == 0) 0f else hypot(xs[size - 1] - xs[0], ys[size - 1] - ys[0])

    /** The points from [from] up to and including [to], as a line of its own. */
    fun part(from: Int, to: Int, openStart: Boolean, openEnd: Boolean) = GlidePath(openStart).also {
        for (i in from..to) it.add(xs[i], ys[i], times[i])
        it.openEnd = openEnd
    }

    /** The farthest the line gets from its point [index] after it. */
    fun reachFrom(index: Int): Float = (index until size).maxOfOrNull { hypot(xs[it] - xs[index], ys[it] - ys[index]) } ?: 0f

    /** Whether the line goes straight on from its point [index] to the end. */
    fun isStraightFrom(index: Int): Boolean {
        var sum = 0f
        for (i in index + 1 until size) sum += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        return hypot(xs[size - 1] - xs[index], ys[size - 1] - ys[index]) >= sum * STRAIGHT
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
            while (next < size && hypot(xs[next] - xs[i], ys[next] - ys[i]) < radius) next++
            if (next == size) break
            val stay = times[next] - times[i]
            if (stay >= ms) {
                val atStart = hypot(xs[i] - xs[0], ys[i] - ys[0]) < radius * 2 && found.isEmpty()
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

    companion object {
        const val LETTERS = 26
    }
}
