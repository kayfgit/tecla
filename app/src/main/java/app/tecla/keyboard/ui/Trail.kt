package app.tecla.keyboard.ui

import app.tecla.keyboard.logic.GlidePath
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Turns the points of a finger, which are far apart when it is fast, into a smooth line: around each
 * point it curves from the middle of one step to the middle of the next, so there are no edges.
 */
class Trail {
    /**
     * Calls [draw] with short pieces of the last [length] of [line], from the finger backwards, each with
     * how thick it is: 1 at the finger, thinning out to 0.
     */
    fun trace(line: GlidePath, length: Float, step: Float, draw: (x0: Float, y0: Float, x1: Float, y1: Float, share: Float) -> Unit) {
        val last = line.size - 1
        if (last < 1) return
        var x = line.xs[last]
        var y = line.ys[last]
        var done = 0f
        for (i in last downTo 1) {
            val fromX = x
            val fromY = y
            val toX = (line.xs[i] + line.xs[i - 1]) / 2
            val toY = (line.ys[i] + line.ys[i - 1]) / 2
            val aroundX = line.xs[i]
            val aroundY = line.ys[i]
            val pieces = max(1, ((hypot(aroundX - fromX, aroundY - fromY) + hypot(toX - aroundX, toY - aroundY)) / step).toInt())
            for (k in 1..pieces) {
                val share = 1 - done / length
                if (share <= 0f) return
                val t = k / pieces.toFloat()
                val u = 1 - t
                val nextX = u * u * fromX + 2 * t * u * aroundX + t * t * toX
                val nextY = u * u * fromY + 2 * t * u * aroundY + t * t * toY
                draw(x, y, nextX, nextY, sqrt(share))
                done += hypot(nextX - x, nextY - y)
                x = nextX
                y = nextY
            }
        }
    }
}
