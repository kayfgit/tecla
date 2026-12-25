package app.tecla.keyboard.settings

import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.model.KeyAction
import app.tecla.keyboard.model.cornerLabel
import java.text.Normalizer

/** A row found by the search. [heading] is the name of the page it is on, or null if it is a page itself. */
data class Found(val row: Row, val heading: String?)

/**
 * Finds settings by what they are called, by other words for them, by what can be picked in them, by
 * the page they are on and by what they do. The start of a word is enough.
 */
object SettingsSearch {
    /** Words that say what to do with a setting and not which one, as in "turn off the vibration". */
    private val FILLER = "a an the my i to in of on off how do turn set setting settings enable disable stop".split(' ').toSet()
    private val MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex("\\s+")
    private val NOT_IN_WORDS = Regex("[^\\p{L}\\p{N}]+")

    /** How many words written apart can be searched as one: "autocaps" or "popup". */
    private const val JOINED = 3

    /** From this length on, a word may have a typing mistake. */
    private const val LONG_ENOUGH = 4

    private class Entry(val found: Found, vararg texts: String) {
        /** The best place to find something first. */
        val places = texts.map(::words)
    }

    /** The rows that have every word of [query], best first. [source] has the settings as they are now. */
    fun find(query: String, source: SettingsSource): List<Found> {
        val typed = words(query)
        val asked = typed.filter { it !in FILLER }.ifEmpty { typed }
        if (asked.isEmpty()) return emptyList()
        val entries = entries(source)
        return matching(entries, asked, ::begins).ifEmpty { matching(entries, asked, ::almostBegins) }
    }

    private fun matching(entries: List<Entry>, asked: List<String>, isIn: (String, List<String>) -> Boolean): List<Found> =
        entries.mapNotNull { entry ->
            val places = asked.map { word -> entry.places.indexOfFirst { isIn(word, it) } }
            when {
                -1 in places -> null
                entry.places.first() == asked -> entry.found to -1
                else -> entry.found to places.sum()
            }
        }.sortedBy { it.second }.map { it.first }

    private fun begins(asked: String, words: List<String>): Boolean =
        words.indices.any { i -> words.subList(i, minOf(i + JOINED, words.size)).joinToString("").startsWith(asked) }

    /** Like [begins], but one letter may be wrong, missing, extra or swapped with the next. */
    private fun almostBegins(asked: String, words: List<String>): Boolean = begins(asked, words) ||
        (asked.length >= LONG_ENOUGH && words.any { w -> (-1..1).any { oneSlip(asked, w.take(asked.length + it)) } })

    private fun oneSlip(a: String, b: String): Boolean {
        val same = a.commonPrefixWith(b).length
        val x = a.substring(same)
        val y = b.substring(same)
        return x.drop(1) == y.drop(1) ||
            x.drop(1) == y ||
            x == y.drop(1) ||
            (x.take(2) == y.take(2).reversed() && x.drop(2) == y.drop(2))
    }

    private fun entries(source: SettingsSource): List<Entry> = SettingsSpec.sections.flatMap { section ->
        if (section.isCorners) {
            listOf(Entry(Found(section, null), section.title, "${section.keywords} ${cornerContents(source)}", section.summary))
        } else {
            section.items.map {
                Entry(Found(it, section.title), it.title, "${it.keywords} ${choices(it, source)}", section.title, it.summary)
            }
        }
    } + ResetAction.entries.map { Entry(Found(it, ResetAction.HEADING), it.title, it.keywords, ResetAction.HEADING, it.summary) }

    /** What can be picked. Every edit button can do everything, so for those only what they do now. */
    private fun choices(setting: Setting, source: SettingsSource): String = when (setting) {
        !is Choice -> ""
        in SettingsSpec.EDIT_COMMANDS.values -> EditCommand.valueOf(setting.read(source)).title
        else -> setting.options.joinToString(" ") { it.label }
    }

    private fun cornerContents(source: SettingsSource): String = SettingsSpec.CORNERS.joinToString(" ") { corner ->
        when (val action = corner.read(source)) {
            null -> ""
            is KeyAction.Text -> action.text
            is KeyAction.Dead -> "${action.accent.spacing} ${action.accent.name}"
            is KeyAction.Special -> action.key.label
            else -> action.cornerLabel
        }
    }

    /** The words of [text] without capitals and accents. Symbols on their own, such as €, count as words. */
    private fun words(text: String): List<String> =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase().split(SPACES).flatMap { part ->
            part.split(NOT_IN_WORDS).filter { it.isNotEmpty() }.ifEmpty { listOf(part) }
        }.filter { it.isNotEmpty() }
}
