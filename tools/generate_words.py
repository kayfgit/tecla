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
WORDS_PER_LANGUAGE = 30000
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


# Most single letters in the data are initials, so only these are kept.
ONE_LETTER = {"en": "i a", "es": "y a o e", "fr": "à a y", "it": "e è a i o", "pt": "e o a é à"}

# Most two-letter entries are abbreviations, so only these are kept.
TWO_LETTERS = {
    "en": "to of in is it on be as at he by my or we an so me if up do no us go am oh ok hi ex ha ah mr dr tv ad pm eh",
    "es": "de la el en no un se es lo su al me si te mi le ya ha yo tu ni va he él sí ir da sé ti tú mí os ve vi ah oh eh ay ok tv dé fe",
    "fr": "de la le et en un du il je au ce ne se ça tu ai ou si sa me où va ma là te as es vu eu ta ci ni pu an or ah oh dû ok ex eh tv né",
    "it": "di il la in un le si da ma al ha se mi lo ho ci su ad io ti ed ai ne fa me no vi te tu li po va so fu sì sa ce tv ex eh ah né ok là oh dà do è",
    "pt": "de do em da um no se na os eu as ao me ou já só te há às lá ir tu dá ex vi si tv vê ia ar oi ah tá pé ok aí ai fé oh né má vá cá nó pó dó",
}
SHORT = {language: set(f"{ONE_LETTER[language]} {words}".split()) for language, words in TWO_LETTERS.items()}

LEFT_OUT = {"en": re.compile(r"retard")}


def words(path, language):
    with gzip.open(path, "rb") as f:
        buckets = msgpack.load(f, raw=False)[1:]  # the first entry is a header
    seen = 0
    for word in (w for bucket in buckets for w in bucket):
        if not WORD.fullmatch(word) or (len(word) < 3 and word not in SHORT[language]):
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
