package app.tecla.keyboard.model

import java.text.BreakIterator

/** Accent dead keys: pick one, then type a letter to get the accented letter (e.g. ´ then e = é). */
enum class Accent(val combining: Char, val spacing: String) {
    GRAVE('̀', "`"),
    ACUTE('́', "´"),
    CIRCUMFLEX('̂', "^"),
    TILDE('̃', "~"),
    CEDILLA('̧', "¸"),
    CARON('̌', "ˇ"),
    MACRON('̄', "¯"),
    DIAERESIS('̈', "¨")
}

/**
 * Keys from a physical keyboard that have no character, used on the Fn page and in corners.
 * [hint] is the shorter text shown when the key sits in a corner.
 */
enum class SpecialKey(val label: String, val repeats: Boolean = false, val hint: String = label) {
    ESCAPE("Esc"),
    TAB("Tab"),
    HOME("Home", hint = "|←"),
    END("End", hint = "→|"),
    PAGE_UP("Pg up"),
    PAGE_DOWN("Pg dn"),
    INSERT("Ins"),
    FORWARD_DELETE("Del", repeats = true),
    LEFT("←", repeats = true),
    RIGHT("→", repeats = true),
    UP("↑", repeats = true),
    DOWN("↓", repeats = true),
    F1("F1"),
    F2("F2"),
    F3("F3"),
    F4("F4"),
    F5("F5"),
    F6("F6"),
    F7("F7"),
    F8("F8"),
    F9("F9"),
    F10("F10"),
    F11("F11"),
    F12("F12")
}

/** What a key does when it is activated. */
sealed interface KeyAction {
    data class Text(val text: String) : KeyAction

    data class Dead(val accent: Accent) : KeyAction

    data class Special(val key: SpecialKey) : KeyAction

    /** A command from the edit panel, such as copy or undo. */
    data class Edit(val command: EditCommand) : KeyAction

    data object Shift : KeyAction

    data object Delete : KeyAction

    data object Space : KeyAction

    data object Enter : KeyAction

    data object SwitchKeyboard : KeyAction

    /** One-shot Ctrl modifier for the next key. */
    data object Ctrl : KeyAction

    /** One-shot Alt modifier for the next key. */
    data object Alt : KeyAction

    /** Toggles the Fn page (F-keys, Esc, Tab, arrows, Home/End...). */
    data object Fn : KeyAction

    data object Emoji : KeyAction

    data object Settings : KeyAction

    /** Empty space between keys; never drawn or hit. */
    data object Gap : KeyAction
}

/**
 * Whether holding a key with this action keeps typing it: letters, numbers and symbols, plus the
 * Fn page's arrows and forward delete, but not whole phrases. (Delete has its own repeat, which speeds up the longer it is held.)
 */
val KeyAction.repeatsWhenHeld: Boolean
    get() = (this is KeyAction.Text && text.codePointCount(0, text.length) == 1) || (this is KeyAction.Special && key.repeats)

/** The small label for this action in a key's corner, also shown in the balloon while swiping to it. */
val KeyAction.cornerLabel: String
    get() = when (this) {
        is KeyAction.Text -> shortened(text)
        is KeyAction.Dead -> accent.spacing
        is KeyAction.Special -> key.hint
        is KeyAction.Edit -> command.label
        KeyAction.Ctrl -> "Ctrl"
        KeyAction.Alt -> "Alt"
        KeyAction.SwitchKeyboard -> "⌨︎"
        KeyAction.Emoji -> "☺︎"
        KeyAction.Settings -> "⚙︎"
        else -> ""
    }

/** The start of a phrase, short enough for a corner. Counts what is seen, so an emoji is never cut in half. */
private fun shortened(text: String): String {
    val ends = BreakIterator.getCharacterInstance().apply { setText(text) }
    val fourth = ends.next(4)
    return if (fourth == BreakIterator.DONE || fourth == text.length) text else text.substring(0, ends.preceding(fourth)) + "…"
}

/** Where an extra action sits on a key; swipe toward that corner to use it. */
enum class Corner(val title: String) {
    TOP_LEFT("Top left"),
    TOP_RIGHT("Top right"),
    BOTTOM_LEFT("Bottom left"),
    BOTTOM_RIGHT("Bottom right")
}

