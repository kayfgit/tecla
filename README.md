# Tecla

An Android keyboard that combines the best parts of the iPhone keyboard, Samsung
Keyboard and Unexpected Keyboard.

## Features

- iPhone-style layout in a blackout (pure black) theme, with dark, light and
  follow-system themes.
- Space-bar trackpad for moving the cursor and selecting text. While you hold
  space, the keys turn into an edit panel: big buttons to select, copy, paste,
  undo, move lines and more, with your last copies ready to paste.
- Swipe typing: slide through the letters of a word, or of a whole phrase, in any
  of five languages at once. Go on to the next word over the space bar or after
  a short rest, slide over delete to take one back. It learns how you swipe, and
  quick swipes still type the corner symbols.
- Pull to finish: type a few letters (keyb, kbrd, voce, teh) and swipe up on
  space to get the word. No suggestion bar, and nothing changes on its own.
- Works offline: no internet permission, and learned words stay on the phone.
- Delete key with corner swipes: words back/forward, letters forward, line back.
- Layouts: QWERTY, QWERTZ, AZERTY, Dvorak, Colemak, Colemak-DH and Workman.
- Corner swipes (Unexpected Keyboard style): numbers, symbols and accent dead keys
  in the letters' corners, and an Fn key with Alt, keyboard switching, emoji and
  settings. A Ctrl key for shortcuts: tap it or hold it, with shift if needed.
- Every corner can be changed to any symbol, emoji, phrase, key or edit command.
- Hold any letter, number or symbol to repeat it.
- Fn page with F1-F12, Esc, Tab, Home/End, Page Up/Down and arrows.
- Emoji picker with recents.
- Fully customizable: every feature can be turned off or tuned in Settings.

See [CHANGELOG.md](CHANGELOG.md) for details.

## Build and install

Requires JDK 17 and the Android SDK (platform 37).

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then open **Tecla** on the phone, enable it, and switch to it.

## Checks

```bash
./gradlew ktlintCheck testDebugUnitTest lintDebug
```

Use `./gradlew ktlintFormat` to auto-format.

## Code layout

- `model/` – key layouts and touch geometry (pure Kotlin, unit-tested).
- `settings/` – every setting with its default and limits (`SettingsSpec`), read into `KeyboardSettings` (pure Kotlin, unit-tested). The settings screen is built from this list.
- `logic/` – shift, accents, text-deletion rules, emoji data and gesture trackers (pure Kotlin, unit-tested).
- `ui/KeyboardView.kt` – drawing and touch handling; `ui/EmojiPane.kt` – the emoji picker.
- `WordBook.kt` – loads and saves the words that can be finished.
- `TeclaImeService.kt` – the input method service that talks to apps; `SettingsActivity.kt` – the settings screen.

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
[NOTICE.txt](app/src/main/assets/words/NOTICE.txt) for its sources and
`tools/generate_words.py` for how they are made.

## License

Copyright (C) 2026 Kayf

tecla is free software: you can redistribute it and/or modify it under the
terms of the GNU General Public License as published by the Free Software
Foundation, either version 3 of the License, or (at your option) any later
version. See [LICENSE](LICENSE).
