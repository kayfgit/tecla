package app.tecla.keyboard.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import app.tecla.keyboard.logic.DeleteOp
import app.tecla.keyboard.logic.GlideKeys
import app.tecla.keyboard.logic.GlidePath
import app.tecla.keyboard.model.Box
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.model.EditPanel
import app.tecla.keyboard.model.EditSlot
import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.model.KeyboardGeometry
import app.tecla.keyboard.model.Layouts
import app.tecla.keyboard.model.PanelItem
import app.tecla.keyboard.settings.KeyboardSettings
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/** Touches on the real keyboard view, and the order of the events they produce. */
@RunWith(RobolectricTestRunner::class)
class KeyboardViewTest {
    private val events = mutableListOf<String>()
    private val listener = object : KeyboardView.Listener {
        override fun onAction(action: KeyAction) {
            events += when (action) {
                is KeyAction.Text -> action.text
                is KeyAction.Special -> action.key.name
                else -> action.toString()
            }
        }

        override fun onShiftDown() = Unit
        override fun onShiftUp() = Unit
        override fun onCtrlDown() {
            events += "Ctrl down"
        }
        override fun onCtrlUp(tapped: Boolean) {
            events += if (tapped) "Ctrl up" else "Ctrl off"
        }
        override fun onDelete(op: DeleteOp, count: Int, held: Boolean) {
            events += "Delete"
        }
        override fun onShowKeyboardPicker() = Unit
        override fun onCursorMove(dx: Int, dy: Int, selecting: Boolean) = Unit
        override fun onEditCommand(command: EditCommand, selecting: Boolean) {
            events += command.name + if (selecting) " selecting" else ""
        }
        override fun onPasteClip(index: Int) {
            events += "paste $index"
        }
        override fun onPull() = pullWords
        override fun onPullPicked(word: String) {
            events += "picked $word"
        }
        override fun onGlideStart() = Unit
        override fun onGlideMove(path: GlidePath, keys: GlideKeys): String? = null
        override fun onGlide(path: GlidePath, keys: GlideKeys): Boolean {
            events += "word"
            return true
        }

        override fun onGlideBack(path: GlidePath, keys: GlideKeys) {
            events += "back"
        }
    }
    private var pullWords = listOf("best", "right", "left")
    private lateinit var view: KeyboardView
    private lateinit var geometry: KeyboardGeometry
    private val fingers = sortedMapOf<Int, Pair<Float, Float>>()
    private var density = 1f

