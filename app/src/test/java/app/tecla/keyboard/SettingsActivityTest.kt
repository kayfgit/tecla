package app.tecla.keyboard

import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import app.tecla.keyboard.settings.SettingsSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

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
        for (section in SettingsSpec.sections) {
            page.preferenceScreen.findPreference<Preference>(section.title)!!.performClick()
            shown += items(page.preferenceScreen).mapNotNull { it.key }
            activity.onBackPressedDispatcher.onBackPressed()
        }
        assertEquals(SettingsSpec.all.map { it.key }, shown)
    }

    @Test
    fun `back returns to the first page`() {
        page.preferenceScreen.findPreference<Preference>(SettingsSpec.sections.first().title)!!.performClick()
        page
        activity.onBackPressedDispatcher.onBackPressed()
        assertTrue(items(page.preferenceScreen).any { it.key == SettingsSpec.sections.last().title })
    }
}
