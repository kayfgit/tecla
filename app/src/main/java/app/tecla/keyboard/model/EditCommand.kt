package app.tecla.keyboard.model

/**
 * What a button on the edit panel does. The panel replaces the keys while one thumb holds the space
 * bar to move the cursor. [label] is drawn on the button, [title] is shown in settings.
 */
enum class EditCommand(val label: String, val title: String, val repeats: Boolean = false) {
    NONE("", "Nothing (the other buttons get wider)"),
    SELECT("select", "Start or stop selecting"),
    GROW("expand", "Expand selection: word, sentence, line, all"),
    SELECT_ALL("select all", "Select all"),
    COPY("copy", "Copy (the line, if nothing is selected)"),
    CUT("cut", "Cut (the line, if nothing is selected)"),
    PASTE("paste", "Paste"),
    PASTE_PLAIN("paste plain", "Paste without formatting"),
    UNDO("undo", "Undo", repeats = true),
    REDO("redo", "Redo", repeats = true),
    CASE("case", "Change case: word, Word, WORD"),
    DELETE("delete", "Delete (its corner swipes work too)"),
    DELETE_LINE("delete line", "Delete line", repeats = true),
    DUPLICATE_LINE("duplicate", "Duplicate line"),
    LINE_UP("line up", "Move line up", repeats = true),
    LINE_DOWN("line down", "Move line down", repeats = true),
    NEW_LINE_BELOW("new line", "New line below"),
    WORD_LEFT("word left", "Word left", repeats = true),
    WORD_RIGHT("word right", "Word right", repeats = true),
    LINE_START("line start", "Start of line"),
    LINE_END("line end", "End of line"),
    TEXT_START("top", "Start of text"),
    TEXT_END("bottom", "End of text")
}
