# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/).

## [Unreleased]

- Settings have a search bar, and the settings button on the keyboard opens them
  ready to type in it.
- The icons in the settings are gray, to match the blackout look.

### Added
- Search in the settings. It shows the settings themselves, so they can be
  changed right there.
  - The start of a word is enough: "cap" finds auto-capitalization.
  - Other words work too, also for what can be picked: "dvorak" finds the
    keyboard layout, "vibration", "font", "autocorrect" or "€" what belongs to
    them. A small typing mistake is forgiven.
  - The settings button on the keyboard starts a new search each time.
    "Search when opening settings", under Fn key, turns that off.

### Changed
- The settings icons are white on dark gray instead of a color for each page.

## [0.3.0] - 2026-12-24

- Swipe through the letters to write words and whole phrases, in five languages
  at once.
- Swipe up on space to finish or fix a word, and hold space for a panel of edit
  buttons.
- Every feature has a setting now, down to what is in each key's corners.
- The first version with a ready-made installer, and a new logo.

### Added
- Ready-made installers: each version is published on the releases page, signed,
  so Tecla can be installed and updated without building it.
- Swipe typing: slide a finger through the letters of a word and lift it at the
  end. A line follows the finger and the word shows above the keys as it forms.
  - Spaces, capitals, accents and apostrophes come by themselves.
  - Wrong word? Swipe up on the space bar for what else it could be.
  - Several words in one swipe: slide over the space bar between words, or rest
    a moment on a word's last letter and go straight on (a short vibration tells
    when). Resting inside a word does not break it: the way to divide the line
    that makes the best words wins.
  - What shows above the keys is what gets written, also if the finger rolls a
    little as it is lifted.
  - Made a mistake halfway? Slide over delete to take the word back and go on
    from there; staying on delete takes back more. Tapping delete still
    deletes one letter.
  - It learns: where the finger really lands on each key, which languages are
    written, how often words are used (now also two-letter ones like "hi"), and
    which word was meant when one is deleted or replaced. A deleted word is held
    back in the next swipe. Kept only on the phone; "Forget learned words"
    clears it.
  - Quick straight swipes type the corner symbol however far they go, unless
    they stop on a letter. Slower ones become a word once they go far enough,
    turn, or head where the key has no corner symbol.
  - Works in every language at once and on every layout, and only on the phone.
    Learned words and names in the text can be swiped too. Off in passwords.
  - Settings: on/off, several words in one swipe, how long to rest, learning,
    how quick a corner swipe is, how far a swipe goes before it is a word, the
    space after the word, the line and its thickness, and the word above the
    keys.
- Corner symbols can be changed: Settings has a picture of the keyboard where
  you touch a key and choose what goes in each of its corners, on the letters
  and on Ctrl, Fn and Return. A corner can hold a symbol, an emoji, a whole
  phrase, an accent, a computer key (Esc, arrows, F1-F12), an edit command such
  as copy or undo, a keyboard action, or nothing.
- Pull to finish: type a few letters of a word, then swipe up on the space bar
  to complete it. Slide sideways for other choices, or back down to cancel.
  It takes the start of a word (keyb), some of its letters (kbrd), a word
  without its accents or apostrophe (voce, dont) or with one slip (teh). There
  is no suggestion bar and nothing changes unless asked.
  - Words come from the text around the cursor, from words typed before (kept
    only on the phone; never from password or private fields, never with
    digits) and from starter lists for English, Spanish, French, Italian and
    Portuguese. All of them are on at once, and the languages being
    written come first; each can be turned off.
  - Settings: on/off, distance, how many choices, the space after the word,
    learning words, the starter languages, and forgetting learned words.
- Edit panel: while space is held to move the cursor, the keys turn into a
  panel of big buttons with icons for the other thumb: select, expand the
  selection (word, sentence, line, all), select all, copy, cut, paste, undo,
  redo, change case, and delete, duplicate or move lines. Every button can be
  changed in Settings; removed ones leave no hole. The panel can be turned off.
- The last copied texts at the top of the edit panel, ready to paste. Kept in
  memory only; copies marked as sensitive are skipped, and one its app clears
  again is forgotten. Shows 4 by default, from 0 to 6.
- Settings for holding ctrl, for shift in shortcuts, and for how strongly the
  corner symbols stand out.
