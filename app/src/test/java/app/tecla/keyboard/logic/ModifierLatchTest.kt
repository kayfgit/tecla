package app.tecla.keyboard.logic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModifierLatchTest {
    private val ctrl = ModifierLatch()

    private fun tap() {
        ctrl.onPress()
        ctrl.onRelease(tapped = true)
    }

    @Test
    fun `a tap applies to the next key only`() {
        tap()
        assertTrue(ctrl.consume())
        assertFalse(ctrl.consume())
    }

    @Test
    fun `a second tap cancels it`() {
        tap()
        tap()
        assertFalse(ctrl.isOn)
    }

    @Test
    fun `holding applies to every key until release`() {
        ctrl.onPress()
        assertTrue(ctrl.consume())
        assertTrue(ctrl.consume())
        ctrl.onRelease(tapped = true)
        assertFalse(ctrl.isOn)
    }

    @Test
    fun `lifting it just before the other key still counts as a tap`() {
        ctrl.onPress()
        ctrl.onRelease(tapped = true)
        assertTrue(ctrl.consume())
    }

    @Test
    fun `a corner swipe does not turn it on`() {
        ctrl.onPress()
        ctrl.onRelease(tapped = false)
        assertFalse(ctrl.isOn)
    }

    @Test
    fun `with holding off, only a tap works and typing while holding leaves nothing behind`() {
        ctrl.holdWorks = false
        ctrl.onPress()
        assertFalse(ctrl.consume())
        ctrl.onRelease(tapped = true)
        assertFalse(ctrl.isOn)
        tap()
        assertTrue(ctrl.consume())
        assertFalse(ctrl.isOn)
    }
}
