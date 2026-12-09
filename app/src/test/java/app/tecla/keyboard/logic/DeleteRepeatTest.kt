package app.tecla.keyboard.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteRepeatTest {
    /** Deletes while delete is held for [holdMs], counting the one on touch down, with every repeat running on time. */
    private fun deletesHeldFor(holdMs: Long, timing: RepeatTiming = RepeatTiming.DEFAULT): Int {
        val repeat = DeleteRepeat(timing)
        var due = repeat.start(now = 0)
        var count = 1
        while (due <= holdMs) {
            count++
            due = repeat.next(now = due)
        }
        return count
    }

    @Test
    fun `the first repeat waits for the start delay`() {
        assertEquals(1400L, DeleteRepeat(RepeatTiming.DEFAULT).start(now = 1000))
    }

    // Same Samsung Keyboard figures as the delete key: 1.2s = 45, 2s = 110, 3s = 185 letters.
    @Test
    fun `the emoji delete button speeds up like the delete key`() {
        assertTrue(deletesHeldFor(1200) in 40..50)
        assertTrue(deletesHeldFor(2000) in 102..118)
        assertTrue(deletesHeldFor(3000) in 175..195)
    }

    @Test
    fun `it speeds up after the set number of repeats`() {
        val repeat = DeleteRepeat(RepeatTiming.DEFAULT)
        var due = repeat.start(now = 0)
        val gaps = mutableListOf<Long>()
        repeat(20) {
            val next = repeat.next(now = due)
            gaps += next - due
            due = next
        }
        assertEquals(RepeatTiming.DEFAULT.deleteIntervalMs, gaps.first())
        assertEquals(RepeatTiming.DEFAULT.deleteFastIntervalMs, gaps.last())
    }

    @Test
    fun `next steps are timed from when they were due, not when they ran`() {
        assertEquals(1033L, RepeatTiming.nextDueAt(previousDue = 1000, intervalMs = 33, now = 1010))
    }

    @Test
    fun `after a long stall it carries on from now instead of firing a burst`() {
        assertEquals(1200L, RepeatTiming.nextDueAt(previousDue = 1000, intervalMs = 33, now = 1200))
    }
}
