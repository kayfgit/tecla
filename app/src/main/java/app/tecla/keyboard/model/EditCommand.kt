package app.tecla.keyboard.model

/**
 * What a button on the edit panel does. The panel replaces the keys while one thumb holds the space
 * bar to move the cursor. [label] is drawn on the button, [title] is shown in settings.
 */
enum class EditCommand(val label: String, val title: String, val repeats: Boolean = false) {
    NONE("", "Nothing (the other buttons get wider)"),
    SELECT("Select", "Start or stop selecting"),
    GROW("Expand", "Expand selection: word, sentence, line, all"),
    SELECT_ALL("Select all", "Select all"),
    COPY("Copy", "Copy (the line, if nothing is selected)"),
    CUT("Cut", "Cut (the line, if nothing is selected)"),
    PASTE("Paste", "Paste"),
    PASTE_PLAIN("Paste plain", "Paste without formatting"),
    UNDO("Undo", "Undo", repeats = true),
    REDO("Redo", "Redo", repeats = true),
    CASE("Case", "Change case: word, Word, WORD"),
    DELETE("Delete", "Delete (its corner swipes work too)"),
    DELETE_LINE("Delete line", "Delete line", repeats = true),
    DUPLICATE_LINE("Duplicate", "Duplicate line"),
    LINE_UP("Line up", "Move line up", repeats = true),
    LINE_DOWN("Line down", "Move line down", repeats = true),
    NEW_LINE_BELOW("New line", "New line below"),
    WORD_LEFT("Word left", "Word left", repeats = true),
    WORD_RIGHT("Word right", "Word right", repeats = true),
    LINE_START("Line start", "Start of line"),
    LINE_END("Line end", "End of line"),
    TEXT_START("Top", "Start of text"),
    TEXT_END("Bottom", "End of text")
}
