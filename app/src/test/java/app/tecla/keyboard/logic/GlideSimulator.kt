package app.tecla.keyboard.logic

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
    val keys = GlideKeys(centers, unit)

    /** [miss] and [bend] are in key widths; [cut] is how strongly corners are cut. */
    fun draw(word: String, miss: Float = 0f, cut: Int = 3, random: Random = Random(1)): GlidePath {
        fun off(size: Float) = random.nextGaussian().toFloat() * size * unit
        val folded = Pull.fold(word)
        val shift = if (miss == 0f) 0f to 0f else off(0.1f) to off(0.12f)
        val aims = folded.filterIndexed { i, c -> i == 0 || folded[i - 1] != c }.map {
            val (x, y) = centers.getValue(it)
            (x + shift.first + off(miss)) to (y + shift.second + off(miss))
        }
        // More points where the finger is slow, near the letters.
        val points = ArrayList<Pair<Float, Float>>()
        repeat(4) { points += aims.first() }
        for ((a, b) in aims.zipWithNext()) {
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
            path.add(x / weight, y / weight)
        }
        return path
    }
}