- A settings screen (Settings button in the Tecla app, or the Fn key's
  bottom-right corner) with a setting for every feature. Changes apply to the
  keyboard straight away, and the defaults keep it working as before:
  - Look: theme (blackout, dark, light, or follow the system), key height
    (separately for landscape), key text size, the magnified key preview,
    corner symbols on letters, and words on the return key.
  - Layout: the keyboard layout, one of QWERTY, QWERTZ, AZERTY, Dvorak,
    Colemak, Colemak-DH and Workman. Numbers, symbols and accents stay in the
    same spots on every layout.
  - Typing: vibration on key press, auto-capitalization, what tapping shift
    does after auto-capitalization (caps lock, or off like the iPhone), the
    number pad in number fields, corner swipes on letters and how far to
    swipe, and the ctrl and return keys' corners.
  - Hold to repeat: on/off for keys and for delete, how long to hold before
    repeating, repeat speeds, delete's top speed and when it speeds up.
  - Delete swipes: on/off, swipe distance, repeating while held, and the pace
    for words.
  - Space bar: the cursor on/off, long-press time, slide distance, cursor
    speed for letters and for lines, and second-finger selection.
  - Fn: holding it for the keyboard picker, and how long to hold.
  - Emoji: how many recent emoji to keep, and clearing them.
  - Reset all settings.
- Ctrl can be held down while pressing other keys, as well as tapped first.
- Shift works in shortcuts and with Tab, Home, End and Page Up/Down
  (Ctrl+Shift+V, Shift+Tab, Shift+End to select). Arrows need shift held.
- Home / End on the ctrl key's top-left / top-right corners, and Page Up /
  Page Down on the return key's top-left / bottom-left corners.
- Holding a letter, number or symbol keeps typing it until you let go: after
  400ms, about 30 a second. Holding on an accent corner repeats the accent
  mark itself (^^^^), and holding on a symbol corner repeats the symbol.
- Numbers and symbols in the letters' corners (Unexpected Keyboard layout):
  1–0 in the top-right corners of q–p, symbols around them, Esc under q and
  Tab above a.

### Fixed
- Typing fast no longer mixes up the order of space, return or delete and the
  next key when the two presses overlap ("t " instead of " t").
- Tapping shift right after a letter is no longer cancelled when the app is
  slow to report the previous letter.
- Symbols that need Shift on a physical keyboard send it in shortcuts, so
  Ctrl+_ is no longer sent as Ctrl+-.
- In number, phone and date fields, tapping Fn twice goes back to the numbers
  page instead of getting stuck on letters.
- Word delete no longer does nothing at a non-breaking or full-width space,
  and deletes words with combining marks (Hindi, Persian, some accented text)
  whole instead of in pieces.
- The emoji pane's delete button could keep deleting after the keyboard was
  hidden while it was held. It now stops whenever the keyboard closes.
- The emoji pane's delete button now repeats like the delete key (400ms wait,
  about 30 a second, speeding up to about 75) instead of a fixed pace.
- The balloon shown while swiping to an accent corner shows the plain accent
  mark (´), like the corner hint, instead of the old dotted-circle glyph.
- Opening the emoji pane for the first time no longer stutters: emoji load in
  the background when the keyboard starts.
- The keyboard no longer sinks over the navigation bar and its switch/hide
  buttons. Before, if the bar was hidden for a moment (a fullscreen app or a
  transition), the keys could stay low until you switched keyboards.
- Selecting text with the space bar (slide or long-press space, then tap a
  second finger) now works in text fields: the arrow keys sent while
  selecting are wrapped in a real Shift press.
- Shift always cycles one capital → caps lock → off, however fast you tap.
  Before, quick triple taps left caps lock on.

### Changed
- New logo: a plain black key on grey, the look the icon already had with dark
  themed icons.
- The word lists grew from 12,000 to 30,000 words per language, now with short
  words such as "to". Learning and languages have their own settings page.
- Tapping space after a finished word no longer adds a second space.
- Words on keys and buttons start with a capital letter (Space, Ctrl, Esc).
- Moving the cursor with the space bar stops at the start and end of the text.
  Going further used to scroll the page or jump out of the field. Terminals
  still get every arrow. Can be turned off (Settings, Space bar).
- The settings screen has colored icons and groups its rows in cards; the edit
  panel's page shows the icon of each button.
- The settings screen opens a page per topic instead of one long list.
- Corner symbols are easier to read in the light and dark themes, and "esc" no
  longer overlaps the tail of the q.
- While space is held, a second finger uses the edit panel, which has a select
  button. Turn the panel off to select with a tap anywhere, as before.
