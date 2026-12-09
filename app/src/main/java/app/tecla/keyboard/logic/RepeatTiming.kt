package app.tecla.keyboard.logic

/**
 * Hold-to-repeat timing. The defaults follow the Samsung Keyboard for delete (measured on a Galaxy
 * A36): it starts after 400ms, deletes about 30 letters a second, then speeds up to about 75 a
 * second. Letters, symbols and arrows repeat at the steady starting pace so they stay easy to stop.
 */
data class RepeatTiming(
    /** Wait before a held letter, symbol, accent mark or arrow starts repeating. */
    val keyDelayMs: Long = 400L,
    /** Time between repeats of a held letter, symbol, accent mark or arrow. */
    val keyIntervalMs: Long = 33L,
    /** Wait before a held delete starts repeating. */
    val deleteDelayMs: Long = 400L,
    val deleteIntervalMs: Long = 33L,
    val deleteFastIntervalMs: Long = 13L,
    /** Number of repeats at the starting pace before delete speeds up (about 400ms worth). */
    val deleteFastAfter: Int = 12
) {
    /** Wait before the next delete, after [repeatsSoFar] repeats. */
    fun deleteInterval(repeatsSoFar: Int): Long = if (repeatsSoFar >= deleteFastAfter) deleteFastIntervalMs else deleteIntervalMs

    companion object {
        val DEFAULT = RepeatTiming()

        /**
         * When the next step of a repeat is due: [intervalMs] after the previous one was due (not
         * after it ran), so the time each repeat takes does not pile up and slow fast repeats down.
         * After a long stall it carries on from [now] instead of firing a burst to catch up.
         */
        fun nextDueAt(previousDue: Long, intervalMs: Long, now: Long): Long {
            val due = previousDue + intervalMs
            return if (now - due > 2 * intervalMs) now else due
        }
    }
}

/**
 * When each step of a held delete is due, in [android.os.SystemClock.uptimeMillis] time. Shared by
 * the delete key and the emoji pane's delete button so they repeat the same way.
 */
class DeleteRepeat(private val timing: RepeatTiming) {
    /** Repeats so far (not counting a delete on touch down). */
    var count = 0
        private set

    private var dueAt = 0L

    /** The finger went down at [now]; returns when the first repeat is due. */
    fun start(now: Long): Long {
        count = 0
        dueAt = now + timing.deleteDelayMs
        return dueAt
    }

    /** A repeat ran at [now]; returns when the next one is due. */
    fun next(now: Long): Long {
        count++
        dueAt = RepeatTiming.nextDueAt(dueAt, timing.deleteInterval(count), now)
        return dueAt
    }
}
