package app.tecla.keyboard.settings

import androidx.annotation.DrawableRes
import app.tecla.keyboard.R
import app.tecla.keyboard.logic.CursorSpeed
import app.tecla.keyboard.model.Corner
import app.tecla.keyboard.model.CornerCodec
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.model.EditSlot
import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.model.Layouts
import app.tecla.keyboard.model.LetterLayout

/** Where saved settings are read from: SharedPreferences in the app, a plain map in tests. */
interface SettingsSource {
    fun bool(key: String): Boolean?
    fun int(key: String): Int?
    fun string(key: String): String?
}

/** Reads settings from a map such as [android.content.SharedPreferences.getAll]; values of the wrong type are ignored. */
class MapSource(private val values: Map<String, *>) : SettingsSource {
    override fun bool(key: String) = values[key] as? Boolean
    override fun int(key: String) = values[key] as? Int
    override fun string(key: String) = values[key] as? String
}

/** A row on the settings screen. [keywords] are other words people may search for it with. */
sealed interface Row {
    val title: String
    val summary: String
    val keywords: String
}

/** One setting on the settings screen. [key] is its SharedPreferences key. */
sealed interface Setting : Row {
    val key: String
}

data class Toggle(
    override val key: String,
    override val title: String,
    override val summary: String,
    val default: Boolean,
    override val keywords: String = ""
) : Setting {
    fun read(source: SettingsSource): Boolean = source.bool(key) ?: default
}

/** A whole number picked with a slider, from [min] to [max] in steps of [step], shown in [unit]. */
data class Slider(
    override val key: String,
    override val title: String,
    override val summary: String,
    val default: Int,
    val min: Int,
    val max: Int,
    val unit: String,
    val step: Int = 1,
    override val keywords: String = ""
) : Setting {
    fun read(source: SettingsSource): Int = (source.int(key) ?: default).coerceIn(min, max)
}

data class Option(val value: String, val label: String)

/** One of a list of [options], saved as the option's value. */
data class Choice(
    override val key: String,
    override val title: String,
    override val summary: String,
    val default: String,
    val options: List<Option>,
    override val keywords: String = ""
) : Setting {
    fun read(source: SettingsSource): String = source.string(key)?.takeIf { v -> options.any { it.value == v } } ?: default
}

/** What sits in one [corner] of the key at [spot]; edited on a page of its own. */
data class CornerSetting(val spot: String, val corner: Corner, val default: KeyAction?) : Setting {
    override val key = "corner_${spot}_${corner.name.lowercase()}"
    override val title = "${corner.title} of $spot"
    override val summary = "What swiping to this corner does"
    override val keywords = ""

    fun read(source: SettingsSource): KeyAction? =
        source.string(key)?.takeIf { CornerCodec.isValid(it) }.let { if (it == null) default else CornerCodec.decode(it) }
}

/** A page of settings, with the icon it has in the list of pages. */
data class Section(
    override val title: String,
    override val summary: String,
    @param:DrawableRes val icon: Int,
    val items: List<Setting>,
    override val keywords: String = ""
) : Row {
    /** Corners are changed on a picture of the keyboard instead of in a list. */
    val isCorners get() = items.first() is CornerSetting
}

/** The buttons at the end of the list of pages. */
enum class ResetAction(
    override val title: String,
    override val summary: String,
    @param:DrawableRes val icon: Int,
    override val keywords: String
) : Row {
    CLEAR_RECENT_EMOJI(
        "Clear recent emoji",
        "Forget the emoji you used recently",
        R.drawable.ic_settings_recent,
        "delete remove history smileys privacy"
    ),
    FORGET_WORDS(
        "Forget learned words",
        "Delete every word the keyboard learned from your typing, and how you swipe",
        R.drawable.ic_settings_forget,
        "clear remove erase history dictionary privacy data"
    ),
    RESET_ALL(
        "Reset all settings",
        "Put every setting back to its default",
        R.drawable.ic_settings_reset,
        "restore defaults original factory"
    );

    companion object {
        const val HEADING = "Reset"
    }
}

/**
 * Every setting, with its default, limits and the text shown on the settings screen. The defaults
 * keep the keyboard working exactly as it does without settings.
 */
