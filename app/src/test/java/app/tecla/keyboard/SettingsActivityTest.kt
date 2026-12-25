package app.tecla.keyboard

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import app.tecla.keyboard.model.CornerCodec
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.model.Layouts
import app.tecla.keyboard.settings.CornerSetting
import app.tecla.keyboard.settings.SettingsSpec
import app.tecla.keyboard.ui.KeyboardView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
class SettingsActivityTest {
    private val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
    private val activity = controller.get()

    private val page: PreferenceFragmentCompat
        get() {
            activity.supportFragmentManager.executePendingTransactions()
            return activity.supportFragmentManager.findFragmentById(R.id.settings_container) as PreferenceFragmentCompat
        }

    private fun items(group: PreferenceGroup): List<Preference> =
        (0 until group.preferenceCount).map { group.getPreference(it) }.flatMap { if (it is PreferenceGroup) items(it) else listOf(it) }

    @Test
    fun `every setting can be reached from the first page`() {
        val shown = mutableListOf<String>()
        for (section in SettingsSpec.sections.filter { !it.isCorners }) {
            page.preferenceScreen.findPreference<Preference>(section.title)!!.performClick()
            shown += items(page.preferenceScreen).mapNotNull { it.key }
            activity.onBackPressedDispatcher.onBackPressed()
        }
        assertEquals(SettingsSpec.all.filter { it !is CornerSetting }.map { it.key }, shown)
    }

    @Test
    fun `corners are changed by touching a key and then a corner`() {
        page.preferenceScreen.findPreference<Preference>("Corner symbols")!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()
        fun choose(row: Int) = (ShadowDialog.getLatestDialog() as AlertDialog).listView.run { performItemClick(null, row, row.toLong()) }

        val keyboard = activity.findViewById<ViewGroup>(R.id.corners_keyboard).getChildAt(0) as KeyboardView
        val z = Layouts.letters.rows[2].keys.first { it.label == "z" }
        keyboard.onKeyPicked!!(z, null)
        assertEquals("z", activity.findViewById<TextView>(R.id.corner_key).text)
        val cell = activity.findViewById<TextView>(R.id.corner_top_left)
        cell.performClick()
        choose(3)
        choose(CornerCodec.EDIT_COMMANDS.indexOf(EditCommand.UNDO))
        assertEquals("Undo", cell.text.toString())
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
        assertEquals("edit:UNDO", prefs.getString("corner_z_top_left", null))

        activity.findViewById<View>(R.id.corners_reset_key).performClick()
        assertFalse(prefs.contains("corner_z_top_left"))
    }

    @Test
    fun `back returns to the first page`() {
        page.preferenceScreen.findPreference<Preference>(SettingsSpec.sections.first().title)!!.performClick()
        page
        activity.onBackPressedDispatcher.onBackPressed()
        assertTrue(items(page.preferenceScreen).any { it.key == SettingsSpec.sections.last().title })
    }

    private fun type(text: String) = activity.findViewById<EditText>(R.id.settings_search).setText(text)

    private fun titles() = items(page.preferenceScreen).map { it.title.toString() }

    private fun openFromKeyboard() = Robolectric.buildActivity(
        SettingsActivity::class.java,
        Intent().putExtra(SettingsActivity.SEARCH, true)
    ).setup()

    @Test
    fun `searching shows the settings themselves, ready to change`() {
        type("cap")
        assertEquals(listOf("Auto-capitalization", "Tapping shift after auto-capitalization"), titles())
        page.preferenceScreen.findPreference<Preference>("auto_caps")!!.performClick()
        assertFalse(PreferenceManager.getDefaultSharedPreferences(activity).getBoolean("auto_caps", true))

        type("dvorak")
        assertEquals("letter_layout", items(page.preferenceScreen).single().key)

        type("xyzzy")
        assertEquals(listOf(activity.getString(R.string.settings_nothing_found)), titles())
    }

    @Test
    fun `back empties the search and then leaves`() {
        type("dvorak")
        activity.onBackPressedDispatcher.onBackPressed()
        assertFalse(activity.isFinishing)
        assertTrue(items(page.preferenceScreen).any { it.key == SettingsSpec.sections.last().title })
        activity.onBackPressedDispatcher.onBackPressed()
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `a page opened from the search goes back to what was found`() {
        type("€")
        page.preferenceScreen.findPreference<Preference>("Corner symbols")!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()
        assertEquals(View.GONE, activity.findViewById<View>(R.id.settings_search_bar).visibility)
        activity.onBackPressedDispatcher.onBackPressed()
        assertEquals(listOf("Corner symbols"), titles())
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.settings_search_bar).visibility)
    }

    @Test
    fun `only the settings button of the keyboard selects the search bar`() {
        assertFalse(activity.findViewById<View>(R.id.settings_search).isFocused)
        assertTrue(openFromKeyboard().get().findViewById<View>(R.id.settings_search).isFocused)
    }

    @Test
    fun `the settings button starts a new search in settings that were left open`() {
        page.preferenceScreen.findPreference<Preference>("Typing")!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()
        controller.pause().stop()
        controller.newIntent(Intent().putExtra(SettingsActivity.SEARCH, true))
        controller.restart().start().resume()
        assertTrue(items(page.preferenceScreen).any { it.key == "Typing" })
        val field = activity.findViewById<EditText>(R.id.settings_search)
        assertTrue(field.isShown && field.isFocused)
        assertEquals("", field.text.toString())
    }

    @Test
    fun `the search survives turning the phone`() {
        type("dvorak")
        controller.recreate()
        val turned = controller.get()
        turned.supportFragmentManager.executePendingTransactions()
        val page = turned.supportFragmentManager.findFragmentById(R.id.settings_container) as PreferenceFragmentCompat
        assertEquals("dvorak", turned.findViewById<EditText>(R.id.settings_search).text.toString())
        assertEquals("letter_layout", items(page.preferenceScreen).single().key)
    }
}
