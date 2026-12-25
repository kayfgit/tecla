package app.tecla.keyboard

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.os.bundleOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentManager
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceScreen
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import androidx.preference.children
import androidx.recyclerview.widget.RecyclerView
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.settings.Choice
import app.tecla.keyboard.settings.CornerSetting
import app.tecla.keyboard.settings.MapSource
import app.tecla.keyboard.settings.ResetAction
import app.tecla.keyboard.settings.Row
import app.tecla.keyboard.settings.Section
import app.tecla.keyboard.settings.Setting
import app.tecla.keyboard.settings.SettingsSearch
import app.tecla.keyboard.settings.SettingsSpec
import app.tecla.keyboard.settings.Slider
import app.tecla.keyboard.settings.Toggle
import app.tecla.keyboard.ui.CardDecoration
import app.tecla.keyboard.ui.EmojiPane
import app.tecla.keyboard.ui.icon
import app.tecla.keyboard.ui.iconTile

/** Keyboard settings. Changes apply to the keyboard straight away. */
class SettingsActivity : AppCompatActivity() {
    private lateinit var searchBar: View
    private lateinit var searchField: EditText

    /** The keyboard can only show once this window has the focus. */
    private var keyboardWaits = false

    /** Back empties the search before it leaves the settings. */
    private val leaveSearch = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = searchField.text.clear()
    }

    private val query get() = searchField.text.toString()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        searchBar = findViewById(R.id.settings_search_bar)
        searchField = findViewById(R.id.settings_search)
        val clear = findViewById<View>(R.id.settings_search_clear)
        searchField.doAfterTextChanged {
            clear.isVisible = query.isNotEmpty()
            leaveSearch.isEnabled = searchBar.isVisible && query.isNotEmpty()
            val page = supportFragmentManager.findFragmentById(R.id.settings_container)
            if (page is SettingsFragment) page.search(query)
        }
        searchField.setOnEditorActionListener { _, _, _ ->
            stopTyping()
            true
        }
        clear.setOnClickListener { searchField.text.clear() }
        onBackPressedDispatcher.addCallback(this, leaveSearch)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(R.id.settings_container, SettingsFragment()).commit()
            if (intent.getBooleanExtra(SEARCH, false)) startTyping()
        }
    }

    /** The settings button of the keyboard was used while the settings were open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!intent.getBooleanExtra(SEARCH, false)) return
        supportFragmentManager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        searchBar.isVisible = true
        searchField.text.clear()
        startTyping()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && keyboardWaits) startTyping()
    }

    private fun startTyping() {
        searchField.requestFocus()
        keyboardWaits = !hasWindowFocus()
        if (!keyboardWaits) keyboard().show(WindowInsetsCompat.Type.ime())
    }

    /** Puts the keyboard away, so there is room for what was found. */
    private fun stopTyping() {
        keyboard().hide(WindowInsetsCompat.Type.ime())
        searchField.clearFocus()
    }

    private fun keyboard() = WindowCompat.getInsetsController(window, searchField)

    /** Opens the page of one section. */
    private fun open(section: Section) {
        stopTyping()
        val page = if (section.isCorners) CornersFragment() else SettingsFragment()
        page.arguments = bundleOf(SECTION to section.title)
        supportFragmentManager.beginTransaction()
            .replace(R.id.settings_container, page)
            .addToBackStack(section.title)
            .commit()
    }

    /**
     * Built from [SettingsSpec], so every setting there is shown. The first page lists the sections
     * and each one opens its own page; while something is typed in the search bar, it shows the
     * settings that were found instead, ready to change.
     */
    class SettingsFragment : PreferenceFragmentCompat() {
        private val section: Section? get() = arguments?.getString(SECTION)?.let { t -> SettingsSpec.sections.first { it.title == t } }
        private var query = ""

        /** Shows what [text] finds, or every page if it is empty. */
        fun search(text: String) {
            if (text == query || section != null) return
            query = text
            build()
            if (view != null) listView.scrollToPosition(0)
        }

        override fun onResume() {
            super.onResume()
            // The search bar gets its text back after the pages do.
            search((requireActivity() as SettingsActivity).query)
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
            listView.addOnScrollListener(
                object : RecyclerView.OnScrollListener() {
                    override fun onScrollStateChanged(list: RecyclerView, state: Int) {
                        if (state == RecyclerView.SCROLL_STATE_DRAGGING) (requireActivity() as SettingsActivity).stopTyping()
                    }
                }
            )
        }

        /** Everything on the page from top to bottom, headings included. */
        private fun rows(): List<Preference> =
            preferenceScreen.children.flatMap { if (it is PreferenceGroup) sequenceOf(it) + it.children else sequenceOf(it) }.toList()

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            preferenceScreen = preferenceManager.createPreferenceScreen(preferenceManager.context)
            build()
        }

        /** Fills the screen anew. Keeping the screen lets the rows be used again, which keeps typing a search fast. */
        private fun build() {
            val screen = preferenceScreen
            screen.removeAll()
            val section = section
            when {
                section != null -> for (setting in section.items) screen.addPreference(preferenceFor(setting))
                query.isNotBlank() -> showFound(screen)
                else -> showPages(screen)
            }
        }

        private fun showPages(screen: PreferenceScreen) {
            for ((i, group) in SettingsSpec.groups.withIndex()) {
                val card = if (i == 0) screen else heading(null).also { screen.addPreference(it) }
                for (s in group) card.addPreference(preferenceFor(s))
            }
            val actions = heading(ResetAction.HEADING)
            screen.addPreference(actions)
            for (action in ResetAction.entries) actions.addPreference(preferenceFor(action))
        }

        private fun showFound(screen: PreferenceScreen) {
            val found = SettingsSearch.find(query, MapSource(preferenceManager.sharedPreferences?.all.orEmpty()))
            for ((title, rows) in found.groupBy { it.heading }) {
                val card = heading(title)
                screen.addPreference(card)
                for (f in rows) card.addPreference(preferenceFor(f.row))
            }
            if (found.isEmpty()) {
                screen.addPreference(
                    Preference(preferenceManager.context).apply {
                        setTitle(R.string.settings_nothing_found)
                        setSummary(R.string.settings_nothing_found_summary)
                        isSelectable = false
                        isPersistent = false
                        isIconSpaceReserved = false
                    }
                )
            }
        }

        private fun heading(text: String?) = PreferenceCategory(preferenceManager.context).apply {
            title = text
            isIconSpaceReserved = false
        }

        private fun preferenceFor(row: Row): Preference = when (row) {
            is Setting -> preferenceFor(row)
            is Section -> button(row, row.icon) { (requireActivity() as SettingsActivity).open(row) }
            is ResetAction -> button(row, row.icon) { run(row) }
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
                pref.icon = iconTile(pref.context, icon ?: R.drawable.ic_settings_nothing)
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

        private fun button(row: Row, @DrawableRes icon: Int, onClick: () -> Unit) = Preference(preferenceManager.context).apply {
            key = row.title
            title = row.title
            summary = row.summary
            this.icon = iconTile(context, icon)
            isPersistent = false
            setOnPreferenceClickListener {
                onClick()
                true
            }
        }

        private fun run(action: ResetAction) {
            when (action) {
                ResetAction.CLEAR_RECENT_EMOJI -> {
                    EmojiPane.clearRecent(requireContext())
                    Toast.makeText(requireContext(), R.string.settings_cleared, Toast.LENGTH_SHORT).show()
                }

                ResetAction.FORGET_WORDS -> {
                    WordBook.get(requireContext()).forgetAll()
                    Toast.makeText(requireContext(), R.string.settings_words_forgotten, Toast.LENGTH_SHORT).show()
                }

                ResetAction.RESET_ALL -> confirmReset()
            }
        }

        private fun confirmReset() {
            AlertDialog.Builder(requireContext())
                .setTitle(ResetAction.RESET_ALL.title)
                .setMessage(R.string.settings_reset_all_confirm)
                .setPositiveButton(R.string.settings_reset_all_yes) { _, _ ->
                    val prefs = preferenceManager.sharedPreferences ?: return@setPositiveButton
                    prefs.edit { for (s in SettingsSpec.all) remove(s.key) }
                    // Rebuild so every control shows its default again.
                    build()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    /** The name of the open page and its icon; the list of pages has the search bar instead. */
    fun showTitle(section: Section?) {
        val title = findViewById<TextView>(R.id.settings_title)
        title.text = section?.title ?: getString(R.string.settings_title)
        val icon = section?.let { iconTile(this, it.icon) }
        title.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null)
        searchBar.isVisible = section == null
        leaveSearch.isEnabled = section == null && query.isNotEmpty()
    }

    companion object {
        const val SECTION = "section"

        /** Extra that opens the settings ready to type in the search bar. */
        const val SEARCH = "search"
    }
}
