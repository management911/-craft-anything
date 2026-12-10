package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.InspectionMode
import com.example.model.TargetStack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "craft_settings")

data class UserSettings(
    val defaultMode: InspectionMode = InspectionMode.CLEAN_ROOM,
    val defaultStack: TargetStack = TargetStack.KOTLIN_COMPOSE,
    val darkTheme: Boolean = true
)

class CraftPreferences(private val context: Context) {
    private val keyMode = stringPreferencesKey("default_mode")
    private val keyStack = stringPreferencesKey("default_stack")
    private val keyDarkTheme = booleanPreferencesKey("dark_theme")

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val mode = prefs[keyMode]?.let { runCatching { InspectionMode.valueOf(it) }.getOrNull() }
            ?: InspectionMode.CLEAN_ROOM
        val stack = prefs[keyStack]?.let { runCatching { TargetStack.valueOf(it) }.getOrNull() }
            ?: TargetStack.KOTLIN_COMPOSE
        val dark = prefs[keyDarkTheme] ?: true
        UserSettings(defaultMode = mode, defaultStack = stack, darkTheme = dark)
    }

    suspend fun setDefaultMode(mode: InspectionMode) {
        context.dataStore.edit { it[keyMode] = mode.name }
    }

    suspend fun setDefaultStack(stack: TargetStack) {
        context.dataStore.edit { it[keyStack] = stack.name }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[keyDarkTheme] = enabled }
    }
}
