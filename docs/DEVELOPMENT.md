# Developing Tecla

## Checks

```bash
./gradlew ktlintCheck testDebugUnitTest lintDebug
```

Use `./gradlew ktlintFormat` to auto-format.

## Code layout

- `model/` – key layouts and touch geometry (pure Kotlin, unit-tested).
- `settings/` – every setting with its default and limits (`SettingsSpec`), read into `KeyboardSettings` (pure Kotlin, unit-tested). The settings screen is built from this list. `SettingsSearch` finds settings by their text, their options and their `keywords`, so give a new setting the other words people may call it.
- `logic/` – shift, accents, text-deletion rules, emoji data and gesture trackers (pure Kotlin, unit-tested).
- `ui/KeyboardView.kt` – drawing and touch handling; `ui/EmojiPane.kt` – the emoji picker.
- `WordBook.kt` – loads and saves the words that can be finished.
- `TeclaImeService.kt` – the input method service that talks to apps; `SettingsActivity.kt` – the settings screen.

## Logo

The app icon is `ic_launcher_foreground.xml` on the `ic_launcher_background` color. `docs/images/logo.svg` is the same
drawing for the web, so change them together.

## Emoji data

`app/src/main/assets/emoji.txt` is generated from Unicode's emoji list:

```bash
python tools/generate_emoji.py path/to/emoji-test.txt
```

Download `emoji-test.txt` from <https://unicode.org/Public/emoji/latest/emoji-test.txt>.

## Word lists

`app/src/main/assets/words/` holds the starter words for finishing words, taken
from [wordfreq](https://github.com/rspeer/wordfreq) by Robyn Speer under
[CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). See
[NOTICE.txt](../app/src/main/assets/words/NOTICE.txt) for its sources and
`tools/generate_words.py` for how they are made.