val Corner.isLeft get() = this == Corner.TOP_LEFT || this == Corner.BOTTOM_LEFT
val Corner.isTop get() = this == Corner.TOP_LEFT || this == Corner.TOP_RIGHT

/** The other corner on the same edge of the key. */
val Corner.beside
    get() = when (this) {
        Corner.TOP_LEFT -> Corner.TOP_RIGHT
        Corner.TOP_RIGHT -> Corner.TOP_LEFT
        Corner.BOTTOM_LEFT -> Corner.BOTTOM_RIGHT
        Corner.BOTTOM_RIGHT -> Corner.BOTTOM_LEFT
    }

/** What is in the corners of each spot (see [Key.spot]). */
typealias Corners = Map<String, Map<Corner, KeyAction>>

enum class KeyboardPage { LETTERS, NUMBERS, FN }

enum class KeyStyle { CHARACTER, FUNCTION, SPACE, ENTER, GAP }

/** A key, with its width measured in key units (a full row is [UNITS_PER_ROW] units wide). */
data class Key(
    val action: KeyAction,
    val label: String,
    val width: Float = 1f,
    val style: KeyStyle = KeyStyle.CHARACTER,
    val corners: Map<Corner, KeyAction> = emptyMap(),
    /** Where the key is, for its corners: the letter QWERTY has there, or the name of a bottom-row key. */
    val spot: String? = null
)

/**
 * What holding this key keeps typing, with the finger in [corner] (null = the key itself), or null
 * if it does not repeat. An accent corner repeats its plain mark (^^^^), since a dead key on its own
 * types nothing.
 */
fun Key.heldAction(corner: Corner?): KeyAction? {
    val target = if (corner == null) action else corners[corner] ?: return null
    return when {
        target is KeyAction.Dead -> KeyAction.Text(target.accent.spacing)
        target.repeatsWhenHeld -> target
        else -> null
    }
}

/** A row of keys. [inset] is empty space on each side, in key units. */
data class KeyRow(val keys: List<Key>, val inset: Float = 0f)

data class KeyboardLayout(val page: KeyboardPage, val rows: List<KeyRow>)

const val UNITS_PER_ROW = 10f

/** Letter arrangements to choose from in settings: the top, home and bottom letter rows. */
enum class LetterLayout(val label: String, val rows: List<String>) {
    QWERTY("QWERTY", listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")),
    QWERTZ("QWERTZ", listOf("qwertzuiop", "asdfghjkl", "yxcvbnm")),
    AZERTY("AZERTY", listOf("azertyuiop", "qsdfghjklm", "wxcvbn'")),
    DVORAK("Dvorak", listOf("',.pyfgcrl", "aoeuidhtns", "qjkxbmwvz")),
    COLEMAK("Colemak", listOf("qwfpgjluy;", "arstdhneio", "zxcvbkm")),
    COLEMAK_DH("Colemak-DH", listOf("qwfpbjluy;", "arstgmneio", "zxcdvkh")),
    WORKMAN("Workman", listOf("qdrwbjfup;", "ashtgyneoi", "zxmcvkl"));

    companion object {
        /** The layout saved under [name], or QWERTY if none (or an unknown one) was saved. */
        fun fromName(name: String?): LetterLayout = entries.firstOrNull { it.name == name } ?: QWERTY
    }
}

/** iPhone-style layouts with numbers, symbols and accents in the letters' corners (Unexpected Keyboard style). */
object Layouts {
    private val TL = Corner.TOP_LEFT
    private val TR = Corner.TOP_RIGHT
    private val BL = Corner.BOTTOM_LEFT
    private val BR = Corner.BOTTOM_RIGHT

    private fun t(s: String) = KeyAction.Text(s)

    private fun dead(accent: Accent) = KeyAction.Dead(accent)

