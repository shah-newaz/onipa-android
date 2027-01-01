package com.onipa.app.data.privatefiles

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BrowserHistoryEntry(
    val url: String,
    val title: String,
    val visitedAt: Long
)

@Singleton
class BrowserHistoryStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    private val historyKey = stringPreferencesKey("private_browser_history")
    private val maxEntries = 200
    private val json = Json { ignoreUnknownKeys = true }

    val history: Flow<List<BrowserHistoryEntry>> = dataStore.data.map { prefs ->
        decode(prefs[historyKey])
    }

    suspend fun recordVisit(url: String, title: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty() || cleanUrl == "about:blank") return
        val cleanTitle = title.trim().ifEmpty { cleanUrl }
        dataStore.edit { prefs ->
            val current = decode(prefs[historyKey])
            val entry = BrowserHistoryEntry(cleanUrl, cleanTitle, System.currentTimeMillis())
            val updated = buildList {
                add(entry)
                current.forEach { existing ->
                    if (existing.url != cleanUrl && size < maxEntries) {
                        add(existing)
                    }
                }
            }
            prefs[historyKey] = json.encodeToString(updated)
        }
    }

    suspend fun deleteEntry(url: String) {
        dataStore.edit { prefs ->
            val updated = decode(prefs[historyKey]).filterNot { it.url == url }
            prefs[historyKey] = json.encodeToString(updated)
        }
    }

    suspend fun clearAll() {
        dataStore.edit { prefs ->
            prefs.remove(historyKey)
        }
    }

    private fun decode(raw: String?): List<BrowserHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<BrowserHistoryEntry>>(raw) }.getOrDefault(emptyList())
    }
}
