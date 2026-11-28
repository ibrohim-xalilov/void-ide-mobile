package uz.alien.voidide.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import uz.alien.voidide.pytools.RuffFormatter
import uz.alien.voidide.pytools.TyClient
import uz.alien.voidide.settings.SettingsRepository
import java.io.File

/**
 * Manual dependency injection: one instance per process, created by VoidApp. Each long-lived
 * service is created here once and handed to ViewModels through [appViewModel]
 * (uz.alien.voidide.ui.AppViewModels.kt). No DI framework: a handful of services does not need one.
 *
 * Coming here as the IDE moves over: project store, Python runner, content.
 */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    val settings: SettingsRepository by lazy { SettingsRepository(app.settingsDataStore) }

    /** ruff: formats Python code (stateless, one process per call). */
    val formatter: RuffFormatter by lazy { RuffFormatter(app) }

    /** A ty server for one project folder: the caller starts it and closes it. */
    fun tyClient(projectDir: File): TyClient = TyClient(app, projectDir)

    /** The scratch workspace's folder, until projects move over. */
    val scratchDir: File get() = File(app.filesDir, "scratch")
}

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
