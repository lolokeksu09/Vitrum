package app.rayclient

/**
 * Case-insensitive search over both title and explanatory copy.
 * All typed words must occur, but can be in different fields.
 */
internal object SettingsSearch {
    private fun normalize(text: String): String = text.lowercase().replace('ё', 'е')
    fun titleRank(query: String, vararg titles: String): Int {
        val normalized = normalize(query.trim()).replace(Regex("\\s+"), " ")
        if (normalized.isEmpty()) return 0
        val words = normalized.split(' ')
        return titles.maxOfOrNull { title ->
            val value = normalize(title)
            when {
                value == normalized -> 3
                value.startsWith(normalized) -> 2
                words.all { it in value } -> 1
                else -> 0
            }
        } ?: 0
    }

    fun matches(query: String, title: String, description: String): Boolean {
        val words = normalize(query.trim()).split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return true
        val haystack = normalize(title + " " + description)
        return words.all { it in haystack }
    }
}
