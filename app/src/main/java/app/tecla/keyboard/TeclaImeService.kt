package app.tecla.keyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.preference.PreferenceManager
import app.tecla.keyboard.logic.Accents
import app.tecla.keyboard.logic.ClipHistory
import app.tecla.keyboard.logic.CursorRoom
import app.tecla.keyboard.logic.DeleteOp
import app.tecla.keyboard.logic.EditorText
import app.tecla.keyboard.logic.GlideContext
import app.tecla.keyboard.logic.GlideDecoder
import app.tecla.keyboard.logic.GlideHabits
import app.tecla.keyboard.logic.GlideKeys
import app.tecla.keyboard.logic.GlidePath
import app.tecla.keyboard.logic.GlidedWord
import app.tecla.keyboard.logic.LineEdits
import app.tecla.keyboard.logic.ModifierLatch
import app.tecla.keyboard.logic.OwnWord
import app.tecla.keyboard.logic.PhraseDecoder
import app.tecla.keyboard.logic.PhraseWord
import app.tecla.keyboard.logic.Pull
import app.tecla.keyboard.logic.ShiftController
import app.tecla.keyboard.logic.ShiftMode
import app.tecla.keyboard.logic.TextChange
import app.tecla.keyboard.logic.TextEdits
import app.tecla.keyboard.logic.WordMemory
import app.tecla.keyboard.logic.enterKeyStyle
import app.tecla.keyboard.logic.navBarSpace
import app.tecla.keyboard.model.Accent
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.model.KeyboardPage
import app.tecla.keyboard.model.Layouts
import app.tecla.keyboard.model.SpecialKey
import app.tecla.keyboard.settings.KeyboardSettings
import app.tecla.keyboard.settings.MapSource
import app.tecla.keyboard.ui.EmojiPane
import app.tecla.keyboard.ui.KeyboardState
import app.tecla.keyboard.ui.KeyboardTheme
import app.tecla.keyboard.ui.KeyboardView
import kotlin.math.abs

