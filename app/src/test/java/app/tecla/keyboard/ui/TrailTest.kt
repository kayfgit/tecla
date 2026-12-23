package app.tecla.keyboard.ui

import app.tecla.keyboard.logic.GlidePath
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailTest {
    private class Piece(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val share: Float)

    private fun trace(line: GlidePath, length: Float) = ArrayList<Piece>().also { pieces ->
        Trail().trace(line, length, 2f) { x0, y0, x1, y1, share -> pieces += Piece(x0, y0, x1, y1, share) }
    }

    @Test
    fun `a sharp turn becomes a curve without gaps`() {
        val pieces = trace(GlidePath().apply { for ((x, y) in listOf(0f to 0f, 50f to 0f, 50f to 50f, 100f to 50f)) add(x, y) }, 1000f)
        assertEquals(100f, pieces.first().x0)
        for ((a, b) in pieces.zipWithNext()) {
            assertEquals(a.x1, b.x0)
            assertEquals(a.y1, b.y0)
            val turn = abs(atan2(a.y1 - a.y0, a.x1 - a.x0) - atan2(b.y1 - b.y0, b.x1 - b.x0)) % (2 * Math.PI)
            assertTrue("$turn", minOf(turn, 2 * Math.PI - turn) < 0.35)
            assertTrue("gets thinner", a.share >= b.share)
        }
    }

    @Test
    fun `only the last part is drawn`() {
        val pieces = trace(GlidePath().apply { for (i in 0..50) add(i * 20f, 0f) }, 100f)
        assertTrue(pieces.sumOf { hypot(it.x1 - it.x0, it.y1 - it.y0).toDouble() } in 95.0..105.0)
        assertEquals(emptyList<Piece>(), trace(GlidePath().apply { add(1f, 1f) }, 100f))
    }
}
