package app.tecla.keyboard.logic

/** The last few copied texts, newest first. Kept in memory only, never saved. */
class ClipHistory(max: Int) {
    var max: Int = max
        set(value) {
            field = value
            items = items.take(value)
        }

    var items: List<String> = emptyList()
        private set

    /** Copying the same text again moves it to the front. Very long texts are not worth keeping. */
    fun add(text: String) {
        if (text.isBlank() || text.length > MAX_LENGTH) return
        items = (listOf(text) + items.filter { it != text }).take(max)
    }

    /** Forgets the newest copy. */
    fun dropLatest() {
        items = items.drop(1)
    }

    private companion object {
        const val MAX_LENGTH = 20_000
    }
}
