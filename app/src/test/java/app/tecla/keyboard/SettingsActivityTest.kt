package app.tecla.keyboard

import android.view.View
import android.view.ViewGroup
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
    private val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()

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
        for (section in SettingsSpec.sections.filter { it.items.first() !is CornerSetting }) {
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
}