object SettingsSpec {
    // ------------------------------------------------------------ look
    val THEME = Choice(
        "theme",
        "Theme",
        "Colors of the keyboard",
        default = "blackout",
        options = listOf(
            Option("blackout", "Blackout (pure black)"),
            Option("dark", "Dark"),
            Option("light", "Light"),
            Option("system", "Follow system (light or blackout)")
        ),
        keywords = "color colour night mode black white background skin appearance amoled"
    )
    val KEY_HEIGHT =
        Slider(
            "key_height",
            "Key height",
            "Height of each row of keys, in dp",
            54,
            36,
            80,
            "dp",
            keywords = "size big bigger small smaller tall taller keyboard rows"
        )
    val KEY_HEIGHT_LANDSCAPE = Slider(
        "key_height_landscape",
        "Key height in landscape",
        "Height of each row of keys when the phone is sideways, in dp",
        54,
        28,
        80,
        "dp",
        keywords = "size big bigger small smaller horizontal rotate sideways"
    )
    val LABEL_SIZE =
        Slider(
            "label_size",
            "Key text size",
            "Size of the letters and symbols on the keys, in %",
            100,
            70,
            150,
            "%",
            step = 5,
            keywords = "font letters big bigger small smaller"
        )
    val KEY_PREVIEW =
        Toggle(
            "key_preview",
            "Key preview",
            "Show a magnified key above your finger while you press it",
            true,
            keywords = "popup pop-up balloon bubble magnify zoom"
        )
    val CORNER_HINTS =
        Toggle(
            "corner_hints",
            "Corner symbols on letters",
            "Show the numbers, symbols and accents in the letters' corners",
            true,
            keywords = "hints labels numbers accents hide show"
        )
    val HINT_STRENGTH =
        Slider(
            "hint_strength",
            "Corner symbol strength",
            "How strongly the symbols in the corners stand out",
            100,
            40,
            200,
            "%",
            step = 10,
            keywords = "hints opacity brightness contrast visible faint"
        )
    val ENTER_LABELS =
        Toggle(
            "enter_labels",
            "Words on the return key",
            "Show Go, Search, Send, Done, Next or Previous instead of the arrow",
            true,
            keywords = "enter go search send done arrow"
        )

    // ------------------------------------------------------------ layout
    val LETTER_LAYOUT = Choice(
        "letter_layout",
        "Keyboard layout",
        "Where the letters are; numbers, symbols and accents stay in the same spots",
        default = LetterLayout.QWERTY.name,
        options = LetterLayout.entries.map { Option(it.name, it.label) },
        keywords = "letters arrangement language german french change switch"
    )

    // ------------------------------------------------------------ typing
    val HAPTICS =
        Toggle(
            "haptics",
            "Vibrate on key press",
            "Haptic feedback when you touch a key (also needs touch feedback on in Android settings)",
            true,
            keywords = "vibration haptic feedback buzz tap touch"
        )
    val AUTO_CAPS =
        Toggle(
            "auto_caps",
            "Auto-capitalization",
            "Turn on shift at the start of a sentence",
            true,
            keywords = "autocaps caps capitals uppercase big letters automatic sentence"
        )
    val SHIFT_AFTER_AUTO_CAPS = Choice(
        "shift_after_auto_caps",
        "Tapping shift after auto-capitalization",
        "What a tap on shift does when shift is only on because a sentence is starting",
        default = "caps_lock",
        options = listOf(
            Option("caps_lock", "Turns on caps lock"),
            Option("off", "Turns shift off (like the iPhone)")
        ),
        keywords = "caps capitals uppercase big letters"
    )
    val NUMBERS_PAGE =
        Toggle(
            "numbers_page",
            "Number pad in number fields",
            "Open the numbers page in number, phone and date fields",
            true,
            keywords = "numpad numeric digits phone pin dial"
        )
    val CORNER_SWIPES = Toggle(
        "corner_swipes",
        "Corner swipes on letters",
        "Swipe from a letter toward a corner for its number, symbol or accent (the Fn key's corners always work)",
        true,
        keywords = "flick gestures numbers symbols accents"
    )
    val CORNER_SWIPE_DISTANCE = Slider(
        "corner_swipe_distance",
        "Corner swipe distance",
        "How far to swipe before a corner is picked, in dp",
        16,
        6,
        40,
        "dp",
        keywords = "flick gestures sensitivity length"
    )

