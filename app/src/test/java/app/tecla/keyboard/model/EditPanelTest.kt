package app.tecla.keyboard.model

import org.junit.Assert.assertEquals
import org.junit.Test

class EditPanelTest {
    private val bounds = Box(0f, 0f, 600f, 400f)

    private fun panel(commands: Map<EditSlot, EditCommand> = EditSlot.DEFAULTS, clips: Int = 0, showClips: Boolean = true) =
        EditPanel(bounds, 100f, commands, showClips, clips)

    private val EditPanel.area get() = cells.sumOf { (it.box.width * it.box.height).toDouble() }

    @Test
    fun `there is never an empty hole`() {
        val sparse = mapOf(EditSlot.TOP_2 to EditCommand.UNDO, EditSlot.RIGHT to EditCommand.PASTE)
        for (panel in listOf(panel(), panel(clips = 4), panel(showClips = false), panel(sparse), panel(emptyMap(), showClips = false))) {
            assertEquals(600.0 * 400, panel.area, 1.0)
        }
    }

    @Test
    fun `buttons stay in place whether or not something was copied`() {
        fun buttons(p: EditPanel) = p.cells.filter { it.item is PanelItem.Command }
        assertEquals(buttons(panel(clips = 0)), buttons(panel(clips = 3)))
    }

    @Test
    fun `every touch lands on the cell under it, or the nearest one`() {
        val panel = panel(clips = 3)
        for (cell in panel.cells) assertEquals(cell, panel.cellAt(cell.box.centerX, cell.box.centerY))
        assertEquals(PanelItem.Clip(0), panel.cellAt(-5f, -5f).item)
        assertEquals(PanelItem.Command(EditCommand.DELETE), panel.cellAt(900f, 900f).item)
    }
}
