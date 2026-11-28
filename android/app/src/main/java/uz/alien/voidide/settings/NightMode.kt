package uz.alien.voidide.settings

import android.app.UiModeManager
import android.content.Context
import android.os.Build

/**
 * Tells the system the app's own light/dark choice (Android 12+). The system keeps it across
 * restarts and applies it before the first frame, so XML colours (splash, window background,
 * the welcome screen) follow it too, not only Compose. Older Android: Compose follows the choice
 * through VoidTheme, XML follows the phone.
 */
fun applyNightMode(context: Context, mode: ThemeMode) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    context.getSystemService(UiModeManager::class.java).setApplicationNightMode(
        when (mode) {
            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
        },
    )
}
