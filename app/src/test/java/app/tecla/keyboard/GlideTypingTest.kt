package app.tecla.keyboard

import android.app.Activity
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.preference.PreferenceManager
import app.tecla.keyboard.logic.DeleteOp
import app.tecla.keyboard.logic.GlidePath
import app.tecla.keyboard.logic.GlideSimulator
import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.ui.KeyboardView
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers

/** Writing words by sliding over the real keyboard, into a real text field. */
@RunWith(RobolectricTestRunner::class)
class GlideTypingTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val service = Robolectric.buildService(TeclaImeService::class.java).create().get()
    private val book = WordBook.get(service)
    private val density = activity.resources.displayMetrics.density
    private val fingers = GlideSimulator(density = density)
    private lateinit var field: EditText
    private lateinit var keyboard: KeyboardView

    private val text get() = field.text.toString()

    @Before
    fun setUp() {
        PreferenceManager.getDefaultSharedPreferences(service).edit().clear().commit()
        book.forgetAll()
        val root = service.onCreateInputView()
        activity.setContentView(root)
        val width = (411 * density).toInt()
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        root.layout(0, 0, width, root.measuredHeight)
        keyboard = (root as ViewGroup).let { (it.getChildAt(0) as ViewGroup).getChildAt(0) as KeyboardView }
    }

    private fun set(key: String, on: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(service).edit().putBoolean(key, on).commit()
    }

    private fun open(text: String = "", type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) {
        field = EditText(activity)
        field.inputType = type
        field.setText(text)
        field.setSelection(text.length)
        val info = EditorInfo()
        val connection = field.onCreateInputConnection(info)
        ReflectionHelpers.setField(InputMethodService::class.java, service, "mStartedInputConnection", connection)
        ReflectionHelpers.setField(InputMethodService::class.java, service, "mInputEditorInfo", info)
        info.initialSelStart = text.length
        info.initialSelEnd = text.length
        service.onStartInputView(info, false)
    }

    /** What Android tells the keyboard after each change. */
    private fun update() = service.onUpdateSelection(0, 0, field.selectionStart, field.selectionEnd, -1, -1)

    private fun touch(action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, x, y, 0)
        keyboard.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun draw(path: GlidePath, stepMs: Long = 12) {
        touch(MotionEvent.ACTION_DOWN, path.xs[0], path.ys[0])
        for (i in 1 until path.size) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(stepMs))
            touch(MotionEvent.ACTION_MOVE, path.xs[i], path.ys[i])
        }
        touch(MotionEvent.ACTION_UP, path.xs[path.size - 1], path.ys[path.size - 1])
        update()
    }

    private fun swipe(word: String) = draw(fingers.draw(word))

    private fun type(text: String) {
        for (c in text) service.onAction(if (c == ' ') KeyAction.Space else KeyAction.Text(c.toString()))
        update()
    }

    @Test
    fun `sliding through letters writes words with spaces and capitals`() {
        open()
        for (word in listOf("hello", "people", "this", "is", "great")) swipe(word)
        assertEquals("Hello people this is great ", text)
        type("!")
        assertEquals("Hello people this is great!", text)
        swipe("thanks")
        assertEquals("Hello people this is great! Thanks ", text)
    }

    @Test
    fun `tapped letters and swiped words mix`() {
        open("x ")
        type("i")
        swipe("think")
        type("a")
        swipe("lot")
        assertEquals("x i think a lot ", text)
        type(" ")
        assertEquals("the space was there already", "x i think a lot ", text)
        type(" ")
        assertEquals("x i think a lot  ", text)
    }

    @Test
    fun `delete removes the whole word, then letters`() {
        open("so")
        swipe("great")
        assertEquals("so great ", text)
        service.onDelete(DeleteOp.CHAR_BACK, 1)
        assertEquals("so", text)
        set("glide_delete", false)
        swipe("great")
        service.onDelete(DeleteOp.CHAR_BACK, 1)
        assertTrue(text != "so")
    }

    @Test
    fun `pulling up on space offers what else it could be`() {
        open("so ")
        swipe("great")
        val others = service.onPull()
        assertTrue(others.isNotEmpty() && "great" !in others)
        service.onPullPicked(others[1])
        update()
        assertEquals("so ${others[1]} ", text)
        assertTrue("great" in service.onPull())
        type(".")
        assertEquals("so ${others[1]}.", text)
    }

    @Test
    fun `caps lock writes capitals`() {
        open("so ")
        repeat(2) {
            service.onShiftDown()
            service.onShiftUp()
        }
        swipe("great")
        assertEquals("so GREAT ", text)
    }

    @Test
    fun `words that stay are learned, deleted ones are not`() {
        open()
        repeat(2) { swipe("keyboard") }
        swipe("people")
        service.onDelete(DeleteOp.CHAR_BACK, 1)
        service.onAction(KeyAction.Enter)
        assertEquals(mapOf("keyboard" to 2), book.learned)
    }

    @Test
    fun `corner flicks still work`() {
        open("x")
        val q = fingers.draw("qa").let { it.xs[0] to it.ys[0] }
        val flick = GlidePath().apply { for (i in 0..4) add(q.first + i * 9 * density, q.second - i * 10 * density) }
        draw(flick)
        assertEquals("x1", text)
        // Too far, but quick and straight.
        val g = fingers.draw("ga").let { it.xs[0] to it.ys[0] }
        draw(GlidePath().apply { for (i in 0..4) add(g.first + i * 14 * density, g.second - i * 15 * density) })
        assertEquals("x1-", text)
    }

    @Test
    fun `there are no words in passwords, or when it is turned off`() {
        open(type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        swipe("great")
        assertTrue(text, text.length <= 1)
        set("glide", false)
        open()
        swipe("great")
        assertTrue(text, text.length <= 1)
    }

    @Test
    fun `addresses get no spaces`() {
        open("www.", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        swipe("great")
        assertEquals("www.great", text)
    }

    @Test
    fun `lifting the finger above the keys writes nothing`() {
        open("x")
        val path = fingers.draw("great")
        path.add(200 * density, 5 * density)
        draw(path)
        assertEquals("x", text)
    }
}
