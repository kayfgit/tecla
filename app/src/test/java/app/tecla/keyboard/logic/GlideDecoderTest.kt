package app.tecla.keyboard.logic

import app.tecla.keyboard.model.LetterLayout
import java.io.File
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlideDecoderTest {
    private val lexicons = listOf("en", "es", "fr", "it", "pt").map { code ->
        Lexicon(File("src/main/assets/words/$code.txt").readLines().filter { it.isNotEmpty() }, home = code == "en")
    }
    private val byLanguage = listOf("en", "es", "fr", "it", "pt").zip(lexicons).toMap()
    private val fingers = GlideSimulator()
    private val decoder = GlideDecoder(fingers.keys)

    private fun decode(path: GlidePath, nearby: String = "", own: List<OwnWord> = emptyList(), with: GlideDecoder = decoder) =
        with.decode(path, context(nearby, own), 6).map { it.word }

    /** Someone who writes in English and Portuguese. */
    private val habits = GlideHabits().apply {
        repeat(10) { for (word in listOf("think", "would", "obrigado", "também")) learnLanguage(word, byLanguage) }
    }

    private fun context(nearby: String = "", own: List<OwnWord> = emptyList(), habits: GlideHabits = this.habits) = GlideContext(
        lexicons,
        GlideDecoder.languagePriors(lexicons, habits.languagePriors(byLanguage), nearby.split(" ").filter { it.length > 2 }),
        own,
        habits.corrections()
    )

    /** The share of words found first, and among the first six, when a sloppy finger writes [text]. */
    private fun accuracy(text: String, miss: Float, cut: Int): Pair<Float, Float> {
        val random = Random(7)
        val words = text.trim().split(Regex("\\s+")).filter { it.length > 1 }
        val places = words.indices.map { i ->
            val before = words.subList(maxOf(0, i - 12), i).reversed().joinToString(" ")
            decode(fingers.draw(words[i], miss, cut, random), before).indexOfFirst { it.equals(words[i], ignoreCase = true) }
        }
        return places.count { it == 0 } / places.size.toFloat() to places.count { it >= 0 } / places.size.toFloat()
    }

    @Test
    fun `sloppy swipes in two languages give the right words`() {
        for (text in listOf(ENGLISH, PORTUGUESE)) {
            for ((miss, cut) in listOf(0.2f to 3, 0.3f to 3, 0.3f to 6)) {
                val (first, six) = accuracy(text, miss, cut)
                println("miss $miss cut $cut: first $first, six $six")
                assertTrue("first $first with $miss, $cut", first > if (miss < 0.3f) 0.9f else 0.83f)
                assertTrue("six $six with $miss, $cut", six > 0.95f)
            }
        }
    }

    @Test
    fun `accents and apostrophes come by themselves`() {
        assertEquals("você", decode(fingers.draw("voce"), "obrigado para muito").first())
        assertEquals("don't", decode(fingers.draw("dont"), "the people know").first())
        assertEquals("coração", decode(fingers.draw("coracao"), "obrigado para muito").first())
    }

    @Test
    fun `it works on other layouts`() {
        for (layout in LetterLayout.entries) {
            val other = GlideSimulator(layout)
            for (word in listOf("keyboard", "people", "great")) {
                assertEquals("$layout", word, decode(other.draw(word), with = GlideDecoder(other.keys)).first())
            }
        }
    }

    @Test
    fun `own words are found too, the more they are used the sooner`() {
        val path = fingers.draw("tecla")
        assertEquals("Tecla", decode(path, own = listOf(OwnWord("Tecla", GlideDecoder.NEARBY_PRIOR))).first())
        val name = fingers.draw("zorvane")
        assertTrue("Zorvane" !in decode(name))
        assertEquals("Zorvane", decode(name, own = listOf(OwnWord("Zorvane", GlideDecoder.learnedPrior(2)))).first())
        assertTrue(GlideDecoder.learnedPrior(50) > GlideDecoder.learnedPrior(2))
    }

    @Test
    fun `the language being written comes first`() {
        val nobody = GlideHabits().languagePriors(byLanguage)
        assertEquals("the phone's language", 0f, nobody[0])
        assertTrue("the others are possible", nobody[4] > -2.5f)
        val nearbyPortuguese = GlideDecoder.languagePriors(lexicons, nobody, listOf("obrigado", "muito", "também"))
        assertEquals(0f, nearbyPortuguese[4])
        assertTrue(nearbyPortuguese[0] < -1f)
        val written = habits.languagePriors(byLanguage)
        assertTrue("both are written", written[4] > -0.5f)
        assertTrue("never written", written[3] < -2.5f)
    }

    /** A finger that ends [share] of the way from o to i when writing "hi". */
    private fun hi(share: Float): GlidePath {
        val (h, i, o) = listOf('h', 'i', 'o').map {
            fingers.keys.x(it - 'a') * fingers.keys.unit to
                fingers.keys.y(it - 'a') * fingers.keys.unit
        }
        return GlidePath().apply {
            for (n in 0..15) {
                add(
                    h.first + (o.first + (i.first - o.first) * share - h.first) * n / 15,
                    h.second + (i.second - h.second) * n / 15,
                    n * 12L
                )
            }
        }
    }

    @Test
    fun `a sloppy hi becomes hi`() {
        assertEquals("hi", decode(hi(1f)).first())
        assertEquals("hi", decode(hi(0.6f)).first())
        val between = hi(0.4f)
        val habits = GlideHabits()
        repeat(2) { habits.correct(decode(between).first { it != "hi" }, "hi") }
        assertEquals("corrected before", "hi", decoder.decode(between, context(habits = habits), 6).first().word)
        assertTrue("ho is still possible", decoder.decode(hi(0f), context(habits = habits), 6).first().word != "hi")
    }

    @Test
    fun `a deleted word makes room for the next best, if anything comes close`() {
        val path = hi(0.5f)
        val first = decode(path).first()
        val c = context()
        val again = GlideContext(c.lexicons, c.languages, rejected = setOf(first))
        assertTrue(decoder.decode(path, again, 6).first().word != first)
        val clear = GlideContext(c.lexicons, c.languages, rejected = setOf("together"))
        assertEquals("together", decoder.decode(fingers.draw("together"), clear, 6).first().word)
    }

    @Test
    fun `it gets used to where the finger lands`() {
        val off = 0.45f to 0.3f
        val words = ENGLISH.trim().split(Regex("\\s+")).filter { it.length > 1 }
        fun right(aim: Aim): Int {
            val random = Random(4)
            val used = GlideDecoder(fingers.keys, aim)
            return words.count {
                decode(fingers.draw(it, 0.25f, random = random, offset = off), with = used).firstOrNull().equals(it, true)
            }
        }
        val habits = GlideHabits()
        val random = Random(5)
        for (word in PORTUGUESE.trim().split(Regex("\\s+"))) {
            if (word.length > 1) habits.learnAim("here", fingers.keys, fingers.draw(word, 0.25f, random = random, offset = off), word, 1f)
        }
        val before = right(Aim())
        val after = right(habits.aim("here"))
        assertTrue("$before to $after of ${words.size}", after > before + words.size / 20)
        val saved = GlideHabits().apply { load(habits.save()) }
        assertEquals(habits.aim("here").expected(3, end = true), saved.aim("here").expected(3, end = true))
    }

    private fun phrase(path: GlidePath, nearby: String = "", restMs: Long = 300) =
        PhraseDecoder(decoder, fingers.keys, context(nearby), restMs).decode(path, 6).map { it.choices.first() }

    @Test
    fun `resting on a letter starts another word`() {
        assertEquals(listOf("hello", "people"), phrase(fingers.draw("hello people", restMs = 400)))
        assertEquals(listOf("what", "time", "is"), phrase(fingers.draw("what time is", restMs = 400)))
        assertEquals(listOf("I", "think"), phrase(fingers.draw("I think", restMs = 400)))
        assertEquals("turned off", 1, phrase(fingers.draw("hello people", restMs = 400), restMs = 0).size)
    }

    @Test
    fun `waiting in the middle of a word does not break it`() {
        for (word in listOf("keyboard", "people", "great", "question")) {
            assertEquals(listOf(word), phrase(fingers.draw(word, random = Random(3), hesitate = 0.3f), restMs = 200))
        }
        // Nor does waiting at its start or end.
        val path = GlidePath()
        fingers.draw("great").let { for (i in 0 until it.size) path.add(it.xs[i], it.ys[i], it.times[i] + if (i == 0) 0 else 900) }
        path.add(path.xs[path.size - 1] + 5, path.ys[path.size - 1], path.times[path.size - 1] + 800)
        path.add(path.xs[path.size - 1] + 9, path.ys[path.size - 1], path.times[path.size - 1] + 20)
        assertEquals(listOf("great"), phrase(path))
    }

    @Test
    fun `nothing is made up from too little`() {
        assertEquals(emptyList<String>(), decode(GlidePath()))
        assertEquals(emptyList<String>(), decode(GlidePath().apply { add(1f, 1f) }))
        assertEquals(
            emptyList<String>(),
            GlideDecoder(fingers.keys).decode(fingers.draw("hello"), GlideContext(emptyList(), emptyList()), 6).map { it.word }
        )
    }

    private companion object {
        const val ENGLISH = """
            hey are you coming to the party tonight I think we should leave around eight because the traffic is going to be terrible
            can you send me the address again I lost it when my phone died yesterday sorry about that
            we need to fix the problem with the keyboard before the new version comes out next month
            she said that she would bring the food but nobody knows what she is going to make"""
        const val PORTUGUESE = """
            oi tudo bem você vai na festa hoje acho que a gente devia sair cedo porque o trânsito vai estar horrível
            me manda o endereço de novo eu perdi quando meu celular morreu ontem desculpa
            precisamos resolver o problema do teclado antes que a nova versão saia no próximo mês
            ela disse que ia trazer a comida mas ninguém sabe o que ela vai fazer"""
    }
}
