"""Generate app/src/main/assets/words/<language>.txt from the wordfreq project's word lists.

Usage:
    pip download --no-deps wordfreq && unzip wordfreq-*.whl -d wordfreq
    python tools/generate_words.py wordfreq/wordfreq/data

Needs the msgpack package. Output: one word per line, most frequent first. wordfreq's data is
CC BY-SA 4.0; see app/src/main/assets/words/NOTICE.txt.
"""

import gzip
import pathlib
import re
import sys

import msgpack

LANGUAGES = ["en", "es", "fr", "it", "pt"]
WORDS_PER_LANGUAGE = 12000
OUT = pathlib.Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "assets" / "words"
WORD = re.compile(r"[^\W\d_]+(?:['’][^\W\d_]+)*")

# wordfreq is all lowercase; these are always written with a capital in English.
ENGLISH_CAPITALS = set(
    "i i'm i'll i've i'd monday tuesday wednesday thursday friday saturday sunday "
    "january february april june july august september october november december "
    "english american british french german spanish italian portuguese chinese japanese russian indian "
    "european african asian canadian australian mexican brazilian irish scottish dutch swedish polish greek "
    "america england britain france germany spain italy portugal china japan russia india europe africa asia "
    "canada australia mexico brazil ireland scotland london paris york christmas easter christian jewish muslim".split()
)


LEFT_OUT = {"en": re.compile(r"retard")}


def words(path, language):
    with gzip.open(path, "rb") as f:
        buckets = msgpack.load(f, raw=False)[1:]  # the first entry is a header
    seen = 0
    for word in (w for bucket in buckets for w in bucket):
        if len(word) < 3 or not WORD.fullmatch(word):
            continue
        if language in LEFT_OUT and LEFT_OUT[language].match(word):
            continue
        yield word.capitalize() if language == "en" and word in ENGLISH_CAPITALS else word
        seen += 1
        if seen == WORDS_PER_LANGUAGE:
            return


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    OUT.mkdir(parents=True, exist_ok=True)
    for language in LANGUAGES:
        source = pathlib.Path(sys.argv[1]) / f"large_{language}.msgpack.gz"
        result = list(words(source, language))
        (OUT / f"{language}.txt").write_text("\n".join(result) + "\n", encoding="utf-8", newline="\n")
        print(f"{language}: {len(result)} words")


if __name__ == "__main__":
    main()
