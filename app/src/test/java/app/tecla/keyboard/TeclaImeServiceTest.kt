package app.tecla.keyboard

import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.preference.PreferenceManager
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.model.KeyboardPage
import app.tecla.keyboard.model.SpecialKey
import app.tecla.keyboard.settings.SettingsSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

/** What the keyboard sends to the app for each key. */
@RunWith(RobolectricTestRunner::class)
class TeclaImeServiceTest {
    private val service = Robolectric.buildService(TeclaImeService::class.java).create().get()
    private val sent = mutableListOf<String>()

    private fun open(inputType: Int) {
        val connection = object : BaseInputConnection(View(service), false) {
            override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
                sent += "'$text'"
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action != KeyEvent.ACTION_DOWN || KeyEvent.isModifierKey(event.keyCode)) return true
                sent += (if (event.isCtrlPressed) "Ctrl+" else "") + (if (event.isShiftPressed) "Shift+" else "") + event.keyCode
                return true
            }
        }
        val info = EditorInfo().apply { this.inputType = inputType }
        ReflectionHelpers.setField(InputMethodService::class.java, service, "mStartedInputConnection", connection as InputConnection)
        ReflectionHelpers.setField(InputMethodService::class.java, service, "mInputEditorInfo", info)
        service.onStartInputView(info, false)
    }

    private fun page(): KeyboardPage = ReflectionHelpers.getField(service, "page")

    private fun tapCtrl() {
        service.onCtrlDown()
        service.onCtrlUp(tapped = true)
    }

    private fun tapShift() {
        service.onShiftDown()
        service.onShiftUp()
    }

    @Test
    fun `shift is part of a ctrl shortcut`() {
        open(InputType.TYPE_NULL)
        tapCtrl()
        tapShift()
        service.onAction(KeyAction.Text("v"))
        service.onAction(KeyAction.Text("v"))
        assertEquals(listOf("Ctrl+Shift+${KeyEvent.KEYCODE_V}", "'v'"), sent)
    }

    @Test
    fun `holding ctrl and shift applies to every key until they are let go`() {
        open(InputType.TYPE_NULL)
        service.onCtrlDown()
        service.onAction(KeyAction.Text("c"))
        service.onShiftDown()
        service.onAction(KeyAction.Text("v"))
        service.onAction(KeyAction.Special(SpecialKey.LEFT))
        service.onShiftUp()
        service.onCtrlUp(tapped = true)
        service.onAction(KeyAction.Text("x"))
        val expected = listOf(
            "Ctrl+${KeyEvent.KEYCODE_C}",
            "Ctrl+Shift+${KeyEvent.KEYCODE_V}",
            "Ctrl+Shift+${KeyEvent.KEYCODE_DPAD_LEFT}",
            "'x'"
        )
        assertEquals(expected, sent)
    }

    @Test
    fun `caps lock and auto-capitalization do not add shift to a shortcut`() {
        open(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        tapCtrl()
        service.onAction(KeyAction.Text("v"))
        tapShift()
        tapShift()
        tapCtrl()
        service.onAction(KeyAction.Text("c"))
        assertEquals(listOf("Ctrl+${KeyEvent.KEYCODE_V}", "Ctrl+${KeyEvent.KEYCODE_C}"), sent)
    }

    @Test
    fun `symbols that need shift on a physical keyboard send it in shortcuts`() {
        open(InputType.TYPE_NULL)
        tapCtrl()
        service.onAction(KeyAction.Text("_"))
        assertEquals(listOf("Ctrl+Shift+${KeyEvent.KEYCODE_MINUS}"), sent)
    }

    @Test
    fun `shift works with tab and end`() {
        open(InputType.TYPE_NULL)
        tapShift()
        service.onAction(KeyAction.Special(SpecialKey.TAB))
        service.onShiftDown()
        service.onAction(KeyAction.Special(SpecialKey.END))
        service.onShiftUp()
        service.onAction(KeyAction.Special(SpecialKey.TAB))
        assertEquals(
            listOf("Shift+${KeyEvent.KEYCODE_TAB}", "Shift+${KeyEvent.KEYCODE_MOVE_END}", "${KeyEvent.KEYCODE_TAB}"),
            sent
        )
    }

    @Test
    fun `fn goes back to the page the field opened with`() {
        for ((type, home) in listOf(
            InputType.TYPE_CLASS_NUMBER to KeyboardPage.NUMBERS,
            InputType.TYPE_CLASS_TEXT to KeyboardPage.LETTERS
        )) {
            open(type)
            assertEquals(home, page())
            service.onAction(KeyAction.Fn)
            assertEquals(KeyboardPage.FN, page())
            service.onAction(KeyAction.Fn)
            assertEquals(home, page())
        }
    }

    @Test
    fun `shift stays out of shortcuts when that is turned off`() {
        PreferenceManager.getDefaultSharedPreferences(service).edit().putBoolean(SettingsSpec.SHORTCUT_SHIFT.key, false).commit()
        open(InputType.TYPE_NULL)
        tapCtrl()
        tapShift()
        service.onAction(KeyAction.Text("v"))
        assertEquals(listOf("Ctrl+${KeyEvent.KEYCODE_V}"), sent)
    }

    @Test
    fun `undo from the edit panel never reaches a terminal`() {
        open(InputType.TYPE_NULL)
        service.onEditCommand(EditCommand.UNDO, false)
        assertEquals(emptyList<String>(), sent)
        open(InputType.TYPE_CLASS_TEXT)
        service.onEditCommand(EditCommand.UNDO, false)
        assertEquals(listOf("Ctrl+${KeyEvent.KEYCODE_Z}"), sent)
    }

    @Test
    fun `the settings button opens the settings ready to search, unless that is turned off`() {
        fun opened(): Boolean {
            service.onAction(KeyAction.Settings)
            return shadowOf(service).nextStartedActivity.getBooleanExtra(SettingsActivity.SEARCH, false)
        }
        assertTrue(opened())
        PreferenceManager.getDefaultSharedPreferences(service).edit().putBoolean(SettingsSpec.SETTINGS_SEARCH.key, false).commit()
        open(InputType.TYPE_CLASS_TEXT)
        assertFalse(opened())
    }
}
