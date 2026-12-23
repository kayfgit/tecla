package app.tecla.keyboard

import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.os.bundleOf
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import androidx.preference.children
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.settings.Choice
import app.tecla.keyboard.settings.CornerSetting
import app.tecla.keyboard.settings.Section
import app.tecla.keyboard.settings.Setting
import app.tecla.keyboard.settings.SettingsSpec
import app.tecla.keyboard.settings.Slider
import app.tecla.keyboard.settings.Toggle
import app.tecla.keyboard.ui.CardDecoration
import app.tecla.keyboard.ui.EmojiPane
import app.tecla.keyboard.ui.icon
import app.tecla.keyboard.ui.iconTile

/** Keyboard settings. Changes apply to the keyboard straight away. */
class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(R.id.settings_container, SettingsFragment()).commit()
        }
    }

    /** Opens the page of one section. */
    private fun open(section: Section) {
        val page = if (section.items.first() is CornerSetting) CornersFragment() else SettingsFragment()
        page.arguments = bundleOf(SECTION to section.title)
        supportFragmentManager.beginTransaction()
            .replace(R.id.settings_container, page)
            .addToBackStack(section.title)
            .commit()
    }

    /**
     * Built from [SettingsSpec], so every setting there is shown. The first page lists the sections
     * and each one opens its own page.
     */
    class SettingsFragment : PreferenceFragmentCompat() {
        private val section: Section? get() = arguments?.getString(SECTION)?.let { t -> SettingsSpec.sections.first { it.title == t } }

        override fun onResume() {
            super.onResume()
            (requireActivity() as SettingsActivity).showTitle(section)
        }

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            super.onViewCreated(view, savedInstanceState)
            setDivider(null)
            val side = (12 * resources.displayMetrics.density).toInt()
            listView.setPadding(side, side / 2, side, side * 2)
            listView.clipToPadding = false
            listView.scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
            listView.addItemDecoration(
                CardDecoration(requireContext()) { i ->
                    rows().getOrNull(i).let {
                        it != null &&
                            it !is PreferenceCategory
                    }
                }
            )
        }

        /** Everything on the page from top to bottom, headings included. */
        private fun rows(): List<Preference> =
            preferenceScreen.children.flatMap { if (it is PreferenceGroup) sequenceOf(it) + it.children else sequenceOf(it) }.toList()

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            val screen = preferenceManager.createPreferenceScreen(preferenceManager.context)
            preferenceScreen = screen
            section?.let { s ->
                for (setting in s.items) screen.addPreference(preferenceFor(setting))
                return
            }
            for ((i, group) in SettingsSpec.groups.withIndex()) {
                val card = if (i == 0) screen else heading(null).also { screen.addPreference(it) }
                for (s in group) {
                    card.addPreference(
                        Preference(preferenceManager.context).apply {
                            key = s.title
                            title = s.title
                            summary = s.summary
                            icon = iconTile(context, s.icon, s.color)
                            isPersistent = false
                            setOnPreferenceClickListener {
                                (requireActivity() as SettingsActivity).open(s)
                                true
                            }
                        }
                    )
                }
            }
            val actions = heading(getString(R.string.settings_reset_section))
            screen.addPreference(actions)
            actions.addPreference(
                action(R.drawable.ic_settings_recent, R.string.settings_clear_recent_emoji, R.string.settings_clear_recent_emoji_summary) {
                    EmojiPane.clearRecent(requireContext())
                    Toast.makeText(requireContext(), R.string.settings_cleared, Toast.LENGTH_SHORT).show()
                }
            )
            actions.addPreference(
                action(R.drawable.ic_settings_forget, R.string.settings_forget_words, R.string.settings_forget_words_summary) {
                    WordBook.get(requireContext()).forgetAll()
                    Toast.makeText(requireContext(), R.string.settings_words_forgotten, Toast.LENGTH_SHORT).show()
                }
            )
            actions.addPreference(
                action(R.drawable.ic_settings_reset, R.string.settings_reset_all, R.string.settings_reset_all_summary) {
                    confirmReset()
                }
            )
        }

        private fun heading(text: String?) = PreferenceCategory(preferenceManager.context).apply {
            title = text
            isIconSpaceReserved = false
        }

        private fun preferenceFor(setting: Setting): Preference {
            val context = preferenceManager.context
            val pref = when (setting) {
                is CornerSetting -> error("Corners are edited in CornersFragment")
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
            if (setting in SettingsSpec.EDIT_COMMANDS.values && pref is ListPreference) showCommandIcon(pref)
            return pref
        }

        /** Each button of the edit panel shows the icon it has there. */
        private fun showCommandIcon(pref: ListPreference) {
            fun show(value: String?) {
                val icon = EditCommand.entries.firstOrNull { it.name == value }?.icon
                pref.icon = iconTile(pref.context, icon ?: R.drawable.ic_settings_nothing, GRAY)
            }
            show(
                preferenceManager.sharedPreferences?.getString(pref.key, null)
                    ?: SettingsSpec.EDIT_COMMANDS.values.first { it.key == pref.key }.default
            )
            pref.setOnPreferenceChangeListener { _, value ->
                show(value as? String)
                true
            }
        }

        private fun action(@DrawableRes icon: Int, title: Int, summary: Int, onClick: () -> Unit) =
            Preference(preferenceManager.context).apply {
                setTitle(title)
                setSummary(summary)
                this.icon = iconTile(context, icon, GRAY)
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

    /** The name of the open page and its icon; the list of pages has no icon. */
    fun showTitle(section: Section?) {
        val title = findViewById<TextView>(R.id.settings_title)
        title.text = section?.title ?: getString(R.string.settings_title)
        val icon = section?.let { iconTile(this, it.icon, it.color) }
        title.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null)
    }

    companion object {
        private const val GRAY = 0xFF48484A.toInt()
        const val SECTION = "section"
    }
}
