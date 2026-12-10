package com.pavlo.tvfilms.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pavlo.tvfilms.domain.model.ContinueWatchingItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.pow

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "uafilms_settings")

class AppPreferences(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        private val CONTINUE_WATCHING_KEY = stringPreferencesKey("continue_watching_json")
        private val ADULT_CONTENT_KEY = booleanPreferencesKey("adult_content_enabled")
        private val LAST_WATCHED_KEY = stringPreferencesKey("last_watched_json")
        private val GENRE_STATS_KEY = stringPreferencesKey("genre_stats_json")
        private val TAG_STATS_KEY = stringPreferencesKey("tag_stats_json")
        private val SUBTITLE_PREF_KEY = stringPreferencesKey("subtitle_preference")
        private val API_BASE_URL_KEY = stringPreferencesKey("api_base_url")
        const val SUBTITLES_OFF = "off"
        private const val MAX_HISTORY_ITEMS = 20
        private const val MIN_WATCHED_MS = 15_000L
    }

    val adultContentEnabledFlow: Flow<Boolean> =
        context.dataStore.data.map { prefs -> prefs[ADULT_CONTENT_KEY] ?: false }

    suspend fun setAdultContentEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[ADULT_CONTENT_KEY] = enabled }
    }

    val apiBaseUrlFlow: Flow<String> =
        context.dataStore.data.map { prefs -> prefs[API_BASE_URL_KEY].orEmpty() }

    suspend fun setApiBaseUrl(baseUrl: String) {
        context.dataStore.edit { prefs -> prefs[API_BASE_URL_KEY] = baseUrl }
    }

    val lastWatchedFlow: Flow<LastWatchedItem?> =
        context.dataStore.data.map { prefs ->
            prefs[LAST_WATCHED_KEY]?.let { raw ->
                runCatching { json.decodeFromString<LastWatchedItem>(raw) }.getOrNull()
            }
        }

    suspend fun saveLastWatched(item: LastWatchedItem) {
        context.dataStore.edit { prefs ->
            prefs[LAST_WATCHED_KEY] = json.encodeToString(item)
        }
    }

    suspend fun recordInterests(
        genreIds: List<Int>,
        genreNames: List<String>,
        tags: List<String>,
        points: Int
    ) {
        context.dataStore.edit { prefs ->
            val now = System.currentTimeMillis()
            val genres = prefs[GENRE_STATS_KEY]?.let { raw ->
                runCatching { json.decodeFromString<Map<String, InterestScore>>(raw) }.getOrNull()
            }.orEmpty().toMutableMap()
            val tagsMap = prefs[TAG_STATS_KEY]?.let { raw ->
                runCatching { json.decodeFromString<Map<String, InterestScore>>(raw) }.getOrNull()
            }.orEmpty().toMutableMap()

            fun decay(map: MutableMap<String, InterestScore>) {
                map.replaceAll { _, value ->
                    val ageDays = ((now - value.updatedAt).coerceAtLeast(0L) / 86_400_000L).toFloat()
                    value.copy(score = value.score * (0.985f.pow(ageDays)), updatedAt = now)
                }
            }
            decay(genres)
            decay(tagsMap)

            genreIds.distinct().forEach { id ->
                val key = id.toString()
                val old = genres[key]?.score ?: 0f
                genres[key] = InterestScore(old + points, now)
            }
            (genreNames + tags).distinctBy { it.lowercase() }.forEach { name ->
                val key = name.trim().lowercase().replace(Regex("\\s+"), "-")
                if (key.isNotBlank()) {
                    val old = tagsMap[key]?.score ?: 0f
                    tagsMap[key] = InterestScore(old + points, now)
                }
            }

            prefs[GENRE_STATS_KEY] = json.encodeToString(genres)
            prefs[TAG_STATS_KEY] = json.encodeToString(tagsMap)
        }
    }

    suspend fun topInterests(limit: Int = 5): Pair<List<String>, List<String>> {
        val prefs = context.dataStore.data.first()
        val genres = prefs[GENRE_STATS_KEY]?.let { raw ->
            runCatching { json.decodeFromString<Map<String, InterestScore>>(raw) }.getOrNull()
        }.orEmpty().entries.sortedByDescending { it.value.score }.take(limit).map { it.key }
        val tags = prefs[TAG_STATS_KEY]?.let { raw ->
            runCatching { json.decodeFromString<Map<String, InterestScore>>(raw) }.getOrNull()
        }.orEmpty().entries.sortedByDescending { it.value.score }.take(limit).map { it.key }
        return genres to tags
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

@Serializable
data class InterestScore(
    val score: Float,
    val updatedAt: Long
)

@Serializable
data class LastWatchedItem(
    val id: String,
    val mediaType: String,
    val title: String
)