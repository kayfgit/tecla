package app.tecla.keyboard

import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.model.KeyboardPage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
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
}
