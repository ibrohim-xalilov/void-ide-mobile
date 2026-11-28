package uz.alien.voidide

import android.app.NotificationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uz.alien.voidide.notify.AppNotifications

/**
 * Posts one notification of each kind so their icons can be looked at in the status bar and the
 * shade (needs POST_NOTIFICATIONS granted: `adb shell pm grant uz.alien.voidide
 * android.permission.POST_NOTIFICATIONS`). Leaves them up; [clear] removes them.
 */
@RunWith(AndroidJUnit4::class)
class NotificationIconTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Test
    fun postBoth() {
        AppNotifications.ensureChannels(context)
        manager.notify(
            ID_GENERAL,
            AppNotifications.general(context)
                .setContentTitle("Void IDE")
                .setContentText("Ordinary notification")
                .build(),
        )
        manager.notify(
            ID_RUNNING,
            AppNotifications.running(context)
                .setContentTitle("bot.py is running")
                .setContentText("Background service")
                .build(),
        )
        val ids = manager.activeNotifications.map { it.id }
        assertTrue(ids.toString(), ID_GENERAL in ids && ID_RUNNING in ids)
    }

    @Test
    fun clear() {
        manager.cancel(ID_GENERAL)
        manager.cancel(ID_RUNNING)
    }

    private companion object {
        const val ID_GENERAL = 9001
        const val ID_RUNNING = 9002
    }
}
