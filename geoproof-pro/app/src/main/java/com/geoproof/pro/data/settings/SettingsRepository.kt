package com.geoproof.pro.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.geoproof.pro.core.AppJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.Locale

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.settingsStore)

    private val key = stringPreferencesKey("settings_json")

    val settings: Flow<AppSettings> = store.data.map { prefs -> decode(prefs[key]) }

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs ->
            val updated = transform(decode(prefs[key]))
            prefs[key] = AppJson.encodeToString(AppSettings.serializer(), updated)
        }
    }

    suspend fun replace(settings: AppSettings) = update { settings }

    /** Atomically reserve the next file-name sequence number. */
    suspend fun nextSequence(): Int {
        var value = 1
        update { s -> value = s.sequenceCounter; s.copy(sequenceCounter = s.sequenceCounter + 1) }
        return value
    }

    /** Atomically reserve the next photograph reference number, e.g. GP-2026-0007. */
    suspend fun nextReference(year: Int): String {
        var ref = ""
        update { s ->
            ref = String.format(Locale.US, "%s-%d-%04d", s.referencePrefix.ifBlank { "GP" }, year, s.referenceCounter)
            s.copy(referenceCounter = s.referenceCounter + 1)
        }
        return ref
    }

    fun exportJson(s: AppSettings): String = AppJson.encodeToString(AppSettings.serializer(), s)

    fun importJson(json: String): AppSettings = decode(json)

    private fun decode(json: String?): AppSettings =
        if (json.isNullOrBlank()) AppSettings()
        else runCatching { AppJson.decodeFromString(AppSettings.serializer(), json) }.getOrElse { AppSettings() }
}
