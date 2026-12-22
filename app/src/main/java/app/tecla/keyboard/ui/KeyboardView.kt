package app.tecla.keyboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import app.tecla.keyboard.logic.DeleteGestureTracker
import app.tecla.keyboard.logic.DeleteOp
import app.tecla.keyboard.logic.Pull
import app.tecla.keyboard.logic.RepeatTiming
import app.tecla.keyboard.logic.ShiftMode
import app.tecla.keyboard.logic.TrackpadAccumulator
import app.tecla.keyboard.logic.cornerOf
import app.tecla.keyboard.model.Box
import app.tecla.keyboard.model.Corner
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.model.Key
import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.model.KeyStyle
import app.tecla.keyboard.model.KeyboardGeometry
import app.tecla.keyboard.model.KeyboardPage
import app.tecla.keyboard.model.PlacedKey
import app.tecla.keyboard.model.cornerLabel
import app.tecla.keyboard.model.heldAction
import app.tecla.keyboard.settings.KeyboardSettings
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Draws the keyboard and turns touches into keyboard events.
 * The top [keysTop] pixels are a transparent strip used only for key-press balloons.
 */
@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, private val listener: Listener) : View(context) {

    interface Listener {
        /** A key (or one of its corners) was activated. */
        fun onAction(action: KeyAction)
        fun onShiftDown()
        fun onShiftUp()
        fun onCtrlDown()

        /** Ctrl was let go; [tapped] is false if the touch was a corner swipe or was cancelled. */
        fun onCtrlUp(tapped: Boolean)
        fun onDelete(op: DeleteOp, count: Int)
        fun onShowKeyboardPicker()
        fun onCursorMove(dx: Int, dy: Int, selecting: Boolean)

        /** An edit key was pressed while space is held; [selecting] is whether moving extends the selection. */
        fun onEditCommand(command: EditCommand, selecting: Boolean)

        /** Space was pulled up: returns the words that could finish the current one, best first. */
        fun onPull(): List<String>

        /** One of the words from [onPull] was chosen. */
        fun onPullPicked(word: String)
    }

    private val metrics = resources.displayMetrics
    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, metrics)
    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, metrics)

    private val previewSpace = dp(64f)
    private val topPadding = dp(8f)
    private val bottomPadding = dp(6f)
    private val sidePadding = dp(3f)
    private val keyGapH = dp(6f)
    private val keyGapV = dp(11f)
    private val keyRadius = dp(5f)

    private var settings = KeyboardSettings.DEFAULT

    private val landscape get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    private val rowHeight get() = dp((if (landscape) settings.keyHeightLandscapeDp else settings.keyHeightDp).toFloat())

    /** Y offset where the keyboard background starts; everything above it is see-through. */
    val keysTop: Int get() = previewSpace.toInt()

    /** Height of the key area below [keysTop]. */
    val keysHeight: Int get() = (topPadding + ROWS * rowHeight + bottomPadding).toInt()

    private var theme = KeyboardTheme.BLACKOUT
    private var state = KeyboardState()
    private var geometry: KeyboardGeometry? = null
    private val timing get() = settings.repeatTiming

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textBounds = Rect()
    private val rect = RectF()
    private val path = Path()

    fun setTheme(newTheme: KeyboardTheme) {
        if (theme != newTheme) {
            theme = newTheme
            invalidate()
        }
    }

    /** Applies new settings. The height may change, so the caller should also resize anything sized from [keysHeight]. */
    fun setSettings(newSettings: KeyboardSettings) {
        if (settings == newSettings) return
        settings = newSettings
        geometry = null
        requestLayout()
        invalidate()
    }

    fun setState(newState: KeyboardState) {
        if (newState.layout !== state.layout) geometry = null
        state = newState
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), keysTop + keysHeight)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        geometry = null
    }

    private fun geometry(): KeyboardGeometry = geometry ?: KeyboardGeometry(
        state.layout,
        width.toFloat(),
        previewSpace + topPadding,
        sidePadding,
        rowHeight
    ).also { geometry = it }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        fillPaint.color = theme.background
        canvas.drawRect(0f, previewSpace, width.toFloat(), height.toFloat(), fillPaint)
        val cursorMode = pointers.values.any { it.mode == Mode.CURSOR }
        for (pk in geometry().keys) drawKey(canvas, pk, cursorMode)
        for (p in pointers.values) {
            val held = p.mode == Mode.PRESS || p.mode == Mode.KEY_REPEAT
            if (held && settings.keyPreview && p.key.key.style == KeyStyle.CHARACTER) drawBalloon(canvas, p)
            if (p.mode == Mode.PULL) drawPull(canvas, p)
        }
    }

    /** The corner symbols' color, fainter or stronger as set. */
    private val hintColor: Int
        get() {
            val strength = settings.hintStrength / 100f
            return if (strength <= 1f) {
                ColorUtils.setAlphaComponent(theme.hint, (Color.alpha(theme.hint) * strength).toInt())
            } else {
                ColorUtils.blendARGB(theme.hint, theme.keyText, strength - 1f)
            }
        }

    private val pullStep get() = width / 5f

    /** The words to choose from, in a strip above the keys. The best one is in the middle. */
    private fun drawPull(canvas: Canvas, p: Pointer) {
        val top = previewSpace - dp(48f)
        fillPaint.color = theme.background
        canvas.drawRect(0f, top, width.toFloat(), previewSpace, fillPaint)
        p.pullWords.forEachIndexed { i, word ->
            val cx = width / 2f + Pull.offsetOf(i) * pullStep
            val chosen = i == p.pullIndex
            rect.set(cx - pullStep / 2 + dp(2f), top + dp(4f), cx + pullStep / 2 - dp(2f), previewSpace - dp(4f))
            fillPaint.color = if (chosen) theme.accent else theme.key
            canvas.drawRoundRect(rect, keyRadius, keyRadius, fillPaint)
            drawFitted(canvas, word, rect, sp(17f), if (chosen) theme.accentText else theme.keyText)
        }
    }

    /** Draws one line of text in [box], smaller if it has to be, then cut short. */
    private fun drawFitted(canvas: Canvas, text: String, box: RectF, size: Float, color: Int) {
        val room = box.width() - dp(6f)
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = size * settings.labelScale
        // A hair smaller than an exact fit, as text widths are rounded.
        val scale = min(1f, 0.97f * room / textPaint.measureText(text)).coerceAtLeast(0.6f)
        textPaint.textSize *= scale
        val fits = textPaint.breakText(text, true, room, null)
        val shown = if (fits < text.length) text.take(max(1, fits - 1)) + "…" else text
        drawLabel(canvas, shown, box.centerX(), box.centerY(), size * scale, color)
    }

    /** What [key] does while space is held, or null if it has no edit command. */
    private fun editCommand(key: Key): EditCommand? {
        if (!settings.editKeys) return null
        if (key.action == KeyAction.Shift) return EditCommand.SELECT.takeIf { settings.twoFingerSelect }
        return key.spot?.let { settings.editCommands[it] }?.takeIf { it != EditCommand.NONE }
    }

    /** Whether pressing [key] while space is held does something: an empty copy slot does not. */
    private fun hasEditAction(key: Key): Boolean {
        val command = editCommand(key) ?: return false
        return command.clipIndex?.let { it < state.clips.size } ?: true
    }

    private fun drawEditKey(canvas: Canvas, r: RectF, command: EditCommand, pressed: Boolean) {
        val color = when {
            command == EditCommand.SELECT && selecting -> theme.accentText
            pressed -> theme.accent
            else -> theme.keyText
        }
        val clip = command.clipIndex
        if (clip == null) {
            drawFitted(canvas, command.label, r, sp(14f), color)
            return
        }
        // Recent copies: how they start, on two lines, split at a space if there is one.
        val text = state.clips.getOrNull(clip)?.trim()?.replace(LINK_START, "")?.take(CLIP_PREVIEW)?.replace(Regex("\\s+"), " ") ?: return
        val size = sp(10f)
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = size * settings.labelScale
        val room = r.width() - dp(4f)
        val fits = textPaint.breakText(text, true, room, null)
        val space = if (fits < text.length) text.lastIndexOf(' ', fits) else -1
        val first = if (space > 0) space else fits
        val second = text.drop(first).trimStart()
        val gap = if (second.isEmpty()) 0f else dp(7f)
        drawLabel(canvas, text.take(first).trimEnd(), r.centerX(), r.centerY() - gap, size, color)
        if (second.isNotEmpty()) {
            drawLabel(canvas, second.take(textPaint.breakText(second, true, room, null)), r.centerX(), r.centerY() + gap, size, color)
        }
    }

    /** A small upward mark at the top of the space bar: pull up to finish the word. */
    private fun drawPullHint(canvas: Canvas, r: RectF) {
        val y = r.top + dp(6f)
        strokePaint.color = hintColor
        canvas.drawLine(r.centerX() - dp(5f), y + dp(2f), r.centerX(), y - dp(1f), strokePaint)
        canvas.drawLine(r.centerX(), y - dp(1f), r.centerX() + dp(5f), y + dp(2f), strokePaint)
    }

    private fun keyRect(cell: Box): RectF {
        rect.set(cell.left + keyGapH / 2, cell.top + keyGapV / 2, cell.right - keyGapH / 2, cell.bottom - keyGapV / 2)
        return rect
    }

    private fun isPressed(pk: PlacedKey) = pointers.values.any { it.key === pk && it.mode != Mode.DONE }

    private fun letterCase(label: String) = if (state.upperCase && state.layout.page == KeyboardPage.LETTERS) label.uppercase() else label

    private fun drawKey(canvas: Canvas, pk: PlacedKey, cursorMode: Boolean) {
        val key = pk.key
        val pressed = isPressed(pk)
        val shiftActive = key.action == KeyAction.Shift && state.shiftMode != ShiftMode.OFF
        val accent = key.style == KeyStyle.ENTER && state.enterAccent
        val bg = when {
            accent -> if (pressed) theme.functionKey else theme.accent
            cursorMode && editCommand(key) == EditCommand.SELECT && selecting -> theme.accent
            cursorMode && key.style == KeyStyle.CHARACTER && settings.editKeys && !hasEditAction(key) -> theme.functionKey
            shiftActive && !cursorMode -> theme.keyText
            key.style == KeyStyle.CHARACTER -> theme.key
            key.style == KeyStyle.SPACE -> if (pressed && !cursorMode) theme.functionKey else theme.key
            else -> if (pressed) theme.key else theme.functionKey
        }
        val r = keyRect(pk.cell)
        fillPaint.color = theme.shadow
        r.offset(0f, dp(1f))
        canvas.drawRoundRect(r, keyRadius, keyRadius, fillPaint)
        r.offset(0f, -dp(1f))
        fillPaint.color = bg
        canvas.drawRoundRect(r, keyRadius, keyRadius, fillPaint)
        if (cursorMode) {
            if (settings.editKeys && key.action == KeyAction.Delete) drawDelete(canvas, r, theme.keyText, pressed)
            editCommand(key)?.let { drawEditKey(canvas, r, it, pressed) }
            if (settings.editKeys && key.action == KeyAction.Space) {
                val label = if (selecting) "selecting" else "moving cursor"
                drawLabel(canvas, label, r.centerX(), r.centerY(), sp(14f), if (selecting) theme.accent else hintColor)
            }
            return
        }

        val fg = if (accent) theme.accentText else theme.keyText
        val cx = r.centerX()
        val cy = r.centerY()
        when (val action = key.action) {
            KeyAction.Shift -> drawShift(canvas, cx, cy, fg)
            KeyAction.Delete -> drawDelete(canvas, r, fg, pressed)
            KeyAction.Enter -> state.enterLabel?.let { drawLabel(canvas, it, cx, cy, sp(16f), fg) } ?: drawReturn(canvas, cx, cy, fg)
            KeyAction.Ctrl -> drawLabel(canvas, key.label, cx, cy, sp(16f), if (state.ctrl) theme.accent else fg)
            KeyAction.Fn -> drawLabel(canvas, key.label, cx, cy, sp(16f), if (state.layout.page == KeyboardPage.FN) theme.accent else fg)
            is KeyAction.Text -> drawLabel(canvas, letterCase(key.label), cx, cy, sp(23f), fg)
            is KeyAction.Special -> drawLabel(canvas, key.label, cx, cy, sp(if (action.key.label.length > 3) 13f else 17f), fg)
            else -> drawLabel(canvas, key.label, cx, cy, sp(16f), fg)
        }
        if (key.action == KeyAction.Space && settings.pull && settings.cornerHints) drawPullHint(canvas, r)
        if (cornersEnabled(key)) for ((corner, cornerAction) in key.corners) drawCorner(canvas, r, key, corner, cornerAction)
    }

    /** Corners on letters and on ctrl / return can be turned off; the Fn key's corners always work. */
    private fun cornerSwipesOn(key: Key) = when {
        key.style == KeyStyle.CHARACTER -> settings.cornerSwipes
        key.action == KeyAction.Ctrl || key.action == KeyAction.Enter -> settings.navigationCorners
        else -> true
    }

    private fun cornersEnabled(key: Key) = cornerSwipesOn(key) && (key.style != KeyStyle.CHARACTER || settings.cornerHints)

    private fun isCornerActive(action: KeyAction) = when (action) {
        is KeyAction.Dead -> action.accent == state.pendingAccent
        KeyAction.Ctrl -> state.ctrl
        KeyAction.Alt -> state.alt
        else -> false
    }

    /** Small hint for a corner swipe, Unexpected Keyboard style. Active modifiers light up. */
    private fun drawCorner(canvas: Canvas, r: RectF, key: Key, corner: Corner, action: KeyAction) {
        if (action is KeyAction.Dead) {
            drawAccentHint(canvas, r, corner, action)
            return
        }
        val label = action.cornerLabel
        val word = label.length > 2
        // A word below a letter sits lower and smaller, clear of tails (q).
        val belowLetter = word && corner == Corner.BOTTOM_RIGHT && key.style == KeyStyle.CHARACTER
        val size = sp(
            if (belowLetter) {
                8.5f
            } else if (word) {
                9.5f
            } else {
                11f
            }
        )
        val color = if (isCornerActive(action)) theme.accent else hintColor
        val left = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT
        val top = corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT
        val inset = dp(4f)
        val x = if (left) r.left + inset else r.right - inset
        val y = if (top) r.top + dp(8f) else r.bottom - dp(if (belowLetter) 5.5f else 8f)
        drawLabel(canvas, label, x, y, size, color, align = if (left) Paint.Align.LEFT else Paint.Align.RIGHT)
    }

    /**
     * Accent hints are drawn as large, bold, bright marks (´ ` ^ ~ ¸ ˇ ¯ ¨) centered on their visible
     * shape, so they are easy to tell apart at arm's length.
     */
    private fun drawAccentHint(canvas: Canvas, r: RectF, corner: Corner, action: KeyAction.Dead) {
        val mark = action.accent.spacing
        textPaint.textSize = sp(20f) * settings.labelScale
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = if (isCornerActive(action)) theme.accent else theme.accentHint
        textPaint.getTextBounds(mark, 0, mark.length, textBounds)
        val left = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT
        val top = corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT
        val cx = if (left) r.left + dp(8f) else r.right - dp(8f)
        val cy = if (top) r.top + dp(8f) else r.bottom - dp(8f)
        canvas.drawText(mark, cx - textBounds.exactCenterX(), cy - textBounds.exactCenterY(), textPaint)
    }

    private fun drawLabel(
        canvas: Canvas,
        text: String,
        x: Float,
        cy: Float,
        size: Float,
        color: Int,
        bold: Boolean = false,
        align: Paint.Align = Paint.Align.CENTER
    ) {
        textPaint.textSize = size * settings.labelScale
        textPaint.color = color
        textPaint.textAlign = align
        textPaint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val fm = textPaint.fontMetrics
        canvas.drawText(text, x, cy - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private fun drawShift(canvas: Canvas, cx: Float, cy: Float, color: Int) {
        val s = dp(18f)
        val mode = state.shiftMode
        val y = if (mode == ShiftMode.LOCKED) cy - dp(2f) else cy
        path.reset()
        path.moveTo(cx, y - s / 2)
        path.lineTo(cx + s / 2, y)
        path.lineTo(cx + s / 4.5f, y)
        path.lineTo(cx + s / 4.5f, y + s / 2)
        path.lineTo(cx - s / 4.5f, y + s / 2)
        path.lineTo(cx - s / 4.5f, y)
        path.lineTo(cx - s / 2, y)
        path.close()
        val shapeColor = if (mode == ShiftMode.OFF) color else theme.background
        if (mode == ShiftMode.OFF) {
            strokePaint.color = shapeColor
            canvas.drawPath(path, strokePaint)
        } else {
            fillPaint.color = shapeColor
            canvas.drawPath(path, fillPaint)
        }
        if (mode == ShiftMode.LOCKED) {
            fillPaint.color = shapeColor
            canvas.drawRect(cx - s / 4.5f, y + s / 2 + dp(2.5f), cx + s / 4.5f, y + s / 2 + dp(4f), fillPaint)
        }
    }

    /**
     * Return arrow (↵): a line down from the top right, then left to an arrowhead. The arrowhead
     * reaches below the horizontal line, so the whole shape (not just the line) is centered on [cy].
     */
    private fun drawReturn(canvas: Canvas, cx: Float, cy: Float, color: Int) {
        val w = dp(20f)
        val h = dp(11f)
        val head = dp(5f)
        val left = cx - w / 2
        val right = cx + w / 2
        val top = cy - (h + head) / 2
        val bottom = top + h
        val oldWidth = strokePaint.strokeWidth
        strokePaint.strokeWidth = dp(2f)
        strokePaint.color = color
        path.reset()
        path.moveTo(right, top)
        path.lineTo(right, bottom)
        path.lineTo(left, bottom)
        path.moveTo(left + head, bottom - head)
        path.lineTo(left, bottom)
        path.lineTo(left + head, bottom + head)
        canvas.drawPath(path, strokePaint)
        strokePaint.strokeWidth = oldWidth
    }

    /**
     * Delete key in the Unexpected Keyboard style: a big backspace in the middle and small icons in
     * the corners showing the swipes (word back, word forward, line back, letter forward).
     */
    private fun drawDelete(canvas: Canvas, r: RectF, color: Int, pressed: Boolean) {
        val cx = r.centerX()
        val cy = r.centerY()
        val oldWidth = strokePaint.strokeWidth

        val w = min(dp(21f), r.width() * 0.4f)
        val h = w * 0.7f
        tagPath(cx, cy, w, h, pointLeft = true)
        if (pressed) {
            fillPaint.color = color
            canvas.drawPath(path, fillPaint)
        }
        strokePaint.color = color
        canvas.drawPath(path, strokePaint)
        drawCross(canvas, cx + h * 0.2f, cy, h * 0.2f, if (pressed) theme.key else color)

        // Corner icons, matching DeleteGestureTracker: backwards on the left, forwards on the right.
        strokePaint.strokeWidth = dp(1f)
        val sw = dp(12f)
        val sh = dp(9f)
        val inset = dp(4f)
        val hint = hintColor
        strokePaint.color = hint
        val topY = r.top + inset + sh / 2
        val botY = r.bottom - inset - sh / 2

        // Top-left: word back.
        val leftX = r.left + inset + sw / 2
        tagPath(leftX, topY, sw, sh, pointLeft = true)
        canvas.drawPath(path, strokePaint)
        drawLabel(canvas, "W", leftX + sh * 0.15f, topY, sp(6.5f), hint, bold = true)

        // Top-right: word forward.
        val rightX = r.right - inset - sw / 2
        tagPath(rightX, topY, sw, sh, pointLeft = false)
        canvas.drawPath(path, strokePaint)
        drawLabel(canvas, "W", rightX - sh * 0.15f, topY, sp(6.5f), hint, bold = true)

        // Bottom-right: letter forward.
        val fwdX = r.right - inset - dp(5.5f)
        tagPath(fwdX, botY, dp(11f), dp(8f), pointLeft = false)
        canvas.drawPath(path, strokePaint)
        drawCross(canvas, fwdX - dp(1.2f), botY, dp(1.6f), hint)

        // Bottom-left: back to the start of the line (|←).
        val lx = r.left + inset + dp(1f)
        canvas.drawLine(lx, botY - dp(3.5f), lx, botY + dp(3.5f), strokePaint)
        canvas.drawLine(lx + dp(1.5f), botY, lx + dp(10f), botY, strokePaint)
        canvas.drawLine(lx + dp(1.5f), botY, lx + dp(4f), botY - dp(2.5f), strokePaint)
        canvas.drawLine(lx + dp(1.5f), botY, lx + dp(4f), botY + dp(2.5f), strokePaint)
        strokePaint.strokeWidth = oldWidth
    }

    /** Builds a backspace-style tag shape (a box with one pointed end) into [path]. */
    private fun tagPath(cx: Float, cy: Float, w: Float, h: Float, pointLeft: Boolean) {
        val l = cx - w / 2
        val r = cx + w / 2
        val t = cy - h / 2
        val b = cy + h / 2
        val tip = h / 2
        path.reset()
        if (pointLeft) {
            path.moveTo(l, cy)
            path.lineTo(l + tip, t)
            path.lineTo(r, t)
            path.lineTo(r, b)
            path.lineTo(l + tip, b)
        } else {
            path.moveTo(r, cy)
            path.lineTo(r - tip, t)
            path.lineTo(l, t)
            path.lineTo(l, b)
            path.lineTo(r - tip, b)
        }
        path.close()
    }

    private fun drawCross(canvas: Canvas, cx: Float, cy: Float, d: Float, color: Int) {
        val old = strokePaint.color
        strokePaint.color = color
        canvas.drawLine(cx - d, cy - d, cx + d, cy + d, strokePaint)
        canvas.drawLine(cx - d, cy + d, cx + d, cy - d, strokePaint)
        strokePaint.color = old
    }

    /** iPhone-style magnified key above the pressed key; shows the corner character when swiping to one. */
    private fun drawBalloon(canvas: Canvas, p: Pointer) {
        val pk = p.key
        val k = RectF(keyRect(pk.cell))
        val kh = k.height()
        val extra = dp(10f)
        val headW = k.width() + 2 * extra
        var headLeft = k.centerX() - headW / 2
        headLeft = headLeft.coerceIn(dp(2f), width - dp(2f) - headW)
        val headRight = headLeft + headW
        val headBottom = k.top - kh * 0.1f
        val headTop = max(dp(2f), headBottom - kh * 1.15f)
        val neckEnd = k.top + kh * 0.35f
        val rad = keyRadius * 1.6f
        val n = (neckEnd - headBottom) / 2

        path.reset()
        path.moveTo(headLeft + rad, headTop)
        path.lineTo(headRight - rad, headTop)
        path.quadTo(headRight, headTop, headRight, headTop + rad)
        path.lineTo(headRight, headBottom)
        path.cubicTo(headRight, headBottom + n, k.right, neckEnd - n, k.right, neckEnd)
        path.lineTo(k.right, k.bottom - keyRadius)
        path.quadTo(k.right, k.bottom, k.right - keyRadius, k.bottom)
        path.lineTo(k.left + keyRadius, k.bottom)
        path.quadTo(k.left, k.bottom, k.left, k.bottom - keyRadius)
        path.lineTo(k.left, neckEnd)
        path.cubicTo(k.left, neckEnd - n, headLeft, headBottom + n, headLeft, headBottom)
        path.lineTo(headLeft, headTop + rad)
        path.quadTo(headLeft, headTop, headLeft + rad, headTop)
        path.close()

        fillPaint.color = theme.key
        canvas.drawPath(path, fillPaint)
        strokePaint.color = hintColor
        val oldWidth = strokePaint.strokeWidth
        strokePaint.strokeWidth = dp(0.75f)
        canvas.drawPath(path, strokePaint)
        strokePaint.strokeWidth = oldWidth

        val cornerAction = p.corner?.let { pk.key.corners[it] }
        val label = if (cornerAction != null) cornerAction.cornerLabel else letterCase(pk.key.label)
        val color = if (cornerAction != null) theme.accent else theme.keyText
        drawLabel(canvas, label, (headLeft + headRight) / 2, (headTop + headBottom) / 2, sp(34f), color)
    }

    // ---------------------------------------------------------------- touch

    private enum class Mode { PRESS, HELD_MODIFIER, CURSOR, EDIT_KEY, PULL, DELETE_GESTURE, DELETE_REPEAT, KEY_REPEAT, DONE }

    private inner class Pointer(val id: Int, val key: PlacedKey, val startX: Float, val startY: Float) {
        var lastX = startX
        var lastY = startY
        var mode = Mode.PRESS
        var corner: Corner? = null
        val deleteTracker = DeleteGestureTracker(dp(settings.deleteSwipeDp.toFloat()))
        val trackpad = TrackpadAccumulator(dp(settings.cursorStepXDp), dp(settings.cursorStepYDp))
        var repeatCount = 0
        var pending: Runnable? = null

        /** The words to choose from while pulling, and the chosen one (-1 = none, let go to cancel). */
        var pullWords: List<String> = emptyList()
        var pullIndex = 0
        var pullX = 0f

        /** When the pending step was due, in [SystemClock.uptimeMillis] time. */
        var dueAt = 0L
    }

    private val pointers = LinkedHashMap<Int, Pointer>()
    private val ignoredPointers = HashSet<Int>()
    private var selecting = false
    private val handler = Handler(Looper.getMainLooper())

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                pointerDown(event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until event.pointerCount) {
                pointerMove(event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> pointerUp(event.getPointerId(event.actionIndex))
            MotionEvent.ACTION_CANCEL -> cancelAll()
        }
        invalidate()
        return true
    }

    private fun pointerDown(id: Int, x: Float, y: Float) {
        // A second finger while using the space-bar trackpad uses the edit keys, or toggles text
        // selection (like iPhone) if they are off. Delete just deletes.
        val cursorMode = pointers.values.any { it.mode == Mode.CURSOR }
        val touched = geometry().keyAt(x, y)
        if (cursorMode && settings.editKeys && touched?.key?.action == KeyAction.Delete) {
            selecting = false
        } else if (cursorMode) {
            val command = touched?.let { editCommand(it.key) }
            if (command != null && command != EditCommand.SELECT) {
                editKeyDown(Pointer(id, touched, x, y), command)
                return
            }
            ignoredPointers += id
            if (settings.twoFingerSelect || command == EditCommand.SELECT) {
                selecting = !selecting
                haptic(HapticFeedbackConstants.CLOCK_TICK)
            }
            return
        }
        // Fast two-thumb typing: commit any key still held before handling the new one, so keys come out
        // in the order they were pressed, and stop a key that is repeating. (Copied, as firing a key can
        // cancel every touch.)
        for (p in pointers.values.toList()) {
            if (p.mode == Mode.PRESS && p.key.key.action == KeyAction.Ctrl) {
                if (p.corner == null) {
                    // Held down as part of a shortcut: from now on a drifting finger is not a corner swipe.
                    p.mode = Mode.HELD_MODIFIER
                } else {
                    p.mode = Mode.DONE
                    listener.onCtrlUp(tapped = false)
                    fire(p)
                }
                continue
            }
            val repeating = p.mode == Mode.KEY_REPEAT && p.key.key.style == KeyStyle.CHARACTER
            val waiting = p.mode == Mode.PRESS && commitsOnNextKey(p.key.key)
            if (!repeating && !waiting) continue
            cancelPending(p)
            p.mode = Mode.DONE
            if (waiting) fire(p)
        }
        pointers.values.firstOrNull { it.mode == Mode.PULL }?.let { finishPull(it) }
        val pk = geometry().keyAt(x, y) ?: return
        val p = Pointer(id, pk, x, y)
        pointers[id] = p
        haptic(HapticFeedbackConstants.KEYBOARD_TAP)
        when (val action = pk.key.action) {
            KeyAction.Shift -> listener.onShiftDown()
            KeyAction.Ctrl -> listener.onCtrlDown()
            KeyAction.Delete -> if (settings.deleteRepeat) schedule(p, timing.deleteDelayMs) { deleteRepeat(p) }
            KeyAction.Space -> if (settings.trackpad) {
                schedule(p, settings.trackpadLongPressMs) {
                    if (p.mode == Mode.PRESS) {
                        enterCursorMode(p)
                        haptic(HapticFeedbackConstants.LONG_PRESS)
                    }
                }
            }
            KeyAction.Fn -> if (settings.fnLongPress) {
                schedule(p, settings.fnLongPressMs) {
                    if (p.mode == Mode.PRESS && p.corner == null) {
                        p.mode = Mode.DONE
                        haptic(HapticFeedbackConstants.LONG_PRESS)
                        listener.onShowKeyboardPicker()
                    }
                }
            }
            else -> scheduleKeyRepeat(p)
        }
    }

    /** Keys that type or do something in the text; not shift, ctrl or Fn, which change what other keys do. */
    private fun commitsOnNextKey(key: Key) = when (key.action) {
        KeyAction.Space, KeyAction.Enter, KeyAction.Delete, is KeyAction.Special -> true
        else -> key.style == KeyStyle.CHARACTER
    }

    private fun pointerMove(id: Int, x: Float, y: Float) {
        val p = pointers[id] ?: return
        when (p.mode) {
            Mode.PRESS -> when (p.key.key.action) {
                KeyAction.Space -> {
                    val up = p.startY - y
                    val sideways = abs(x - p.startX)
                    if (settings.pull && up > dp(PULL_START_DP) && up > sideways) {
                        // Mostly up (thumbs swipe in an arc): no longer a long press or a slide.
                        cancelPending(p)
                        if (up > dp(settings.pullDp.toFloat())) startPull(p)
                    } else if (settings.trackpad && sideways > dp(settings.trackpadSlideDp.toFloat())) {
                        cancelPending(p)
                        enterCursorMode(p)
                    }
                }
                KeyAction.Delete -> if (settings.deleteSwipes && p.deleteTracker.update(x - p.startX, y - p.startY)) {
                    // Swipe chosen: delete once now, then repeat like a held key while the finger stays out.
                    cancelPending(p)
                    p.mode = Mode.DELETE_GESTURE
                    p.deleteTracker.op?.let { performDelete(it, 1) }
                    if (settings.deleteSwipeRepeat && p.deleteTracker.repeats) schedule(p, timing.deleteDelayMs) { swipeRepeat(p) }
                }
                else -> if (p.key.key.corners.isNotEmpty() && cornerSwipesOn(p.key.key)) {
                    val threshold = dp(settings.cornerSwipeDp.toFloat())
                    val corner = cornerOf(x - p.startX, y - p.startY, threshold)?.takeIf { it in p.key.key.corners }
                    if (corner != p.corner) {
                        p.corner = corner
                        // Holding still on a new corner (or back on the key) restarts the repeat wait.
                        if (p.key.key.style == KeyStyle.CHARACTER) scheduleKeyRepeat(p)
                    }
                }
            }
            Mode.CURSOR -> {
                val steps = p.trackpad.move(x - p.lastX, y - p.lastY)
                if (!steps.isZero) listener.onCursorMove(steps.x, steps.y, selecting)
            }
            Mode.DELETE_GESTURE -> p.deleteTracker.update(x - p.startX, y - p.startY)
            Mode.PULL -> {
                val back = p.startY - y < dp(settings.pullDp / 2f)
                val index = if (back) -1 else Pull.pick(x - p.pullX, pullStep * PULL_TRAVEL, p.pullWords.size)
                if (index != p.pullIndex) {
                    p.pullIndex = index
                    haptic(HapticFeedbackConstants.CLOCK_TICK)
                }
            }
            else -> Unit
        }
        p.lastX = x
        p.lastY = y
    }

    private fun pointerUp(id: Int) {
        if (ignoredPointers.remove(id)) return
        val p = pointers.remove(id) ?: return
        cancelPending(p)
        if (p.key.key.action == KeyAction.Ctrl && p.mode != Mode.DONE) {
            listener.onCtrlUp(tapped = p.mode == Mode.HELD_MODIFIER || p.corner == null)
        }
        when (p.mode) {
            Mode.PRESS -> fire(p)
            Mode.PULL -> finishPull(p)
            Mode.CURSOR -> if (pointers.values.none { it.mode == Mode.CURSOR }) selecting = false
            else -> Unit
        }
        if (p.key.key.action == KeyAction.Shift) listener.onShiftUp()
    }

    /** Releases every touch without firing keys, e.g. when the keyboard is hidden. */
    fun cancelAll() {
        for (p in pointers.values) {
            cancelPending(p)
            if (p.key.key.action == KeyAction.Shift) listener.onShiftUp()
            if (p.key.key.action == KeyAction.Ctrl) listener.onCtrlUp(tapped = false)
        }
        pointers.clear()
        ignoredPointers.clear()
        selecting = false
        invalidate()
    }

    private fun fire(p: Pointer) {
        val action = p.corner?.let { p.key.key.corners[it] } ?: p.key.key.action
        when (action) {
            KeyAction.Shift, KeyAction.Ctrl -> Unit
            KeyAction.Delete -> listener.onDelete(DeleteOp.CHAR_BACK, 1)
            else -> listener.onAction(action)
        }
    }

    private fun startPull(p: Pointer) {
        p.pullWords = listener.onPull().take(settings.pullChoices)
        p.pullX = p.lastX
        p.mode = if (p.pullWords.isEmpty()) Mode.DONE else Mode.PULL
        haptic(HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun finishPull(p: Pointer) {
        p.mode = Mode.DONE
        p.pullWords.getOrNull(p.pullIndex)?.let { listener.onPullPicked(it) }
    }

    /** Edit keys act on touch down, and undo, redo and moving things repeat while held. */
    private fun editKeyDown(p: Pointer, command: EditCommand) {
        p.mode = Mode.EDIT_KEY
        pointers[p.id] = p
        haptic(HapticFeedbackConstants.KEYBOARD_TAP)
        listener.onEditCommand(command, selecting)
        when (command) {
            // Moving on after these extends the new selection.
            EditCommand.GROW, EditCommand.SELECT_ALL -> selecting = true
            EditCommand.WORD_LEFT, EditCommand.WORD_RIGHT, EditCommand.LINE_START, EditCommand.LINE_END -> Unit
            EditCommand.TEXT_START, EditCommand.TEXT_END -> Unit
            else -> selecting = false
        }
        if (command.repeats && settings.keyRepeat) schedule(p, timing.keyDelayMs) { editKeyRepeat(p, command) }
    }

    private fun editKeyRepeat(p: Pointer, command: EditCommand) {
        listener.onEditCommand(command, selecting)
        scheduleNext(p, EDIT_REPEAT_INTERVAL_MS) { editKeyRepeat(p, command) }
    }

    private fun performDelete(op: DeleteOp, count: Int) {
        if (count <= 0) return
        listener.onDelete(op, count)
        haptic(HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun enterCursorMode(p: Pointer) {
        p.mode = Mode.CURSOR
        p.trackpad.reset()
        invalidate()
    }

    /** Holding delete repeats letters, speeding up the longer it is held (like the Samsung keyboard). */
    private fun deleteRepeat(p: Pointer) {
        if (p.mode != Mode.PRESS && p.mode != Mode.DELETE_REPEAT) return
        p.mode = Mode.DELETE_REPEAT
        p.repeatCount++
        listener.onDelete(DeleteOp.CHAR_BACK, 1)
        scheduleNext(p, timing.deleteInterval(p.repeatCount)) { deleteRepeat(p) }
    }

    /** A held delete swipe repeats: letters forward speed up like holding delete, words at a steady pace. */
    private fun swipeRepeat(p: Pointer) {
        val op = p.deleteTracker.op ?: return
        if (p.deleteTracker.engaged) {
            performDelete(op, 1)
            p.repeatCount++
        }
        val interval = if (op == DeleteOp.CHAR_FORWARD) timing.deleteInterval(p.repeatCount) else settings.wordRepeatMs
        scheduleNext(p, interval) { swipeRepeat(p) }
    }

    /** Starts the hold-to-repeat wait for whatever the finger is on now (the key or one of its corners). */
    private fun scheduleKeyRepeat(p: Pointer) {
        val held = p.key.key.heldAction(p.corner)?.takeIf { settings.keyRepeat }
        if (held == null) {
            cancelPending(p)
        } else {
            schedule(p, timing.keyDelayMs) { keyRepeat(p, held) }
        }
    }

    /** Letters, symbols, accent marks, arrows and forward delete repeat while held. */
    private fun keyRepeat(p: Pointer, action: KeyAction) {
        if (p.mode != Mode.PRESS && p.mode != Mode.KEY_REPEAT) return
        p.mode = Mode.KEY_REPEAT
        listener.onAction(action)
        scheduleNext(p, timing.keyIntervalMs) { keyRepeat(p, action) }
    }

    private fun schedule(p: Pointer, delayMs: Long, block: () -> Unit) = scheduleAt(p, SystemClock.uptimeMillis() + delayMs, block)

    /** Schedules the next step of a repeat; see [RepeatTiming.nextDueAt]. */
    private fun scheduleNext(p: Pointer, intervalMs: Long, block: () -> Unit) =
        scheduleAt(p, RepeatTiming.nextDueAt(p.dueAt, intervalMs, SystemClock.uptimeMillis()), block)

    private fun scheduleAt(p: Pointer, atMs: Long, block: () -> Unit) {
        cancelPending(p)
        val r = Runnable {
            p.pending = null
            if (pointers[p.id] === p) {
                block()
                invalidate()
            }
        }
        p.pending = r
        p.dueAt = atMs
        handler.postAtTime(r, atMs)
    }

    private fun cancelPending(p: Pointer) {
        p.pending?.let { handler.removeCallbacks(it) }
        p.pending = null
    }

    private fun haptic(constant: Int) {
        if (settings.haptics) performHapticFeedback(constant)
    }

    private companion object {
        const val ROWS = 4

        /** Upward movement on space that stops it from being a long press, before it counts as a pull. */
        const val PULL_START_DP = 8f

        /** Sideways finger travel for the next word while pulling, as a share of the word's width. */
        const val PULL_TRAVEL = 0.6f

        /** Slow enough to watch each undo and stop in time. */
        const val EDIT_REPEAT_INTERVAL_MS = 120L
        const val CLIP_PREVIEW = 40

        /** Every link starts the same, so its preview starts after this. */
        val LINK_START = Regex("^https?://(www\\.)?")
    }
}