    val NAVIGATION_CORNERS = Toggle(
        "navigation_corners",
        "Corner swipes on Ctrl and Return",
        "Swipe Ctrl to its top corners for Home and End, and Return to its left corners for Page Up and Page Down",
        true,
        keywords = "control enter home end page up down"
    )

    // ------------------------------------------------------------ hold to repeat
    val KEY_REPEAT =
        Toggle(
            "key_repeat",
            "Hold keys to repeat",
            "Holding a letter, number, symbol, accent or arrow keeps typing it",
            true,
            keywords = "long press repeating letters arrows"
        )
    val KEY_REPEAT_DELAY =
        Slider(
            "key_repeat_delay",
            "Key repeat delay",
            "How long to hold a key before it repeats, in ms",
            400,
            150,
            1000,
            "ms",
            step = 10,
            keywords = "long press hold time"
        )
    val KEY_REPEAT_RATE =
        Slider(
            "key_repeat_rate",
            "Key repeat speed",
            "Characters per second while a key repeats",
            30,
            5,
            60,
            "per second",
            keywords = "hold rate fast slow"
        )
    val DELETE_REPEAT =
        Toggle(
            "delete_repeat",
            "Hold delete to repeat",
            "Holding delete keeps deleting letters",
            true,
            keywords = "backspace erase long press"
        )
    val DELETE_REPEAT_DELAY = Slider(
        "delete_repeat_delay",
        "Delete repeat delay",
        "How long to hold delete (or a delete swipe) before it repeats, in ms",
        400,
        150,
        1000,
        "ms",
        step = 10,
        keywords = "backspace erase long press hold time"
    )
    val DELETE_REPEAT_RATE =
        Slider(
            "delete_repeat_rate",
            "Delete speed",
            "Letters per second when delete starts repeating",
            30,
            5,
            60,
            "per second",
            keywords = "backspace erase hold rate fast slow"
        )
    val DELETE_FAST_RATE =
        Slider(
            "delete_fast_rate",
            "Delete top speed",
            "Letters per second after delete speeds up",
            75,
            5,
            120,
            "per second",
            keywords = "backspace erase hold rate fast faster"
        )
    val DELETE_FAST_AFTER =
        Slider(
            "delete_fast_after",
            "Speed up after",
            "Letters deleted at the starting speed before speeding up",
            12,
            0,
            60,
            "letters",
            keywords = "delete backspace erase hold faster accelerate"
        )

    // ------------------------------------------------------------ delete swipes
    val DELETE_SWIPES = Toggle(
        "delete_swipes",
        "Delete swipes",
        "Swipe delete to its top corners for words, bottom-left for the line, bottom-right for a letter forwards",
        true,
        keywords = "backspace erase gestures word line"
    )
    val DELETE_SWIPE_DISTANCE =
        Slider(
            "delete_swipe_distance",
            "Delete swipe distance",
            "How far to swipe on delete before a swipe is picked, in dp",
            18,
            8,
            48,
            "dp",
            keywords = "backspace gestures sensitivity length"
        )
    val DELETE_SWIPE_REPEAT =
        Toggle(
            "delete_swipe_repeat",
            "Hold a delete swipe to repeat",
            "Keep the finger out to keep deleting",
            true,
            keywords = "backspace erase gestures"
        )
    val WORD_REPEAT_INTERVAL =
        Slider(
            "word_repeat_interval",
            "Word repeat interval",
            "Time between words while a word swipe repeats, in ms",
            230,
            80,
            800,
            "ms",
            step = 10,
            keywords = "delete backspace erase hold speed fast slow"
        )

