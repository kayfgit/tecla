package app.tecla.keyboard.logic

import app.tecla.keyboard.model.Box
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Tells sliding over the letters to write a word from a swipe to a corner of a key. A corner swipe is
 * short, or quick and straight; a word goes on to other keys and stops on the last one.
 */
object Glide {
    /** Whether a swipe of ([dx], [dy]) could be meant for a corner: flat ones are on their way to another key. */
    fun aimsAtCorner(dx: Float, dy: Float) = abs(dy) >= abs(dx) * FLAT

    /**
     * Whether the finger has gone far enough to be writing a word. Towards a corner that holds something
     * ([corner]) that is [distance]; other ways only the next key has to be reached. Turning also tells.
     */
    fun starts(path: GlidePath, onFirstKey: Boolean, corner: Boolean, distance: Float, keyWidth: Float): Boolean {
        if (onFirstKey) return false
        val turned = path.length > distance && path.length - path.reach > keyWidth * TURN
        return turned || path.reach > if (corner) distance else minOf(distance, keyWidth * NEXT_KEY)
    }

    /** Whether the finger may still be on a quick swipe to a corner: straight so far, and for no longer than [flickMs]. */
    fun mayBeFlick(path: GlidePath, now: Long, flickMs: Long) = path.size > 0 && now - path.times[0] <= flickMs && isStraight(path)

    fun isStraight(path: GlidePath) = path.reach > path.length * STRAIGHT

    /**
     * Whether a line whose finger was lifted at [now] was a swipe to a corner, however far it went. A
     * finger writing a word slows down to stop on its last letter; one going for a corner lifts in full swing.
     */
    fun isFlick(path: GlidePath, now: Long, flickMs: Long): Boolean {
        if (!mayBeFlick(path, now, flickMs)) return false
        val duration = now - path.times[0]
        if (duration <= END_MS) return true
        // Where the finger was a moment before it was lifted.
        val then = now - END_MS
        var i = path.size - 1
        while (i > 0 && path.times[i] > then) i--
        var x = path.xs[i]
        var y = path.ys[i]
        if (i < path.size - 1 && then > path.times[i]) {
            val f = (then - path.times[i]).toFloat() / (path.times[i + 1] - path.times[i])
            x += (path.xs[i + 1] - x) * f
            y += (path.ys[i + 1] - y) * f
        }
        val endSpeed = hypot(path.xs[path.size - 1] - x, path.ys[path.size - 1] - y) / END_MS
        return endSpeed > path.reach / duration * FULL_SWING
    }

    /** Whether the finger is on a key of the bottom row or delete on purpose, not just past the letter next to it. */
    fun isWellInside(cell: Box, x: Float, y: Float): Boolean {
        val dx = minOf(cell.width, cell.height) * 0.2f
        return x > cell.left + dx && x < cell.right - dx && y > cell.top + cell.height * 0.35f
    }

    private const val FLAT = 0.35f
    private const val TURN = 0.6f
    private const val NEXT_KEY = 0.8f
    private const val STRAIGHT = 0.9f
    private const val END_MS = 40L
    private const val FULL_SWING = 0.55f
}

/** A word written by sliding, as it now stands before the cursor, with the other words it may have been. */
data class GlidedWord(
    val lead: String,
    val word: String,
    val trail: String,
    val choices: List<String>,
    /** The words that were deleted or replaced here before this one. */
    val instead: List<String> = emptyList(),
    /** Its line, which shows how the user swipes. */
    val path: GlidePath? = null
) {
    val written get() = lead + word + trail

    /** What else it may have been, best first. */
    val others get() = choices.filter { it != word }

    companion object {
        /** The space to put before a new word that follows [before]. */
        fun leadAfter(before: CharSequence): String {
            val last = before.lastOrNull() ?: return ""
            if (last.isWhitespace() || last in OPENING) return ""
            // A quote opens after a space and closes after a word.
            if (last in QUOTES) return if (before.length < 2 || before[before.length - 2].isWhitespace()) "" else " "
            return " "
        }

        private const val OPENING = "([{<¿¡“‘«/\\@#_-'’"
        private const val QUOTES = "\"”»"
    }
}
