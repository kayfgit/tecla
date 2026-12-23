package app.tecla.keyboard.model

/** Turns what sits in a key's corner into text for saving, and back. */
object CornerCodec {
    const val NOTHING = "none"

    /** Actions other than text, accents, keys and edit commands that a corner can have. */
    val KEYBOARD_ACTIONS: Map<String, KeyAction> = mapOf(
        "alt" to KeyAction.Alt,
        "emoji" to KeyAction.Emoji,
        "keyboards" to KeyAction.SwitchKeyboard,
        "settings" to KeyAction.Settings
    )

    /** Edit commands that make sense in a corner; the others need the edit panel. */
    val EDIT_COMMANDS: List<EditCommand> = EditCommand.entries - listOf(EditCommand.NONE, EditCommand.SELECT, EditCommand.DELETE)

    fun encode(action: KeyAction?): String = when (action) {
        null -> NOTHING
        is KeyAction.Text -> "text:${action.text}"
        is KeyAction.Dead -> "accent:${action.accent.name}"
        is KeyAction.Special -> "key:${action.key.name}"
        is KeyAction.Edit -> "edit:${action.command.name}"
        else -> "do:" + KEYBOARD_ACTIONS.entries.first { it.value == action }.key
    }

    /** The saved action, or null if [saved] is nothing or not understood (see [isValid]). */
    fun decode(saved: String): KeyAction? {
        val value = saved.substringAfter(':', "")
        return when (saved.substringBefore(':')) {
            "text" -> value.takeIf { it.isNotEmpty() }?.let { KeyAction.Text(it) }
            "accent" -> Accent.entries.firstOrNull { it.name == value }?.let { KeyAction.Dead(it) }
            "key" -> SpecialKey.entries.firstOrNull { it.name == value }?.let { KeyAction.Special(it) }
            "edit" -> EDIT_COMMANDS.firstOrNull { it.name == value }?.let { KeyAction.Edit(it) }
            "do" -> KEYBOARD_ACTIONS[value]
            else -> null
        }
    }

    fun isValid(saved: String): Boolean = saved == NOTHING || decode(saved) != null
}