    // ------------------------------------------------------------ space bar
    val TRACKPAD =
        Toggle(
            "trackpad",
            "Space-bar cursor",
            "Slide or long-press space to move the cursor",
            true,
            keywords = "spacebar trackpad touchpad arrows move caret"
        )
    val TRACKPAD_LONG_PRESS =
        Slider(
            "trackpad_long_press",
            "Space long-press time",
            "How long to hold space before the cursor moves, in ms",
            350,
            150,
            1000,
            "ms",
            step = 10,
            keywords = "spacebar trackpad hold delay cursor"
        )
    val TRACKPAD_SLIDE_DISTANCE =
        Slider(
            "trackpad_slide_distance",
            "Space slide distance",
            "How far to slide on space before the cursor moves, in dp",
            12,
            4,
            40,
            "dp",
            keywords = "spacebar trackpad sensitivity cursor"
        )
    val CURSOR_STEP_X = Slider(
        "cursor_step_x",
        "Cursor speed: letters",
        "Finger travel for one letter, in dp (smaller is faster)",
        CursorSpeed.STEP_X_DP.toInt(),
        4,
        40,
        "dp",
        keywords = "trackpad sensitivity fast slow horizontal"
    )
    val CURSOR_STEP_Y = Slider(
        "cursor_step_y",
        "Cursor speed: lines",
        "Finger travel for one line, in dp (smaller is faster)",
        CursorSpeed.STEP_Y_DP.toInt(),
        10,
        80,
        "dp",
        keywords = "trackpad sensitivity fast slow vertical"
    )
    val CURSOR_STAYS = Toggle(
        "cursor_stays",
        "Stay in the text field",
        "Stop at the start and end of the text, instead of scrolling the page or jumping to another field",
        true,
        keywords = "cursor trackpad scroll jump"
    )
    val TWO_FINGER_SELECT =
        Toggle(
            "two_finger_select",
            "Second finger selects",
            "While moving the cursor, tap a second finger to start or stop selecting",
            true,
            keywords = "two fingers selection highlight text"
        )

    // ------------------------------------------------------------ swipe typing
    val GLIDE = Toggle(
        "glide",
        "Swipe to write words",
        "Slide a finger through the letters of a word and lift it at the end. Short swipes still reach the corner symbols",
        true,
        keywords = "glide swype gesture slide flow swiping"
    )
    val GLIDE_DISTANCE = Slider(
        "glide_distance",
        "Where a word starts",
        "How far a slower swipe towards a corner symbol may go before it counts as a word, in dp",
        60,
        30,
        120,
        "dp",
        keywords = "glide sensitivity length"
    )
    val GLIDE_FLICK = Slider(
        "glide_flick",
        "Quick swipes are corners",
        "A straight swipe quicker than this types the corner symbol, however far it goes, unless it stops on a letter. " +
            "Raise it if corner symbols turn into words, lower it if short words turn into symbols; 0 turns this off",
        250,
        0,
        400,
        "ms",
        step = 25,
        keywords = "glide flick symbols fast speed"
    )
    val GLIDE_PHRASES = Toggle(
        "glide_phrases",
        "Several words in one swipe",
        "Slide over the space bar to start the next word, or over delete to take the last one back, without lifting the finger",
        true,
        keywords = "glide phrase sentence"
    )
    val GLIDE_REST = Slider(
        "glide_rest",
        "Rest for the next word",
        "Rest on the last letter of a word for this long, then go straight on to the next word without the space bar. " +
            "Raise it if words break in two; 0 turns this off",
        200,
        0,
        800,
        "ms",
        step = 25,
        keywords = "glide phrase pause stop wait delay"
    )
    val GLIDE_LEARN = Toggle(
        "glide_learn",
        "Learn how you swipe",
        "Where your finger lands, the languages you write and the words you correct. Kept only on this phone",
        true,
        keywords = "glide personal habits privacy"
    )
    val GLIDE_SPACE = Toggle(
        "glide_space",
        "Space after a swiped word",
        "Add a space after the word; typing punctuation next removes it again",
        true,
        keywords = "glide automatic spacing"
    )
    val GLIDE_TRAIL =
        Toggle("glide_trail", "Show the line", "Draw the line of the finger over the keys", true, keywords = "glide trail path trace draw")
    val GLIDE_TRAIL_WIDTH =
        Slider("glide_trail_width", "Thickness of the line", "In dp", 9, 2, 20, "dp", keywords = "glide trail thick thin width size")
    val GLIDE_PREVIEW =
        Toggle("glide_preview", "Show the word while swiping", "Above the keys, before you lift the finger", true, keywords = "glide popup")

