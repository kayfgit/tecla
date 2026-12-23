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

    /** The languages being offered, and whether the phone is set to each. */
    private var languages: Map<String, Boolean> = emptyMap()
    private var starter: Future<List<Lexicon>>? = null

    val learned: Map<String, Int> get() = memory.known

    /** The starter words of each language, waiting for them if they are still being read. */
    val lexicons: List<Lexicon> get() = starter?.get().orEmpty()

    /** Loads the starter words of these languages (by code, like "pt"). */
    fun setLanguages(codes: Collection<String>) {
        val phone = phoneLanguages()
        val wanted = codes.associateWith { it in phone }
        if (wanted == languages) return
        languages = wanted
        starter = io.submit<List<Lexicon>> {
            wanted.mapNotNull { (code, home) -> runCatching { Lexicon(read(code), home) }.getOrNull() }
        }
    }

    private fun phoneLanguages(): List<String> {
        val locales = Resources.getSystem().configuration.locales
        return (0 until locales.size()).map { locales[it].language }
    }

    private fun read(code: String): List<String> =
        context.assets.open("words/$code.txt").bufferedReader().useLines { lines -> lines.filter { it.isNotEmpty() }.toList() }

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
        // Holds the application context, which lives as long as the app does.
        @SuppressLint("StaticFieldLeak")
        private var instance: WordBook? = null

        fun get(context: Context): WordBook = instance ?: WordBook(context.applicationContext).also { instance = it }
    }
}
