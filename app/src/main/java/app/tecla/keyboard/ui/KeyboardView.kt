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
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.ColorUtils
import app.tecla.keyboard.R
import app.tecla.keyboard.logic.DeleteGestureTracker
import app.tecla.keyboard.logic.DeleteOp
import app.tecla.keyboard.logic.Glide
import app.tecla.keyboard.logic.GlideKeys
import app.tecla.keyboard.logic.GlidePath
import app.tecla.keyboard.logic.PhraseDecoder
import app.tecla.keyboard.logic.Pull
import app.tecla.keyboard.logic.RepeatTiming
import app.tecla.keyboard.logic.ShiftMode
import app.tecla.keyboard.logic.TrackpadAccumulator
import app.tecla.keyboard.logic.cornerOf
import app.tecla.keyboard.model.Box
import app.tecla.keyboard.model.Corner
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.model.EditPanel
import app.tecla.keyboard.model.Key
import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.model.KeyStyle
import app.tecla.keyboard.model.KeyboardGeometry
import app.tecla.keyboard.model.KeyboardPage
import app.tecla.keyboard.model.PanelItem
import app.tecla.keyboard.model.PlacedKey
import app.tecla.keyboard.model.beside
import app.tecla.keyboard.model.cornerLabel
import app.tecla.keyboard.model.heldAction
import app.tecla.keyboard.model.isLeft
import app.tecla.keyboard.model.isTop
import app.tecla.keyboard.settings.KeyboardSettings
import kotlin.math.abs
import kotlin.math.hypot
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

        /** A button on the edit panel was pressed; [selecting] is whether moving extends the selection. */
        fun onEditCommand(command: EditCommand, selecting: Boolean)

        /** A recent copy was tapped on the edit panel (0 = the latest). */
        fun onPasteClip(index: Int)

        /** Space was pulled up: returns the words that could finish the current one, best first. */
        fun onPull(): List<String>

        /** One of the words from [onPull] was chosen. */
        fun onPullPicked(word: String)

        /** A finger started to slide over the letters. */
        fun onGlideStart()

        /** The words it would be if the finger were lifted now, to show them. */
        fun onGlideMove(path: GlidePath, keys: GlideKeys): String?

        /** The finger was lifted, or slid over the space bar to go on with another word: write it. Returns whether there was one. */
        fun onGlide(path: GlidePath, keys: GlideKeys): Boolean

        /** The finger slid over delete: forget the word it was writing, or take back the last one if it had not begun another. */
        fun onGlideBack(path: GlidePath, keys: GlideKeys)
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
    private val trail = Trail()

    private val landscape get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    private val rowHeight get() = dp((if (landscape) settings.keyHeightLandscapeDp else settings.keyHeightDp).toFloat())

    /** Y offset where the keyboard background starts; everything above it is see-through. */
    val keysTop: Int get() = previewSpace.toInt()

    /** Height of the key area below [keysTop]. */
    val keysHeight: Int get() = (topPadding + ROWS * rowHeight + bottomPadding).toInt()

    private var theme = KeyboardTheme.BLACKOUT
    private var state = KeyboardState()
    private var geometry: KeyboardGeometry? = null
        set(value) {
            field = value
            glideKeys = null
        }
    private var glideKeys: GlideKeys? = null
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
    private val labelBox = RectF()
    private val icons = HashMap<EditCommand, Drawable>()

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
        if (cursorMode && settings.editKeys) {
            drawPanel(canvas)
            return
        }
        for (pk in geometry().keys) drawKey(canvas, pk, cursorMode)
        for (p in pointers.values) {
            val held = p.mode == Mode.PRESS || p.mode == Mode.KEY_REPEAT
            if (held && settings.keyPreview && p.key.key.style == KeyStyle.CHARACTER) drawBalloon(canvas, p)
            if (p.mode == Mode.PULL) drawPull(canvas, p)
            if (p.mode == Mode.GLIDE) drawGlide(canvas, p)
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

    /** The words shown above the keys while swiping. */
    val glideShown: String? get() = pointers.values.firstOrNull { it.mode == Mode.GLIDE }?.glideWord

    /** The end of the finger's line, getting thinner, and the words so far above the keys. */
    private fun drawGlide(canvas: Canvas, p: Pointer) {
        val line = p.line ?: return
        if (settings.glideTrail) {
            val oldWidth = strokePaint.strokeWidth
            val oldCap = strokePaint.strokeCap
            strokePaint.color = theme.accent
            strokePaint.strokeCap = Paint.Cap.ROUND
            val thick = dp(settings.glideTrailDp.toFloat())
            trail.trace(line, dp(TRAIL_DP), dp(TRAIL_STEP_DP)) { x0, y0, x1, y1, share ->
                strokePaint.strokeWidth = thick * share
                canvas.drawLine(x0, y0, x1, y1, strokePaint)
            }
            strokePaint.strokeWidth = oldWidth
            strokePaint.strokeCap = oldCap
        }
        var word = p.glideWord ?: return
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = sp(20f) * settings.labelScale
        // With many words, the last ones matter.
        while (' ' in word && textPaint.measureText(word) > width - dp(60f)) word = word.substringAfter(' ')
        val half = min(width / 2f - dp(8f), textPaint.measureText(word) / 2 + dp(18f))
        rect.set(width / 2f - half, previewSpace - dp(46f), width / 2f + half, previewSpace - dp(6f))
        fillPaint.color = theme.accent
        canvas.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, fillPaint)
        drawFitted(canvas, word, rect, sp(20f), theme.accentText)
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

    /** The edit panel, shown in place of the keys while space moves the cursor. */
    private fun panel() = EditPanel(
        bounds = Box(sidePadding, previewSpace + topPadding / 2, width - sidePadding, height - bottomPadding),
        spaceHeight = rowHeight,
        commands = settings.editCommands,
        showClips = settings.clipCount > 0,
        clips = state.clips.size
    )

    private fun drawPanel(canvas: Canvas) {
        for (cell in panel().cells) {
            val r = rect
            val gap = dp(3f)
            r.set(cell.box.left + gap, cell.box.top + gap, cell.box.right - gap, cell.box.bottom - gap)
            val pressed = pointers.values.any { it.panelItem == cell.item && it.mode != Mode.DONE }
            when (val item = cell.item) {
                is PanelItem.Command -> drawCommand(canvas, r, item.command, pressed)
                is PanelItem.Clip -> {
                    drawPanelButton(canvas, r, if (pressed) theme.accent else theme.functionKey)
                    drawClip(canvas, r, state.clips[item.index], if (pressed) theme.accentText else theme.keyText)
                }
                PanelItem.NoClips -> drawFitted(canvas, context.getString(R.string.no_clips), r, sp(13f), hintColor)
                PanelItem.Space -> {
                    drawPanelButton(canvas, r, theme.key)
                    val label = if (selecting) R.string.panel_selecting else R.string.panel_moving
                    drawFitted(canvas, context.getString(label), r, sp(14f), if (selecting) theme.keyText else hintColor)
                }
            }
        }
    }

    private fun drawPanelButton(canvas: Canvas, r: RectF, color: Int) {
        val radius = dp(8f)
        fillPaint.color = theme.shadow
        r.offset(0f, dp(1f))
        canvas.drawRoundRect(r, radius, radius, fillPaint)
        r.offset(0f, -dp(1f))
        fillPaint.color = color
        canvas.drawRoundRect(r, radius, radius, fillPaint)
    }

    /** An icon with its name under it. */
    private fun drawCommand(canvas: Canvas, r: RectF, command: EditCommand, pressed: Boolean) {
        val lit = pressed || (command == EditCommand.SELECT && selecting)
        val color = if (lit) theme.accentText else theme.keyText
        drawPanelButton(canvas, r, if (lit) theme.accent else theme.key)
        // Sizes follow the button, so everything still fits with short rows.
        val size = min(dp(22f), r.height() * 0.48f)
        val top = r.top + (r.height() - size) * 0.28f
        drawIcon(canvas, command, r.centerX() - size / 2, top, size, color)
        labelBox.set(r.left, top + size, r.right, r.bottom)
        drawFitted(canvas, command.label, labelBox, min(sp(11f), r.height() * 0.24f), color)
    }

    private fun drawIcon(canvas: Canvas, command: EditCommand, left: Float, top: Float, size: Float, color: Int) {
        val icon = command.icon?.let { id -> icons.getOrPut(command) { AppCompatResources.getDrawable(context, id)!!.mutate() } } ?: return
        icon.setTint(color)
        icon.setBounds(left.toInt(), top.toInt(), (left + size).toInt(), (top + size).toInt())
        icon.draw(canvas)
    }

    /** How a copied text starts, on two lines, split at a space if there is one. */
    private fun drawClip(canvas: Canvas, r: RectF, clip: String, color: Int) {
        val text = clip.trim().replace(LINK_START, "").take(CLIP_PREVIEW).replace(SPACES, " ")
        val size = min(sp(13f), r.height() * 0.3f)
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = size * settings.labelScale
        val left = r.left + dp(8f)
        val room = r.right - dp(6f) - left
        val fits = textPaint.breakText(text, true, room, null)
        val space = if (fits < text.length) text.lastIndexOf(' ', fits) else -1
        val first = if (space > 0) space else fits
        val second = text.drop(first).trimStart()
        val gap = if (second.isEmpty()) 0f else r.height() * 0.18f
        drawLabel(canvas, text.take(first).trimEnd(), left, r.centerY() - gap, size, color, align = Paint.Align.LEFT)
        if (second.isEmpty()) return
        val secondFits = textPaint.breakText(second, true, room, null)
        val shown = if (secondFits < second.length) second.take(max(1, secondFits - 1)).trimEnd() + "…" else second
        drawLabel(canvas, shown, left, r.centerY() + gap, size, color, align = Paint.Align.LEFT)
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

    private fun isPressed(pk: PlacedKey) = pointers.values.any { it.key === pk && it.panelItem == null && it.mode != Mode.DONE }

    private fun letterCase(label: String) = if (state.upperCase && state.layout.page == KeyboardPage.LETTERS) label.uppercase() else label

    private fun drawKey(canvas: Canvas, pk: PlacedKey, cursorMode: Boolean) {
        val key = pk.key
        val pressed = isPressed(pk)
        val shiftActive = key.action == KeyAction.Shift && state.shiftMode != ShiftMode.OFF
        val accent = key.style == KeyStyle.ENTER && state.enterAccent
        val bg = when {
            accent -> if (pressed) theme.functionKey else theme.accent
            shiftActive -> theme.keyText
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
        if (cursorMode) return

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
        if (key.spot != null && key.spot == pickedSpot) {
            strokePaint.color = theme.accent
            canvas.drawRoundRect(r, keyRadius, keyRadius, strokePaint)
        }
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
        if (action is KeyAction.Edit) {
            val size = dp(11f)
            val x = if (corner.isLeft) r.left + dp(3f) else r.right - dp(3f) - size
            val y = if (corner.isTop) r.top + dp(3f) else r.bottom - dp(3f) - size
            drawIcon(canvas, action.command, x, y, size, hintColor)
            return
        }
        val label = action.cornerLabel
        val word = label.length > 2
        // A word below a letter sits lower and smaller, clear of tails (q).
        val belowLetter = word && !corner.isTop && key.style == KeyStyle.CHARACTER
        val full = sp(
            if (belowLetter) {
                8.5f
            } else if (word) {
                9.5f
            } else {
                11f
            }
        )
        // Two wide things side by side share the width of the key.
        val neighbor = key.corners[corner.beside]
        val crowded = word && (neighbor is KeyAction.Edit || (neighbor?.cornerLabel?.length ?: 0) > 2)
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = full * settings.labelScale
        val room = r.width() / 2 - dp(5f)
        val size = if (crowded) full * (room / textPaint.measureText(label)).coerceIn(0.6f, 1f) else full
        val color = if (isCornerActive(action)) theme.accent else hintColor
        val left = corner.isLeft
        val top = corner.isTop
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
        val left = corner.isLeft
        val top = corner.isTop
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
        if (cornerAction is KeyAction.Edit) {
            val size = dp(30f)
            drawIcon(canvas, cornerAction.command, (headLeft + headRight - size) / 2, (headTop + headBottom - size) / 2, size, theme.accent)
            return
        }
        val label = if (cornerAction != null) cornerAction.cornerLabel else letterCase(pk.key.label)
        val color = if (cornerAction != null) theme.accent else theme.keyText
        // Words get smaller to fit.
        labelBox.set(headLeft, headTop, headRight, headBottom)
        drawFitted(canvas, label, labelBox, sp(34f), color)
    }

    // ---------------------------------------------------------------- touch

    private enum class Mode { PRESS, HELD_MODIFIER, CURSOR, EDIT_BUTTON, PULL, GLIDE, DELETE_GESTURE, DELETE_REPEAT, KEY_REPEAT, DONE }

    private inner class Pointer(val id: Int, val key: PlacedKey, val startX: Float, val startY: Float) {
        var lastX = startX
        var lastY = startY
        var mode = Mode.PRESS
        var corner: Corner? = null
        val deleteTracker = DeleteGestureTracker(dp(settings.deleteSwipeDp.toFloat()))
        val trackpad = TrackpadAccumulator(dp(settings.cursorStepXDp), dp(settings.cursorStepYDp))
        var repeatCount = 0

        /** The button this finger is on, if it touched the edit panel. */
        var panelItem: PanelItem? = null
        var pending: Runnable? = null

        /** The words to choose from while pulling, and the chosen one (-1 = none, let go to cancel). */
        var pullWords: List<String> = emptyList()
        var pullIndex = 0
        var pullX = 0f

        /** The whole line of a finger that started on a letter, which may become a word. */
        var line: GlidePath? = null

        /** The part of [line] since the space bar or delete key it last slid over: one word or a few. */
        var path = GlidePath()

        /** The space bar or delete key the finger is sliding over. */
        var over: KeyAction? = null

        /** Whether it slid over one of those before. */
        val inPhrase get() = path.openStart
        var glideWord: String? = null

        /** Where the finger may be resting. */
        var restX = startX
        var restY = startY

        /** When to look for the word again. */
        var glideWordAt = 0L
        var previewLater: Runnable? = null

        /** When the pending step was due, in [SystemClock.uptimeMillis] time. */
        var dueAt = 0L
    }

    private val pointers = LinkedHashMap<Int, Pointer>()
    private val ignoredPointers = HashSet<Int>()
    private var selecting = false
    private val handler = Handler(Looper.getMainLooper())

    /**
     * Turns this into a picture of the keyboard to choose a key on, for the settings: instead of typing,
     * touching a key with corners calls this with it, and with the corner if the finger swiped to one.
     */
    var onKeyPicked: ((Key, Corner?) -> Unit)? = null

    /** The spot of the key to outline. */
    var pickedSpot: String? = null
        set(value) {
            field = value
            invalidate()
        }
    private var pickX = 0f
    private var pickY = 0f

    private fun pickKey(event: MotionEvent, picked: (Key, Corner?) -> Unit): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.y < previewSpace) return false
                pickX = event.x
                pickY = event.y
            }
            MotionEvent.ACTION_UP -> {
                val key = geometry().keyAt(pickX, pickY)?.key ?: return true
                val corner = cornerOf(event.x - pickX, event.y - pickY, dp(settings.cornerSwipeDp.toFloat()))
                if (key.spot != null) picked(key, corner)
            }
        }
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        onKeyPicked?.let { return pickKey(event, it) }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                pointerDown(event.getPointerId(i), event.getX(i), event.getY(i), event.eventTime)
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until event.pointerCount) {
                val id = event.getPointerId(i)
                pointers[id]?.let { p ->
                    // Android sends several points at once; a fast line needs them all.
                    for (h in 0 until event.historySize) {
                        track(
                            p,
                            event.getHistoricalX(i, h),
                            event.getHistoricalY(i, h),
                            event.getHistoricalEventTime(h)
                        )
                    }
                    track(p, event.getX(i), event.getY(i), event.eventTime)
                }
                pointerMove(id, event.getX(i), event.getY(i), event.eventTime)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = event.actionIndex
                pointers[event.getPointerId(i)]?.let { track(it, event.getX(i), event.getY(i), event.eventTime) }
                pointerUp(event.getPointerId(i), event.eventTime)
            }
            MotionEvent.ACTION_CANCEL -> cancelAll()
        }
        invalidate()
        return true
    }

    private fun pointerDown(id: Int, x: Float, y: Float, time: Long) {
        val cursor = pointers.values.firstOrNull { it.mode == Mode.CURSOR }
        if (cursor != null) {
            secondFingerDown(id, x, y, cursor)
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
            if (waiting) release(p, time)
        }
        pointers.values.firstOrNull { it.mode == Mode.PULL }?.let { finishPull(it) }
        pointers.values.firstOrNull { it.mode == Mode.GLIDE }?.let { finishGlide(it, time) }
        val pk = geometry().keyAt(x, y) ?: return
        val p = Pointer(id, pk, x, y)
        pointers[id] = p
        if (settings.glide && state.glide && isLetter(pk.key)) {
            p.line = GlidePath().apply { add(x, y, time) }
            p.path.add(x, y, time)
        }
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

    /**
     * A second finger while space moves the cursor uses the edit panel, or starts and stops selecting
     * (like iPhone) if the panel is off.
     */
    private fun secondFingerDown(id: Int, x: Float, y: Float, cursor: Pointer) {
        val item = if (settings.editKeys) panel().cellAt(x, y).item else PanelItem.Space
        when {
            item == PanelItem.Command(EditCommand.DELETE) -> {
                // The delete key itself, so holding it and its swipes work as always.
                val key = geometry().keys.firstOrNull { it.key.action == KeyAction.Delete } ?: return
                selecting = false
                val p = Pointer(id, key, x, y).apply { panelItem = item }
                pointers[id] = p
                haptic(HapticFeedbackConstants.KEYBOARD_TAP)
                if (settings.deleteRepeat) schedule(p, timing.deleteDelayMs) { deleteRepeat(p) }
            }
            item == PanelItem.Command(EditCommand.SELECT) || (item == PanelItem.Space && settings.twoFingerSelect) -> {
                ignoredPointers += id
                selecting = !selecting
                haptic(HapticFeedbackConstants.CLOCK_TICK)
            }
            item is PanelItem.Command -> {
                val p = panelButtonDown(id, cursor.key, x, y, item)
                listener.onEditCommand(item.command, selecting)
                selecting = when (item.command) {
                    // Moving on after these extends the new selection.
                    EditCommand.GROW, EditCommand.SELECT_ALL -> true
                    EditCommand.WORD_LEFT, EditCommand.WORD_RIGHT, EditCommand.LINE_START, EditCommand.LINE_END -> selecting
                    EditCommand.TEXT_START, EditCommand.TEXT_END -> selecting
                    else -> false
                }
                if (item.command.repeats && settings.keyRepeat) schedule(p, timing.keyDelayMs) { editRepeat(p, item.command) }
            }
            item is PanelItem.Clip -> {
                panelButtonDown(id, cursor.key, x, y, item)
                listener.onPasteClip(item.index)
                selecting = false
            }
            else -> ignoredPointers += id
        }
    }

    /** Panel buttons act on touch down; until the finger lifts, the button stays lit. */
    private fun panelButtonDown(id: Int, key: PlacedKey, x: Float, y: Float, item: PanelItem): Pointer {
        val p = Pointer(id, key, x, y)
        p.mode = Mode.EDIT_BUTTON
        p.panelItem = item
        pointers[id] = p
        haptic(HapticFeedbackConstants.KEYBOARD_TAP)
        return p
    }

    /** Undo, redo and moving things repeat while held. */
    private fun editRepeat(p: Pointer, command: EditCommand) {
        listener.onEditCommand(command, selecting)
        scheduleNext(p, EDIT_REPEAT_INTERVAL_MS) { editRepeat(p, command) }
    }

    /** Keys that type or do something in the text; not shift, ctrl or Fn, which change what other keys do. */
    private fun commitsOnNextKey(key: Key) = when (key.action) {
        KeyAction.Space, KeyAction.Enter, KeyAction.Delete, is KeyAction.Special -> true
        else -> key.style == KeyStyle.CHARACTER
    }

    private fun pointerMove(id: Int, x: Float, y: Float, time: Long) {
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
                else -> if (startsGlide(p) && !mayBeCorner(p, time)) {
                    startGlide(p)
                    previewGlide(p, time)
                } else if (p.key.key.corners.isNotEmpty() && cornerSwipesOn(p.key.key)) {
                    val threshold = dp(settings.cornerSwipeDp.toFloat())
                    val corner = cornerOf(x - p.startX, y - p.startY, threshold)?.takeIf { it in p.key.key.corners }
                    if (corner != p.corner) {
                        p.corner = corner
                        // Holding still on a new corner (or back on the key) restarts the repeat wait.
                        if (p.key.key.style == KeyStyle.CHARACTER) scheduleKeyRepeat(p)
                    }
                    if (p.previewLater == null && startsGlide(p)) decideLater(p)
                }
            }
            Mode.CURSOR -> {
                val steps = p.trackpad.move(x - p.lastX, y - p.lastY)
                if (!steps.isZero) listener.onCursorMove(steps.x, steps.y, selecting)
            }
            Mode.DELETE_GESTURE -> p.deleteTracker.update(x - p.startX, y - p.startY)
            Mode.GLIDE -> previewGlide(p, time)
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

    private fun pointerUp(id: Int, time: Long) {
        if (ignoredPointers.remove(id)) return
        val p = pointers.remove(id) ?: return
        cancelPending(p)
        if (p.key.key.action == KeyAction.Ctrl && p.mode != Mode.DONE) {
            listener.onCtrlUp(tapped = p.mode == Mode.HELD_MODIFIER || p.corner == null)
        }
        when (p.mode) {
            Mode.PRESS -> release(p, time)
            Mode.PULL -> finishPull(p)
            Mode.GLIDE -> finishGlide(p, time)
            Mode.CURSOR -> if (pointers.values.none { it.mode == Mode.CURSOR }) selecting = false
            else -> Unit
        }
        if (p.key.key.action == KeyAction.Shift) listener.onShiftUp()
    }

    /** Releases every touch without firing keys, e.g. when the keyboard is hidden. */
    fun cancelAll() {
        for (p in pointers.values) {
            cancelPending(p)
            cancelPreview(p)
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

    // ---------------------------------------------------------------- swipe typing

    private fun isLetter(key: Key) = (key.action as? KeyAction.Text)?.text?.singleOrNull()?.lowercaseChar() in 'a'..'z'

    /** Where the letters are, for finding the word under a line. */
    private fun glideKeys(): GlideKeys = glideKeys ?: run {
        val letters = geometry().keys.filter { isLetter(it.key) }
        // Fingers miss by the same distance on every screen, so wide keys do not count as bigger.
        val unit = min(letters.minOf { it.cell.width }, rowHeight * 0.75f)
        val centers = letters.associate {
            (it.key.action as KeyAction.Text).text[0].lowercaseChar() to (it.cell.centerX to it.cell.centerY)
        }
        GlideKeys(centers, unit)
    }.also { glideKeys = it }

    /** Adds a point to the line of [p], and follows it over the space bar and delete. */
    private fun track(p: Pointer, x: Float, y: Float, time: Long) {
        val line = p.line ?: return
        line.add(x, y, time)
        if (p.mode == Mode.GLIDE) {
            follow(p, x, y, time)
        } else if (p.mode == Mode.PRESS) {
            p.path.add(x, y, time)
        }
    }

    private fun follow(p: Pointer, x: Float, y: Float, time: Long) {
        val over = if (settings.glidePhrases) turnOf(x, y) else null
        if (over == null) p.path.add(x, y, time)
        if (over != p.over) {
            p.over = over
            cancelPending(p)
            if (over != null) endWord(p, over)
            if (over == KeyAction.Delete && settings.deleteRepeat) schedule(p, timing.deleteDelayMs) { takeBackMore(p) }
        }
        watchRest(p, x, y)
    }

    /** The space bar or the delete key, if the finger is on it. */
    private fun turnOf(x: Float, y: Float): KeyAction? {
        val key = geometry().keyAt(x, y) ?: return null
        val action = key.key.action.takeIf { it == KeyAction.Space || it == KeyAction.Delete } ?: return null
        return action.takeIf { Glide.isWellInside(key.cell, x, y) }
    }

    /** The finger slid onto the space bar, so another word follows, or onto delete, to take one back. */
    private fun endWord(p: Pointer, over: KeyAction) {
        val path = p.path
        path.openEnd = true
        if (over == KeyAction.Delete) {
            listener.onGlideBack(path, glideKeys())
        } else if (isWord(path)) {
            listener.onGlide(path, glideKeys())
        }
        p.path = GlidePath(openStart = true)
        p.glideWord = null
        p.glideWordAt = 0
        haptic(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** Staying on delete takes back one word after another. */
    private fun takeBackMore(p: Pointer) {
        listener.onGlideBack(GlidePath(openStart = true), glideKeys())
        haptic(HapticFeedbackConstants.CLOCK_TICK)
        scheduleNext(p, settings.wordRepeatMs) { takeBackMore(p) }
    }

    /** Whether a line is long enough to mean something. */
    private fun isWord(path: GlidePath) = path.size > 1 && path.length > glideKeys().unit * LEAST_WORD

    /** Lets the user feel when the finger rested long enough to go on with another word. */
    private fun watchRest(p: Pointer, x: Float, y: Float) {
        if (p.over != null ||
            settings.glideRestMs == 0L ||
            hypot(x - p.restX, y - p.restY) < glideKeys().unit * PhraseDecoder.REST_RADIUS
        ) {
            return
        }
        p.restX = x
        p.restY = y
        cancelPending(p)
        schedule(p, settings.glideRestMs) { haptic(HapticFeedbackConstants.CLOCK_TICK) }
    }

    /** The corner a line from the key of [p] points at, if there is something in it. */
    private fun cornerTowards(p: Pointer, line: GlidePath): Corner? {
        val (dx, dy) = line.xs[line.size - 1] - p.startX to line.ys[line.size - 1] - p.startY
        if (!cornerSwipesOn(p.key.key) || !Glide.aimsAtCorner(dx, dy)) return null
        return cornerOf(dx, dy, 0f)?.takeIf { it in p.key.key.corners }
    }

    private fun startsGlide(p: Pointer): Boolean {
        val line = p.line ?: return false
        val onKey = p.key.cell.contains(line.xs[line.size - 1], line.ys[line.size - 1])
        return Glide.starts(line, onKey, cornerTowards(p, line) != null, dp(settings.glideDp.toFloat()), glideKeys().unit)
    }

    /** Whether the finger may still be on a big quick swipe to a corner. */
    private fun mayBeCorner(p: Pointer, time: Long): Boolean {
        val line = p.line ?: return false
        return cornerTowards(p, line) != null && Glide.mayBeFlick(line, time, settings.glideFlickMs)
    }

    /** A finger that is still there when a quick swipe to a corner would be over is writing a word, even if it no longer moves. */
    private fun decideLater(p: Pointer) {
        val start = p.line?.times?.get(0) ?: return
        previewAt(p, start + settings.glideFlickMs + 1) {
            val now = SystemClock.uptimeMillis()
            if (p.mode == Mode.PRESS && startsGlide(p) && !mayBeCorner(p, now)) {
                startGlide(p)
                previewGlide(p, now)
            }
        }
    }

    private fun startGlide(p: Pointer) {
        cancelPending(p)
        p.mode = Mode.GLIDE
        p.corner = null
        listener.onGlideStart()
        val line = p.line ?: return
        // It may have reached the space bar already.
        follow(p, line.xs[line.size - 1], line.ys[line.size - 1], line.times[line.size - 1])
    }

    /** Shows what lifting the finger now would write, or catches up a moment later if the last time was just now. */
    private fun previewGlide(p: Pointer, time: Long) {
        if (!settings.glidePreview) return
        val now = SystemClock.uptimeMillis()
        if (now < p.glideWordAt) {
            // The finger may not move again, and what is shown must not stay behind.
            if (p.previewLater == null) {
                previewAt(p, p.glideWordAt) { if (p.mode == Mode.GLIDE) previewGlide(p, SystemClock.uptimeMillis()) }
            }
            return
        }
        cancelPreview(p)
        p.glideWord = if (writesWord(p, time)) listener.onGlideMove(p.path, glideKeys()) else null
        // Slow phones get fewer updates, so the line stays smooth.
        val took = SystemClock.uptimeMillis() - now
        p.glideWordAt = now + max(GLIDE_PREVIEW_MS, took * 4)
    }

    private fun previewAt(p: Pointer, time: Long, block: () -> Unit) {
        cancelPreview(p)
        p.previewLater = Runnable {
            p.previewLater = null
            if (pointers[p.id] === p) {
                block()
                invalidate()
            }
        }.also { handler.postAtTime(it, time) }
    }

    /** Whether lifting the finger now would write a word, and not type a corner symbol or nothing; see [finishGlide]. */
    private fun writesWord(p: Pointer, time: Long): Boolean {
        val line = p.line ?: return false
        val x = line.xs[line.size - 1]
        val y = line.ys[line.size - 1]
        val corner = straightCorner(p, line) != null && (isOffLetters(x, y) || mayBeCorner(p, time))
        return !corner && y >= previewSpace - dp(GLIDE_CANCEL_DP) && p.over == null && isWord(p.path)
    }

    /** A finger that may have been on its key, on a corner of it, or on a quick swipe over the letters was lifted. */
    private fun release(p: Pointer, time: Long) {
        val line = p.line
        val corner = line?.let { cornerTowards(p, it) }
        if (line == null || !startsGlide(p) || (corner != null && Glide.isFlick(line, time, settings.glideFlickMs))) {
            if (corner != null && startsGlide(p)) p.corner = corner
            fire(p)
        } else {
            startGlide(p)
            finishGlide(p, time)
        }
    }

    private fun finishGlide(p: Pointer, time: Long) {
        cancelPending(p)
        cancelPreview(p)
        p.mode = Mode.DONE
        val line = p.line ?: return
        val x = line.xs[line.size - 1]
        val y = line.ys[line.size - 1]
        // A straight line can still be for a corner, if it leads away from the letters or makes no word.
        val corner = straightCorner(p, line)
        when {
            corner != null && (isOffLetters(x, y) || Glide.isFlick(line, time, settings.glideFlickMs)) -> fireCorner(p, corner)
            // Letting go well above the keys cancels.
            y < previewSpace - dp(GLIDE_CANCEL_DP) -> Unit
            p.over != null || (p.inPhrase && !isWord(p.path)) -> Unit
            !listener.onGlide(p.path, glideKeys()) && corner != null -> fireCorner(p, corner)
        }
    }

    private fun straightCorner(p: Pointer, line: GlidePath) = cornerTowards(p, line)?.takeIf { !p.inPhrase && Glide.isStraight(line) }

    private fun isOffLetters(x: Float, y: Float) = y < previewSpace || geometry().keyAt(x, y)?.key?.let { isLetter(it) } != true

    private fun fireCorner(p: Pointer, corner: Corner) {
        p.corner = corner
        fire(p)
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
        if (p.mode == Mode.PRESS && startsGlide(p)) {
            // Resting on the second letter of a word, not on a corner.
            startGlide(p)
            return
        }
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

    private fun cancelPreview(p: Pointer) {
        p.previewLater?.let { handler.removeCallbacks(it) }
        p.previewLater = null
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

        /** How much of the line is drawn while swiping a word, and how often the word above the keys is updated. */
        const val TRAIL_DP = 240f
        const val TRAIL_STEP_DP = 2.5f
        const val GLIDE_PREVIEW_MS = 32L

        /** The shortest line that is a word after a space, in key widths. */
        const val LEAST_WORD = 0.7f

        /** How far above the keys the finger has to be lifted to write nothing. */
        const val GLIDE_CANCEL_DP = 24f

        /** Slow enough to watch each undo and stop in time. */
        const val EDIT_REPEAT_INTERVAL_MS = 120L
        const val CLIP_PREVIEW = 80
        val SPACES = Regex("\\s+")

        /** Every link starts the same, so its preview starts after this. */
        val LINK_START = Regex("^https?://(www\\.)?")
    }
}
