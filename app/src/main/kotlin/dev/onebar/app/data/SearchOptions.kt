package dev.onebar.app.data

data class SearchOptions(
    val historyFavoritesFirst: Boolean = true,
    val prefix: Boolean = true,
    val contains: Boolean = true,
    val phone: Boolean = true,
    val yo: Boolean = true,
    val translit: Boolean = true,
    val extraFields: Boolean = true,
    val webSuggestions: Boolean = true,
    val appLimit: Int = DEFAULT_LIMIT,
    val contactLimit: Int = DEFAULT_LIMIT,
    val webLimit: Int = DEFAULT_LIMIT,
) {
    companion object {
        const val DEFAULT_LIMIT = 300
        val LIMITS = listOf(50, 300, 500, 1000)

        fun normalizeLimit(limit: Int): Int = limit.takeIf { it in LIMITS } ?: DEFAULT_LIMIT
    }
}
