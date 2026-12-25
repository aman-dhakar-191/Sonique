package io.github.amandhakar.sonique

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Small app settings: the wallpaper colours switch and recent searches. */
class AppPrefs(context: Context) {
    private val p = context.getSharedPreferences("sonique", Context.MODE_PRIVATE)

    private val _wallpaperColors = MutableStateFlow(p.getBoolean("wallpaperColors", false))
    val wallpaperColors: StateFlow<Boolean> = _wallpaperColors.asStateFlow()

    fun setWallpaperColors(on: Boolean) {
        _wallpaperColors.value = on
        p.edit().putBoolean("wallpaperColors", on).apply()
    }

    private val _recentSearches = MutableStateFlow(p.getString("recentSearches", "").orEmpty().split('\n').filter { it.isNotBlank() })
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    fun addSearch(query: String) = setSearches((listOf(query) + _recentSearches.value.filterNot { it.equals(query, ignoreCase = true) }).take(MAX_SEARCHES))

    fun removeSearch(query: String) = setSearches(_recentSearches.value - query)

    private fun setSearches(list: List<String>) {
        _recentSearches.value = list
        p.edit().putString("recentSearches", list.joinToString("\n")).apply()
    }

    private val _jamendoClientId = MutableStateFlow(p.getString("jamendoClientId", "").orEmpty())

    /** The user's own Jamendo Client ID; empty until they paste one. */
    val jamendoClientId: StateFlow<String> = _jamendoClientId.asStateFlow()

    fun setJamendoClientId(id: String) {
        _jamendoClientId.value = id.trim()
        p.edit().putString("jamendoClientId", id.trim()).apply()
    }

    private companion object {
        const val MAX_SEARCHES = 8
    }
}
