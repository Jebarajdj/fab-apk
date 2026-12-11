package com.fabclaimer.android.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "fab_claimer_prefs")

class PrefsManager(private val context: Context) {
    companion object {
        private val KEY_AUTO_SWEEP = booleanPreferencesKey("auto_sweep_enabled")
        private val KEY_LAST_SWEEP = longPreferencesKey("last_auto_sweep_at")
    }

    val autoSweepEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_AUTO_SWEEP] ?: true }
    val lastAutoSweepAt: Flow<Long?> = context.dataStore.data.map { it[KEY_LAST_SWEEP] }

    suspend fun setAutoSweepEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_SWEEP] = enabled }
    }

    suspend fun setLastAutoSweepAt(timestamp: Long) {
        context.dataStore.edit { it[KEY_LAST_SWEEP] = timestamp }
    }
}
