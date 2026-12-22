package app.tecla.keyboard

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import app.tecla.keyboard.settings.Choice
import app.tecla.keyboard.settings.Setting
import app.tecla.keyboard.settings.SettingsSpec
import app.tecla.keyboard.settings.Slider
import app.tecla.keyboard.settings.Toggle
import app.tecla.keyboard.ui.EmojiPane

/** Keyboard settings. Changes apply to the keyboard straight away. */
class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(R.id.settings_container, SettingsFragment()).commit()
        }
    }

    /** Builds the screen from [SettingsSpec], so every setting there is shown here. */
    class SettingsFragment : PreferenceFragmentCompat() {
        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            val context = preferenceManager.context
            val screen = preferenceManager.createPreferenceScreen(context)
            for (section in SettingsSpec.sections) {
                val category = PreferenceCategory(context).apply {
                    title = section.title
                    isIconSpaceReserved = false
                }
                screen.addPreference(category)
                for (setting in section.items) category.addPreference(preferenceFor(setting))
            }
            val actions = PreferenceCategory(context).apply {
                setTitle(R.string.settings_reset_section)
                isIconSpaceReserved = false
            }
            screen.addPreference(actions)
            actions.addPreference(
                action(R.string.settings_clear_recent_emoji, R.string.settings_clear_recent_emoji_summary) {
                    EmojiPane.clearRecent(requireContext())
                    Toast.makeText(requireContext(), R.string.settings_cleared, Toast.LENGTH_SHORT).show()
                }
            )
            actions.addPreference(action(R.string.settings_reset_all, R.string.settings_reset_all_summary) { confirmReset() })
            preferenceScreen = screen
        }

        private fun preferenceFor(setting: Setting): Preference {
            val context = preferenceManager.context
            val pref = when (setting) {
                is Toggle -> SwitchPreferenceCompat(context).apply {
                    setDefaultValue(setting.default)
                    summary = setting.summary
                }
                is Slider -> SeekBarPreference(context).apply {
                    min = setting.min
                    max = setting.max
                    seekBarIncrement = setting.step
                    showSeekBarValue = true
                    updatesContinuously = true
                    setDefaultValue(setting.default)
                    summary = "${setting.summary}. Default: ${setting.default} ${setting.unit}"
                }
                is Choice -> ListPreference(context).apply {
                    entries = setting.options.map { it.label }.toTypedArray()
                    entryValues = setting.options.map { it.value }.toTypedArray()
                    setDefaultValue(setting.default)
                    dialogTitle = setting.title
                    summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                }
            }
            pref.key = setting.key
            pref.title = setting.title
            pref.isIconSpaceReserved = false
            return pref
        }

        private fun action(title: Int, summary: Int, onClick: () -> Unit) = Preference(preferenceManager.context).apply {
            setTitle(title)
            setSummary(summary)
            isIconSpaceReserved = false
            isPersistent = false
            setOnPreferenceClickListener {
                onClick()
                true
            }
        }

        private fun confirmReset() {
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.settings_reset_all)
                .setMessage(R.string.settings_reset_all_confirm)
                .setPositiveButton(R.string.settings_reset_all_yes) { _, _ ->
                    val prefs = preferenceManager.sharedPreferences ?: return@setPositiveButton
                    prefs.edit { for (s in SettingsSpec.all) remove(s.key) }
                    // Rebuild so every control shows its default again.
                    onCreatePreferences(null, null)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }
}
