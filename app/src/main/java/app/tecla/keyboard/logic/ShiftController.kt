package app.tecla.keyboard.logic

enum class ShiftMode { OFF, ONCE, LOCKED }

/**
 * Shift cycles on every tap, however fast you tap: off → one capital → caps lock → off.
 * Holding shift while typing capitalizes the letters typed during the hold, then turns shift off.
 */
class ShiftController {
    var mode: ShiftMode = ShiftMode.OFF
        private set

    /**
     * When shift is on only because of auto-capitalization, whether tapping it turns it off (like the
     * iPhone) instead of moving on to caps lock.
     */
    var autoCapsTapTurnsOff = false

    private var held = false
    private var typedWhileHeld = false

    /** True while the one-shot shift was set by auto-capitalization, not by a tap. */
    private var autoCapped = false

    val isUpperCase: Boolean get() = held || mode != ShiftMode.OFF

    /** Whether shift is physically held down. */
    val isHeld: Boolean get() = held

    /**
     * Whether shift is part of a shortcut such as Ctrl+Shift+V: only if the user is holding it or
     * tapped it for the next key, not for caps lock (as on a computer) or auto-capitalization.
     */
    val appliesToShortcut: Boolean get() = held || (mode == ShiftMode.ONCE && !autoCapped)

    fun onPress() {
        mode = when (mode) {
            ShiftMode.OFF -> ShiftMode.ONCE
            ShiftMode.ONCE -> if (autoCapped && autoCapsTapTurnsOff) ShiftMode.OFF else ShiftMode.LOCKED
            ShiftMode.LOCKED -> ShiftMode.OFF
        }
        autoCapped = false
        held = true
        typedWhileHeld = false
    }

    fun onRelease() {
        held = false
        if (typedWhileHeld) mode = ShiftMode.OFF
        typedWhileHeld = false
    }

    fun onCharacterTyped() {
        if (held) {
            typedWhileHeld = true
        } else if (mode == ShiftMode.ONCE) {
            mode = ShiftMode.OFF
            autoCapped = false
        }
    }

    /**
     * Something other than a letter was typed or done (space, delete, a cursor move...): uses up a
     * shift the user tapped, but leaves auto-capitalization to [applyAutoCaps].
     */
    fun onOtherKey() {
        if (held) {
            typedWhileHeld = true
        } else if (mode == ShiftMode.ONCE && !autoCapped) {
            mode = ShiftMode.OFF
        }
    }

    /**
     * Applies the editor's auto-capitalization hint unless the user is controlling shift. The hint can
     * arrive late, after the user has already tapped shift for the next letter, so it only turns off a
     * shift it turned on itself.
     */
    fun applyAutoCaps(capitalize: Boolean) {
        if (held || mode == ShiftMode.LOCKED) return
        if (!capitalize) {
            if (autoCapped) mode = ShiftMode.OFF
            autoCapped = false
        } else if (mode == ShiftMode.OFF) {
            mode = ShiftMode.ONCE
            autoCapped = true
        }
    }

    fun reset() {
        mode = ShiftMode.OFF
        held = false
        typedWhileHeld = false
        autoCapped = false
    }
}