    // ------------------------------------------------------------ finishing words
    val PULL = Toggle(
        "pull",
        "Pull up on space to finish the word",
        "Type a few letters, then swipe up on the space bar; slide sideways to choose. After a swiped word, shows what else it could be",
        true,
        keywords = "autocomplete complete suggestions predictions autocorrect correction spelling spell accents fix"
    )
    val PULL_DISTANCE =
        Slider(
            "pull_distance",
            "Pull distance",
            "How far to swipe up on space, in dp",
            20,
            10,
            60,
            "dp",
            keywords = "autocomplete suggestions sensitivity length"
        )
    val PULL_CHOICES =
        Slider(
            "pull_choices",
            "Words to choose from",
            "How many words to show while pulling",
            5,
            1,
            5,
            "words",
            keywords = "autocomplete suggestions predictions number count"
        )
    val PULL_SPACE = Toggle(
        "pull_space",
        "Space after a finished word",
        "Add a space after the word; typing punctuation next removes it again",
        true,
        keywords = "autocomplete automatic spacing"
    )
    val LEARN_WORDS = Toggle(
        "learn_words",
        "Learn my words",
        "Remember the words you type, only on this phone. Never in passwords or private fields, and never anything with digits",
        true,
        keywords = "personal dictionary suggestions history privacy remember"
    )

    /** The languages with starter words, by code. Mixing them is fine: the ones being written come first. */
    val WORD_LANGUAGES: Map<String, Toggle> =
        listOf("en" to "English", "es" to "Spanish", "fr" to "French", "it" to "Italian", "pt" to "Portuguese").associate { (code, name) ->
            val summary = "Offer common $name words. The languages you write in come first"
            code to Toggle("words_$code", "$name words", summary, true, keywords = "language suggestions $code")
        }

    // ------------------------------------------------------------ edit panel
    val EDIT_KEYS = Toggle(
        "edit_keys",
        "Edit panel while moving the cursor",
        "While you hold space, the keys turn into buttons to copy, paste, undo and more. " +
            "Off: a second finger starts or stops selecting",
        true,
        keywords = "clipboard toolbar cut select redo buttons"
    )
    val CLIP_COUNT = Slider(
        "clip_count",
        "Recent copies shown",
        "How many copied texts to show on the edit panel, kept in memory only (0 turns it off). Passwords marked as sensitive are skipped",
        4,
        0,
        6,
        "copies",
        keywords = "clipboard history paste"
    )

    /** What each button on the edit panel does. */
    val EDIT_COMMANDS: Map<EditSlot, Choice> = EditSlot.entries.associateWith { slot ->
        Choice(
            "edit_${slot.id}",
            slot.title,
            "What this button on the edit panel does",
            default = slot.default.name,
            options = EditCommand.entries.map { Option(it.name, it.title) }
        )
    }

    // ------------------------------------------------------------ shortcuts
    val CTRL_HOLD =
        Toggle(
            "ctrl_hold",
            "Hold Ctrl for shortcuts",
            "Hold Ctrl while pressing keys, as well as tapping it first",
            true,
            keywords = "control combination hotkey"
        )
    val SHORTCUT_SHIFT =
        Toggle(
            "shortcut_shift",
            "Shift in shortcuts",
            "Use Shift with Ctrl, Alt, Tab, Home, End and the arrows (Ctrl+Shift+V)",
            true,
            keywords = "control combination hotkey"
        )

    // ------------------------------------------------------------ fn and emoji
    val FN_LONG_PRESS =
        Toggle(
            "fn_long_press",
            "Hold Fn to pick a keyboard",
            "Long-press Fn to open the keyboard picker",
            true,
            keywords = "function switch change input method long press"
        )
    val FN_LONG_PRESS_TIME =
        Slider(
            "fn_long_press_time",
            "Fn long-press time",
            "How long to hold Fn, in ms",
            450,
            200,
            1500,
            "ms",
            step = 10,
            keywords = "function hold delay"
        )
    val SETTINGS_SEARCH = Toggle(
        "settings_search",
        "Search when opening settings",
        "The settings button on the keyboard opens the settings with the search bar ready to type in",
        true,
        keywords = "find bar button gear focus"
    )
    val EMOJI_RECENTS =
        Slider(
            "emoji_recents",
            "Recent emoji kept",
            "How many recent emoji to remember (0 turns recents off)",
            40,
            0,
            100,
            "emoji",
            keywords = "smileys emoticons history number count"
        )

    val CORNERS: List<CornerSetting> = Layouts.defaultCorners.flatMap { (spot, corners) ->
        Corner.entries.map { CornerSetting(spot, it, corners[it]) }
    }

