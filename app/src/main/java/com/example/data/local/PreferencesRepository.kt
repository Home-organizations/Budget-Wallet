package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.asserPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "asser_wallet_preferences"
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val ACTIVE_MONTH_ID = longPreferencesKey("active_month_id")
    }

    // Default theme is Dark Emerald & Navy as requested by the user.
    val isDarkTheme: Flow<Boolean> = context.asserPrefsDataStore.data.map { prefs ->
        prefs[Keys.DARK_THEME] ?: true
    }

    val activeMonthId: Flow<Long?> = context.asserPrefsDataStore.data.map { prefs ->
        prefs[Keys.ACTIVE_MONTH_ID]
    }

    suspend fun setDarkTheme(isDark: Boolean) {
        context.asserPrefsDataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = isDark
        }
    }

    suspend fun setActiveMonthId(monthId: Long) {
        context.asserPrefsDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_MONTH_ID] = monthId
        }
    }
}
