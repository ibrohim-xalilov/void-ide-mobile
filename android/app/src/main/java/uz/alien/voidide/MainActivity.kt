package uz.alien.voidide

import android.content.res.Configuration
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uz.alien.voidide.navigation.VoidAppShell
import uz.alien.voidide.settings.ThemeMode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import uz.alien.voidide.ui.theme.VoidTheme
import uz.alien.voidide.update.AppUpdates
import uz.alien.voidide.update.UpdatePrompt
import uz.alien.voidide.welcome.WelcomeScreen
import uz.alien.voidide.welcome.consumeWelcome

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val firstStart = savedInstanceState == null
        // Decided once: not again on rotation or process restore
        val welcomeThisVersion = firstStart && consumeWelcome(this)
        // The splash is polled before every frame while it is up; false -> it is being removed
        var splashGone by mutableStateOf(!welcomeThisVersion)
        if (welcomeThisVersion) {
            // Only on the welcome opening (once per version) is the animated "V_"
            // (res/drawable/splash_icon.xml) held to its end; every other start the splash goes as
            // soon as the app is ready, never stretched. The system starts the animation together
            // with the process, so count from there: a slow start does not add a wait.
            // Not a thread block: the condition is only asked before each frame.
            val animationEnd = Process.getStartUptimeMillis() + SPLASH_ANIMATION_MS
            splash.setKeepOnScreenCondition {
                (SystemClock.uptimeMillis() < animationEnd).also { keep -> if (!keep) splashGone = true }
            }
        }
        applySystemBars(dark = resources.configuration.isNight())
        val settings = (application as VoidApp).container.settings
        // A new version from Play, offered in the app (registered here: before the activity starts)
        val updates = AppUpdates(this)

        setContent {
            val themeMode by settings.themeMode.collectAsStateWithLifecycle(ThemeMode.SYSTEM)
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status and navigation bar icons follow the app's choice, not only the phone's
            LaunchedEffect(dark) { applySystemBars(dark) }
            VoidTheme(darkTheme = dark) {
                var welcome by rememberSaveable { mutableStateOf(welcomeThisVersion) }
                Box {
                    Crossfade(welcome, animationSpec = tween(WELCOME_FADE_MS), label = "welcome") { showing ->
                        if (showing) WelcomeScreen(play = splashGone, onFinished = { welcome = false }) else VoidAppShell()
                    }
                    // Not over the welcome: the app is met first
                    if (!welcome) UpdatePrompt(updates)
                }
            }
        }
    }
}

/**
 * Edge to edge with transparent bars: the screen's own background runs under them, no scrim.
 * Icons dark on the light theme, light on the dark one.
 */
private fun ComponentActivity.applySystemBars(dark: Boolean) {
    val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
}

private fun Configuration.isNight(): Boolean =
    (uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

private const val SPLASH_ANIMATION_MS = 1750L
private const val WELCOME_FADE_MS = 300