    /**
     * Swipe-to-corner actions on the letter keys, placed as on Unexpected Keyboard: numbers along
     * the top row's top-right corners, accent dead keys under a s d f g h l (and above u), and the
     * symbols from the old 123 pages around them.
     */
    private val letterCorners: Corners = mapOf(
        "q" to mapOf(TR to t("1"), BR to KeyAction.Special(SpecialKey.ESCAPE)),
        "w" to mapOf(TL to t("~"), TR to t("2"), BL to t("@")),
        "e" to mapOf(TL to t("!"), TR to t("3"), BL to t("#"), BR to t("€")),
        "r" to mapOf(TR to t("4"), BL to t("$")),
        "t" to mapOf(TR to t("5"), BL to t("%")),
        "y" to mapOf(TR to t("6"), BL to t("^")),
        "u" to mapOf(TL to dead(Accent.DIAERESIS), TR to t("7"), BL to t("&")),
        "i" to mapOf(TR to t("8"), BL to t("*")),
        "o" to mapOf(TR to t("9"), BL to t("("), BR to t(")")),
        "p" to mapOf(TR to t("0")),
        "a" to mapOf(TL to KeyAction.Special(SpecialKey.TAB), TR to t("`"), BR to dead(Accent.GRAVE)),
        "s" to mapOf(BL to t("ß"), BR to dead(Accent.ACUTE)),
        "d" to mapOf(BR to dead(Accent.CIRCUMFLEX)),
        "f" to mapOf(BR to dead(Accent.TILDE)),
        "g" to mapOf(TR to t("-"), BL to t("_"), BR to dead(Accent.CEDILLA)),
        "h" to mapOf(TR to t("="), BL to t("+"), BR to dead(Accent.CARON)),
        "j" to mapOf(BL to t("{"), BR to t("}")),
        "k" to mapOf(BL to t("["), BR to t("]")),
        "l" to mapOf(TR to t("|"), BL to t("\\"), BR to dead(Accent.MACRON)),
        "c" to mapOf(TR to t("<"), BL to t(".")),
        "v" to mapOf(TR to t(">"), BL to t(",")),
        "b" to mapOf(TR to t("?"), BL to t("/")),
        "n" to mapOf(TR to t(":"), BL to t(";")),
        "m" to mapOf(TR to t("\""), BL to t("'"))
    )

    /**
     * The spots of each letter row, named as on QWERTY. The last ones only exist on layouts with longer
     * rows, such as Dvorak.
     */
    private val SPOTS = listOf("qwertyuiop", "asdfghjkl;", "zxcvbnm,.")

    /**
     * Letter keys for one row of [layout]. Corners belong to the spot, not the letter: each key gets
     * the corners of the QWERTY key in the same row and position, so numbers, symbols and accents
     * stay where they are whichever layout is picked.
     */
    private fun letterKeys(layout: LetterLayout, row: Int, width: Float): List<Key> {
        val spots = SPOTS[row]
        return layout.rows[row].mapIndexed { i, c ->
            val spot = spots[i].toString()
            Key(KeyAction.Text(c.toString()), c.toString(), width, corners = letterCorners[spot].orEmpty(), spot = spot)
        }
    }

    private fun chars(s: String, width: Float = 1f): List<Key> = s.map { Key(KeyAction.Text(it.toString()), it.toString(), width) }

    private fun special(key: SpecialKey, width: Float = 1f) = Key(KeyAction.Special(key), key.label, width, KeyStyle.FUNCTION)

    private val delete = Key(KeyAction.Delete, "delete", 1.5f, KeyStyle.FUNCTION)

    private val ctrlKey = Key(
        KeyAction.Ctrl,
        "Ctrl",
        1.25f,
        KeyStyle.FUNCTION,
        corners = mapOf(TL to KeyAction.Special(SpecialKey.HOME), TR to KeyAction.Special(SpecialKey.END)),
        spot = "ctrl"
    )

    private val enterKey = Key(
        KeyAction.Enter,
        "Return",
        2f,
        KeyStyle.ENTER,
        corners = mapOf(TL to KeyAction.Special(SpecialKey.PAGE_UP), BL to KeyAction.Special(SpecialKey.PAGE_DOWN)),
        spot = "return"
    )

    private val fnKey = Key(
        KeyAction.Fn,
        "Fn",
        1.25f,
        KeyStyle.FUNCTION,
        corners = mapOf(
            TL to KeyAction.Alt,
            TR to KeyAction.SwitchKeyboard,
            BL to KeyAction.Emoji,
            BR to KeyAction.Settings
        ),
        spot = "fn"
    )

    private val bottomRow = KeyRow(
        listOf(
            ctrlKey,
            fnKey,
            Key(KeyAction.Space, "Space", 5.5f, KeyStyle.SPACE),
            enterKey
        )
    )

