package uz.alien.voidide.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import uz.alien.voidide.settings.SettingsRepository

/**
 * Manual dependency injection: one instance per process, created by VoidApp. Each long-lived
 * service is created here once and handed to ViewModels through [appViewModel]
 * (uz.alien.voidide.ui.AppViewModels.kt). No DI framework: a handful of services does not need one.
 *
 * Coming here as the IDE moves over: project store, Python runner, ty/ruff tools, content.
 */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    val settings: SettingsRepository by lazy { SettingsRepository(app.settingsDataStore) }
}

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
