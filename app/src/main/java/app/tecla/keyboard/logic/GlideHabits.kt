package app.tecla.keyboard.logic

import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max

/** How far from the middle of each key a finger lands when it starts or ends a swipe there, in key widths. */
class Aim {
    private class Spot(var x: Float = 0f, var y: Float = 0f, var n: Float = 0f) {
        fun add(dx: Float, dy: Float, weight: Float) {
            // Older swipes count less and less, so changes in how one swipes are followed.
            n = minOf(n + weight, MEMORY)
            x += (dx - x) * weight / n
            y += (dy - y) * weight / n
        }
    }

    /** Starts of swipes by letter, then ends, then all starts and all ends together. */
    private val spots = Array(2 * GlideKeys.LETTERS + 2) { Spot() }

    fun add(letter: Int, end: Boolean, dx: Float, dy: Float, weight: Float) {
        // This far off it was something else.
        if (hypot(dx, dy) > MOST) return
        spots[at(letter, end)].add(dx, dy, weight)
        spots[all(end)].add(dx, dy, weight)
    }

    /** What to expect at a letter: its own habit as far as it is known, else what is usual for all of them. */
    fun expected(letter: Int, end: Boolean): Pair<Float, Float> {
        val own = spots[at(letter, end)]
        val all = spots[all(end)]
        val usual = all.n / (all.n + DOUBT_ALL)
        fun mix(own: Float, all: Float, n: Float) = (own * n + all * usual * DOUBT) / (n + DOUBT)
        return mix(own.x, all.x, own.n) to mix(own.y, all.y, own.n)
    }

    private fun at(letter: Int, end: Boolean) = if (end) GlideKeys.LETTERS + letter else letter
    private fun all(end: Boolean) = 2 * GlideKeys.LETTERS + if (end) 1 else 0

    fun copy() = Aim().also { load(save(), it) }

    fun save() = spots.joinToString(",") { "${it.x}:${it.y}:${it.n}" }

    companion object {
        private const val MOST = 1.6f
        private const val MEMORY = 40f

        /** How many swipes it takes to believe a habit half. */
        private const val DOUBT = 3f
        private const val DOUBT_ALL = 10f

        fun load(saved: String, into: Aim = Aim()): Aim {
            saved.split(",").forEachIndexed { i, spot ->
                val values = spot.split(":").mapNotNull { it.toFloatOrNull()?.takeIf(Float::isFinite) }
                if (i < into.spots.size && values.size == 3) {
                    into.spots[i].apply {
                        x = values[0]
                        y = values[1]
                        n = values[2]
                    }
                }
            }
            return into
        }
    }
}

/**
 * What the keyboard learned about how its user swipes: where the finger lands, which words were
 * chosen instead of others, and which languages are written. Kept only on the phone.
 */
class GlideHabits {
    /** By layout and orientation, as each is a different movement. */
    private val aims = HashMap<String, Aim>()

    /** How many times the second word was chosen over the first. */
    private val corrections = HashMap<Pair<String, String>, Int>()
    private val languages = HashMap<String, Float>()

    fun aim(place: String): Aim = aims[place]?.copy() ?: Aim()

    /** Remembers that [path] was meant as [word], where [weight] is how sure that is. */
    fun learnAim(place: String, keys: GlideKeys, path: GlidePath, word: String, weight: Float) {
        val letters = Pull.fold(word).map { it - 'a' }.filter { it in 0 until GlideKeys.LETTERS && keys.has(it) }
        if (letters.size < 2 || path.size < 2) return
        val aim = aims.getOrPut(place) { Aim() }
        fun learn(letter: Int, i: Int, end: Boolean) =
            aim.add(letter, end, path.xs[i] / keys.unit - keys.x(letter), path.ys[i] / keys.unit - keys.y(letter), weight)
        if (!path.openStart) learn(letters.first(), 0, end = false)
        if (!path.openEnd) learn(letters.last(), path.size - 1, end = true)
    }

    fun correct(wrong: String, right: String) {
        val key = wrong.lowercase() to right.lowercase()
        if (key.first == key.second) return
        corrections[key] = minOf(9, (corrections[key] ?: 0) + 1)
        corrections.remove(key.second to key.first)?.let { if (it > 1) corrections[key.second to key.first] = it / 2 }
        if (corrections.size > MAX_CORRECTIONS) corrections.keys.take(MAX_CORRECTIONS / 10).forEach { corrections.remove(it) }
    }

    /** For each word that was wrong before, what was right and how often. */
    fun corrections(): Map<String, Map<String, Int>> =
        corrections.entries.groupBy({ it.key.first }) { it.key.second to it.value }.mapValues { it.value.toMap() }

    val knowsLanguages get() = languages.isNotEmpty()

    /** Counts a [word] for the language it is clearly from, if any. */
    fun learnLanguage(word: String, lexicons: Map<String, Lexicon>) {
        val ranks = lexicons.mapNotNull { (code, lexicon) -> lexicon.rankOf(word)?.let { code to it + 20 } }.sortedBy { it.second }
        val (code, rank) = ranks.firstOrNull() ?: return
        if (ranks.size > 1 && ranks[1].second < rank * CLEARLY) return
        languages[code] = (languages[code] ?: 0f) + 1f
        // Only recent writing counts.
        if (languages.values.sum() > LANGUAGE_MEMORY) for (key in languages.keys.toList()) languages[key] = languages.getValue(key) / 2
    }

    /** How much to hold back the words of each language, from what was written before and the phone's own languages. */
    fun languagePriors(lexicons: Map<String, Lexicon>): List<Float> {
        val uses = lexicons.map { (code, lexicon) -> 1f + (languages[code] ?: 0f) + if (lexicon.home) HOME else 0f }
        val most = uses.maxOrNull() ?: 1f
        return uses.map { ln(it / most) }
    }

    fun clear() {
        aims.clear()
        corrections.clear()
        languages.clear()
    }

    fun save(): String = buildList {
        for ((place, aim) in aims) add("aim $place ${aim.save()}")
        for ((words, n) in corrections) add("not ${words.first} ${words.second} $n")
        for ((code, n) in languages) add("language $code $n")
    }.joinToString("\n")

    fun load(saved: String) {
        for (line in saved.lineSequence()) {
            val parts = line.split(" ")
            when {
                parts.size == 3 && parts[0] == "aim" -> aims[parts[1]] = Aim.load(parts[2])
                parts.size == 4 && parts[0] == "not" -> parts[3].toIntOrNull()?.let { corrections[parts[1] to parts[2]] = it }
                parts.size == 3 && parts[0] == "language" -> parts[2].toFloatOrNull()?.let { languages[parts[1]] = max(0f, it) }
            }
        }
    }

    private companion object {
        const val MAX_CORRECTIONS = 500
        const val CLEARLY = 3
        const val HOME = 6f
        const val LANGUAGE_MEMORY = 400f
    }
}
