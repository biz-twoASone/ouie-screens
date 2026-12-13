// android-tv/app/src/main/java/app/ouie/screens/update/PackageInstallerHelper.kt
// Plan 5 Phase 1 Task 9.
// Wraps PackageInstaller.Session for sideload-installs initiated by the app.
// The user must have granted "Install unknown apps" for our package via
// Settings — we surface a clear error via ErrorBus when canRequestPackageInstalls()
// returns false. Note: install REPLACES the running app — Android kills our
// process and starts nothing; BootReceiver's MY_PACKAGE_REPLACED handling
// brings SignageService back, and MainActivity too when "Display over other
// apps" is granted (see AndroidManifest.xml).
package app.ouie.screens.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import app.ouie.screens.errorbus.ErrorBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class PackageInstallerHelper(
    private val context: Context,
    private val errorBus: ErrorBus,
) : ApkInstaller {

    override suspend fun install(versionCode: Int, apk: File) = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        if (!pm.canRequestPackageInstalls()) {
            errorBus.report(
                kind = "ota_install_blocked",
                mediaId = null,
                message = "Install unknown apps not granted — go to Settings → Apps → Special access → Install unknown apps and enable for Signage",
            )
            return@withContext
        }

        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("apk", 0, apk.length()).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                    }
                    session.fsync(output)
                }
            }

            // Status PendingIntent. OtaInstallStatusReceiver starts the
            // Install confirmation Android hands back (without it, the commit
            // waits for a user action nobody is shown) and reports failures.
            // FLAG_MUTABLE because the system fills in the status extras.
            val statusIntent = Intent(context, OtaInstallStatusReceiver::class.java)
                .setAction(OtaInstallStatusReceiver.ACTION)
            val statusPi = PendingIntent.getBroadcast(
                context,
                versionCode,
                statusIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(statusPi.intentSender)
        }
    }
}
