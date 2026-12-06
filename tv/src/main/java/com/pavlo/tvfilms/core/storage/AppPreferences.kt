package com.pavlo.tvfilms.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pavlo.tvfilms.domain.model.ContinueWatchingItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "uafilms_settings")

class AppPreferences(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        private val API_KEY = stringPreferencesKey("api_key")
        private val CONTINUE_WATCHING_KEY = stringPreferencesKey("continue_watching_json")
        private val SUBTITLE_PREF_KEY = stringPreferencesKey("subtitle_preference")
        const val SUBTITLES_OFF = "off"
        private const val MAX_HISTORY_ITEMS = 20
        private const val MIN_WATCHED_MS = 15_000L
    }

    val apiKeyFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[API_KEY]
    }

    suspend fun saveApiKey(key: String) {
        context.dataStore.edit { prefs ->
            val trimmed = key.trim()
            if (trimmed.isEmpty()) {
                prefs.remove(API_KEY)
            } else {
                prefs[API_KEY] = trimmed
            }
        }
    }

    // Потік збереженої мови субтитрів (напр. "uk", "en" або "off" якщо вимкнено)
    val subtitlePreferenceFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[SUBTITLE_PREF_KEY]
    }

    suspend fun saveSubtitlePreference(value: String) {
        context.dataStore.edit { prefs ->
            prefs[SUBTITLE_PREF_KEY] = value
        }
    }

    val continueWatchingFlow: Flow<List<ContinueWatchingItem>> = context.dataStore.data.map { prefs ->
        val raw = prefs[CONTINUE_WATCHING_KEY] ?: return@map emptyList()
        runCatching { json.decodeFromString<List<ContinueWatchingItem>>(raw) }
            .getOrDefault(emptyList())
    }

    suspend fun saveWatchProgress(item: ContinueWatchingItem) {
        context.dataStore.edit { prefs ->
            val current = prefs[CONTINUE_WATCHING_KEY]?.let { raw ->
                runCatching { json.decodeFromString<List<ContinueWatchingItem>>(raw) }.getOrNull()
            }.orEmpty().toMutableList()

            current.removeAll { it.movieId == item.movieId }

            val isSeriesAdvancedOrNext = item.isSeries && (
                (item.seasonNumber ?: 1) > 1 || (item.episodeNumber ?: 1) > 1 || item.positionMs == 0L
            )
            val isWatchedEnough = item.positionMs >= MIN_WATCHED_MS
            val shouldKeep = !item.isFinished && (isWatchedEnough || isSeriesAdvancedOrNext)

            if (shouldKeep) {
                current.add(0, item.copy(updatedAt = System.currentTimeMillis()))
            }

            prefs[CONTINUE_WATCHING_KEY] = json.encodeToString(current.take(MAX_HISTORY_ITEMS))
        }
    }

    suspend fun removeWatchProgress(movieId: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[CONTINUE_WATCHING_KEY]?.let { raw ->
                runCatching { json.decodeFromString<List<ContinueWatchingItem>>(raw) }.getOrNull()
            }.orEmpty()

            val updated = current.filterNot { it.movieId == movieId }
            prefs[CONTINUE_WATCHING_KEY] = json.encodeToString(updated)
        }
    }
}