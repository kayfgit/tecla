package app.tecla.keyboard.logic

/**
 * A modifier key such as Ctrl that works both ways: tap it to use it for the next key only (tap again
 * to cancel), or hold it down while pressing other keys like on a computer.
 */
class ModifierLatch {
    private var held = false
    private var usedWhileHeld = false
    private var latched = false

    /** Whether holding works; if not, only a tap before the other key does. */
    var holdWorks = true

    val isOn: Boolean get() = (held && holdWorks) || latched

    fun onPress() {
        held = true
        usedWhileHeld = false
    }

    /** The finger lifted. [tapped] is false if the touch turned into something else, like a corner swipe. */
    fun onRelease(tapped: Boolean) {
        if (usedWhileHeld) {
            latched = false
        } else if (held && tapped) {
            latched = !latched
        }
        held = false
        usedWhileHeld = false
    }

    /** Another key is being pressed: returns whether the modifier applies to it, and uses up a tapped one. */
    fun consume(): Boolean {
        val on = isOn
        if (held) usedWhileHeld = true
        if (!held || !holdWorks) latched = false
        return on
    }

    fun reset() {
        held = false
        usedWhileHeld = false
        latched = false
    }
}
