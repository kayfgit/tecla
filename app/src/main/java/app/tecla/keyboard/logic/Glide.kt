package app.tecla.keyboard.logic

import kotlin.math.abs

/**
 * Tells sliding over the letters to write a word from a flick to a corner of a key. A flick is short,
 * straight and stays near its key; a word goes on to other keys.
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

    /** Whether a finished line was only a quick flick to a corner that went too far. */
    fun isFlick(path: GlidePath, durationMs: Long, keyWidth: Float) =
        durationMs < FLICK_MS && path.reach < keyWidth * FLICK_REACH && path.reach > path.length * STRAIGHT

    private const val FLAT = 0.25f
    private const val TURN = 0.6f
    private const val NEXT_KEY = 0.8f
    private const val FLICK_MS = 130L
    private const val FLICK_REACH = 2.5f
    private const val STRAIGHT = 0.93f
}

/** A word written by sliding, as it now stands before the cursor, with the other words it may have been. */
data class GlidedWord(val lead: String, val word: String, val trail: String, val choices: List<String>) {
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
