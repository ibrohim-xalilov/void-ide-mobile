package uz.alien.voidide.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/*
 * Each test writes at most once per file: on Windows a second write right after the first can
 * fail to replace the file while it is still held open (antivirus scan). Android is unaffected.
 */
class SettingsRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()
    private val file by lazy { File(folder.root, "settings.preferences_pb") }

    /** A DataStore on [file]; each call is a fresh instance, as after an app restart. */
    private fun openStore(): DataStore<Preferences> {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob()).also { scopes += it }
        return PreferenceDataStoreFactory.create(scope = scope) { file }
    }

    @After fun tearDown() = scopes.forEach { it.cancel() }

    @Test
    fun themeFollowsThePhoneByDefault() = runTest {
        assertEquals(ThemeMode.SYSTEM, SettingsRepository(openStore()).themeMode.first())
    }

    @Test
    fun themeChoiceIsKept() = runTest {
        SettingsRepository(openStore()).setThemeMode(ThemeMode.DARK)
        scopes.first().cancel()
        // Read back from disk through a new instance
        assertEquals(ThemeMode.DARK, SettingsRepository(openStore()).themeMode.first())
    }

    @Test
    fun unknownStoredValueFallsBackToSystem() = runTest {
        val store = openStore()
        store.edit { it[stringPreferencesKey("theme_mode")] = "SEPIA" }
        assertEquals(ThemeMode.SYSTEM, SettingsRepository(store).themeMode.first())
    }
}
