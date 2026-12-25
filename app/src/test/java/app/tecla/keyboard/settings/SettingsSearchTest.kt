package app.tecla.keyboard.settings

import app.tecla.keyboard.model.EditSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private fun find(query: String, vararg saved: Pair<String, Any?>): List<Row> =
        SettingsSearch.find(query, MapSource(mapOf(*saved))).map { it.row }

    private val corners = SettingsSpec.sections.first { it.isCorners }

    @Test
    fun `the start of a word is enough`() {
        assertEquals(listOf(SettingsSpec.AUTO_CAPS, SettingsSpec.SHIFT_AFTER_AUTO_CAPS), find("cap"))
    }

    @Test
    fun `what can be picked finds its setting`() {
        assertEquals(listOf(SettingsSpec.LETTER_LAYOUT), find("dvorak"))
        assertEquals(SettingsSpec.THEME, find("blackout").first())
    }

    @Test
    fun `other words for a setting find it first`() {
        val expected = mapOf(
            "vibration" to SettingsSpec.HAPTICS,
            "haptic" to SettingsSpec.HAPTICS,
            "dark mode" to SettingsSpec.THEME,
            "font" to SettingsSpec.LABEL_SIZE,
            "popup" to SettingsSpec.KEY_PREVIEW,
            "autocorrect" to SettingsSpec.PULL,
            "suggestions" to SettingsSpec.PULL,
            "touchpad" to SettingsSpec.TRACKPAD,
            "backspace" to SettingsSpec.DELETE_REPEAT,
            "swype" to SettingsSpec.GLIDE,
            "clipboard history" to SettingsSpec.CLIP_COUNT,
            "search" to SettingsSpec.SETTINGS_SEARCH,
            "restore defaults" to ResetAction.RESET_ALL
        )
        for ((query, setting) in expected) assertEquals(query, setting.title, find(query).firstOrNull()?.title)
    }

    @Test
    fun `capitals, accents, hyphens and spaces do not matter`() {
        for (query in listOf("AUTO-CAPITALIZATION", "auto capitalization", "autocapitalization", "  áuto  cap ")) {
            assertEquals(query, SettingsSpec.AUTO_CAPS, find(query).firstOrNull())
        }
    }

    @Test
    fun `every word has to fit, except those that say what to do`() {
        assertEquals(find("vibration"), find("how do I turn off the vibration"))
        assertEquals(listOf(SettingsSpec.KEY_HEIGHT_LANDSCAPE), find("height landscape"))
        assertEquals(emptyList<Row>(), find("dvorak vibration"))
    }

    @Test
    fun `a typing mistake is forgiven when nothing else fits`() {
        for (query in listOf("dvorka", "dvorack", "dvoak", "dvprak")) assertEquals(query, listOf(SettingsSpec.LETTER_LAYOUT), find(query))
        assertEquals(SettingsSpec.AUTO_CAPS, find("capitalisation").first())
    }

    @Test
    fun `edit buttons are found by what they do now`() {
        val button = SettingsSpec.EDIT_COMMANDS.getValue(EditSlot.TOP_1)
        assertTrue(button in find("undo"))
        assertTrue(button !in find("undo", button.key to "PASTE"))
        assertTrue(button in find("paste", button.key to "PASTE"))
    }

    @Test
    fun `what is in the corners finds their page`() {
        assertEquals(listOf(corners), find("€"))
        assertTrue(corners in find("esc"))
        assertEquals(listOf(corners), find("greetings", "corner_q_top_left" to "text:Greetings from Lisbon"))
        assertTrue(find("corner of q").none { it is CornerSetting })
    }

    @Test
    fun `every row is found first by its own name`() {
        val rows = SettingsSpec.all.filter { it !is CornerSetting } + corners + ResetAction.entries
        for (row in rows) assertEquals(row.title, find(row.title).firstOrNull()?.title)
    }

    @Test
    fun `nothing typed or nothing like it finds nothing`() {
        for (query in listOf("", "   ", "xyzzy")) assertEquals(emptyList<Row>(), find(query))
    }
}
