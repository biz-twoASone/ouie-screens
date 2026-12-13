// android-tv/app/src/main/java/app/ouie/screens/update/OtaInstallStatusReceiver.kt
package app.ouie.screens.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import app.ouie.screens.errorbus.ErrorBus
import org.koin.java.KoinJavaComponent.inject

/**
 * Receives the status of the install session [PackageInstallerHelper] commits.
 *
 * This app is not a privileged installer, so Android answers a commit with
 * STATUS_PENDING_USER_ACTION and an Install confirmation intent that the app
 * itself must start; until it does, nothing appears on screen and the update
 * never installs. The confirmation is started from here (allowed while the
 * player is on screen). Success needs nothing: the replaced app is relaunched
 * by [app.ouie.screens.boot.BootReceiver] on MY_PACKAGE_REPLACED. Any other
 * status is reported on the next heartbeat.
 */
class OtaInstallStatusReceiver : BroadcastReceiver() {

    private val errorBus: ErrorBus by inject(ErrorBus::class.java)

    override fun onReceive(context: Context, intent: Intent) {
        OtaInstallStatus.handle(
            status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE),
            message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
            confirm = {
                val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?: return@handle false
                context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            },
            report = { kind, message -> errorBus.report(kind, null, message) },
        )
    }

    companion object {
        const val ACTION = "app.ouie.screens.OTA_INSTALL_STATUS"
    }
}

/** [OtaInstallStatusReceiver]'s decision, without Android types so it is unit-testable. */
internal object OtaInstallStatus {
    /**
     * @param confirm starts the Install confirmation; false when the status
     *   carried none to start.
     */
    fun handle(
        status: Int,
        message: String?,
        confirm: () -> Boolean,
        report: (kind: String, message: String) -> Unit,
    ) {
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val started = try {
                    confirm()
                } catch (t: Throwable) {
                    report("ota_install_failed", "confirmation not shown: ${t.javaClass.simpleName}")
                    return
                }
                if (!started) report("ota_install_failed", "confirmation missing from install status")
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> report("ota_install_failed", "install status $status: ${message ?: "no message"}")
        }
    }
}
