package app.tecla.keyboard

import android.content.SharedPreferences
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.core.view.setPadding
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import app.tecla.keyboard.logic.DeleteOp
import app.tecla.keyboard.logic.GlideKeys
import app.tecla.keyboard.logic.GlidePath
import app.tecla.keyboard.model.Accent
import app.tecla.keyboard.model.Corner
import app.tecla.keyboard.model.CornerCodec
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.model.KeyboardPage
import app.tecla.keyboard.model.Layouts
import app.tecla.keyboard.model.SpecialKey
import app.tecla.keyboard.settings.CornerSetting
import app.tecla.keyboard.settings.KeyboardSettings
import app.tecla.keyboard.settings.MapSource
import app.tecla.keyboard.settings.SettingsSpec
import app.tecla.keyboard.ui.KeyboardState
import app.tecla.keyboard.ui.KeyboardTheme
import app.tecla.keyboard.ui.KeyboardView

/**
 * Chooses what is in the corners of each key. A picture of the keyboard as it is now sits at the
 * bottom; the key touched there is shown large above it, with its four corners to change.
 */
class CornersFragment : Fragment(R.layout.fragment_corners) {
    private val prefs: SharedPreferences by lazy { PreferenceManager.getDefaultSharedPreferences(requireContext()) }
    private var spot = "q"
    private lateinit var keyboard: KeyboardView
    private lateinit var cells: Map<Corner, TextView>

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        savedInstanceState?.getString(SPOT)?.let { spot = it }
        cells = mapOf(
            Corner.TOP_LEFT to view.findViewById(R.id.corner_top_left),
            Corner.TOP_RIGHT to view.findViewById(R.id.corner_top_right),
            Corner.BOTTOM_LEFT to view.findViewById(R.id.corner_bottom_left),
            Corner.BOTTOM_RIGHT to view.findViewById(R.id.corner_bottom_right)
        )
        for ((corner, cell) in cells) cell.setOnClickListener { choose(setting(corner)) }
        view.findViewById<View>(R.id.corners_reset_key).setOnClickListener { reset(SettingsSpec.CORNERS.filter { it.spot == spot }) }
        view.findViewById<View>(R.id.corners_reset_all).setOnClickListener { confirmResetAll() }
        keyboard = KeyboardView(requireContext(), NoTyping)
        keyboard.onKeyPicked = { key, corner ->
            key.spot?.let { spot = it }
            show()
            if (corner != null) choose(setting(corner))
        }
        // The see-through strip above the keys lies over the page instead of leaving a hole in it.
        val place = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        place.topMargin = -keyboard.keysTop
        view.findViewById<FrameLayout>(R.id.corners_keyboard).addView(keyboard, place)
        show()
    }

    override fun onResume() {
        super.onResume()
        val title = requireArguments().getString(SettingsActivity.SECTION)
        (requireActivity() as SettingsActivity).showTitle(SettingsSpec.sections.first { it.title == title })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(SPOT, spot)
    }

    private fun source() = MapSource(prefs.all)

    private fun setting(corner: Corner) = SettingsSpec.CORNERS.first { it.spot == spot && it.corner == corner }

    private fun show() {
        val settings = KeyboardSettings.read(source())
        val layout = Layouts.forPage(KeyboardPage.LETTERS, settings.letterLayout, settings.corners)
        keyboard.setTheme(KeyboardTheme.of(settings.theme, requireContext()))
        // Corners are shown here even while they are hidden or turned off on the real keyboard.
        keyboard.setSettings(settings.copy(cornerSwipes = true, cornerHints = true, navigationCorners = true, pull = false))
        keyboard.setState(KeyboardState(layout = layout))
        keyboard.pickedSpot = spot
        val label = layout.rows.flatMap { it.keys }.firstOrNull { it.spot == spot }?.label.orEmpty()
        requireView().findViewById<TextView>(R.id.corner_key).apply {
            text = label
            textSize = if (label.length > 1) 17f else 28f
        }
        for ((corner, cell) in cells) {
            val action = setting(corner).read(source())
            cell.text = name(action)
            cell.contentDescription = "${corner.title}: ${name(action)}"
            cell.alpha = if (action == null) 0.45f else 1f
        }
    }

    private fun name(action: KeyAction?): String = when (action) {
        null -> getString(R.string.corner_empty)
        is KeyAction.Text -> action.text
        is KeyAction.Dead -> accentName(action.accent)
        is KeyAction.Special -> action.key.label
        is KeyAction.Edit -> action.command.label
        KeyAction.Alt -> "Alt"
        KeyAction.Emoji -> "Emoji"
        KeyAction.SwitchKeyboard -> "Keyboard picker"
        KeyAction.Settings -> "Settings"
        else -> ""
    }

    private fun accentName(accent: Accent) = "${accent.spacing}  ${accent.name.lowercase().replaceFirstChar { it.uppercase() }}"

    private fun save(setting: CornerSetting, action: KeyAction?) {
        prefs.edit {
            if (action == setting.default) remove(setting.key) else putString(setting.key, CornerCodec.encode(action))
        }
        show()
    }

    private fun reset(settings: List<CornerSetting>) {
        prefs.edit { for (s in settings) remove(s.key) }
        show()
    }

    private fun confirmResetAll() {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.corners_reset_all)
            .setMessage(R.string.corners_reset_all_confirm)
            .setPositiveButton(R.string.settings_reset_all_yes) { _, _ -> reset(SettingsSpec.CORNERS) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun title(setting: CornerSetting) = "${setting.corner.title}: ${name(setting.read(source()))}"

    /** First what kind of thing goes in the corner, then which one. */
    private fun choose(setting: CornerSetting) {
        val kinds = buildList<Pair<String, () -> Unit>> {
            add(getString(R.string.corner_text) to { writeText(setting) })
            add(getString(R.string.corner_accent) to { pick(setting, Accent.entries.map { KeyAction.Dead(it) }) })
            add(getString(R.string.corner_special) to { pick(setting, SpecialKey.entries.map { KeyAction.Special(it) }) })
            add(getString(R.string.corner_command) to { pick(setting, CornerCodec.EDIT_COMMANDS.map { KeyAction.Edit(it) }) })
            add(getString(R.string.corner_keyboard) to { pick(setting, CornerCodec.KEYBOARD_ACTIONS.values.toList()) })
            add(getString(R.string.corner_nothing) to { save(setting, null) })
            if (setting.read(source()) != setting.default) {
                add(getString(R.string.corner_default, name(setting.default)) to { save(setting, setting.default) })
            }
        }
        AlertDialog.Builder(requireContext())
            .setTitle(title(setting))
            .setItems(kinds.map { it.first }.toTypedArray()) { _, i -> kinds[i].second() }
            .show()
    }

    private fun pick(setting: CornerSetting, actions: List<KeyAction>) {
        val names = actions.map { if (it is KeyAction.Edit) commandName(it.command) else name(it) }
        AlertDialog.Builder(requireContext())
            .setTitle(title(setting))
            .setItems(names.toTypedArray()) { _, i -> save(setting, actions[i]) }
            .show()
    }

    private fun commandName(command: EditCommand) = command.title

    private fun writeText(setting: CornerSetting) {
        val field = EditText(requireContext()).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setHint(R.string.corner_text_hint)
            setText((setting.read(source()) as? KeyAction.Text)?.text.orEmpty())
            setSelection(0, text.length)
        }
        val frame = FrameLayout(requireContext()).apply {
            setPadding((20 * resources.displayMetrics.density).toInt())
            addView(field)
        }
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(title(setting))
            .setView(frame)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                save(setting, field.text.toString().takeIf { it.isNotEmpty() }?.let { KeyAction.Text(it) })
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        field.requestFocus()
    }

    /** The picture of the keyboard never types. */
    private object NoTyping : KeyboardView.Listener {
        override fun onAction(action: KeyAction) = Unit
        override fun onShiftDown() = Unit
        override fun onShiftUp() = Unit
        override fun onCtrlDown() = Unit
        override fun onCtrlUp(tapped: Boolean) = Unit
        override fun onDelete(op: DeleteOp, count: Int, held: Boolean) = Unit
        override fun onShowKeyboardPicker() = Unit
        override fun onCursorMove(dx: Int, dy: Int, selecting: Boolean) = Unit
        override fun onEditCommand(command: EditCommand, selecting: Boolean) = Unit
        override fun onPasteClip(index: Int) = Unit
        override fun onPull(): List<String> = emptyList()
        override fun onPullPicked(word: String) = Unit
        override fun onGlideStart() = Unit
        override fun onGlideMove(path: GlidePath, keys: GlideKeys): String? = null
        override fun onGlide(path: GlidePath, keys: GlideKeys) = false
        override fun onGlideBack(path: GlidePath, keys: GlideKeys) = Unit
    }

    private companion object {
        const val SPOT = "spot"
    }
}