- Emoji used in private fields are not added to the recent ones.
- tecla is now licensed under the GNU GPL v3 or later (GPL-3.0-or-later), copyright Kayf.
- Delete swipes use the corners, like the letter keys: top-left deletes a
  word back, top-right a word forward, bottom-left back to the line start
  and bottom-right a letter forward.
- The keyboard corner on the Fn key opens the keyboard picker instead of
  jumping straight to the next keyboard.
- Targets Android 17 (API 37). Builds with Android Gradle Plugin 9.5.1
  (built-in Kotlin), Gradle 9.9.0 and ktlint Gradle plugin 14.2.0.
- On Android 15 and later the keyboard fills the area behind the navigation
  bar and its switch/hide buttons with the theme background, keeping the keys
  above them.
- Accent hints in key corners are larger, bold and brighter, drawn as the
  plain accent marks (` ´ ^ ~ ¸ ˇ ¯ ¨) instead of small dotted-circle glyphs.
- The return key is smaller (the space bar is wider) and shows a return
  arrow instead of the word "return". Go, search, send, done, next and
  previous still show their words.
- The space-bar cursor moves about 15% faster (13dp per character, 35dp per
  line).
- Holding delete follows the Samsung Keyboard (measured on a Galaxy A36): it
  starts after 400ms, deletes about 30 letters a second, then speeds up to
  about 75 a second. Swiping delete up repeats the same way.
- The bottom-left key is a plain Ctrl key (tap it, then press a key for
  Ctrl+C, Ctrl+V…).
- Shift no longer turns ß into "SS".

### Removed
- The unused vibration permission (key haptics never needed it).
- The 123 key and the numbers/symbols pages; their characters are in the
  letter corners now. Number, phone and date fields still open a numbers
  page on their own.
- Holding delete no longer switches to deleting whole words; swipe left on
  delete for words.
- £, ¥ and • (they were only on the symbols page).

## [0.2.0] - 2026-11-08

### Added
- Corner swipes (Unexpected Keyboard style): small symbols in a key's corner are
  used by swiping from the key toward that corner.
- Accent dead keys under a, s, d, f, g, h, l and above u: grave, acute,
  circumflex, tilde, cedilla, caron, macron and diaeresis. Pick one, then type
  the letter (´ then e = é).
- Fn key in place of the globe. Tap for a page with F1–F12, Esc, Tab, Home, End,
  Page Up/Down, Insert, arrows and forward delete (arrows and delete repeat when
  held). Hold to pick a keyboard. Corners: Alt, switch keyboard, emoji, settings.
- One-shot Ctrl (bottom-right of the 123 key) and Alt modifiers for shortcuts
  such as Ctrl+C, Ctrl+V and Ctrl+Z.
- Emoji picker with category tabs and recent emoji, built from Unicode's
  emoji-test.txt by `tools/generate_emoji.py`. Emoji the phone's font cannot
  draw are hidden.
- Blackout theme (pure black), now the default for the keyboard and the app.

### Changed
- Renamed from Blend Keyboard to Tecla (package `app.tecla.keyboard`).
- Delete swipes now delete once, then repeat with the same timing as holding
  delete while the finger stays out, instead of deleting more with distance.
- Delete key redrawn with Unexpected Keyboard style side icons for each swipe;
  shift and delete keys are wider.
- Space-bar cursor moves slower (15dp per character, 40dp per line).
- The setup screen's test box now has a visible border, cursor and selection
  highlight.

### Removed
- Double-tap space to type a period.
- Light and dark themes that followed the system (blackout replaces them for now).

## [0.1.0] - 2026-11-06

### Added
- First demo of Tecla, an Android keyboard (input method).
- iPhone-style layout and look: QWERTY letters, "123" and "#+=" pages, globe,
  space and return keys, light and dark themes that follow the system.
- Key-press balloons, haptic feedback, and fast two-thumb typing (a key is
  committed as soon as the next finger lands).
- Space-bar trackpad: slide or long-press the space bar to move the cursor like
  arrow keys, in all four directions; tap a second finger to select text.
- Multi-mode delete key: tap or hold to delete letters (switches to words when
  held), swipe left/right to delete words backwards/forwards, swipe up to delete
  letters forwards, swipe down to delete to the start of the line.
- iPhone-style shift (tap, double-tap for caps lock, hold to type capitals),
  auto-capitalization, and double-tap space for a period.
- Return key that shows the field's action (go, search, send, next, done).
- Setup screen with buttons to enable and switch to the keyboard, a test box,
  and a gesture guide.
- Tooling: ktlint, Android lint, unit tests, GitHub Actions CI.
