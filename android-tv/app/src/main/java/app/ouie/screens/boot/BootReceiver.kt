// android-tv/app/src/main/java/app/ouie/screens/boot/BootReceiver.kt
package app.ouie.screens.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import app.ouie.screens.MainActivity
import app.ouie.screens.service.SignageService

/**
 * Brings the player back after the process was stopped by something other
 * than the operator (Risk #2 mitigation, spec §6.7):
 *   1. BOOT_COMPLETED (stock Android)
 *   2. QUICKBOOT_POWERON (MIUI-specific fast-boot intent)
 *   3. MY_PACKAGE_REPLACED: an OTA (or any reinstall over this app) has just
 *      replaced the APK. Android kills the old process and starts nothing, so
 *      without this a self-updated TV sits on the launcher, not playing.
 *
 * See [Relaunch] for the order and what each step survives.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Relaunch.onBroadcast(
            action = intent.action,
            startService = {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, SignageService::class.java),
                )
            },
            startActivity = {
                context.startActivity(
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            },
            log = { msg, t -> Log.w(TAG, msg, t) },
        )
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}

/**
 * What [BootReceiver] does for each broadcast, without Android types so it is
 * unit-testable.
 *
 *  a. Start SignageService. Boot and package-replaced broadcasts are both
 *     exempt from the background foreground-service start restriction, so the
 *     coordinator (heartbeat, config sync, media cache) comes back even when
 *     the activity cannot.
 *  b. Then try to bring MainActivity (the playback surface) to the front.
 *     Android 10+ allows that background activity start only when the
 *     operator has granted "Display over other apps" (SYSTEM_ALERT_WINDOW);
 *     otherwise it drops it silently and the service from (a) still runs.
 *     Each step failing is logged and never stops the other.
 */
internal object Relaunch {

    val ACTIONS: Set<String> = setOf(
        Intent.ACTION_BOOT_COMPLETED,
        "android.intent.action.QUICKBOOT_POWERON",
        Intent.ACTION_MY_PACKAGE_REPLACED,
    )

    /** @return whether [action] is one that relaunches the player. */
    fun onBroadcast(
        action: String?,
        startService: () -> Unit,
        startActivity: () -> Unit,
        log: (String, Throwable) -> Unit,
    ): Boolean {
        if (action !in ACTIONS) return false
        try {
            startService()
        } catch (t: Throwable) {
            log("service start refused after $action", t)
        }
        try {
            startActivity()
        } catch (t: Throwable) {
            log("activity start refused after $action", t)
        }
        return true
    }
}