    @Before
    fun setUp() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        density = activity.resources.displayMetrics.density
        view = KeyboardView(activity, listener)
        activity.setContentView(view)
        val width = (411 * density).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), 0)
        view.layout(0, 0, width, view.measuredHeight)
        geometry = KeyboardGeometry(Layouts.letters, width.toFloat(), view.keysTop + 8 * density, 3 * density, 54 * density)
    }

    private fun send(action: Int, finger: Int) {
        val ids = fingers.keys.toList()
        val index = ids.indexOf(finger)
        val masked = when {
            ids.size == 1 && action == MotionEvent.ACTION_POINTER_DOWN -> MotionEvent.ACTION_DOWN
            ids.size == 1 && action == MotionEvent.ACTION_POINTER_UP -> MotionEvent.ACTION_UP
            action == MotionEvent.ACTION_MOVE -> action
            else -> action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        }
        val props = ids.map { MotionEvent.PointerProperties().apply { id = it } }.toTypedArray()
        val coords = ids.map { i ->
            MotionEvent.PointerCoords().apply {
                x = fingers.getValue(i).first
                y = fingers.getValue(i).second
            }
        }.toTypedArray()
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, masked, ids.size, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun down(finger: Int, key: KeyAction) {
        val cell = geometry.keys.first { it.key.action == key }.cell
        fingers[finger] = cell.centerX to cell.centerY
        send(MotionEvent.ACTION_POINTER_DOWN, finger)
    }

    private fun swipe(finger: Int, dxDp: Float, dyDp: Float) {
        val (x, y) = fingers.getValue(finger)
        fingers[finger] = x + dxDp * density to y + dyDp * density
        send(MotionEvent.ACTION_MOVE, finger)
    }

    private fun up(finger: Int) {
        send(MotionEvent.ACTION_POINTER_UP, finger)
        fingers.remove(finger)
    }

    /** Presses [first], then [second] before letting go, and lifts the second finger first. */
    private fun overlap(first: KeyAction, second: KeyAction): List<String> {
        events.clear()
        down(0, first)
        down(1, second)
        up(1)
        up(0)
        return events.toList()
    }

    private val t = KeyAction.Text("t")
    private val h = KeyAction.Text("h")

    @Test
    fun `overlapping letters keep the order they were pressed in`() {
        assertEquals(listOf("t", "h"), overlap(t, h))
    }

    @Test
    fun `space, return and delete keep their place when the next key overlaps them`() {
        assertEquals(listOf("Space", "t"), overlap(KeyAction.Space, t))
        assertEquals(listOf("Enter", "t"), overlap(KeyAction.Enter, t))
        assertEquals(listOf("Delete", "t"), overlap(KeyAction.Delete, t))
        assertEquals(listOf("t", "Space"), overlap(t, KeyAction.Space))
    }

    @Test
    fun `ctrl is held down around the keys pressed with it`() {
        down(0, KeyAction.Ctrl)
        for (key in listOf(t, h)) {
            down(1, key)
            up(1)
        }
        swipe(0, -30f, -30f) // a finger drifting while it holds ctrl is not a swipe to Home
        up(0)
        assertEquals(listOf("Ctrl down", "t", "h", "Ctrl up"), events)
    }

    @Test
    fun `swiping ctrl to a corner uses the corner without ctrl`() {
        down(0, KeyAction.Ctrl)
        swipe(0, -30f, -30f)
        up(0)
        assertEquals(listOf("Ctrl down", "Ctrl off", "HOME"), events)
        events.clear()
        down(0, KeyAction.Ctrl)
        swipe(0, -30f, -30f)
        down(1, t)
        up(1)
        up(0)
        assertEquals(listOf("Ctrl down", "Ctrl off", "HOME", "t"), events)
    }

    private fun key(c: Char) = KeyAction.Text(c.toString())

    private fun pull(sideways: Float = 0f, back: Float = 0f): List<String> {
        events.clear()
        down(0, KeyAction.Space)
        swipe(0, 0f, -12f)
        swipe(0, 0f, -18f)
        if (sideways != 0f) swipe(0, sideways, 0f)
        if (back != 0f) swipe(0, 0f, back)
        up(0)
        return events.toList()
    }

    @Test
    fun `pulling up on space picks a word`() {
        assertEquals(listOf("picked best"), pull())
        assertEquals(listOf("picked right"), pull(sideways = 50f))
        assertEquals(listOf("picked left"), pull(sideways = -50f))
    }

    @Test
    fun `sliding back down or having no words types nothing`() {
        assertEquals(emptyList<String>(), pull(back = 30f))
        pullWords = emptyList()
        assertEquals(emptyList<String>(), pull())
    }

    @Test
    fun `a pull is finished before the next key is typed`() {
        down(0, KeyAction.Space)
        swipe(0, 0f, -30f)
        down(1, t)
        up(1)
        up(0)
        assertEquals(listOf("picked best", "t"), events)
    }

    @Test
    fun `a pull that drifts sideways like a thumb does is still a pull`() {
        down(0, KeyAction.Space)
        swipe(0, 16f, -40f)
        up(0)
        assertEquals(listOf("picked best"), events)
    }

    @Test
    fun `a small slip upwards is still a space`() {
        down(0, KeyAction.Space)
        swipe(0, 0f, -12f)
        up(0)
        assertEquals(listOf("Space"), events)
    }

    /** Taps a button on the edit panel, by where it is on the default layout. */
    private fun tapPanel(finger: Int, item: PanelItem, clips: Int = 0) {
        val bounds = Box(3 * density, view.keysTop + 4 * density, view.width - 3 * density, view.height - 6 * density)
        val cell = EditPanel(bounds, 54 * density, EditSlot.DEFAULTS, true, clips).cells.first { it.item == item }.box
        fingers[finger] = cell.centerX to cell.centerY
        send(MotionEvent.ACTION_POINTER_DOWN, finger)
        up(finger)
    }

    @Test
    fun `holding space opens the edit panel`() {
        view.setState(KeyboardState(clips = listOf("a", "b")))
        down(0, KeyAction.Space)
        swipe(0, 20f, 0f)
        for (c in listOf(EditCommand.GROW, EditCommand.COPY, EditCommand.SELECT, EditCommand.UNDO, EditCommand.DELETE)) {
            tapPanel(1, PanelItem.Command(c), clips = 2)
        }
        tapPanel(1, PanelItem.Clip(1), clips = 2)
        up(0)
        down(0, key('c'))
        up(0)
        assertEquals(listOf("GROW", "COPY selecting", "UNDO selecting", "Delete", "paste 1", "c"), events)
    }

    @Test
    fun `with the edit panel off, any second finger selects`() {
        view.setSettings(KeyboardSettings.DEFAULT.copy(editKeys = false))
        down(0, KeyAction.Space)
        swipe(0, 20f, 0f)
        down(1, key('c'))
        up(1)
        up(0)
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun `everything draws`() {
        view.setState(KeyboardState(clips = listOf("https://example.com/a/long/address", "short", " ")))
        val canvas = Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888))
        view.draw(canvas)
        down(0, KeyAction.Space)
        swipe(0, 0f, -30f)
        view.draw(canvas)
        up(0)
        down(0, KeyAction.Space)
        swipe(0, 20f, 0f)
        down(1, key('z'))
        view.draw(canvas)
    }
}
