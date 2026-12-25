package app.tecla.keyboard.settings

import app.tecla.keyboard.logic.RepeatTiming
import app.tecla.keyboard.model.Corners
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.model.EditSlot
import app.tecla.keyboard.model.LetterLayout

enum class ThemeChoice { BLACKOUT, DARK, LIGHT, SYSTEM }

/** Milliseconds between repeats for [perSecond] repeats a second. */
fun intervalForRate(perSecond: Int): Long = 1000L / perSecond

/** The settings the keyboard uses, read from [SettingsSpec]. */
data class KeyboardSettings(
    val theme: ThemeChoice,
    val keyHeightDp: Int,
    val keyHeightLandscapeDp: Int,
    val labelScale: Float,
    val keyPreview: Boolean,
    val cornerHints: Boolean,
    val hintStrength: Int,
    val enterLabels: Boolean,
    val letterLayout: LetterLayout,
    val corners: Corners,
    val haptics: Boolean,
    val autoCaps: Boolean,
    val autoCapsTapTurnsOff: Boolean,
    val numbersPage: Boolean,
    val cornerSwipes: Boolean,
    val cornerSwipeDp: Int,
    val navigationCorners: Boolean,
    val keyRepeat: Boolean,
    val deleteRepeat: Boolean,
    val repeatTiming: RepeatTiming,
    val deleteSwipes: Boolean,
    val deleteSwipeDp: Int,
    val deleteSwipeRepeat: Boolean,
    val wordRepeatMs: Long,
    val trackpad: Boolean,
    val trackpadLongPressMs: Long,
    val trackpadSlideDp: Int,
    val cursorStepXDp: Float,
    val cursorStepYDp: Float,
    val cursorStays: Boolean,
    val twoFingerSelect: Boolean,
    val pull: Boolean,
    val pullDp: Int,
    val pullChoices: Int,
    val pullSpace: Boolean,
    val glide: Boolean,
    val glideDp: Int,
    val glideFlickMs: Long,
    val glidePhrases: Boolean,
    val glideRestMs: Long,
    val glideLearn: Boolean,
    val glideSpace: Boolean,
    val glideTrail: Boolean,
    val glideTrailDp: Int,
    val glidePreview: Boolean,
    val learnWords: Boolean,
    /** Codes of the languages whose common words are offered. */
    val wordLanguages: Set<String>,
    val editKeys: Boolean,
    val clipCount: Int,
    /** What each button on the edit panel does. */
    val editCommands: Map<EditSlot, EditCommand>,
    val ctrlHold: Boolean,
    val shortcutShift: Boolean,
    val fnLongPress: Boolean,
    val fnLongPressMs: Long,
    val settingsSearch: Boolean,
    val emojiRecentsMax: Int
) {
    companion object {
        fun read(source: SettingsSource): KeyboardSettings = with(SettingsSpec) {
            KeyboardSettings(
                theme = ThemeChoice.valueOf(THEME.read(source).uppercase()),
                keyHeightDp = KEY_HEIGHT.read(source),
                keyHeightLandscapeDp = KEY_HEIGHT_LANDSCAPE.read(source),
                labelScale = LABEL_SIZE.read(source) / 100f,
                keyPreview = KEY_PREVIEW.read(source),
                cornerHints = CORNER_HINTS.read(source),
                hintStrength = HINT_STRENGTH.read(source),
                enterLabels = ENTER_LABELS.read(source),
                letterLayout = LetterLayout.fromName(LETTER_LAYOUT.read(source)),
                corners = CORNERS.groupBy { it.spot }.mapValues { (_, all) ->
                    buildMap { for (s in all) s.read(source)?.let { put(s.corner, it) } }
                },
                haptics = HAPTICS.read(source),
                autoCaps = AUTO_CAPS.read(source),
                autoCapsTapTurnsOff = SHIFT_AFTER_AUTO_CAPS.read(source) == "off",
                numbersPage = NUMBERS_PAGE.read(source),
                cornerSwipes = CORNER_SWIPES.read(source),
                cornerSwipeDp = CORNER_SWIPE_DISTANCE.read(source),
                navigationCorners = NAVIGATION_CORNERS.read(source),
                keyRepeat = KEY_REPEAT.read(source),
                deleteRepeat = DELETE_REPEAT.read(source),
                repeatTiming = RepeatTiming(
                    keyDelayMs = KEY_REPEAT_DELAY.read(source).toLong(),
                    keyIntervalMs = intervalForRate(KEY_REPEAT_RATE.read(source)),
                    deleteDelayMs = DELETE_REPEAT_DELAY.read(source).toLong(),
                    deleteIntervalMs = intervalForRate(DELETE_REPEAT_RATE.read(source)),
                    deleteFastIntervalMs = intervalForRate(DELETE_FAST_RATE.read(source)),
                    deleteFastAfter = DELETE_FAST_AFTER.read(source)
                ),
                deleteSwipes = DELETE_SWIPES.read(source),
                deleteSwipeDp = DELETE_SWIPE_DISTANCE.read(source),
                deleteSwipeRepeat = DELETE_SWIPE_REPEAT.read(source),
                wordRepeatMs = WORD_REPEAT_INTERVAL.read(source).toLong(),
                trackpad = TRACKPAD.read(source),
                trackpadLongPressMs = TRACKPAD_LONG_PRESS.read(source).toLong(),
                trackpadSlideDp = TRACKPAD_SLIDE_DISTANCE.read(source),
                cursorStepXDp = CURSOR_STEP_X.read(source).toFloat(),
                cursorStepYDp = CURSOR_STEP_Y.read(source).toFloat(),
                cursorStays = CURSOR_STAYS.read(source),
                twoFingerSelect = TWO_FINGER_SELECT.read(source),
                pull = PULL.read(source),
                pullDp = PULL_DISTANCE.read(source),
                pullChoices = PULL_CHOICES.read(source),
                pullSpace = PULL_SPACE.read(source),
                glide = GLIDE.read(source),
                glideDp = GLIDE_DISTANCE.read(source),
                glideFlickMs = GLIDE_FLICK.read(source).toLong(),
                glidePhrases = GLIDE_PHRASES.read(source),
                glideRestMs = GLIDE_REST.read(source).toLong(),
                glideLearn = GLIDE_LEARN.read(source),
                glideSpace = GLIDE_SPACE.read(source),
                glideTrail = GLIDE_TRAIL.read(source),
                glideTrailDp = GLIDE_TRAIL_WIDTH.read(source),
                glidePreview = GLIDE_PREVIEW.read(source),
                learnWords = LEARN_WORDS.read(source),
                wordLanguages = WORD_LANGUAGES.filterValues { it.read(source) }.keys,
                editKeys = EDIT_KEYS.read(source),
                clipCount = CLIP_COUNT.read(source),
                editCommands = EDIT_COMMANDS.mapValues { (_, setting) -> EditCommand.valueOf(setting.read(source)) },
                ctrlHold = CTRL_HOLD.read(source),
                shortcutShift = SHORTCUT_SHIFT.read(source),
                fnLongPress = FN_LONG_PRESS.read(source),
                fnLongPressMs = FN_LONG_PRESS_TIME.read(source).toLong(),
                settingsSearch = SETTINGS_SEARCH.read(source),
                emojiRecentsMax = EMOJI_RECENTS.read(source)
            )
        }

        val DEFAULT: KeyboardSettings = read(MapSource(emptyMap<String, Any>()))
    }
}
