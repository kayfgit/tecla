package app.tecla.keyboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import app.tecla.keyboard.logic.DeleteRepeat
import app.tecla.keyboard.logic.EmojiData
import app.tecla.keyboard.logic.EmojiGroup
import app.tecla.keyboard.settings.KeyboardSettings
import java.util.concurrent.FutureTask

/** Emoji picker shown in place of the keys: a scrolling grid with category tabs, ABC and delete. */
@SuppressLint("ViewConstructor")
class EmojiPane(context: Context, private val listener: Listener) : LinearLayout(context) {

    interface Listener {
        fun onEmoji(emoji: String)
        fun onEmojiDelete()
        fun onEmojiClose()
    }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private var theme = KeyboardTheme.BLACKOUT

    /**
     * Loading reads ~1,900 emoji and checks each against the font, which is slow enough to stutter
     * the first time the pane opens, so it starts on a background thread when the keyboard is created.
     * If the pane opens before it is done, [groups] waits for it.
     */
    private val groupsTask = FutureTask { loadGroups() }.also { Thread(it, "tecla-emoji").start() }
    private val groups: List<EmojiGroup> get() = groupsTask.get()
    private var settings = KeyboardSettings.DEFAULT

    /** False in private fields, where used emoji are not added to the recent ones. */
    var remembers = true
    private var recent: List<String> = loadRecent()
    private var selected = -1 // -1 = recent
    private var shown: List<String> = emptyList()
    private val tabs = mutableListOf<TextView>()
    private val handler = Handler(Looper.getMainLooper())
    private var deleteRepeat: DeleteRepeat? = null
    private var deleteRunnable = Runnable {}

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = convertView as? TextView ?: TextView(context).apply {
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f).toInt())
            }
            tv.text = shown[position]
            return tv
        }
    }

    private val grid = GridView(context).apply {
        columnWidth = dp(46f).toInt()
        numColumns = GridView.AUTO_FIT
        stretchMode = GridView.STRETCH_COLUMN_WIDTH
        isVerticalScrollBarEnabled = false
        adapter = this@EmojiPane.adapter
        setOnItemClickListener { view, _, position, _ ->
            val emoji = shown[position]
            haptic(view)
            listener.onEmoji(emoji)
            if (remembers && settings.emojiRecentsMax > 0) {
                recent = EmojiData.addRecent(recent, emoji, settings.emojiRecentsMax)
                prefs.edit { putString(KEY_RECENT, recent.joinToString(" ")) }
            }
        }
    }

    private val bar = LinearLayout(context).apply { orientation = HORIZONTAL }

    init {
        orientation = VERTICAL
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, dp(46f).toInt()))
        buildBar()
        applyTheme()
    }

    fun setTheme(newTheme: KeyboardTheme) {
        theme = newTheme
        applyTheme()
    }

    fun setSettings(newSettings: KeyboardSettings) {
        settings = newSettings
    }

    private fun loadRecent(): List<String> =
        prefs.getString(KEY_RECENT, "").orEmpty().split(' ').filter { it.isNotBlank() }.take(settings.emojiRecentsMax)

    private fun haptic(view: View) {
        if (settings.haptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /**
     * Called each time the pane opens: starts on recents if there are any. Recents are read again
     * so clearing them or keeping fewer in settings shows straight away.
     */
    fun open() {
        recent = loadRecent()
        select(if (recent.isNotEmpty()) -1 else 0)
    }

    private fun loadGroups(): List<EmojiGroup> {
        val text = context.assets.open("emoji.txt").bufferedReader().use { it.readText() }
        // Hide emoji this phone's font cannot draw (newer than the system emoji font).
        val paint = Paint()
        return EmojiData.parse(text).map { g -> g.copy(emoji = g.emoji.filter { paint.hasGlyph(it) }) }
    }

    private fun tabIcon(name: String) = GROUP_ICONS[name] ?: name.take(1)

    private fun buildBar() {
        bar.addView(barButton("ABC", 1.4f) { listener.onEmojiClose() })
        val recentTab = barButton("🕘", 1f) { select(-1) }
        tabs += recentTab
        bar.addView(recentTab)
        GROUP_ICONS.keys.forEachIndexed { i, name ->
            val tab = barButton(tabIcon(name), 1f) { select(i) }
            tabs += tab
            bar.addView(tab)
        }
        bar.addView(deleteButton())
    }

    private fun barButton(label: String, weight: Float, onClick: () -> Unit) = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (label.length > 2) 15f else 18f)
        layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, weight)
        setOnClickListener {
            haptic(it)
            onClick()
        }
    }

    /** Delete button that repeats while held, with the same timing as the keyboard's delete key. */
    @SuppressLint("ClickableViewAccessibility")
    private fun deleteButton() = barButton("⌫", 1.4f) {}.apply {
        setOnClickListener(null)
        setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    haptic(v)
                    listener.onEmojiDelete()
                    val repeat = DeleteRepeat(settings.repeatTiming)
                    deleteRepeat = repeat
                    postDeleteAt(repeat, repeat.start(SystemClock.uptimeMillis()))
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> stopRepeats()
            }
            true
        }
    }

    private fun postDeleteAt(repeat: DeleteRepeat, atMs: Long) {
        handler.removeCallbacks(deleteRunnable)
        deleteRunnable = Runnable {
            if (deleteRepeat === repeat) {
                listener.onEmojiDelete()
                postDeleteAt(repeat, repeat.next(SystemClock.uptimeMillis()))
            }
        }
        handler.postAtTime(deleteRunnable, atMs)
    }

    /**
     * Stops a held delete. The button may never see the finger lift if the keyboard is hidden or
     * the pane closes while it is held, so this is also called then; otherwise it would keep deleting.
     */
    fun stopRepeats() {
        deleteRepeat = null
        handler.removeCallbacks(deleteRunnable)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) stopRepeats()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) stopRepeats()
    }

    override fun onDetachedFromWindow() {
        stopRepeats()
        super.onDetachedFromWindow()
    }

    private fun select(index: Int) {
        selected = index
        shown = if (index < 0) recent else groups.firstOrNull { it.name == GROUP_ICONS.keys.elementAt(index) }?.emoji.orEmpty()
        adapter.notifyDataSetChanged()
        grid.setSelection(0)
        applyTheme()
    }

    private fun applyTheme() {
        setBackgroundColor(theme.background)
        bar.setBackgroundColor(theme.background)
        tabs.forEachIndexed { i, tab ->
            val active = i - 1 == selected
            tab.background = if (active) {
                GradientDrawable().apply {
                    setColor(theme.key)
                    cornerRadius = dp(8f)
                }
            } else {
                null
            }
        }
        for (i in 0 until bar.childCount) (bar.getChildAt(i) as? TextView)?.setTextColor(theme.keyText)
    }

    companion object {
        private const val PREFS = "emoji"
        private const val KEY_RECENT = "recent"

        /** Forgets the recent emoji (from the settings screen). */
        fun clearRecent(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { remove(KEY_RECENT) }
        }

        /** Tab icon for each Unicode emoji group, in display order. */
        private val GROUP_ICONS = linkedMapOf(
            "Smileys & Emotion" to "😀",
            "People & Body" to "👋",
            "Animals & Nature" to "🐻",
            "Food & Drink" to "🍔",
            "Travel & Places" to "🚗",
            "Activities" to "⚽",
            "Objects" to "💡",
            "Symbols" to "❤️",
            "Flags" to "🏁"
        )
    }
}
