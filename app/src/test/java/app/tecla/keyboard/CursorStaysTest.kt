package app.tecla.keyboard

import android.app.Activity
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText
import androidx.preference.PreferenceManager
import app.tecla.keyboard.model.EditCommand
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/** Moving the cursor with the space bar never leaves the text field, however fast. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [26, 34])
class CursorStaysTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val service = Robolectric.buildService(TeclaImeService::class.java).create().get()
    private lateinit var field: EditText

    /** Arrow keys the field did not use: the app would scroll or move to another field. */
    private val escaped = mutableListOf<Int>()
    private val arrows = mutableListOf<Int>()

    /** What the app still has to do. As on Android, a key sent to it goes to the back of the queue once more before the field sees it. */
    private val queue = ArrayDeque<() -> Unit>()

    @Before
    fun resetSettings() {
        PreferenceManager.getDefaultSharedPreferences(service).edit().clear().commit()
    }

    private fun open(text: String, cursor: Int, type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE) {
        field = EditText(activity)
        field.inputType = type
        activity.setContentView(field)
        field.setText(text)
        field.setSelection(cursor)
        field.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        field.layout(0, 0, 400, 400)
        field.requestFocus()
        val info = EditorInfo()
        val connection = object : InputConnectionWrapper(field.onCreateInputConnection(info), false) {
            override fun sendKeyEvent(event: KeyEvent): Boolean = queue.add { queue.add { handle(event) } }
            override fun getTextBeforeCursor(n: Int, flags: Int) = inTurn { super.getTextBeforeCursor(n, flags) }
            override fun getTextAfterCursor(n: Int, flags: Int) = inTurn { super.getTextAfterCursor(n, flags) }
            override fun getSelectedText(flags: Int) = inTurn { super.getSelectedText(flags) }
        }
        ReflectionHelpers.setField(InputMethodService::class.java, service, "mStartedInputConnection", connection)
        ReflectionHelpers.setField(InputMethodService::class.java, service, "mInputEditorInfo", info)
        info.initialSelStart = cursor
        info.initialSelEnd = cursor
        service.onStartInputView(info, false)
    }

    private fun handle(event: KeyEvent) {
        val arrow = event.action == KeyEvent.ACTION_DOWN && !KeyEvent.isModifierKey(event.keyCode)
        if (arrow) arrows += event.keyCode
        val start = field.selectionStart
        val end = field.selectionEnd
        if (!field.dispatchKeyEvent(event) && arrow) escaped += event.keyCode
        if (start != field.selectionStart || end != field.selectionEnd) {
            val (newStart, newEnd) = field.selectionStart to field.selectionEnd
            Handler(Looper.getMainLooper()).post { service.onUpdateSelection(start, end, newStart, newEnd, -1, -1) }
        }
    }

    /** Runs [read] after everything the app was asked to do so far. */
    private fun <R> inTurn(read: () -> R): R {
        repeat(queue.size) { queue.removeFirst()() }
        return read()
    }

    private fun settle() {
        while (queue.isNotEmpty()) queue.removeFirst()()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
    }

    /** Slides by [steps] letters or lines, a few milliseconds apart like a fast finger. */
    private fun slide(dx: Int, dy: Int, steps: Int, selecting: Boolean = false) {
        repeat(steps) {
            service.onCursorMove(dx, dy, selecting)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(8))
        }
        settle()
    }

    @Test
    fun `swiping past any edge stays in the field`() {
        for ((dx, dy) in listOf(0 to -1, 0 to 1, -1 to 0, 1 to 0, -2 to -1, 2 to 1)) {
            open("one\ntwo\nthree", 5)
            slide(dx, dy, 30)
            assertEquals("$dx $dy", emptyList<Int>(), escaped)
            assertEquals("$dx $dy", if (dx + dy < 0) 0 else field.text.length, field.selectionStart)
        }
    }

    @Test
    fun `one big jump stays in the field too`() {
        open("one\ntwo\nthree", 5)
        slide(0, -20, 1)
        assertEquals(0, field.selectionStart)
        slide(40, 0, 1)
        assertEquals(field.text.length, field.selectionStart)
        assertEquals(emptyList<Int>(), escaped)
    }

    @Test
    fun `every step inside the text is still taken`() {
        val text = (1..20).joinToString("\n") { "line $it" }
        open(text, View.MeasureSpec.UNSPECIFIED)
        slide(0, 1, 12)
        assertEquals(12, field.text.take(field.selectionStart).count { it == '\n' })
        slide(1, 0, 3)
        assertEquals(text.indexOf("line 13") + 3, field.selectionStart)
        assertEquals(emptyList<Int>(), escaped)
    }

    @Test
    fun `an empty field is not left`() {
        open("", View.MeasureSpec.UNSPECIFIED)
        for ((dx, dy) in listOf(0 to -1, 0 to 1, -1 to 0, 1 to 0)) slide(dx, dy, 5)
        assertEquals(emptyList<Int>(), arrows)
    }

    @Test
    fun `a selection can be changed from either end, but none is started past the text`() {
        open("one two", 0)
        slide(-1, 0, 3, selecting = true)
        assertEquals(emptyList<Int>(), arrows)
        slide(1, 0, 2, selecting = true)
        assertEquals(2, arrows.size)
        arrows.clear()
        field.setSelection(0, 7)
        service.onUpdateSelection(2, 2, 0, 7, -1, -1)
        slide(1, 0, 2, selecting = true)
        slide(-1, 0, 1, selecting = true)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT), arrows)
    }

    @Test
    fun `word jumps on the edit panel stay in the field`() {
        open("one two", 7)
        repeat(6) {
            service.onEditCommand(EditCommand.WORD_LEFT, false)
        }
        settle()
        assertEquals(0, field.selectionStart)
        assertEquals(emptyList<Int>(), escaped)
    }

    @Test
    fun `terminals get every arrow, for their history`() {
        open("", 0, InputType.TYPE_NULL)
        slide(0, -1, 3)
        assertEquals(List(3) { KeyEvent.KEYCODE_DPAD_UP }, arrows)
        val terminal = InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        arrows.clear()
        open("", 0, InputType.TYPE_CLASS_TEXT or terminal)
        slide(0, -1, 3)
        assertEquals(3, arrows.size)
    }

    @Test
    fun `the old behavior can be turned back on`() {
        PreferenceManager.getDefaultSharedPreferences(service).edit().putBoolean("cursor_stays", false).commit()
        open("one", View.MeasureSpec.UNSPECIFIED)
        slide(0, -1, 2)
        assertTrue(escaped.isNotEmpty())
    }
}