    /** The pages in the order they are listed, in groups that belong together. */
    val groups = listOf(
        listOf(
            Section(
                "Look",
                "Theme, key size, corner symbols",
                R.drawable.ic_settings_look,
                listOf(THEME, KEY_HEIGHT, KEY_HEIGHT_LANDSCAPE, LABEL_SIZE, KEY_PREVIEW, CORNER_HINTS, HINT_STRENGTH, ENTER_LABELS)
            ),
            Section(
                "Layout",
                "QWERTY, QWERTZ, AZERTY, Dvorak, Colemak…",
                R.drawable.ic_settings_layout,
                listOf(LETTER_LAYOUT)
            ),
            Section(
                "Corner symbols",
                "Choose what is in every key's corners",
                R.drawable.ic_settings_corners,
                CORNERS,
                keywords = "change customize custom remap assign phrase text symbols numbers accents"
            )
        ),
        listOf(
            Section(
                "Typing",
                "Vibration, capitals, corner swipes",
                R.drawable.ic_settings_typing,
                listOf(HAPTICS, AUTO_CAPS, SHIFT_AFTER_AUTO_CAPS, NUMBERS_PAGE, CORNER_SWIPES, CORNER_SWIPE_DISTANCE, NAVIGATION_CORNERS)
            ),
            Section(
                "Swipe typing",
                "Slide through the letters to write a word",
                R.drawable.ic_settings_glide,
                listOf(
                    GLIDE,
                    GLIDE_PHRASES,
                    GLIDE_REST,
                    GLIDE_LEARN,
                    GLIDE_FLICK,
                    GLIDE_DISTANCE,
                    GLIDE_SPACE,
                    GLIDE_TRAIL,
                    GLIDE_TRAIL_WIDTH,
                    GLIDE_PREVIEW
                )
            ),
            Section(
                "Hold to repeat",
                "Delays and speeds for keys and delete",
                R.drawable.ic_settings_repeat,
                listOf(
                    KEY_REPEAT,
                    KEY_REPEAT_DELAY,
                    KEY_REPEAT_RATE,
                    DELETE_REPEAT,
                    DELETE_REPEAT_DELAY,
                    DELETE_REPEAT_RATE,
                    DELETE_FAST_RATE,
                    DELETE_FAST_AFTER
                )
            ),
            Section(
                "Delete swipes",
                "Words, lines and letters forward",
                R.drawable.ic_edit_delete,
                listOf(DELETE_SWIPES, DELETE_SWIPE_DISTANCE, DELETE_SWIPE_REPEAT, WORD_REPEAT_INTERVAL)
            )
        ),
        listOf(
            Section(
                "Space bar",
                "Moving the cursor",
                R.drawable.ic_settings_space,
                listOf(
                    TRACKPAD,
                    TRACKPAD_LONG_PRESS,
                    TRACKPAD_SLIDE_DISTANCE,
                    CURSOR_STEP_X,
                    CURSOR_STEP_Y,
                    CURSOR_STAYS,
                    TWO_FINGER_SELECT
                )
            ),
            Section(
                "Finish words",
                "Swipe up on space to complete, accent or fix a word",
                R.drawable.ic_settings_words,
                listOf(PULL, PULL_DISTANCE, PULL_CHOICES, PULL_SPACE)
            ),
            Section(
                "Dictionary",
                "Languages and learned words",
                R.drawable.ic_settings_dictionary,
                listOf(LEARN_WORDS) + WORD_LANGUAGES.values
            ),
            Section(
                "Edit panel",
                "Hold space to copy, paste, undo, move lines…",
                R.drawable.ic_settings_panel,
                listOf(EDIT_KEYS, CLIP_COUNT) + EDIT_COMMANDS.values
            )
        ),
        listOf(
            Section(
                "Shortcuts",
                "Ctrl and shift",
                R.drawable.ic_settings_shortcuts,
                listOf(CTRL_HOLD, SHORTCUT_SHIFT)
            ),
            Section(
                "Fn key",
                "Keyboard picker and settings button",
                R.drawable.ic_settings_fn,
                listOf(FN_LONG_PRESS, FN_LONG_PRESS_TIME, SETTINGS_SEARCH)
            ),
            Section("Emoji", "Recent emoji", R.drawable.ic_settings_emoji, listOf(EMOJI_RECENTS))
        )
    )

    val sections = groups.flatten()

    val all: List<Setting> = sections.flatMap { it.items }
}
