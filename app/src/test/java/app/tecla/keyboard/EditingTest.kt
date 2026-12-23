package app.tecla.keyboard

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.inputmethodservice.InputMethodService
import android.os.PersistableBundle
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.preference.PreferenceManager
import app.tecla.keyboard.logic.ClipHistory
import app.tecla.keyboard.model.EditCommand
import app.tecla.keyboard.model.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers

/** Finishing words, the edit panel and copies, typed into a real text field. */
@RunWith(RobolectricTestRunner::class)
class EditingTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val service = Robolectric.buildService(TeclaImeService::class.java).create().get()
    private val clipboard = service.getSystemService(ClipboardManager::class.java)
    private val clips: ClipHistory get() = ReflectionHelpers.getField(service, "clips")
    private val book = WordBook.get(service)
    private lateinit var field: EditText

    private val prose = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE

    @Before
    fun setUp() {
        book.forgetAll()
        book.setLanguages(listOf("en"))
    }

    private fun open(text: String = "", type: Int = prose, options: Int = 0) {
        field = EditText(activity)
        activity.setContentView(field)
        field.inputType = type
        field.imeOptions = options
        field.setText(text)
        field.setSelection(text.length)
        val info = EditorInfo()
        val connection = field.onCreateInputConnection(info)
        ReflectionHelpers.setField(InputMethodService::class.java, service, "mStartedInputConnection", connection)
        ReflectionHelpers.setField(InputMethodService::class.java, service, "mInputEditorInfo", info)
        service.onStartInputView(info, false)
    }

    private fun type(text: String) {
        for (c in text) service.onAction(if (c == ' ') KeyAction.Space else KeyAction.Text(c.toString()))
    }

    private fun edit(command: EditCommand) = service.onEditCommand(command, false)

    private val text get() = field.text.toString()

    @Test
    fun `pulling replaces the letters with the word and a space`() {
        open("My ")
        type("kbrd")
        val words = service.onPull()
        assertEquals("keyboard", words.first())
        service.onPullPicked(words.first())
        assertEquals("My keyboard ", text)
        type("!")
        assertEquals("My keyboard!", text)
    }

    @Test
    fun `other languages work on an English phone`() {
        PreferenceManager.getDefaultSharedPreferences(service).edit().clear().commit()
        service.onDestroy()
        val fresh = Robolectric.buildService(TeclaImeService::class.java).create().get()
        open()
        ReflectionHelpers.setField(InputMethodService::class.java, fresh, "mStartedInputConnection", service.currentInputConnection)
        ReflectionHelpers.setField(InputMethodService::class.java, fresh, "mInputEditorInfo", service.currentInputEditorInfo)
        type("voce")
        assertEquals("você", fresh.onPull().first())
    }

    @Test
    fun `punctuation only takes back the added space, not a typed one`() {
        open("My keyboard")
        type(" .")
        assertEquals("My keyboard .", text)
    }

    @Test
    fun `pulling inside a word replaces all of it`() {
        open("a keyoard b")
        field.setSelection(5)
        service.onPullPicked(service.onPull().first())
        assertEquals("a keyboard b", text)
    }

    @Test
    fun `typed words are learned and offered`() {
        open()
        type("ask zorblax and zorblax ")
        assertEquals(2, book.learned["zorblax"])
        open()
        type("zor")
        assertEquals("zorblax", service.onPull().first())
    }

    @Test
    fun `private fields teach nothing, and passwords cannot be pulled or copied`() {
        open(options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        type("zorblax zorblax ")
        open(type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        type("zorblax zorblax zor")
        assertTrue(book.learned.isEmpty())
        assertTrue(service.onPull().isEmpty())
        edit(EditCommand.COPY)
        assertTrue(clips.items.isEmpty())
    }

    @Test
    fun `copy and cut take the whole line when nothing is selected`() {
        open("one\ntwo\nthree")
        field.setSelection(5)
        edit(EditCommand.COPY)
        assertEquals("two", clipboard.primaryClip?.getItemAt(0)?.text.toString())
        edit(EditCommand.CUT)
        assertEquals("one\nthree", text)
    }

    @Test
    fun `grow then copy takes the word`() {
        open("one two three")
        field.setSelection(5)
        edit(EditCommand.GROW)
        assertEquals("two", text.substring(field.selectionStart, field.selectionEnd))
        edit(EditCommand.COPY)
        assertEquals("two", clips.items.first())
    }

    @Test
    fun `recent copies can be pasted, but sensitive ones are not kept`() {
        open()
        clipboard.setPrimaryClip(ClipData.newPlainText(null, "first"))
        clipboard.setPrimaryClip(ClipData.newPlainText(null, "second"))
        val secret = ClipData.newPlainText(null, "hunter")
        secret.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        clipboard.setPrimaryClip(secret)
        assertEquals(listOf("second", "first"), clips.items)
        service.onPasteClip(1)
        service.onPasteClip(5)
        assertEquals("first", text)
    }

    @Test
    fun `a copy its app clears again is forgotten`() {
        open()
        clipboard.setPrimaryClip(ClipData.newPlainText(null, "keep"))
        clipboard.setPrimaryClip(ClipData.newPlainText(null, "one-time code"))
        clipboard.setPrimaryClip(ClipData.newPlainText(null, ""))
        assertEquals(listOf("keep"), clips.items)
    }

    @Test
    fun `lines move, repeat and undo`() {
        open("a\nb\nc")
        edit(EditCommand.LINE_UP)
        edit(EditCommand.LINE_UP)
        assertEquals("c\na\nb", text)
        edit(EditCommand.DUPLICATE_LINE)
        assertEquals("c\nc\na\nb", text)
        edit(EditCommand.DELETE_LINE)
        assertEquals("c\na\nb", text)
    }

    @Test
    fun `corners can type a phrase as written and run edit commands`() {
        open()
        service.onAction(KeyAction.Text("my email"))
        assertEquals("my email", text)
        service.onAction(KeyAction.Edit(EditCommand.DUPLICATE_LINE))
        assertEquals("my email\nmy email", text)
    }
}
