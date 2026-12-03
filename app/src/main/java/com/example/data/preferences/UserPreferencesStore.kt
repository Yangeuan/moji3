package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.ConversationSource
import com.example.data.model.DistillationTemplate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.moWuPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mowu_user_preferences"
)

data class UserPreferences(
    val isDarkTheme: Boolean = false,
    val isLocalMode: Boolean = false,
    val defaultSource: ConversationSource = ConversationSource.DEEPSEEK,
    val defaultTemplate: DistillationTemplate = DistillationTemplate.GENERAL,
    val customPromptNote: String = "",
    val dailyGoalCards: Int = 10,
    val reminderEnabled: Boolean = false,
    val reminderHour: Int = 21
)

class UserPreferencesStore(private val context: Context) {
    private object Keys {
        val IS_DARK_THEME = booleanPreferencesKey("is_dark_theme")
        val IS_LOCAL_MODE = booleanPreferencesKey("is_local_mode")
        val DEFAULT_SOURCE = stringPreferencesKey("default_source")
        val DEFAULT_TEMPLATE = stringPreferencesKey("default_template")
        val CUSTOM_PROMPT_NOTE = stringPreferencesKey("custom_prompt_note")
        val DAILY_GOAL_CARDS = intPreferencesKey("daily_goal_cards")
        val REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
        val REMINDER_HOUR = intPreferencesKey("reminder_hour")
    }

    val preferencesFlow: Flow<UserPreferences> = context.moWuPreferencesDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(androidx.datastore.preferences.core.emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            UserPreferences(
                isDarkTheme = prefs[Keys.IS_DARK_THEME] ?: false,
                isLocalMode = prefs[Keys.IS_LOCAL_MODE] ?: false,
                defaultSource = ConversationSource.fromRaw(prefs[Keys.DEFAULT_SOURCE]),
                defaultTemplate = DistillationTemplate.fromRaw(prefs[Keys.DEFAULT_TEMPLATE]),
                customPromptNote = prefs[Keys.CUSTOM_PROMPT_NOTE].orEmpty().take(300),
                dailyGoalCards = (prefs[Keys.DAILY_GOAL_CARDS] ?: 10).coerceIn(5, 50),
                reminderEnabled = prefs[Keys.REMINDER_ENABLED] ?: false,
                reminderHour = (prefs[Keys.REMINDER_HOUR] ?: 21).coerceIn(7, 23)
            )
        }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.moWuPreferencesDataStore.edit { it[Keys.IS_DARK_THEME] = enabled }
    }

    suspend fun setLocalMode(enabled: Boolean) {
        context.moWuPreferencesDataStore.edit { it[Keys.IS_LOCAL_MODE] = enabled }
    }

    suspend fun setDefaultSource(source: ConversationSource) {
        context.moWuPreferencesDataStore.edit { it[Keys.DEFAULT_SOURCE] = source.name }
    }

    suspend fun setDefaultTemplate(template: DistillationTemplate) {
        context.moWuPreferencesDataStore.edit { it[Keys.DEFAULT_TEMPLATE] = template.name }
    }

    suspend fun setCustomPromptNote(note: String) {
        context.moWuPreferencesDataStore.edit { it[Keys.CUSTOM_PROMPT_NOTE] = note.trim().take(300) }
    }

    suspend fun setDailyGoalCards(goal: Int) {
        context.moWuPreferencesDataStore.edit { it[Keys.DAILY_GOAL_CARDS] = goal.coerceIn(5, 50) }
    }

    suspend fun setReminderSettings(enabled: Boolean, hour: Int) {
        context.moWuPreferencesDataStore.edit {
            it[Keys.REMINDER_ENABLED] = enabled
            it[Keys.REMINDER_HOUR] = hour.coerceIn(7, 23)
        }
    }
}
