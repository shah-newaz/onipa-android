package com.onipa.app.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class PromptHistoryState(
    val enabled: Boolean = true,
    val limit: Int = DEFAULT_LIMIT,
    val entries: List<String> = emptyList()
) {
    companion object {
        const val DEFAULT_LIMIT = 10
        const val MIN_LIMIT = 1
        const val MAX_LIMIT = 50
    }
}

@Singleton
class PromptHistoryStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    private val enabledKey = booleanPreferencesKey("prompt_history_enabled")
    private val limitKey = intPreferencesKey("prompt_history_limit")
    private val entriesKey = stringPreferencesKey("prompt_history_entries")
    private val json = Json { ignoreUnknownKeys = true }

    val state: Flow<PromptHistoryState> = dataStore.data.map { prefs ->
        val enabled = prefs[enabledKey] ?: true
        val limit = (prefs[limitKey] ?: PromptHistoryState.DEFAULT_LIMIT)
            .coerceIn(PromptHistoryState.MIN_LIMIT, PromptHistoryState.MAX_LIMIT)
        val entries = if (enabled) decodeEntries(prefs[entriesKey]).take(limit) else emptyList()
        PromptHistoryState(enabled = enabled, limit = limit, entries = entries)
    }

    suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[enabledKey] = enabled
            if (!enabled) {
                prefs.remove(entriesKey)
            }
        }
    }

    suspend fun setLimit(limit: Int) {
        val clamped = limit.coerceIn(PromptHistoryState.MIN_LIMIT, PromptHistoryState.MAX_LIMIT)
        dataStore.edit { prefs ->
            prefs[limitKey] = clamped
            val trimmed = decodeEntries(prefs[entriesKey]).take(clamped)
            prefs[entriesKey] = json.encodeToString(trimmed)
        }
    }

    suspend fun recordSent(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        dataStore.edit { prefs ->
            val enabled = prefs[enabledKey] ?: true
            if (!enabled) return@edit
            val limit = (prefs[limitKey] ?: PromptHistoryState.DEFAULT_LIMIT)
                .coerceIn(PromptHistoryState.MIN_LIMIT, PromptHistoryState.MAX_LIMIT)
            val current = decodeEntries(prefs[entriesKey])
            val updated = buildList {
                add(text)
                current.forEach { entry ->
                    if (entry != text && size < limit) {
                        add(entry)
                    }
                }
            }.take(limit)
            prefs[entriesKey] = json.encodeToString(updated)
        }
    }

    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(entriesKey)
        }
    }

    private fun decodeEntries(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }
}
