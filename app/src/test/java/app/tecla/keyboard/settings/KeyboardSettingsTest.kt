package app.tecla.keyboard.settings

import app.tecla.keyboard.logic.CursorSpeed
import app.tecla.keyboard.logic.RepeatTiming
import app.tecla.keyboard.model.Accent
import app.tecla.keyboard.model.Corner
import app.tecla.keyboard.model.CornerCodec
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.model.Layouts
import app.tecla.keyboard.model.LetterLayout
import app.tecla.keyboard.model.SpecialKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardSettingsTest {
    private val default = KeyboardSettings.DEFAULT

    private fun read(vararg values: Pair<String, Any?>) = KeyboardSettings.read(MapSource(mapOf(*values)))

    @Test
    fun `with nothing saved, every setting keeps the keyboard as it was`() {
        assertEquals(ThemeChoice.BLACKOUT, default.theme)
        assertEquals(54, default.keyHeightDp)
        assertEquals(54, default.keyHeightLandscapeDp)
        assertEquals(1f, default.labelScale)
        assertTrue(default.keyPreview && default.cornerHints && default.enterLabels && default.haptics)
        assertTrue(default.autoCaps && default.numbersPage && default.cornerSwipes)
        assertFalse(default.autoCapsTapTurnsOff)
        assertEquals(16, default.cornerSwipeDp)
        assertTrue(default.navigationCorners)
        assertEquals(LetterLayout.QWERTY, default.letterLayout)
        assertTrue(default.keyRepeat && default.deleteRepeat)
        assertEquals(RepeatTiming.DEFAULT, default.repeatTiming)
        assertTrue(default.deleteSwipes && default.deleteSwipeRepeat)
        assertEquals(18, default.deleteSwipeDp)
        assertEquals(230L, default.wordRepeatMs)
        assertTrue(default.trackpad && default.twoFingerSelect)
        assertEquals(350L, default.trackpadLongPressMs)
        assertEquals(12, default.trackpadSlideDp)
        assertEquals(CursorSpeed.STEP_X_DP, default.cursorStepXDp)
        assertEquals(CursorSpeed.STEP_Y_DP, default.cursorStepYDp)
        assertTrue(default.fnLongPress)
        assertEquals(450L, default.fnLongPressMs)
        assertEquals(40, default.emojiRecentsMax)
    }

    @Test
    fun `saved values are used`() {
        val s = read(
            "theme" to "light",
            "key_height" to 60,
            "label_size" to 120,
            "haptics" to false,
            "shift_after_auto_caps" to "off",
            "key_repeat_rate" to 20,
            "delete_fast_rate" to 100
        )
        assertEquals(ThemeChoice.LIGHT, s.theme)
        assertEquals(60, s.keyHeightDp)
        assertEquals(1.2f, s.labelScale, 0.0001f)
        assertFalse(s.haptics)
        assertTrue(s.autoCapsTapTurnsOff)
        assertEquals(50L, s.repeatTiming.keyIntervalMs)
        assertEquals(10L, s.repeatTiming.deleteFastIntervalMs)
    }

    @Test
    fun `every keyboard layout can be picked`() {
        assertEquals(LetterLayout.entries.map { it.label }, SettingsSpec.LETTER_LAYOUT.options.map { it.label })
        for (layout in LetterLayout.entries) assertEquals(layout, read("letter_layout" to layout.name).letterLayout)
        assertEquals(LetterLayout.QWERTY, read("letter_layout" to "NOT_A_LAYOUT").letterLayout)
    }

    @Test
    fun `out-of-range numbers are clamped and unknown choices fall back to the default`() {
        val s = read("key_height" to 5000, "corner_swipe_distance" to -3, "theme" to "neon")
        assertEquals(SettingsSpec.KEY_HEIGHT.max, s.keyHeightDp)
        assertEquals(SettingsSpec.CORNER_SWIPE_DISTANCE.min, s.cornerSwipeDp)
        assertEquals(ThemeChoice.BLACKOUT, s.theme)
    }

    @Test
    fun `values of the wrong type are ignored`() {
        val s = read("key_height" to "tall", "haptics" to 1, "theme" to 3)
        assertEquals(default, s)
    }

    @Test
    fun `every setting has a unique key`() {
        val keys = SettingsSpec.all.map { it.key }
        assertEquals(keys.toSet().size, keys.size)
    }

    @Test
    fun `every slider default is in range and reachable with its step`() {
        for (s in SettingsSpec.all.filterIsInstance<Slider>()) {
            assertTrue(s.key, s.default in s.min..s.max)
            assertEquals(s.key, 0, (s.default - s.min) % s.step)
            assertEquals(s.key, 0, (s.max - s.min) % s.step)
        }
    }

    @Test
    fun `every choice default is one of its options`() {
        for (c in SettingsSpec.all.filterIsInstance<Choice>()) {
            assertTrue(c.key, c.options.any { it.value == c.default })
        }
    }

    @Test
    fun `every setting is shown on the settings screen`() {
        val shown = SettingsSpec.sections.flatMap { it.items }
        assertEquals(SettingsSpec.all.toSet(), shown.toSet())
        assertTrue(SettingsSpec.sections.all { it.items.isNotEmpty() })
    }

    @Test
    fun `repeat rates turn into intervals`() {
        assertEquals(33L, intervalForRate(30))
        assertEquals(13L, intervalForRate(75))
    }

    @Test
    fun `corners keep their defaults until changed`() {
        assertEquals(Layouts.defaultCorners, default.corners)
        val s = read("corner_q_top_right" to "text:hello there", "corner_z_top_left" to "edit:UNDO", "corner_w_top_left" to "none")
        assertEquals(KeyAction.Text("hello there"), s.corners["q"]?.get(Corner.TOP_RIGHT))
        assertEquals(KeyAction.Special(SpecialKey.ESCAPE), s.corners["q"]?.get(Corner.BOTTOM_RIGHT))
        assertEquals(KeyAction.Edit(EditCommand.UNDO), s.corners["z"]?.get(Corner.TOP_LEFT))
        assertEquals(null, s.corners["w"]?.get(Corner.TOP_LEFT))
        assertEquals(default.corners, read("corner_q_top_right" to "key:NO_SUCH_KEY", "corner_e_top_left" to 5).corners)
    }

    @Test
    fun `everything a corner can hold is saved and read back`() {
        val actions = Accent.entries.map { KeyAction.Dead(it) } + SpecialKey.entries.map { KeyAction.Special(it) } +
            CornerCodec.EDIT_COMMANDS.map { KeyAction.Edit(it) } + CornerCodec.KEYBOARD_ACTIONS.values +
            listOf("a", ":", "text:", " ", "👩‍💻", "none").map { KeyAction.Text(it) }
        for (action in actions) assertEquals(action, CornerCodec.decode(CornerCodec.encode(action)))
        assertEquals(null, CornerCodec.decode(CornerCodec.encode(null)))
    }
}