class TeclaImeService :
    InputMethodService(),
    KeyboardView.Listener,
    EmojiPane.Listener {

    private var keyboardView: KeyboardView? = null
    private var emojiPane: EmojiPane? = null
    private var navFiller: View? = null
    private val shift = ShiftController()
    private var page = KeyboardPage.LETTERS

    /** The page this field opened with, which Fn goes back to. */
    private var fieldPage = KeyboardPage.LETTERS
    private var selStart = 0
    private var selEnd = 0

    /** How far the cursor can still slide, while it is sliding. */
    private var cursorRoom: CursorRoom? = null
    private var lastCursorMove = 0L
    private var pendingAccent: Accent? = null
    private val ctrl = ModifierLatch()
    private var alt = false
    private lateinit var prefs: SharedPreferences
    private var settings = KeyboardSettings.DEFAULT
    private val words by lazy { WordBook.get(this) }
    private val clips = ClipHistory(KeyboardSettings.DEFAULT.clipCount)
    private val clipboard by lazy { getSystemService(ClipboardManager::class.java) }
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { rememberClip() }

    /** Whether the last thing typed was the space added after a finished word, which punctuation removes. */
    private var autoSpaced = false

    /** The words written by the last swipes, until something else is done, and the keys they were swiped on. */
    private val glided = ArrayList<GlidedWord>()
    private var glideKeys: GlideKeys? = null
    private var rejected: Rejected? = null
    private var swipe: Swipe? = null

    // Kept in a field: SharedPreferences only holds listeners weakly.
    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> loadSettings() }

    override fun onCreate() {
        super.onCreate()
        prefs = PreferenceManager.getDefaultSharedPreferences(this)
        prefs.registerOnSharedPreferenceChangeListener(settingsListener)
        loadSettings()
        clipboard?.addPrimaryClipChangedListener(clipListener)
        rememberClip()
    }

    override fun onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(settingsListener)
        clipboard?.removePrimaryClipChangedListener(clipListener)
        words.save()
        super.onDestroy()
    }

    /** Reads the settings and applies them; called at start and whenever one changes. */
    private fun loadSettings() {
        settings = KeyboardSettings.read(MapSource(prefs.all))
        shift.autoCapsTapTurnsOff = settings.autoCapsTapTurnsOff
        ctrl.holdWorks = settings.ctrlHold
        clips.max = settings.clipCount
        words.setLanguages(if (settings.pull || settings.glide) settings.wordLanguages else emptySet())
        keyboardView?.setSettings(settings)
        emojiPane?.setSettings(settings)
        updatePaneSize()
        applyTheme()
        refreshAutoCaps()
        render()
    }

    /** The emoji pane covers exactly the keys, whose height depends on the key height setting. */
    private fun updatePaneSize() {
        val keyboard = keyboardView ?: return
        val pane = emojiPane ?: return
        val params = pane.layoutParams as? FrameLayout.LayoutParams ?: return
        if (params.height != keyboard.keysHeight || params.topMargin != keyboard.keysTop) {
            params.height = keyboard.keysHeight
            params.topMargin = keyboard.keysTop
            pane.layoutParams = params
        }
    }

    override fun onCreateInputView(): View {
        val keys = FrameLayout(this)
        val keyboard = KeyboardView(this, this)
        keyboard.setSettings(settings)
        keys.addView(keyboard, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val pane = EmojiPane(this, this)
        pane.setSettings(settings)
        val paneParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, keyboard.keysHeight).apply {
            topMargin = keyboard.keysTop
        }
        keys.addView(pane, paneParams)
        pane.visibility = View.GONE

        // From Android 15 the keyboard window is drawn behind the navigation bar: fill that area with
        // the theme background so the keys sit above the gesture bar and the switch/hide buttons.
        val filler = View(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(keys, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(filler, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            root.setOnApplyWindowInsetsListener { _, insets ->
                // systemBars covers both the gesture bar (navigationBars) and the bar with the keyboard's
                // own switch/hide buttons, which Android reports as a caption bar. While the bars are
                // hidden for a moment the visible inset is 0, so also use their size ignoring visibility.
                val bars = WindowInsets.Type.systemBars()
                val bottom = navBarSpace(insets.getInsets(bars).bottom, insets.getInsetsIgnoringVisibility(bars).bottom)
                val params = filler.layoutParams
                if (params.height != bottom) {
                    params.height = bottom
                    filler.layoutParams = params
                }
                insets
            }
        }

        keyboardView = keyboard
        emojiPane = pane
        navFiller = filler
        applyTheme()
        render()
        return root
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        fieldPage = when (info.inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME ->
                if (settings.numbersPage) KeyboardPage.NUMBERS else KeyboardPage.LETTERS
            else -> KeyboardPage.LETTERS
        }
        page = fieldPage
        if (!restarting) {
            shift.reset()
            pendingAccent = null
            ctrl.reset()
            alt = false
            showEmoji(false)
        }
        autoSpaced = false
        glided.clear()
        rejected = null
        emojiPane?.remembers = !isPrivateField(info)
        selStart = info.initialSelStart
        selEnd = info.initialSelEnd
        cursorRoom = null
        // Ask for fresh insets each time the keyboard opens, so a stale navigation bar size never sticks.
        navFiller?.requestApplyInsets()
        applyTheme()
        refreshAutoCaps()
        render()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        keyboardView?.cancelAll()
        emojiPane?.stopRepeats()
        settleGlided()
        words.save()
        super.onFinishInputView(finishingInput)
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        selStart = newSelStart
        selEnd = newSelEnd
        refreshAutoCaps()
        render()
    }

    /** Keep the app visible and touchable behind the transparent balloon strip above the keys. */
    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val view = keyboardView ?: return
        val decor = window?.window?.decorView ?: return
        // Check the container, not the keys: the keys are INVISIBLE (but still laid out) while emoji are shown.
        val root = view.parent as? View ?: return
        if (isFullscreenMode || !root.isShown) return
        val loc = IntArray(2)
        view.getLocationInWindow(loc)
        val top = loc[1] + view.keysTop
        outInsets.contentTopInsets = top
        outInsets.visibleTopInsets = top
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(0, top, decor.width, decor.height)
    }

    // ---------------------------------------------------------------- state

    private fun applyTheme() {
        val theme = KeyboardTheme.of(settings.theme, this)
        keyboardView?.setTheme(theme)
        emojiPane?.setTheme(theme)
        navFiller?.setBackgroundColor(theme.background)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) setLegacyNavigationBarColor(theme.background)
    }

    /** Before Android 15 the system draws the navigation bar under the keyboard; color it to match. */
    @Suppress("DEPRECATION")
    private fun setLegacyNavigationBarColor(color: Int) {
        window?.window?.navigationBarColor = color
    }

    private fun render() {
        val view = keyboardView ?: return
        val (word, accent) = enterKeyStyle(currentInputEditorInfo?.imeOptions ?: 0)
        val label = word?.takeIf { settings.enterLabels }
        view.setState(
            KeyboardState(
                layout = Layouts.forPage(page, settings.letterLayout, settings.corners),
                shiftMode = shift.mode,
                upperCase = shift.isUpperCase,
                enterLabel = label,
                enterAccent = accent,
                pendingAccent = pendingAccent,
                ctrl = ctrl.isOn,
                alt = alt,
                glide = canGlide(),
                clips = clips.items
            )
        )
    }

    private fun showEmoji(show: Boolean) {
        val pane = emojiPane ?: return
        if (show) pane.open() else pane.stopRepeats()
        pane.visibility = if (show) View.VISIBLE else View.GONE
        // Keep the keyboard laid out (INVISIBLE, not GONE) so the window keeps its height.
        keyboardView?.visibility = if (show) View.INVISIBLE else View.VISIBLE
        keyboardView?.cancelAll()
    }

    private fun isTextField(info: EditorInfo?): Boolean =
        info != null && (info.inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT

    private fun isProseField(info: EditorInfo?): Boolean {
        if (!isTextField(info)) return false
        return when (info!!.inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI
            -> false
            else -> true
        }
    }

    private fun isPasswordField(info: EditorInfo?): Boolean {
        val type = info?.inputType ?: return false
        val variation = type and InputType.TYPE_MASK_VARIATION
        return when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    /** Fields whose contents must leave no trace: passwords, and private browsing or chats. */
    private fun isPrivateField(info: EditorInfo?): Boolean =
        isPasswordField(info) || (info != null && info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)

    private fun refreshAutoCaps() {
        val info = currentInputEditorInfo
        val ic = currentInputConnection
        val caps = settings.autoCaps && isProseField(info) && ic != null && selStart == selEnd && ic.getCursorCapsMode(info.inputType) != 0
        shift.applyAutoCaps(caps)
    }

    /** A key other than a letter was used; see [ShiftController.onOtherKey]. */
    private fun otherKeyUsed() {
        settleGlided()
        autoSpaced = false
        shift.onOtherKey()
        render()
    }

    // ---------------------------------------------------------------- key events

    private fun sendKeyEvent(action: Int, code: Int, meta: Int) {
        val ic = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        ic.sendKeyEvent(KeyEvent(now, now, action, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags))
    }

    private fun sendKey(code: Int, meta: Int = 0) {
        sendKeyEvent(KeyEvent.ACTION_DOWN, code, meta)
        sendKeyEvent(KeyEvent.ACTION_UP, code, meta)
    }

    /** Sends a key with modifiers. Text fields only notice Shift while they see the Shift key itself held down. */
    private fun sendShortcut(code: Int, meta: Int) {
        val shifted = meta and KeyEvent.META_SHIFT_ON != 0
        if (shifted) sendKeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, SHIFT_META)
        sendKey(code, meta)
        if (shifted) sendKeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0)
    }

    /**
     * Returns the meta state for Ctrl/Alt, plus Shift if it is used with them, or 0 if neither is on.
     * Tapped modifiers are one-shot, so they are released.
     */
    private fun consumeModifiers(): Int {
        var meta = 0
        if (ctrl.consume()) meta = meta or CTRL_META
        if (alt) meta = meta or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        alt = false
        if (meta != 0 && settings.shortcutShift && shift.appliesToShortcut) meta = meta or SHIFT_META
        return meta
    }

    /** A key on a physical keyboard, with the [meta] state needed to type a symbol with it (Shift for _). */
    private data class PhysicalKey(val code: Int, val meta: Int = 0)

    private fun physicalKeyFor(text: String): PhysicalKey? {
        if (text.length != 1) return null
        val c = text[0].lowercaseChar()
        return when (c) {
            in 'a'..'z' -> PhysicalKey(KeyEvent.KEYCODE_A + (c - 'a'))
            in '0'..'9' -> PhysicalKey(KeyEvent.KEYCODE_0 + (c - '0'))
            ' ' -> PhysicalKey(KeyEvent.KEYCODE_SPACE)
            else -> KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(charArrayOf(c))
                ?.firstOrNull { it.action == KeyEvent.ACTION_DOWN && !KeyEvent.isModifierKey(it.keyCode) }
                ?.let { PhysicalKey(it.keyCode, if (it.isShiftPressed) SHIFT_META else 0) }
        }
    }

    override fun onAction(action: KeyAction) {
        when (action) {
            is KeyAction.Text -> typeText(action.text)
            is KeyAction.Dead -> pendingAccent = if (pendingAccent == action.accent) {
                // Same accent twice types the accent itself.
                currentInputConnection?.commitText(action.accent.spacing, 1)
                null
            } else {
                action.accent
            }
            is KeyAction.Special -> pressSpecial(action.key)
            is KeyAction.Edit -> onEditCommand(action.command, selecting = false)
            KeyAction.Space -> typeSpace()
            KeyAction.Enter -> enter()
            KeyAction.Alt -> alt = !alt
            KeyAction.Fn -> page = if (page == KeyboardPage.FN) fieldPage else KeyboardPage.FN
            KeyAction.Emoji -> showEmoji(true)
            KeyAction.Settings -> openSettings()
            KeyAction.SwitchKeyboard -> showPicker()
            KeyAction.Shift, KeyAction.Ctrl, KeyAction.Delete, KeyAction.Gap -> Unit
        }
        render()
    }

    private fun pressSpecial(key: SpecialKey) {
        var meta = consumeModifiers()
        // Keys that repeat (arrows) need shift held: a tapped one would only cover the first repeat.
        if (settings.shortcutShift && if (key.repeats) shift.isHeld else shift.appliesToShortcut) meta = meta or SHIFT_META
        sendShortcut(keyCodeFor(key), meta)
        otherKeyUsed()
    }

    private fun keyCodeFor(key: SpecialKey): Int = when (key) {
        SpecialKey.ESCAPE -> KeyEvent.KEYCODE_ESCAPE
        SpecialKey.TAB -> KeyEvent.KEYCODE_TAB
        SpecialKey.HOME -> KeyEvent.KEYCODE_MOVE_HOME
        SpecialKey.END -> KeyEvent.KEYCODE_MOVE_END
        SpecialKey.PAGE_UP -> KeyEvent.KEYCODE_PAGE_UP
        SpecialKey.PAGE_DOWN -> KeyEvent.KEYCODE_PAGE_DOWN
        SpecialKey.INSERT -> KeyEvent.KEYCODE_INSERT
        SpecialKey.FORWARD_DELETE -> KeyEvent.KEYCODE_FORWARD_DEL
        SpecialKey.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
        SpecialKey.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
        SpecialKey.UP -> KeyEvent.KEYCODE_DPAD_UP
        SpecialKey.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
        else -> KeyEvent.KEYCODE_F1 + (key.ordinal - SpecialKey.F1.ordinal)
    }

    private fun typeText(text: String) {
        val ic = currentInputConnection ?: return
        settleGlided()
        // Per character, so a shifted ß stays ß instead of becoming "SS".
        // Phrases from a corner are typed as they were written.
        var out = if (text.length == 1 &&
            shift.isUpperCase &&
            page == KeyboardPage.LETTERS
        ) {
            text.map { it.uppercaseChar() }.joinToString("")
        } else {
            text
        }
        val meta = consumeModifiers()
        val key = if (meta != 0) physicalKeyFor(text) else null
        if (key != null) {
            sendShortcut(key.code, meta or key.meta)
        } else {
            pendingAccent?.let { out = Accents.compose(it, out) }
            if (!out[0].isLetterOrDigit() && out[0] !in WORD_JOINERS) learnFinishedWord(ic)
            val joinsWord = autoSpaced && out in CLOSING_PUNCTUATION && ic.getTextBeforeCursor(1, 0)?.toString() == " "
            if (joinsWord) ic.deleteSurroundingText(1, 0)
            ic.commitText(out, 1)
        }
        autoSpaced = false
        pendingAccent = null
        shift.onCharacterTyped()
    }

    private fun typeSpace() {
        val ic = currentInputConnection ?: return
        val meta = consumeModifiers()
        val accent = pendingAccent
        when {
            accent != null -> ic.commitText(accent.spacing, 1)
            meta != 0 -> sendShortcut(KeyEvent.KEYCODE_SPACE, meta)
            // The space is already there: tapping it out of habit does not add another.
            autoSpaced && ic.getTextBeforeCursor(1, 0)?.toString() == " " -> Unit
            else -> {
                learnFinishedWord(ic)
                ic.commitText(" ", 1)
            }
        }
        pendingAccent = null
        otherKeyUsed()
    }

    private fun enter() {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        pendingAccent = null
        val meta = consumeModifiers()
        learnFinishedWord(ic)
        otherKeyUsed()
        if (meta != 0) {
            sendShortcut(KeyEvent.KEYCODE_ENTER, meta)
            return
        }
        val action = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        val noEnterAction = info == null || info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        when {
            !noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED ->
                ic.performEditorAction(action)
            info == null || info.inputType == InputType.TYPE_NULL -> sendKey(KeyEvent.KEYCODE_ENTER)
            else -> ic.commitText("\n", 1)
        }
    }

    override fun onShiftDown() {
        shift.onPress()
        render()
    }

    override fun onShiftUp() {
        shift.onRelease()
        render()
    }

    override fun onCtrlDown() {
        ctrl.onPress()
        render()
    }

    override fun onCtrlUp(tapped: Boolean) {
        ctrl.onRelease(tapped)
        render()
    }

    override fun onDelete(op: DeleteOp, count: Int) {
        val ic = currentInputConnection ?: return
        if (pendingAccent != null) {
            // Delete cancels a pending accent instead of deleting text.
            pendingAccent = null
            render()
            return
        }
        val meta = if (op == DeleteOp.CHAR_BACK) consumeModifiers() else 0
        if (op == DeleteOp.WORD_BACK && takeBackGlided(ic, all = false)) return
        if (op == DeleteOp.CHAR_BACK && meta == 0) giveUpGlided()
        otherKeyUsed()
        when (op) {
            DeleteOp.CHAR_BACK -> {
                repeat(count) { sendKey(KeyEvent.KEYCODE_DEL, meta) }
                return
            }
            DeleteOp.CHAR_FORWARD -> {
                repeat(count) { sendKey(KeyEvent.KEYCODE_FORWARD_DEL) }
                return
            }
            else -> Unit
        }
        if (selStart != selEnd) {
            ic.commitText("", 1)
            return
        }
        when (op) {
            DeleteOp.WORD_BACK -> deleteBefore(ic, count) { TextEdits.wordsLengthBefore(it, count) }
            DeleteOp.LINE_BACK -> deleteBefore(ic, 1) { TextEdits.lineLengthBefore(it) }
            DeleteOp.WORD_FORWARD -> {
                val after = ic.getTextAfterCursor(CONTEXT_CHARS, 0)
                if (after == null) {
                    repeat(count) { sendKey(KeyEvent.KEYCODE_FORWARD_DEL, CTRL_META) }
                } else {
                    val n = TextEdits.wordsLengthAfter(after, count)
                    if (n > 0) ic.deleteSurroundingText(0, n)
                }
            }
            else -> Unit
        }
    }

    private inline fun deleteBefore(ic: InputConnection, fallbackCount: Int, length: (CharSequence) -> Int) {
        val before = ic.getTextBeforeCursor(CONTEXT_CHARS, 0)
        if (before == null) {
            // Editors that hide their text (e.g. terminals) still understand Ctrl+Backspace.
            repeat(fallbackCount) { sendKey(KeyEvent.KEYCODE_DEL, CTRL_META) }
            return
        }
        val n = length(before)
        if (n > 0) ic.deleteSurroundingText(n, 0)
    }

    override fun onShowKeyboardPicker() = showPicker()

    private fun showPicker() {
        getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
    }

    private fun openSettings() {
        startActivity(
            Intent(this, SettingsActivity::class.java)
                .putExtra(SettingsActivity.SEARCH, settings.settingsSearch)
                // Settings that are open already come back instead of opening a second time.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
    }

    /**
     * Calls [step] once for each step of [dx] or [dy], but only while there is text to move over: a
     * field does not use an arrow key at the end of its text, so the page would scroll or lose the field.
     */
    private fun withinText(dx: Int, dy: Int, selecting: Boolean, step: () -> Unit) {
        var steps = abs(dx) + abs(dy)
        if (steps == 0) return
        if (!settings.cursorStays || isTerminal()) return repeat(steps) { step() }
        val now = SystemClock.uptimeMillis()
        if (now - lastCursorMove > ROOM_LASTS_MS) cursorRoom = null
        lastCursorMove = now
        var room = cursorRoom
        var justRead = false
        while (steps > 0) {
            if (room == null) {
                // Apps that do not tell what is in the field get every step.
                room = readCursorRoom(selecting) ?: return repeat(steps) { step() }
                justRead = true
            }
            val taken = room.take(dx, dy, steps)
            if (taken == 0 && justRead) break
            repeat(taken) { step() }
            steps -= taken
            justRead = false
            if (steps > 0) room = null
        }
        cursorRoom = room
    }

    private fun readCursorRoom(selecting: Boolean): CursorRoom? {
        val ic = currentInputConnection ?: return null
        // Android hands a key to the field one turn after the app gets it, so ask twice: the second
        // answer comes after the field has used every arrow sent so far.
        ic.getTextBeforeCursor(1, 0) ?: return null
        val before = ic.getTextBeforeCursor(ROOM_CHARS, 0) ?: return null
        val after = ic.getTextAfterCursor(ROOM_CHARS, 0) ?: return null
        val selected = if (selecting || selStart != selEnd) ic.getSelectedText(0) ?: "" else ""
        return when {
            // The cursor is somewhere, yet there is no text: this app cannot be asked.
            before.isEmpty() && after.isEmpty() && selected.isEmpty() && selStart > 0 -> null
            selected.isEmpty() -> CursorRoom.around(before, after)
            // Either end of the selection may be the one that moves.
            selecting -> CursorRoom.around("$before$selected", "$selected$after")
            // The first step only drops the selection.
            else -> CursorRoom.around("", "", least = 1)
        }
    }

    override fun onCursorMove(dx: Int, dy: Int, selecting: Boolean) {
        otherKeyUsed()
        val meta = if (selecting) SHIFT_META else 0
        val h = if (dx < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        val v = if (dy < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN
        // Text fields only extend the selection while they see Shift held down (a Shift flag on the
        // arrow key alone is ignored), so press and release a real Shift key around the arrows.
        if (selecting) sendKeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, SHIFT_META)
        withinText(dx, 0, selecting) { sendKey(h, meta) }
        withinText(0, dy, selecting) { sendKey(v, meta) }
        if (selecting) sendKeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0)
    }

    // ---------------------------------------------------------------- swipe typing

    /** What is known about the swipe being made, looked up once as it starts. */
    private class Swipe(
        val decoder: PhraseDecoder,
        /** The space the first word needs before it, and whether it starts a sentence once it has that. */
        val lead: String,
        val startsSentence: Boolean,
        /** Words just deleted here. */
        val rejected: List<String>
    ) {
        var shown: Shown? = null
    }

    /** The words last shown above the keys, and how long the line was then. */
    private class Shown(val path: GlidePath, val length: Float, val words: List<PhraseWord>)

    /** Words deleted right before the cursor, which the next swipe there probably does not mean either. */
    private class Rejected(val words: List<String>, val before: String, val at: Long)

    private fun canGlide(): Boolean {
        val info = currentInputEditorInfo
        return settings.glide && page == KeyboardPage.LETTERS && isTextField(info) && !isPasswordField(info) && !ctrl.isOn && !alt
    }

    /** Swiping is a different movement on each layout and with the phone on its side. */
    private fun glidePlace() = "${settings.letterLayout}-${resources.configuration.orientation}"

    override fun onGlideStart() {
        swipe = null
    }

    override fun onGlideMove(path: GlidePath, keys: GlideKeys): String? = decode(path, keys)
        .also { swipe?.shown = Shown(path, path.length, it) }
        .joinToString(" ") { it.choices.first() }.ifEmpty { null }

    override fun onGlide(path: GlidePath, keys: GlideKeys): Boolean {
        // What was seen is what is written: a finger often rolls a little as it is lifted.
        val shown = swipe?.shown?.takeIf { it.path === path && !path.openEnd && path.length - it.length < keys.unit * ROLL }
        val words = shown?.words?.ifEmpty { null } ?: decode(path, keys)
        write(words, keys)
        return words.isNotEmpty()
    }

    override fun onGlideBack(path: GlidePath, keys: GlideKeys) {
        val ic = currentInputConnection ?: return
        // Straight here from the space bar, or only off delete and back: it is about the word already written.
        val began = path.size > 1 && !path.isStraightFrom(0) && path.reachFrom(0) > keys.unit * LEAST_REACH
        if (path.openStart && !began) {
            swipe = null
            takeBackGlided(ic)
            return
        }
        // After a rest, going straight to delete is not part of the word.
        val rest = path.rests(settings.glideRestMs, keys.unit * PhraseDecoder.REST_RADIUS).lastOrNull()
            ?.takeIf { settings.glideRestMs > 0 && !it.atStart && path.isStraightFrom(it.index) }
        val line = if (rest == null) path else path.part(0, rest.index, path.openStart, openEnd = false)
        val words = decode(line, keys)
        val before = swipe?.rejected.orEmpty()
        write(words.dropLast(1), keys)
        words.lastOrNull()?.let { reject((if (words.size == 1) before else emptyList()) + it.choices.first()) }
    }

    /** Writes the words of a swipe at the cursor. */
    private fun write(words: List<PhraseWord>, keys: GlideKeys) {
        val swipe = swipe
        this.swipe = null
        val ic = currentInputConnection ?: return
        if (words.isEmpty() || swipe == null) return
        pendingAccent = null
        rejected = null
        val prose = isProseField(currentInputEditorInfo)
        val spaceFollows = ic.getTextAfterCursor(1, 0)?.firstOrNull()?.isWhitespace() == true
        words.forEachIndexed { i, word ->
            val trail = if (prose && settings.glideSpace && !(spaceFollows && i == words.size - 1)) " " else ""
            val lead = if (i == 0) {
                swipe.lead
            } else if (prose && !settings.glideSpace) {
                " "
            } else {
                ""
            }
            // What was deleted before comes next, as it may have been right after all.
            val instead = if (i == 0) swipe.rejected else emptyList()
            val choices = (word.choices.take(1) + instead + word.choices).distinctBy { it.lowercase() }
            val written = GlidedWord(lead, word.choices.first(), trail, choices, instead, word.path)
            ic.commitText(written.written, 1)
            glided += written
            autoSpaced = trail.isNotEmpty()
        }
        glideKeys = keys
        while (glided.size > GLIDED_KEPT) learnGlided(glided.removeAt(0))
        shift.onCharacterTyped()
        render()
    }

    private fun decode(path: GlidePath, keys: GlideKeys): List<PhraseWord> {
        val now = swipe ?: startSwipe(keys).also { swipe = it }
        return now.decoder.decode(path, GLIDE_CHOICES).mapIndexed { i, word ->
            val capital = i == 0 && (shift.isUpperCase || now.startsSentence)
            PhraseWord(
                word.choices.map {
                    when {
                        shift.mode == ShiftMode.LOCKED -> it.uppercase()
                        capital -> it.replaceFirstChar { c -> c.uppercaseChar() }
                        else -> it
                    }
                }.distinct(),
                word.path
            )
        }
    }

    private fun startSwipe(keys: GlideKeys): Swipe {
        val ic = currentInputConnection
        val before = ic?.getTextBeforeCursor(ROOM_CHARS, 0) ?: ""
        val after = ic?.getTextAfterCursor(ROOM_CHARS, 0) ?: ""
        val nearby = Pull.nearbyWords("$before $after", before.length)
        val lexicons = words.lexicons
        val own = ArrayList<OwnWord>()
        // Names and other words the lists do not have can be swiped once they are in the text.
        for (word in nearby) {
            if (WordMemory.isLearnable(word) && lexicons.none { it.rankOf(word) != null }) own += OwnWord(word, GlideDecoder.NEARBY_PRIOR)
        }
        for ((word, count) in words.learned) own += OwnWord(word, GlideDecoder.learnedPrior(count))
        val habits = if (settings.glideLearn) words.habits.also(::learnLanguagesOnce) else GlideHabits()
        val gone = rejected?.takeIf {
            SystemClock.uptimeMillis() - it.at < REJECTED_LASTS_MS &&
                before.trimEnd().endsWith(it.before) &&
                it.before.isEmpty() == before.isBlank()
        }?.words.orEmpty()
        val context = GlideContext(
            lexicons,
            GlideDecoder.languagePriors(lexicons, habits.languagePriors(words.lexiconsByLanguage), nearby),
            own,
            habits.corrections(),
            gone.mapTo(HashSet()) { it.lowercase() }
        )
        val decoder = GlideDecoder(keys, habits.aim(glidePlace()))
        val info = currentInputEditorInfo
        val lead = if (isProseField(info)) GlidedWord.leadAfter(before) else ""
        // Android only asks for a capital once there is a space after the sentence, which is yet to come.
        val sentences = settings.autoCaps && info.inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES != 0
        val startsSentence = sentences && lead.isNotEmpty() && before.last() in SENTENCE_ENDS
        return Swipe(PhraseDecoder(decoder, keys, context, settings.glideRestMs), lead, startsSentence, gone)
    }

    /** The first time, the words typed so far tell which languages the user writes. */
    private fun learnLanguagesOnce(habits: GlideHabits) {
        if (habits.knowsLanguages || !settings.learnWords) return
        val often = words.learned.entries.sortedByDescending { it.value }.take(FIRST_WORDS)
        for ((word, _) in often) habits.learnLanguage(word, words.lexiconsByLanguage)
        if (often.isNotEmpty()) words.habitsChanged()
    }

    /** The last swiped word, if it is still right before the cursor. */
    private fun standingGlided(): GlidedWord? {
        val last = glided.lastOrNull() ?: return null
        if (selStart != selEnd) return null
        val before = currentInputConnection?.getTextBeforeCursor(last.written.length, 0)?.toString()
        return last.takeIf { it.written == before }
    }

    /**
     * Deletes the last swiped word, after which the one before it is the last. The space written before it
     * goes too if [all]. Returns whether there was one.
     */
    private fun takeBackGlided(ic: InputConnection, all: Boolean = true): Boolean {
        val last = standingGlided() ?: return false
        // Not kept, so not learned either.
        glided.removeAt(glided.size - 1)
        ic.deleteSurroundingText(last.written.length - if (all) 0 else last.lead.length, 0)
        reject(last.instead + last.word)
        autoSpaced = glided.lastOrNull()?.trail?.isNotEmpty() == true
        shift.onOtherKey()
        render()
        return true
    }

    /** The last swiped word is being deleted letter by letter: it is not learned, and held back once it is all gone. */
    private fun giveUpGlided() {
        val last = standingGlided() ?: return
        glided.removeAt(glided.size - 1)
        reject(last.instead + last.word, last.written.length)
    }

    /** Holds back [words] where the cursor is now, or once the last [length] characters are gone. */
    private fun reject(words: List<String>, length: Int = 0) {
        val before = currentInputConnection?.getTextBeforeCursor(REJECTED_CHARS + length, 0)?.toString().orEmpty().dropLast(length)
        rejected = Rejected(words, before.trimEnd(), SystemClock.uptimeMillis())
    }

    private fun replaceGlided(last: GlidedWord, word: String) {
        val ic = currentInputConnection ?: return
        val new = last.copy(word = word, instead = last.instead.filter { it != word } + last.word)
        ic.beginBatchEdit()
        ic.deleteSurroundingText(last.written.length, 0)
        ic.commitText(new.written, 1)
        ic.endBatchEdit()
        glided[glided.size - 1] = new
        autoSpaced = new.trail.isNotEmpty()
        render()
    }

    /** Whatever was swiped was meant, as the user went on: remember it. */
    private fun settleGlided() {
        if (glided.isEmpty()) return
        val all = glided.toList()
        glided.clear()
        all.forEach(::learnGlided)
    }

    private fun learnGlided(last: GlidedWord) {
        if (!isLearningField()) return
        // A capital from shift says nothing about the word; lists know which words have one.
        val known = words.lexicons.firstNotNullOfOrNull { lexicon -> lexicon.rankOf(last.word)?.let { lexicon.words[it] } }
        // Without a space after it, the word is learned when something ends it, like a typed one.
        if (settings.learnWords && last.trail.isNotEmpty()) words.learn(known ?: last.word, listed = known != null)
        val (path, keys) = (last.path ?: return) to (glideKeys ?: return)
        if (!settings.glideLearn) return
        val habits = words.habits
        val corrected = last.instead.isNotEmpty()
        habits.learnAim(glidePlace(), keys, path, last.word, if (corrected) 2f else 1f)
        for (wrong in last.instead) habits.correct(wrong, last.word)
        habits.learnLanguage(last.word, words.lexiconsByLanguage)
        words.habitsChanged()
    }

    // ---------------------------------------------------------------- finishing words

    /** Remembers the word before the cursor when a space, punctuation or return ends it. */
    private fun learnFinishedWord(ic: InputConnection) {
        if (!settings.learnWords || !(settings.pull || settings.glide) || !isLearningField()) return
        val before = ic.getTextBeforeCursor(WORD_CHARS, 0) ?: return
        WordMemory.finishedWord(before)?.let { words.learn(it) }
    }

    /** Whether anything about this field may be remembered. */
    private fun isLearningField(): Boolean {
        val info = currentInputEditorInfo ?: return false
        return isProseField(info) && !isPrivateField(info) && info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0
    }

    override fun onPull(): List<String> {
        val info = currentInputEditorInfo
        if (!isTextField(info) || isPasswordField(info)) return emptyList()
        // Right after a swiped word: what else it could have been.
        standingGlided()?.let { return it.others.take(settings.pullChoices) }
        val (t, _) = editorText() ?: return emptyList()
        if (t.hasSelection) return emptyList()
        val typed = t.text.substring(TextEdits.wordAround(t.text, t.start))
        if (typed.isEmpty()) return emptyList()
        val from = maxOf(0, t.start - CONTEXT_CHARS)
        val near = t.text.substring(from, minOf(t.text.length, t.start + CONTEXT_CHARS))
        return Pull.candidates(typed, Pull.nearbyWords(near, t.start - from), words.learned, words.lexicons, settings.pullChoices)
    }

    override fun onPullPicked(word: String) {
        pendingAccent = null
        standingGlided()?.let {
            replaceGlided(it, word)
            return
        }
        val space = settings.pullSpace
        change { t ->
            val range = TextEdits.wordAround(t.text, t.start)
            val spaceFollows = t.text.getOrNull(range.last + 1)?.isWhitespace() == true
            val out = if (space && !spaceFollows) "$word " else word
            val cursor = range.first + out.length
            TextChange(range.first, range.last + 1, out, cursor, cursor)
        }
        val info = currentInputEditorInfo
        // Choosing a word says it is a real one, so it is known right away.
        if (settings.learnWords && isProseField(info) && !isPrivateField(info) && word.any { it.isLowerCase() }) {
            words.learn(word, WordMemory.MIN_COUNT)
        }
        otherKeyUsed()
        autoSpaced = space
    }

    // ---------------------------------------------------------------- edit panel

    /** The text around the cursor, with where it starts in the field; null if the app does not share it. */
    private fun editorText(): Pair<EditorText, Int>? {
        val ic = currentInputConnection ?: return null
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0) ?: return null
        val text = extracted.text?.toString() ?: return null
        val start = minOf(extracted.selectionStart, extracted.selectionEnd)
        val end = maxOf(extracted.selectionStart, extracted.selectionEnd)
        if (start < 0 || end > text.length) return null
        return EditorText(text, start, end) to extracted.startOffset
    }

    /** Makes one edit to the text in a single step, so the app can undo it as one. */
    private fun change(edit: (EditorText) -> TextChange?) {
        val ic = currentInputConnection ?: return
        val (t, offset) = editorText() ?: return
        val c = edit(t) ?: return
        ic.beginBatchEdit()
        ic.finishComposingText()
        ic.setSelection(offset + c.from, offset + c.to)
        ic.commitText(c.replacement, 1)
        ic.setSelection(offset + c.selStart, offset + c.selEnd)
        ic.endBatchEdit()
    }

    private fun jumpWord(dx: Int, code: Int, meta: Int) {
        // A word is many letters, so look at the text again before and after.
        cursorRoom = null
        withinText(dx, 0, selecting = meta and KeyEvent.META_SHIFT_ON != 0) { sendShortcut(code, meta) }
        cursorRoom = null
    }

    override fun onEditCommand(command: EditCommand, selecting: Boolean) {
        val ic = currentInputConnection ?: return
        otherKeyUsed()
        val move = if (selecting) SHIFT_META else 0
        when (command) {
            EditCommand.SELECT_ALL -> ic.performContextMenuAction(android.R.id.selectAll)
            EditCommand.GROW -> editorText()?.let { (t, offset) ->
                LineEdits.grow(t)?.let { ic.setSelection(offset + it.first, offset + it.last + 1) }
            }
            EditCommand.COPY -> if (!copyLine()) ic.performContextMenuAction(android.R.id.copy)
            EditCommand.CUT -> if (copyLine()) change(LineEdits::deleteLine) else ic.performContextMenuAction(android.R.id.cut)
            EditCommand.PASTE -> ic.performContextMenuAction(android.R.id.paste)
            EditCommand.PASTE_PLAIN -> ic.performContextMenuAction(android.R.id.pasteAsPlainText)
            // Terminals would take Ctrl+Z as "suspend the program".
            EditCommand.UNDO -> if (isEditor()) sendShortcut(KeyEvent.KEYCODE_Z, CTRL_META)
            EditCommand.REDO -> if (isEditor()) sendShortcut(KeyEvent.KEYCODE_Z, CTRL_META or SHIFT_META)
            EditCommand.CASE -> change(LineEdits::cycleCase)
            EditCommand.DELETE_LINE -> change(LineEdits::deleteLine)
            EditCommand.DUPLICATE_LINE -> change(LineEdits::duplicateLine)
            EditCommand.LINE_UP -> change(LineEdits::moveUp)
            EditCommand.LINE_DOWN -> change(LineEdits::moveDown)
            EditCommand.NEW_LINE_BELOW -> change(LineEdits::newLineBelow)
            EditCommand.WORD_LEFT -> jumpWord(-1, KeyEvent.KEYCODE_DPAD_LEFT, CTRL_META or move)
            EditCommand.WORD_RIGHT -> jumpWord(1, KeyEvent.KEYCODE_DPAD_RIGHT, CTRL_META or move)
            EditCommand.LINE_START -> sendShortcut(KeyEvent.KEYCODE_MOVE_HOME, move)
            EditCommand.LINE_END -> sendShortcut(KeyEvent.KEYCODE_MOVE_END, move)
            EditCommand.TEXT_START -> sendShortcut(KeyEvent.KEYCODE_MOVE_HOME, CTRL_META or move)
            EditCommand.TEXT_END -> sendShortcut(KeyEvent.KEYCODE_MOVE_END, CTRL_META or move)
            EditCommand.DELETE -> onDelete(DeleteOp.CHAR_BACK, 1)
            EditCommand.NONE, EditCommand.SELECT -> Unit
        }
    }

    override fun onPasteClip(index: Int) {
        val clip = clips.items.getOrNull(index) ?: return
        otherKeyUsed()
        currentInputConnection?.commitText(clip, 1)
    }

    /** Terminals use the arrows for more than the text on screen, such as going back to earlier commands. */
    private fun isTerminal(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: return true
        val noSuggestions = type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
        val visiblePassword = type and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        return type == InputType.TYPE_NULL ||
            (type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && noSuggestions && visiblePassword)
    }

    private fun isEditor() = (currentInputEditorInfo?.inputType ?: InputType.TYPE_NULL) != InputType.TYPE_NULL

    /** With nothing selected, copies the whole line. Returns whether it did. Never reads password fields. */
    private fun copyLine(): Boolean {
        if (isPasswordField(currentInputEditorInfo)) return false
        val (t, _) = editorText() ?: return false
        val line = LineEdits.lines(t)
        if (t.hasSelection || line.isEmpty()) return false
        clipboard?.setPrimaryClip(ClipData.newPlainText(null, t.text.substring(line))) ?: return false
        return true
    }

    /** Keeps the text that was just copied, unless its app marked it as sensitive (password managers do). */
    private fun rememberClip() {
        if (settings.clipCount == 0) return
        val clip = clipboard?.primaryClip
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text?.toString() else null
        when {
            // Cleared: password managers and one-time codes take their copy back like this.
            clip == null || text?.isEmpty() == true -> clips.dropLatest()
            clip.description?.extras?.getBoolean(SENSITIVE_CLIP) == true -> return
            text != null -> clips.add(text)
        }
        render()
    }

    // ---------------------------------------------------------------- emoji pane

    override fun onEmoji(emoji: String) {
        currentInputConnection?.commitText(emoji, 1)
        otherKeyUsed()
    }

    override fun onEmojiDelete() {
        sendKey(KeyEvent.KEYCODE_DEL)
    }

    override fun onEmojiClose() {
        showEmoji(false)
        render()
    }

    private companion object {
        const val SENTENCE_ENDS = ".!?…"

        /** How many words are kept to choose from after a swipe. */
        const val GLIDE_CHOICES = 6

        /** How far a line that comes back to delete has to go to be a word, in key widths. */
        const val LEAST_REACH = 1.5f

        /** How far a finger may roll while it is lifted, in key widths. */
        const val ROLL = 0.35f

        /** How many swiped words can be taken back one by one. */
        const val GLIDED_KEPT = 30

        /** How long a deleted word is held back, and how much text before it tells that the place is the same. */
        const val REJECTED_LASTS_MS = 15_000L
        const val REJECTED_CHARS = 30

        /** How many of the words typed before are looked at to tell the languages. */
        const val FIRST_WORDS = 200

        /** How much text to look at on each side of the cursor. */
        const val ROOM_CHARS = 500

        /** What was seen around the cursor is used for this long after it last moved. */
        const val ROOM_LASTS_MS = 200L

        const val CONTEXT_CHARS = 2000
        const val WORD_CHARS = 64

        /** Typed right after a finished word, these take back the space that was added. */
        const val CLOSING_PUNCTUATION = ".,;:!?)]}…"
        const val WORD_JOINERS = "'’_"

        /** ClipDescription.EXTRA_IS_SENSITIVE, which older Android versions do not have as a constant. */
        const val SENSITIVE_CLIP = "android.content.extra.IS_SENSITIVE"
        const val CTRL_META = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        const val SHIFT_META = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
    }
}
