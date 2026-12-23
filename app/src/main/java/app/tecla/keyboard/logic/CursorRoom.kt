package app.tecla.keyboard.logic

/**
 * How far the cursor can surely move in each direction before it runs out of text. An arrow key
 * pressed at the very end of the text is not used by the field, so the app scrolls the page or
 * moves to another field instead; staying within this room keeps the cursor in the text.
 *
 * The numbers are never too big, but may be too small: lines are counted by their line breaks, as
 * the keyboard cannot see where long lines wrap. When the room runs out, look at the text again.
 */
class CursorRoom private constructor(private var left: Int, private var right: Int, private var up: Int, private var down: Int) {
    /** Takes up to [steps] steps towards [dx] (or [dy] if that is 0) and returns how many there is room for. */
    fun take(dx: Int, dy: Int, steps: Int): Int {
        val room = when {
            dx < 0 -> left
            dx > 0 -> right
            dy < 0 -> up
            else -> down
        }
        val taken = minOf(steps, room)
        if (dx != 0) {
            if (dx < 0) left -= taken else right -= taken
            // Every step sideways may have crossed a line.
            up = maxOf(0, up - taken)
            down = maxOf(0, down - taken)
        } else if (taken > 0) {
            if (dy < 0) up -= taken else down -= taken
            // Anywhere on the new line now, so what is beside the cursor is unknown.
            left = 0
            right = 0
        }
        return taken
    }

    companion object {
        /** The room around a cursor with [before] and [after] on its sides; at least [least] each way. */
        fun around(before: CharSequence, after: CharSequence, least: Int = 0): CursorRoom {
            val back = maxOf(letters(before), least)
            val on = maxOf(letters(after), least)
            // In Hebrew or Arabic the text goes on to the left.
            val mirrored = isRightToLeft(before.toString().substringAfterLast('\n') + after.toString().substringBefore('\n'))
            return CursorRoom(
                left = if (mirrored) on else back,
                right = if (mirrored) back else on,
                up = maxOf(lines(before), least),
                down = maxOf(lines(after), least)
            )
        }

        /** Emoji can be many characters but one step, so only what is surely a step of its own counts. */
        private fun letters(text: CharSequence): Int {
            val simple = text.count { it.code < 0x300 && it != '\r' }
            return if (simple == 0 && text.isNotEmpty()) 1 else simple
        }

        /** On the first (or last) line, one more step still goes to the start (or end) of the text. */
        private fun lines(text: CharSequence): Int {
            val breaks = text.count { it == '\n' }
            return if (breaks == 0 && text.isNotEmpty()) 1 else breaks
        }

        private fun isRightToLeft(line: String): Boolean {
            for (c in line) {
                when (Character.getDirectionality(c)) {
                    Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
                    Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
                }
            }
            return false
        }
    }
}
