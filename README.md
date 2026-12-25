<div align="center">

<img src="docs/images/logo.svg" width="112" alt="Tecla logo: a black key on a grey rounded square">

# Tecla

**A fast, private Android keyboard that you can change completely.**

[![Checks](https://github.com/kayfgit/tecla/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/kayfgit/tecla/actions/workflows/ci.yml)
![Android 8.0 or later](https://img.shields.io/badge/Android-8.0%2B-777777)
![No internet permission](https://img.shields.io/badge/internet%20permission-none-777777)
[![License: GPL v3 or later](https://img.shields.io/badge/license-GPL--3.0--or--later-777777)](LICENSE)

### [Download the latest version](https://github.com/kayfgit/tecla/releases/latest)

<img src="docs/images/swipe.gif" width="440" alt="A finger slides over the keys through three words without lifting, and the keyboard writes: Thanks for lunch">

</div>

<br>

- **Swipe whole phrases** without lifting your finger, in five languages at once.
- **Numbers, symbols, accents and shortcuts** are on the letter keys, a short swipe away.
- **Everything stays on your phone.** Tecla has no internet permission.
- **Every feature has a setting,** so you can tune it or turn it off.

## What it does

### Pull to finish a word

Type a few letters and swipe up on space: *kbrd* becomes *keyboard*, *teh* becomes *the*, *voce* becomes *você*. There
is no suggestion bar, and nothing changes unless you ask.

<p align="center"><img src="docs/images/pull.png" width="411" alt="With kbrd typed, the words keyboard and keyboards show above the keys"></p>

### Hold space to edit

Slide on the space bar to move the cursor. Meanwhile the keys turn into buttons to select, copy, paste, undo and move
lines, with your last copies ready to paste.

<p align="center"><img src="docs/images/edit.png" width="411" alt="The keys replaced by buttons such as Undo, Copy, Paste and Line up, with three recent copies on top"></p>

### Swipe to the corners

Swipe toward a corner of a key to type what is in it. Each corner can hold any symbol, emoji, phrase, key or command
you like.

<p align="center"><img src="docs/images/corners.png" width="411" alt="Swiping from the E key to its bottom-right corner types a euro sign"></p>

### Make it yours

Pure black, dark, light, or following your phone. QWERTY, QWERTZ, AZERTY, Dvorak, Colemak, Colemak-DH or Workman. Key
size, timing and swipe distances too.

<p align="center"><img src="docs/images/light.png" width="411" alt="The keyboard in its light theme"></p>

### And also

- **Swipe typing that learns** where your finger lands and which words you use. Slide over delete to take a word back.
- **Delete swipes:** a word back or forward, a letter forward, or back to the start of the line.
- **Computer keys:** Ctrl, Alt, Esc, Tab, arrows and F1–F12, for terminals and remote desktops.
- **Emoji** with your recent ones first.
- **Search in the settings:** type "cap", "dvorak" or "vibration" and change what shows up right there.
- **Starter words** for English, Spanish, French, Italian and Portuguese.

## Install

1. On your phone, open the [latest release](https://github.com/kayfgit/tecla/releases/latest) and download the `.apk` file.
2. Open it. Android asks you to allow installs from your browser the first time.
3. Open **Tecla** and follow its two steps: enable the keyboard, then switch to it.

Android warns that a keyboard can collect what you type. It says this about every keyboard you install.

To update, install the newer `.apk` over the old one. Your settings and learned words are kept.

> **Tecla is young.** If something is wrong or missing, please [open an issue](https://github.com/kayfgit/tecla/issues).

## Privacy

- Tecla does not ask for the internet permission, so Android does not let it go online.
- Learned words are kept only on your phone, and one button forgets them.
- Nothing is learned in password or private fields.
- Recent copies are kept in memory only, and ones marked as sensitive are skipped.

## Build it yourself

You need JDK 17 and the Android SDK (platform 37).

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

More for developers: [how the code is organized](docs/DEVELOPMENT.md), [how to release](docs/RELEASING.md) and the
[changelog](CHANGELOG.md).

## Credits

- Inspired by the iPhone keyboard, Samsung Keyboard and
  [Unexpected Keyboard](https://github.com/Julow/Unexpected-Keyboard).
- Starter words come from [wordfreq](https://github.com/rspeer/wordfreq) by Robyn Speer, under
  [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). See
  [NOTICE.txt](app/src/main/assets/words/NOTICE.txt) for its sources.

## License

Copyright (C) 2026 Kayf

Tecla is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as
published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version. See
[LICENSE](LICENSE).
