package app.tecla.keyboard.logic

import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.model.KeyboardGeometry
import app.tecla.keyboard.model.Layouts
import app.tecla.keyboard.model.LetterLayout
import java.util.Random
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max

/**
 * Draws the line of an imperfect finger through a word: every letter is missed by a bit, the whole
 * line is off by a bit, the way between letters is bent and corners are cut.
 */
class GlideSimulator(layout: LetterLayout = LetterLayout.QWERTY, private val density: Float = 1f, top: Float = 72f) {
    private val geometry = KeyboardGeometry(Layouts.letters(layout), 411f * density, top * density, 3f * density, 54f * density)
    private val centers = geometry.keys.filter { it.key.label.length == 1 }
        .associate { it.key.label[0] to (it.cell.centerX to it.cell.centerY) }
    private val unit = 40.5f * density
    val width = 411f * density
    val keys = GlideKeys(centers, unit)

    private val space = geometry.keys.first { it.key.action == KeyAction.Space }.cell

    /**
     * [miss] is how far letters are missed in key widths; [cut] is how strongly corners are cut. A new
     * word after a space in [text] starts after a rest of [restMs], or after sliding over the space bar
     * if that is 0. [hesitate] is how likely the finger rests on a letter for no reason.
     */
    fun draw(
        text: String,
        miss: Float = 0f,
        cut: Int = 3,
        random: Random = Random(1),
        restMs: Long = 0,
        hesitate: Float = 0f,
        offset: Pair<Float, Float> = 0f to 0f
    ): GlidePath {
        fun off(size: Float) = random.nextGaussian().toFloat() * size * unit
        val shift = if (miss == 0f) 0f to 0f else off(0.1f) to off(0.12f)
        val rests = HashMap<Int, Long>()
        val aims = ArrayList<Pair<Float, Float>>()
        for ((n, word) in text.split(" ").withIndex()) {
            if (n > 0 && restMs > 0) rests[aims.size - 1] = restMs
            if (n > 0 && restMs == 0L) aims += (space.centerX + off(0.5f)) to space.centerY
            val folded = Pull.fold(word)
            folded.forEachIndexed { i, c ->
                if (i > 0 && folded[i - 1] == c) return@forEachIndexed
                val (x, y) = centers.getValue(c)
                if (i > 0 && i < folded.length - 1 && random.nextFloat() < hesitate) rests[aims.size] = 200L + random.nextInt(250)
                aims += (x + shift.first + off(miss) + offset.first * unit) to (y + shift.second + off(miss) + offset.second * unit)
            }
        }
        // More points where the finger is slow, near the letters. One every 12 ms.
        val points = ArrayList<Pair<Float, Float>>()
        repeat(4) { points += aims.first() }
        for (n in 1 until aims.size) {
            val (a, b) = aims[n - 1] to aims[n]
            rests[n - 1]?.let { ms -> repeat((ms / 12).toInt()) { points += a } }
            val (dx, dy) = b.first - a.first to b.second - a.second
            val steps = max(4, (4 + hypot(dx, dy) / unit * 3).toInt())
            val bend = if (miss == 0f) 0f else random.nextGaussian().toFloat() * 0.08f
            for (k in 1..steps) {
                val t = k / steps.toFloat()
                val eased = t * t * (3 - 2 * t)
                val side = 4 * eased * (1 - eased) * bend
                points += (a.first + dx * eased - dy * side) to (a.second + dy * eased + dx * side)
            }
        }
        repeat(2) { points += aims.last() }
        val path = GlidePath()
        for (i in points.indices) {
            var x = 0f
            var y = 0f
            var weight = 0f
            for (j in max(0, i - cut)..minOf(points.size - 1, i + cut)) {
                val w = exp(-(i - j) * (i - j) * 2f / (cut * cut))
                x += points[j].first * w
                y += points[j].second * w
                weight += w
            }
            path.add(x / weight, y / weight, i * 12L)
        }
        return path
    }

    /** Divides a line at the space bar, like the keyboard does. */
    fun words(path: GlidePath): List<GlidePath> {
        val found = ArrayList<GlidePath>()
        var current = GlidePath()
        var onSpace = false
        for (i in 0 until path.size) {
            val now = Glide.isWellInside(space, path.xs[i], path.ys[i])
            if (now && !onSpace) {
                current.openEnd = true
                found += current
            }
            if (!now && onSpace) current = GlidePath(openStart = true)
            if (!now) current.add(path.xs[i], path.ys[i], path.times[i])
            onSpace = now
        }
        return found + current
    }
}
