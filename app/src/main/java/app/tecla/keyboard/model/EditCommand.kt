package app.tecla.keyboard.model

/**
 * What an edit key does: while one thumb holds the space bar (moving the cursor), the other keys turn
 * into these. [label] is drawn on the key, [title] is shown in settings.
 */
enum class EditCommand(val label: String, val title: String, val repeats: Boolean = false) {
    NONE("", "Nothing (starts or stops selecting)"),
    SELECT("sel", "Start or stop selecting"),
    GROW("grow", "Grow selection: word, sentence, line, all"),
    SELECT_ALL("all", "Select all"),
    COPY("copy", "Copy (the line, if nothing is selected)"),
    CUT("cut", "Cut (the line, if nothing is selected)"),
    PASTE("paste", "Paste"),
    PASTE_PLAIN("plain", "Paste without formatting"),
    UNDO("undo", "Undo", repeats = true),
    REDO("redo", "Redo", repeats = true),
    CASE("Aa", "Change case: word, Word, WORD"),
    DELETE_LINE("del ln", "Delete line", repeats = true),
    DUPLICATE_LINE("dup", "Duplicate line"),
    LINE_UP("ln ↑", "Move line up", repeats = true),
    LINE_DOWN("ln ↓", "Move line down", repeats = true),
    NEW_LINE_BELOW("new ln", "New line below"),
    WORD_LEFT("‹ w", "Word left", repeats = true),
    WORD_RIGHT("w ›", "Word right", repeats = true),
    LINE_START("|←", "Start of line"),
    LINE_END("→|", "End of line"),
    TEXT_START("top", "Start of text"),
    TEXT_END("end", "End of text"),
    CLIP_1("", "Paste copy 1 (the latest)"),
    CLIP_2("", "Paste copy 2"),
    CLIP_3("", "Paste copy 3"),
    CLIP_4("", "Paste copy 4"),
    CLIP_5("", "Paste copy 5"),
    CLIP_6("", "Paste copy 6"),
    CLIP_7("", "Paste copy 7"),
    CLIP_8("", "Paste copy 8"),
    CLIP_9("", "Paste copy 9"),
    CLIP_10("", "Paste copy 10");

    /** Which recent copy this pastes (0 = latest), or null if it is not a paste-copy command. */
    val clipIndex: Int? get() = (ordinal - CLIP_1.ordinal).takeIf { it >= 0 }

    companion object {
        /** The default command of each spot, named by the letter QWERTY has there. */
        val DEFAULTS: Map<Char, EditCommand> = mapOf(
            'q' to CLIP_1, 'w' to CLIP_2, 'e' to CLIP_3, 'r' to CLIP_4, 't' to CLIP_5,
            'y' to CLIP_6, 'u' to CLIP_7, 'i' to CLIP_8, 'o' to CLIP_9, 'p' to CLIP_10,
            'a' to SELECT_ALL, 's' to GROW, 'd' to DELETE_LINE, 'f' to CASE, 'g' to DUPLICATE_LINE,
            'h' to LINE_START, 'j' to TEXT_END, 'k' to TEXT_START, 'l' to LINE_END,
            'z' to UNDO, 'x' to CUT, 'c' to COPY, 'v' to PASTE, 'b' to REDO, 'n' to LINE_DOWN, 'm' to LINE_UP
        )
    }
}
