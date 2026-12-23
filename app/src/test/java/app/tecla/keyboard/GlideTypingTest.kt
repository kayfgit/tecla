package app.tecla.keyboard

import android.app.Activity
import android.inputmethodservice.InputMethodService
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText
import androidx.preference.PreferenceManager
import app.tecla.keyboard.logic.DeleteOp
import app.tecla.keyboard.logic.GlidePath
import app.tecla.keyboard.logic.GlideSimulator
import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.ui.KeyboardView
import java.time.Duration
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers

/** Writing words by sliding over the real keyboard, into a real text field. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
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

    private fun open(
        text: String = "",
        type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
        private: Boolean = false
    ) {
        field = EditText(activity)
        field.inputType = type
        field.setText(text)
        field.setSelection(text.length)
        val info = EditorInfo()
        // Keys go straight to the field, as in an app.
        val connection = object : InputConnectionWrapper(field.onCreateInputConnection(info), true) {
            override fun sendKeyEvent(event: KeyEvent) = field.dispatchKeyEvent(event)
        }
        ReflectionHelpers.setField(InputMethodService::class.java, service, "mStartedInputConnection", connection)
        ReflectionHelpers.setField(InputMethodService::class.java, service, "mInputEditorInfo", info)
        if (private) info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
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

    private fun draw(path: GlidePath, stepMs: Long = 0) {
        touch(MotionEvent.ACTION_DOWN, path.xs[0], path.ys[0])
        for (i in 1 until path.size) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(if (stepMs > 0) stepMs else path.times[i] - path.times[i - 1]))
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

    private fun delete(op: DeleteOp = DeleteOp.CHAR_BACK) {
        service.onDelete(op, 1)
        shadowOf(Looper.getMainLooper()).idle()
        update()
    }

    @Test
    fun `tapping delete after a swipe only deletes a letter`() {
        open("so")
        swipe("great")
        assertEquals("so great ", text)
        delete()
        assertEquals("so great", text)
        delete()
        assertEquals("so grea", text)
    }

    @Test
    fun `deleting a word takes back one swiped word after another`() {
        open("so")
        swipe("this is great")
        for (left in listOf("so this is ", "so this ", "so ")) {
            delete(DeleteOp.WORD_BACK)
            assertEquals(left, text)
        }
    }

    /** Draws without lifting the finger, which then stays where it is for [restMs]. */
    private fun drawAndStay(path: GlidePath, restMs: Long) {
        touch(MotionEvent.ACTION_DOWN, path.xs[0], path.ys[0])
        for (i in 1 until path.size) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(path.times[i] - path.times[i - 1]))
            touch(MotionEvent.ACTION_MOVE, path.xs[i], path.ys[i])
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(restMs))
    }

    @Test
    fun `what is shown while swiping is what is written`() {
        open("so ")
        val random = Random(2)
        for (words in listOf("people", "keyboard", "hi", "together", "what time is", "I think people should leave")) {
            val path = fingers.draw(words, 0.25f, random = random, restMs = 300)
            drawAndStay(path, 90)
            val shown = keyboard.glideShown
            val before = text
            // Thumbs roll a little as they are lifted.
            val x = path.xs[path.size - 1] + 5 * density
            val y = path.ys[path.size - 1] + 8 * density
            touch(MotionEvent.ACTION_MOVE, x, y)
            touch(MotionEvent.ACTION_UP, x, y)
            update()
            assertEquals(words, "$shown ", text.removePrefix(before))
        }
    }

    @Test
    fun `each word of a phrase has its other choices`() {
        open("so ")
        drawAndStay(fingers.draw("people great", restMs = 400), 100)
        val path = fingers.draw("great")
        touch(MotionEvent.ACTION_UP, path.xs[path.size - 1], path.ys[path.size - 1])
        update()
        assertEquals("so people great ", text)
        delete(DeleteOp.WORD_BACK)
        assertTrue("${service.onPull()}", service.onPull().size > 1)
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
        repeat(7) { delete() }
        service.onAction(KeyAction.Enter)
        assertEquals(mapOf("keyboard" to 2), book.learned)
    }

    @Test
    fun `corner flicks still work`() {
        open("x")
        val q = fingers.draw("qa").let { it.xs[0] to it.ys[0] }
        val flick = GlidePath().apply { for (i in 0..4) add(q.first + i * 9 * density, q.second - i * 10 * density) }
        draw(flick, 12)
        assertEquals("x1", text)
        // Too far, but quick and straight.
        val g = fingers.draw("ga").let { it.xs[0] to it.ys[0] }
        draw(GlidePath().apply { for (i in 0..4) add(g.first + i * 14 * density, g.second - i * 15 * density) }, 12)
        assertEquals("x1-", text)
        for (ms in listOf(8L, 20L)) {
            draw(GlidePath().apply { for (i in 0..8) add(g.first + i * 14 * density, g.second - i * 14 * density) }, ms)
        }
        assertEquals("far above the row of q", "x1---", text)
    }

    @Test
    fun `a big corner swipe down over the space bar is still a corner`() {
        open("x")
        val (x, y) = fingers.draw("va").let { it.xs[0] to it.ys[0] }
        draw(GlidePath().apply { for (i in 0..6) add(x - i * 9 * density, y + i * 11 * density) }, 14)
        assertEquals("x,", text)
    }

    @Test
    fun `quick swipes that stop on a letter are words`() {
        open("so ")
        swipe("hi")
        swipe("to")
        assertEquals("so hi to ", text)
    }

    @Test
    fun `sliding over space writes a phrase without lifting the finger`() {
        open()
        swipe("hello people this is great")
        assertEquals("Hello people this is great ", text)
        type(".")
        swipe("thanks again")
        assertEquals("Hello people this is great. Thanks again ", text)
        set("glide_phrases", false)
        swipe("one more")
        assertTrue(text, text.count { it == ' ' } == 8)
    }

    @Test
    fun `resting on a letter goes on with the next word`() {
        open()
        draw(fingers.draw("hello people", restMs = 400))
        draw(fingers.draw("what time is", restMs = 400))
        assertEquals("Hello people what time is ", text)
    }

    /** The line of [parts], sliding over delete between them. */
    private fun overDelete(vararg parts: String): GlidePath {
        val path = GlidePath()
        var time = 0L
        fun go(x: Float, y: Float) {
            val (fromX, fromY) = path.xs[path.size - 1] to path.ys[path.size - 1]
            for (k in 1..8) path.add(fromX + (x - fromX) * k / 8, fromY + (y - fromY) * k / 8, time + k * 12)
            time += 96
        }
        val delete = (fingers.width - 25 * density) to fingers.draw("ma").ys[0]
        parts.forEachIndexed { n, part ->
            if (n > 0) go(delete.first, delete.second)
            if (part.isEmpty()) {
                // Off the key and back on it.
                go(delete.first - 40 * density, delete.second - 20 * density)
                return@forEachIndexed
            }
            val line = fingers.draw(part)
            if (n > 0) go(line.xs[0], line.ys[0])
            val start = time
            for (i in 0 until line.size) path.add(line.xs[i], line.ys[i], start + line.times[i])
            time = start + line.times[line.size - 1]
        }
        return path
    }

    @Test
    fun `sliding over delete takes back a word in the middle of a phrase`() {
        open("so ")
        // The word being written.
        draw(overDelete("this is great", "people"))
        assertEquals("so this is people ", text)
        // One word and then the one before it.
        draw(overDelete("this is great", "", "people"))
        assertEquals("so this is people this people ", text)
    }

    @Test
    fun `staying on delete takes back more words`() {
        open("so ")
        val path = overDelete("this is great", "")
        val back = (1 until path.size).first { path.xs[it] > fingers.width - 30 * density && path.ys[it] > path.ys[0] }
        touch(MotionEvent.ACTION_DOWN, path.xs[0], path.ys[0])
        for (i in 1..back) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(path.times[i] - path.times[i - 1]))
            touch(MotionEvent.ACTION_MOVE, path.xs[i], path.ys[i])
        }
        assertEquals("so this is ", text)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        assertEquals("so ", text)
        touch(MotionEvent.ACTION_UP, path.xs[back], path.ys[back])
        assertEquals("so ", text)
    }

    /** Swipes a sloppy "hi", deletes it with [erase], and swipes it again. */
    private fun correct(erase: (String) -> Unit) {
        book.forgetAll()
        open("so ")
        val sloppy = fingers.draw("hi", offset = 0.45f to 0f)
        draw(sloppy)
        val first = text.removePrefix("so ").trim()
        erase(first)
        assertEquals("so ", text)
        draw(sloppy)
        val second = text.removePrefix("so ").trim()
        assertTrue("$first, $second", first != second)
        assertTrue("the first can still be chosen", first in service.onPull())
        type("\n")
        assertEquals(1, book.habits.corrections()[first]?.get(second))
        open("so ")
        draw(sloppy)
        assertEquals(second, text.removePrefix("so ").trim())
        book.forgetAll()
        assertTrue(book.habits.corrections().isEmpty())
    }

    @Test
    fun `after deleting a word the same swipe gives another one, and it is remembered`() {
        correct { delete(DeleteOp.WORD_BACK) }
        correct { word -> repeat(word.length + 1) { delete() } }
    }

    @Test
    fun `how one swipes is only learned while that is on`() {
        open("so ")
        set("glide_learn", false)
        swipe("great people")
        type("\n")
        assertEquals("", book.habits.save())
        set("glide_learn", true)
        swipe("great people")
        type("\n")
        assertTrue(book.habits.save().contains("aim "))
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

    @Test
    fun `nothing is learned in private fields`() {
        open("so ", private = true)
        swipe("great people")
        delete(DeleteOp.WORD_BACK)
        swipe("people")
        type("\n")
        assertEquals("", book.habits.save())
        assertTrue(book.learned.isEmpty())
    }
}
