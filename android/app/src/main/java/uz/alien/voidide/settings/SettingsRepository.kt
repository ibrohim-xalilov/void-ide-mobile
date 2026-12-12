package uz.alien.voidide.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Light or dark interface: follow the phone, or always one of them. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * The user's settings, kept in a Preferences DataStore. Read as flows (screens update by
 * themselves), written with suspend functions. New settings: a key here, a flow and a setter.
 */
class SettingsRepository(private val store: DataStore<Preferences>) {

    val themeMode: Flow<ThemeMode> = store.data.map { prefs ->
        prefs[THEME_MODE]?.let { stored -> ThemeMode.entries.firstOrNull { it.name == stored } }
            ?: ThemeMode.SYSTEM
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[THEME_MODE] = mode.name }
    }

    /** The code's text size in sp (a pinch in the editor changes it). */
    val editorTextSize: Flow<Float> = store.data.map { it[EDITOR_TEXT_SIZE] ?: EDITOR_TEXT_SP_DEFAULT }

    /** Long lines wrap onto the next rows instead of scrolling sideways. */
    val editorWrap: Flow<Boolean> = store.data.map { it[EDITOR_WRAP] ?: false }

    suspend fun setEditorWrap(on: Boolean) {
        store.edit { it[EDITOR_WRAP] = on }
    }

    /** The floating arrow keys over the code and the console (moving the cursor). */
    val arrowKeys: Flow<Boolean> = store.data.map { it[ARROW_KEYS] ?: true }

    suspend fun setArrowKeys(on: Boolean) {
        store.edit { it[ARROW_KEYS] = on }
    }

    suspend fun setEditorTextSize(sp: Float) {
        store.edit { it[EDITOR_TEXT_SIZE] = sp }
    }

    companion object {
        const val EDITOR_TEXT_SP_DEFAULT = 13f
        private val THEME_MODE = stringPreferencesKey("theme_mode")
        private val EDITOR_TEXT_SIZE = floatPreferencesKey("editor_text_size")
        private val EDITOR_WRAP = booleanPreferencesKey("editor_wrap")
        private val ARROW_KEYS = booleanPreferencesKey("arrow_keys")
    }
}
