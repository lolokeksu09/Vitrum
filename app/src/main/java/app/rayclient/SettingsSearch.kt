package app.rayclient

/**
 * Case-insensitive search over both title and explanatory copy.
 * All typed words must occur, but can be in different fields.
 */
internal object SettingsSearch {
    private fun normalize(text: String): String = text.lowercase().replace('ё', 'е')
    fun matches(query: String, title: String, description: String): Boolean {
        val words = normalize(query.trim()).split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return true
        val haystack = normalize(title + " " + description)
        return words.all { it in haystack }
    }
}
