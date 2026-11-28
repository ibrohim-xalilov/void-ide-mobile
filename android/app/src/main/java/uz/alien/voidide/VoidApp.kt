package uz.alien.voidide

import android.app.Application
import uz.alien.voidide.di.AppContainer
import uz.alien.voidide.notify.AppNotifications

/** The process-wide object: owns the [AppContainer] every screen takes its dependencies from. */
class VoidApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Cheap and idempotent: channels exist before anything posts a notification
        AppNotifications.ensureChannels(this)
    }
}
