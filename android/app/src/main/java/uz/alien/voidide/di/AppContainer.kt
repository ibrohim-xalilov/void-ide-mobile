package uz.alien.voidide.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import uz.alien.voidide.content.ContentRepository
import uz.alien.voidide.projects.ProjectStore
import uz.alien.voidide.pytools.RuffFormatter
import uz.alien.voidide.pytools.TyClient
import uz.alien.voidide.runner.PythonRunner
import uz.alien.voidide.settings.SettingsRepository
import java.io.File

/**
 * Manual dependency injection: one instance per process, created by VoidApp. Each long-lived
 * service is created here once and handed to ViewModels through [appViewModel]
 * (uz.alien.voidide.ui.AppViewModels.kt). No DI framework: a handful of services does not need one.
 *
 * Coming here as the IDE moves over: samples and tutorials (in the content).
 */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    val settings: SettingsRepository by lazy { SettingsRepository(app.settingsDataStore) }

    /** ruff: formats Python code (stateless, one process per call). */
    val formatter: RuffFormatter by lazy { RuffFormatter(app) }

    /**
     * The Python runner, one for the app: a warm interpreter in its own process (:runner),
     * started the first time it is needed and kept for the next Run.
     */
    val runner: PythonRunner by lazy { PythonRunner(app).also { it.start() } }

    /**
     * A ty server for one project folder, reading the runner's library sources too (they are
     * on disk once the runner has been ready): the caller starts it and closes it.
     */
    fun tyClient(projectDir: File): TyClient = TyClient(app, projectDir, PythonRunner.librarySources(app))

    /**
     * The app's content (templates; later samples, tutorials) in the app's language as it is
     * now: a new one each time, since the language can change while the app runs.
     */
    fun content(): ContentRepository =
        ContentRepository(app.assets, app.resources.configuration.locales[0].language)

    /** The learner's projects: one folder each under files/projects. */
    val projects: ProjectStore by lazy { ProjectStore(File(app.filesDir, "projects")) }
}

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
