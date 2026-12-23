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
    private val fingers = GlideSimulator()
    private val decoder = GlideDecoder(fingers.keys)

    private fun decode(path: GlidePath, nearby: String = "", own: List<OwnWord> = emptyList(), with: GlideDecoder = decoder) =
        with.decode(path, lexicons, GlideDecoder.languagePriors(lexicons, nearby.split(" ").filter { it.length > 2 }), own, 6)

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
        val nearbyPortuguese = GlideDecoder.languagePriors(lexicons, listOf("obrigado", "muito", "também"))
        assertEquals(0f, nearbyPortuguese[4])
        assertTrue(nearbyPortuguese[0] < -1f)
        // Nothing written yet: the phone's language, but the others are not far.
        val nothing = GlideDecoder.languagePriors(lexicons, emptyList())
        assertEquals(0f, nothing[0])
        assertTrue(nothing[4] > -1f)
    }

    @Test
    fun `nothing is made up from too little`() {
        assertEquals(emptyList<String>(), decode(GlidePath()))
        assertEquals(emptyList<String>(), decode(GlidePath().apply { add(1f, 1f) }))
        assertEquals(
            emptyList<String>(),
            GlideDecoder(fingers.keys).decode(fingers.draw("hello"), emptyList(), emptyList(), emptyList(), 6)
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
