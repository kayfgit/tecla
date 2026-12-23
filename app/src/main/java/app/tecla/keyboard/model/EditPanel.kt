package app.tecla.keyboard.model

import kotlin.math.max

/** A place for a button on the edit panel. [id] names its setting. */
enum class EditSlot(val id: String, val title: String, val default: EditCommand) {
    TOP_1("top_1", "Top row, button 1", EditCommand.UNDO),
    TOP_2("top_2", "Top row, button 2", EditCommand.REDO),
    TOP_3("top_3", "Top row, button 3", EditCommand.CASE),
    TOP_4("top_4", "Top row, button 4", EditCommand.DUPLICATE_LINE),
    TOP_5("top_5", "Top row, button 5", EditCommand.LINE_UP),
    TOP_6("top_6", "Top row, button 6", EditCommand.LINE_DOWN),
    MIDDLE_1("middle_1", "Middle row, button 1", EditCommand.SELECT_ALL),
    MIDDLE_2("middle_2", "Middle row, button 2", EditCommand.GROW),
    MIDDLE_3("middle_3", "Middle row, button 3", EditCommand.CUT),
    MIDDLE_4("middle_4", "Middle row, button 4", EditCommand.COPY),
    MIDDLE_5("middle_5", "Middle row, button 5", EditCommand.PASTE),
    MIDDLE_6("middle_6", "Middle row, button 6", EditCommand.DELETE_LINE),
    LEFT("left", "Left of the space bar", EditCommand.SELECT),
    RIGHT("right", "Right of the space bar", EditCommand.DELETE);

    companion object {
        val TOP = listOf(TOP_1, TOP_2, TOP_3, TOP_4, TOP_5, TOP_6)
        val MIDDLE = listOf(MIDDLE_1, MIDDLE_2, MIDDLE_3, MIDDLE_4, MIDDLE_5, MIDDLE_6)
        val DEFAULTS: Map<EditSlot, EditCommand> = entries.associateWith { it.default }
    }
}

/** What is in one cell of the edit panel. */
sealed interface PanelItem {
    data class Command(val command: EditCommand) : PanelItem

    /** A recent copy, 0 being the latest. */
    data class Clip(val index: Int) : PanelItem

    /** Says that copies will show up here, so the buttons below never move. */
    data object NoClips : PanelItem

    /** Where the thumb moving the cursor is. */
    data object Space : PanelItem
}

data class PanelCell(val item: PanelItem, val box: Box, val row: Int)

/**
 * Lays out the edit panel over the keys: recent copies, two rows of buttons, and the space bar with a
 * button on each side. Buttons set to nothing leave no hole: the rest of the row, or the other rows,
 * grow into their place.
 */
class EditPanel(bounds: Box, spaceHeight: Float, commands: Map<EditSlot, EditCommand>, showClips: Boolean, clips: Int) {
    val cells: List<PanelCell>

    init {
        fun buttons(slots: List<EditSlot>) =
            slots.mapNotNull { slot -> commands[slot]?.takeIf { it != EditCommand.NONE }?.let { PanelItem.Command(it) } }

        val clipRow = when {
            !showClips -> emptyList()
            clips == 0 -> listOf(PanelItem.NoClips)
            else -> List(clips) { PanelItem.Clip(it) }
        }
        val rows = listOf(clipRow, buttons(EditSlot.TOP), buttons(EditSlot.MIDDLE)).filter { it.isNotEmpty() }
        val spaceTop = if (rows.isEmpty()) bounds.top else bounds.bottom - spaceHeight
        val rowHeight = (spaceTop - bounds.top) / max(1, rows.size)
        val placed = mutableListOf<PanelCell>()
        rows.forEachIndexed { r, items ->
            val width = bounds.width / items.size
            val top = bounds.top + r * rowHeight
            items.forEachIndexed { i, item ->
                placed += PanelCell(item, Box(bounds.left + i * width, top, bounds.left + (i + 1) * width, top + rowHeight), r)
            }
        }
        val left = buttons(listOf(EditSlot.LEFT))
        val right = buttons(listOf(EditSlot.RIGHT))
        var x = bounds.left
        val side = bounds.width * SIDE_SHARE
        for (item in left + PanelItem.Space + right) {
            val width = if (item == PanelItem.Space) bounds.width - side * (left.size + right.size) else side
            placed += PanelCell(item, Box(x, spaceTop, x + width, bounds.bottom), rows.size)
            x += width
        }
        cells = placed
    }

    /** The cell under a touch; touches past the edges go to the nearest one. */
    fun cellAt(x: Float, y: Float): PanelCell {
        val row = cells.lastOrNull { y >= it.box.top }?.row ?: 0
        val inRow = cells.filter { it.row == row }
        return inRow.lastOrNull { x >= it.box.left } ?: inRow.first()
    }

    private companion object {
        const val SIDE_SHARE = 0.22f
    }
}
