package uz.alien.voidide.update

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import uz.alien.voidide.R

/**
 * A new version from Google Play, offered in the app (Play's in-app updates, "flexible"): the
 * learner hears of it without opening Play, and keeps working while it downloads.
 *
 * - On every return to the app it asks Play; a new version is offered at most once a day (Later
 *   or a dismissed offer: tomorrow again), never in the way: a snackbar, not a screen.
 * - Update: Play's own small dialog, then the download goes on in the background.
 * - Downloaded: Restart installs it (the app comes back on its own). Offered until done, also
 *   on later returns.
 *
 * Only an app installed by Play is told of updates (internal and closed testing too); a debug or
 * test build hears nothing, and nothing shows.
 */
class AppUpdates(private val activity: ComponentActivity) {

    enum class State { None, Available, Downloaded }

    var state by mutableStateOf(State.None)
        private set

    private val manager = AppUpdateManagerFactory.create(activity)
    private val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private var offered: AppUpdateInfo? = null

    private val listener = InstallStateUpdatedListener { install ->
        if (install.installStatus() == InstallStatus.DOWNLOADED) state = State.Downloaded
    }

    // Play's dialog answers here: a refusal waits until tomorrow, as Later does
    private val launcher = activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {}

    init {
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) = manager.registerListener(listener)
            override fun onResume(owner: LifecycleOwner) = check()
            override fun onDestroy(owner: LifecycleOwner) = manager.unregisterListener(listener)
        })
    }

    private fun check() {
        manager.appUpdateInfo.addOnSuccessListener { info ->
            when {
                info.installStatus() == InstallStatus.DOWNLOADED -> state = State.Downloaded
                info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                    info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) && !offeredToday() -> {
                    offered = info
                    state = State.Available
                }
            }
        }
        // A failure (not installed by Play, no Play Store, offline): nothing to offer
    }

    /** Update: Play's dialog, then the download in the background. */
    fun update() {
        val info = offered ?: return
        offered = null
        state = State.None
        rememberOffered()
        manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.defaultOptions(AppUpdateType.FLEXIBLE))
    }

    /** Later (or the offer dismissed): again tomorrow. */
    fun later() {
        offered = null
        state = State.None
        rememberOffered()
    }

    /** Restart: the downloaded version is installed and the app opens again. */
    fun restart() {
        manager.completeUpdate()
    }

    private fun today() = System.currentTimeMillis() / DAY_MS

    private fun offeredToday() = prefs.getLong(OFFERED_DAY, -1) == today()

    private fun rememberOffered() = prefs.edit().putLong(OFFERED_DAY, today()).apply()

    private companion object {
        const val PREFS = "app_updates"
        const val OFFERED_DAY = "offered_day"
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

/**
 * The offer of a new version and, once downloaded, of the restart: a snackbar over the app, above
 * the bottom bar and the keyboard. Placed over the whole app (it may come on any screen).
 */
@Composable
fun UpdatePrompt(updates: AppUpdates) {
    val snackbar = remember { SnackbarHostState() }
    val available = stringResource(R.string.update_available)
    val update = stringResource(R.string.update_action)
    val downloaded = stringResource(R.string.update_downloaded)
    val restart = stringResource(R.string.update_restart)
    LaunchedEffect(updates.state) {
        when (updates.state) {
            AppUpdates.State.Available -> {
                val result = snackbar.showSnackbar(available, actionLabel = update, withDismissAction = true, duration = SnackbarDuration.Indefinite)
                if (result == SnackbarResult.ActionPerformed) updates.update() else updates.later()
            }
            AppUpdates.State.Downloaded -> {
                val result = snackbar.showSnackbar(downloaded, actionLabel = restart, withDismissAction = true, duration = SnackbarDuration.Indefinite)
                if (result == SnackbarResult.ActionPerformed) updates.restart()
            }
            AppUpdates.State.None -> snackbar.currentSnackbarData?.dismiss()
        }
    }
    Box(Modifier.fillMaxSize()) {
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                // Above the floating bottom bar of the main screens
                .padding(bottom = 88.dp),
        )
    }
}
