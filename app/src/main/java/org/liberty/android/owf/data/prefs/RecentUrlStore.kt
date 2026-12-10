package org.liberty.android.owf.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray

private val Context.owfDataStore: DataStore<Preferences> by preferencesDataStore(name = "owf_prefs")

class RecentUrlStore(private val context: Context) {

    companion object {
        private val KEY_RECENT_URLS = stringPreferencesKey("recent_urls_json")
        private val KEY_RENDER_JS = booleanPreferencesKey("render_js_enabled")
        private const val MAX_RECENT_URLS = 15
    }

    val recentUrlsFlow: Flow<List<String>> = context.owfDataStore.data.map { prefs ->
        parseJsonList(prefs[KEY_RECENT_URLS])
    }

    val renderJsFlow: Flow<Boolean> = context.owfDataStore.data.map { prefs ->
        prefs[KEY_RENDER_JS] ?: false
    }

    suspend fun addRecentUrl(url: String) {
        context.owfDataStore.edit { prefs ->
            val current = parseJsonList(prefs[KEY_RECENT_URLS]).toMutableList()
            current.removeAll { it.equals(url, ignoreCase = true) }
            current.add(0, url)
            val trimmed = current.take(MAX_RECENT_URLS)
            prefs[KEY_RECENT_URLS] = JSONArray(trimmed).toString()
        }
    }

    suspend fun clearRecentUrls() {
        context.owfDataStore.edit { prefs ->
            prefs.remove(KEY_RECENT_URLS)
        }
    }

    suspend fun setRenderJs(enabled: Boolean) {
        context.owfDataStore.edit { prefs ->
            prefs[KEY_RENDER_JS] = enabled
        }
    }

    private fun parseJsonList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
