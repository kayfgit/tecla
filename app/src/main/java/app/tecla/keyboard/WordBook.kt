package app.tecla.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import app.tecla.keyboard.logic.Lexicon
import app.tecla.keyboard.logic.WordMemory
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * The words the keyboard can finish: the user's own, kept in a private file on the phone, and the
 * bundled starter lists. Shared by the keyboard and the settings screen; use it from the main thread.
 * Files are read and written on a background thread.
 */
class WordBook private constructor(private val context: Context) {
    private val io = Executors.newSingleThreadExecutor { Thread(it, "tecla-words").apply { isDaemon = true } }
    private val file = File(context.filesDir, "words.txt")
    private val loading: Future<WordMemory> = io.submit<WordMemory> {
        // An unreadable file only means starting again without the learned words; typing must go on.
        WordMemory().apply { runCatching { if (file.exists()) load(file.readText()) } }
    }
    private val memory: WordMemory get() = loading.get()
    private var changed = false
    private var languages: List<String> = emptyList()
    private var starter: Future<Lexicon?>? = null

    val learned: Map<String, Int> get() = memory.known

    /** The starter words, waiting for them if they are still being read. */
    val lexicon: Lexicon? get() = starter?.get()

    /** Loads the starter words for a setting: "phone" (the phone's languages), "none" or a language code. */
    fun setStarter(choice: String) {
        val wanted = when (choice) {
            "none" -> emptyList()
            "phone" -> phoneLanguages()
            else -> listOf(choice)
        }.filter { it in LANGUAGES }
        if (wanted == languages && starter != null) return
        languages = wanted
        starter = io.submit<Lexicon?> { runCatching { read(wanted) }.getOrNull() }
    }

    private fun phoneLanguages(): List<String> {
        val locales = Resources.getSystem().configuration.locales
        return (0 until locales.size()).map { locales[it].language }.distinct()
    }

    /** With several languages, their words take turns so each keeps its most common ones near the top. */
    private fun read(languages: List<String>): Lexicon? {
        if (languages.isEmpty()) return null
        val lists = languages.map { code ->
            context.assets.open("words/$code.txt").bufferedReader().useLines { lines -> lines.filter { it.isNotEmpty() }.toList() }
        }
        val words = LinkedHashSet<String>()
        for (i in 0 until lists.maxOf { it.size }) for (list in lists) list.getOrNull(i)?.let { words += it }
        return Lexicon(words.toList())
    }

    fun learn(word: String, times: Int = 1) {
        memory.learn(word, times)
        changed = true
    }

    /** Writes the learned words if there are new ones. */
    fun save() {
        if (!changed) return
        changed = false
        val text = memory.save()
        io.execute {
            // Write aside and swap, so a crash halfway never loses the words.
            runCatching {
                val temp = File(file.path + ".new")
                temp.writeText(text)
                temp.renameTo(file)
            }
        }
    }

    fun forgetAll() {
        memory.clear()
        changed = false
        io.execute { file.delete() }
    }

    companion object {
        val LANGUAGES = listOf("en", "es", "fr", "it", "pt")

        // Holds the application context, which lives as long as the app does.
        @SuppressLint("StaticFieldLeak")
        private var instance: WordBook? = null

        fun get(context: Context): WordBook = instance ?: WordBook(context.applicationContext).also { instance = it }
    }
}
