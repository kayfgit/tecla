package app.tecla.keyboard.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.children
import androidx.recyclerview.widget.RecyclerView
import app.tecla.keyboard.R

/** A white icon on a rounded square of [color]. */
fun iconTile(context: Context, @DrawableRes icon: Int, @ColorInt color: Int, sizeDp: Float = 34f): Drawable {
    val size = (sizeDp * context.resources.displayMetrics.density).toInt()
    val tile = GradientDrawable().apply {
        cornerRadius = size * 0.26f
        setColor(color)
        setSize(size, size)
    }
    val inner = size * 2 / 3
    return LayerDrawable(arrayOf(tile, AppCompatResources.getDrawable(context, icon))).apply {
        setLayerSize(1, inner, inner)
        setLayerGravity(1, Gravity.CENTER)
    }
}

/** Draws a rounded card behind each run of rows. [isRow] tells whether a position is a row and not a heading. */
class CardDecoration(context: Context, private val isRow: (Int) -> Boolean) : RecyclerView.ItemDecoration() {
    private val density = context.resources.displayMetrics.density
    private val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.field_background) }
    private val line = Paint().apply {
        color = context.getColor(R.color.field_border)
        strokeWidth = 1f
    }
    private val path = Path()

    override fun onDraw(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        for (row in parent.children) {
            val i = parent.getChildAdapterPosition(row)
            if (i != RecyclerView.NO_POSITION && isRow(i)) drawCard(c, row, first = !isRow(i - 1), last = !isRow(i + 1))
        }
    }

    private fun drawCard(c: Canvas, row: View, first: Boolean, last: Boolean) {
        val top = if (first) 14f * density else 0f
        val bottom = if (last) 14f * density else 0f
        val left = row.left.toFloat()
        val right = row.right.toFloat()
        val y = row.y
        path.rewind()
        path.addRoundRect(
            left,
            y,
            right,
            y + row.height,
            floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom),
            Path.Direction.CW
        )
        c.drawPath(path, card)
        // Lines up with the text of the row.
        val text = row.findViewById<View>(android.R.id.title)?.let { (it.parent as View).left } ?: 0
        if (!last) c.drawLine(left + text, y + row.height, right, y + row.height, line)
    }
}
