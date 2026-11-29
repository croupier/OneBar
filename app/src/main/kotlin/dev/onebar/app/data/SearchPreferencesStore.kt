package dev.onebar.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SearchPreferencesStore internal constructor(private val preferences: SharedPreferences) {

    constructor(context: Context) : this(
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE),
    )

    private val _options = MutableStateFlow(readOptions())
    val options: StateFlow<SearchOptions> = _options.asStateFlow()

    fun setOptions(options: SearchOptions) {
        val normalized = options.copy(
            appLimit = SearchOptions.normalizeLimit(options.appLimit),
            contactLimit = SearchOptions.normalizeLimit(options.contactLimit),
            webLimit = SearchOptions.normalizeLimit(options.webLimit),
        )
        preferences.edit()
            .putBoolean(KEY_HISTORY_FAVORITES_FIRST, normalized.historyFavoritesFirst)
            .putBoolean(KEY_PREFIX, normalized.prefix)
            .putBoolean(KEY_CONTAINS, normalized.contains)
            .putBoolean(KEY_PHONE, normalized.phone)
            .putBoolean(KEY_YO, normalized.yo)
            .putBoolean(KEY_TRANSLIT, normalized.translit)
            .putBoolean(KEY_EXTRA_FIELDS, normalized.extraFields)
            .putBoolean(KEY_WEB_SUGGESTIONS, normalized.webSuggestions)
            .putInt(KEY_APP_LIMIT, normalized.appLimit)
            .putInt(KEY_CONTACT_LIMIT, normalized.contactLimit)
            .putInt(KEY_WEB_LIMIT, normalized.webLimit)
            .apply()
        _options.value = normalized
    }

    private fun readOptions(): SearchOptions = SearchOptions(
        historyFavoritesFirst = preferences.getBoolean(KEY_HISTORY_FAVORITES_FIRST, true),
        prefix = preferences.getBoolean(KEY_PREFIX, true),
        contains = preferences.getBoolean(KEY_CONTAINS, true),
        phone = preferences.getBoolean(KEY_PHONE, true),
        yo = preferences.getBoolean(KEY_YO, true),
        translit = preferences.getBoolean(KEY_TRANSLIT, true),
        extraFields = preferences.getBoolean(KEY_EXTRA_FIELDS, true),
        webSuggestions = preferences.getBoolean(KEY_WEB_SUGGESTIONS, true),
        appLimit = SearchOptions.normalizeLimit(preferences.getInt(KEY_APP_LIMIT, SearchOptions.DEFAULT_LIMIT)),
        contactLimit = SearchOptions.normalizeLimit(preferences.getInt(KEY_CONTACT_LIMIT, SearchOptions.DEFAULT_LIMIT)),
        webLimit = SearchOptions.normalizeLimit(preferences.getInt(KEY_WEB_LIMIT, SearchOptions.DEFAULT_LIMIT)),
    )

    private companion object {
        const val PREFERENCES_NAME = "search_preferences"
        const val KEY_HISTORY_FAVORITES_FIRST = "history_favorites_first"
        const val KEY_PREFIX = "prefix"
        const val KEY_CONTAINS = "contains"
        const val KEY_PHONE = "phone"
        const val KEY_YO = "yo"
        const val KEY_TRANSLIT = "translit"
        const val KEY_EXTRA_FIELDS = "extra_fields"
        const val KEY_WEB_SUGGESTIONS = "web_suggestions"
        const val KEY_APP_LIMIT = "app_limit"
        const val KEY_CONTACT_LIMIT = "contact_limit"
        const val KEY_WEB_LIMIT = "web_limit"
    }
}
