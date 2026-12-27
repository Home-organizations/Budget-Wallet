package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.ai.DEFAULT_GEMINI_MODEL
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.asserPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "asser_wallet_preferences"
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val ACTIVE_MONTH_ID = longPreferencesKey("active_month_id")
        val LOCAL_DISPLAY_NAME = stringPreferencesKey("local_display_name")
        val LOCAL_SUBTITLE = stringPreferencesKey("local_subtitle")
        val LOCAL_AVATAR_PATH = stringPreferencesKey("local_avatar_path")
        val AVATAR_UPDATED_AT = longPreferencesKey("avatar_updated_at")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val IS_GUEST_MODE = booleanPreferencesKey("is_guest_mode")
        val JAN_2027_SALARY_RESET_DONE = booleanPreferencesKey("jan_2027_salary_reset_done")
    }

    // Default theme is Dark Emerald & Navy as requested by the user.
    val isDarkTheme: Flow<Boolean> = context.asserPrefsDataStore.data.map { prefs ->
        prefs[Keys.DARK_THEME] ?: true
    }

    val isGuestMode: Flow<Boolean> = context.asserPrefsDataStore.data.map { prefs ->
        prefs[Keys.IS_GUEST_MODE] ?: false
    }

    val activeMonthId: Flow<Long?> = context.asserPrefsDataStore.data.map { prefs ->
        prefs[Keys.ACTIVE_MONTH_ID]
    }

    val localDisplayName: Flow<String> = context.asserPrefsDataStore.data.map { prefs ->
        prefs[Keys.LOCAL_DISPLAY_NAME].orEmpty().ifBlank { "مستخدم محلي" }
    }

    val localSubtitle: Flow<String> = context.asserPrefsDataStore.data.map { prefs ->
        prefs[Keys.LOCAL_SUBTITLE].orEmpty().ifBlank { "حساب محلي • اضغط لتعديل الاسم" }
    }

    val localAvatarPath: Flow<String> = context.asserPrefsDataStore.data.map { prefs ->
        prefs[Keys.LOCAL_AVATAR_PATH].orEmpty()
    }

    val avatarUpdatedAt: Flow<Long> = context.asserPrefsDataStore.data.map { prefs ->
        prefs[Keys.AVATAR_UPDATED_AT] ?: 0L
    }

    val geminiModel: Flow<String> = context.asserPrefsDataStore.data.map { prefs ->
        val raw = prefs[Keys.GEMINI_MODEL].orEmpty().trim().removePrefix("models/")
        when {
            raw.isBlank() || raw == "gemini-4-hydrogen" || raw == "gemini-3.5-flash-lite" -> DEFAULT_GEMINI_MODEL
            else -> raw
        }
    }

    val jan2027SalaryResetDone: Flow<Boolean> = context.asserPrefsDataStore.data.map { prefs ->
        prefs[Keys.JAN_2027_SALARY_RESET_DONE] ?: false
    }

    suspend fun setDarkTheme(isDark: Boolean) {
        context.asserPrefsDataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = isDark
        }
    }

    suspend fun setGuestMode(isGuest: Boolean) {
        context.asserPrefsDataStore.edit { prefs ->
            prefs[Keys.IS_GUEST_MODE] = isGuest
        }
    }

    suspend fun setActiveMonthId(monthId: Long) {
        context.asserPrefsDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_MONTH_ID] = monthId
        }
    }

    suspend fun setLocalProfile(displayName: String, subtitle: String) {
        context.asserPrefsDataStore.edit { prefs ->
            prefs[Keys.LOCAL_DISPLAY_NAME] = displayName.trim().ifBlank { "مستخدم محلي" }
            prefs[Keys.LOCAL_SUBTITLE] = subtitle.trim().ifBlank { "حساب محلي • اضغط لتعديل الاسم" }
        }
    }

    suspend fun setLocalAvatar(path: String, updatedAt: Long = System.currentTimeMillis()) {
        context.asserPrefsDataStore.edit { prefs ->
            prefs[Keys.LOCAL_AVATAR_PATH] = path
            prefs[Keys.AVATAR_UPDATED_AT] = updatedAt
        }
    }

    suspend fun clearLocalAvatar() {
        context.asserPrefsDataStore.edit { prefs ->
            prefs.remove(Keys.LOCAL_AVATAR_PATH)
            prefs[Keys.AVATAR_UPDATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setGeminiModel(model: String) {
        context.asserPrefsDataStore.edit { prefs ->
            prefs[Keys.GEMINI_MODEL] = model.trim().removePrefix("models/").ifBlank { DEFAULT_GEMINI_MODEL }
        }
    }

    suspend fun setJan2027SalaryResetDone(done: Boolean) {
        context.asserPrefsDataStore.edit { prefs ->
            prefs[Keys.JAN_2027_SALARY_RESET_DONE] = done
        }
    }
}
