package com.opendelete.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.opendelete.app.domain.model.AppSettings
import com.opendelete.app.domain.model.SortOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsStore(private val context: Context) {

    val settings: Flow<AppSettings> = context.dataStore.data.map { read(it) }

    suspend fun current(): AppSettings = settings.first()

    /** Atualização atômica; retorna o valor gravado. */
    suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings {
        var result = AppSettings()
        context.dataStore.edit { prefs ->
            val updated = transform(read(prefs))
            write(prefs, updated)
            result = updated
        }
        return result
    }

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            selectedBucketIds = p[BUCKETS] ?: d.selectedBucketIds,
            includeVideos = p[INCLUDE_VIDEOS] ?: d.includeVideos,
            sortOrder = p[SORT]?.let { runCatching { SortOrder.valueOf(it) }.getOrNull() } ?: d.sortOrder,
            onboardingDone = p[ONBOARDING_DONE] ?: d.onboardingDone,
            reminderEnabled = p[REMINDER_ENABLED] ?: d.reminderEnabled,
            reminderDay = (p[REMINDER_DAY] ?: d.reminderDay).coerceIn(1, 7),
            reminderHour = (p[REMINDER_HOUR] ?: d.reminderHour).coerceIn(0, 23),
            reminderMinute = (p[REMINDER_MINUTE] ?: d.reminderMinute).coerceIn(0, 59),
            cycleStartedAt = p[CYCLE_STARTED_AT] ?: d.cycleStartedAt
        )
    }

    private fun write(p: androidx.datastore.preferences.core.MutablePreferences, s: AppSettings) {
        p[BUCKETS] = s.selectedBucketIds
        p[INCLUDE_VIDEOS] = s.includeVideos
        p[SORT] = s.sortOrder.name
        p[ONBOARDING_DONE] = s.onboardingDone
        p[REMINDER_ENABLED] = s.reminderEnabled
        p[REMINDER_DAY] = s.reminderDay
        p[REMINDER_HOUR] = s.reminderHour
        p[REMINDER_MINUTE] = s.reminderMinute
        p[CYCLE_STARTED_AT] = s.cycleStartedAt
    }

    private companion object {
        val BUCKETS = stringSetPreferencesKey("selected_bucket_ids")
        val INCLUDE_VIDEOS = booleanPreferencesKey("include_videos")
        val SORT = stringPreferencesKey("sort_order")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
        val REMINDER_DAY = intPreferencesKey("reminder_day")
        val REMINDER_HOUR = intPreferencesKey("reminder_hour")
        val REMINDER_MINUTE = intPreferencesKey("reminder_minute")
        val CYCLE_STARTED_AT = longPreferencesKey("cycle_started_at")
    }
}