    private fun buildLetters(layout: LetterLayout): KeyboardLayout {
        val (top, home, bottom) = layout.rows
        // Short home rows (9 letters) are centered. Long bottom rows (Dvorak's 9) narrow shift and
        // their letters; delete keeps its full width so its corner icons stay readable.
        val homeInset = (UNITS_PER_ROW - home.length) / 2
        val shiftWidth = if (bottom.length <= 7) 1.5f else 1f
        val bottomWidth = (UNITS_PER_ROW - shiftWidth - delete.width) / bottom.length
        val shift = Key(KeyAction.Shift, "shift", shiftWidth, KeyStyle.FUNCTION)
        val bottomDelete = delete
        return KeyboardLayout(
            KeyboardPage.LETTERS,
            listOf(
                KeyRow(letterKeys(layout, 0, UNITS_PER_ROW / top.length)),
                KeyRow(letterKeys(layout, 1, 1f), inset = homeInset),
                KeyRow(listOf(shift) + letterKeys(layout, 2, bottomWidth) + listOf(bottomDelete)),
                bottomRow
            )
        )
    }

    private val letterLayouts: Map<LetterLayout, KeyboardLayout> = LetterLayout.entries.associateWith { buildLetters(it) }

    /** The letters page in [layout]. */
    fun letters(layout: LetterLayout): KeyboardLayout = letterLayouts.getValue(layout)

    /** The QWERTY letters page. */
    val letters: KeyboardLayout get() = letters(LetterLayout.QWERTY)

    /** Shown on its own for number, phone and date fields; there is no key that switches to it. */
    val numbers = KeyboardLayout(
        KeyboardPage.NUMBERS,
        listOf(
            KeyRow(chars("1234567890")),
            KeyRow(chars("-/:;()$&@\"")),
            KeyRow(chars("+*#.,", 1.7f) + listOf(delete)),
            bottomRow
        )
    )

    val fn = KeyboardLayout(
        KeyboardPage.FN,
        listOf(
            KeyRow((1..10).map { special(SpecialKey.valueOf("F$it")) }),
            KeyRow(
                listOf(
                    SpecialKey.ESCAPE,
                    SpecialKey.TAB,
                    SpecialKey.HOME,
                    SpecialKey.END,
                    SpecialKey.PAGE_UP,
                    SpecialKey.PAGE_DOWN,
                    SpecialKey.INSERT,
                    SpecialKey.F11,
                    SpecialKey.F12
                ).map { special(it) },
                inset = 0.5f
            ),
            KeyRow(
                listOf(SpecialKey.LEFT, SpecialKey.DOWN, SpecialKey.UP, SpecialKey.RIGHT).map { special(it, 1.5f) } +
                    listOf(special(SpecialKey.FORWARD_DELETE, 2.5f), delete)
            ),
            bottomRow
        )
    )

    /** Every spot with corners of its own, with the corners it has unless the user changes them. */
    val defaultCorners: Corners =
        SPOTS.flatMap { row -> row.map { it.toString() } }.associateWith { letterCorners[it].orEmpty() } +
            listOf(ctrlKey, fnKey, enterKey).associate { it.spot!! to it.corners }

    private var custom: Corners = defaultCorners
    private val customPages = HashMap<Pair<KeyboardPage, LetterLayout>, KeyboardLayout>()

    /** A page of keys with these [corners]. The same arguments give the same object until the corners change. */
    fun forPage(page: KeyboardPage, layout: LetterLayout = LetterLayout.QWERTY, corners: Corners = defaultCorners): KeyboardLayout {
        val original = when (page) {
            KeyboardPage.LETTERS -> letters(layout)
            KeyboardPage.NUMBERS -> numbers
            KeyboardPage.FN -> fn
        }
        if (corners == defaultCorners) return original
        if (corners != custom) {
            custom = corners
            customPages.clear()
        }
        return customPages.getOrPut(page to layout) {
            original.copy(rows = original.rows.map { row -> row.copy(keys = row.keys.map { it.withCorners(corners) }) })
        }
    }

    private fun Key.withCorners(corners: Corners) = if (spot == null) this else copy(corners = corners[spot].orEmpty())
}
