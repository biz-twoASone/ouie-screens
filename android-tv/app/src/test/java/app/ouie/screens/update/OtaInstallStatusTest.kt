// android-tv/app/src/test/java/app/ouie/screens/update/OtaInstallStatusTest.kt
package app.ouie.screens.update

import android.content.pm.PackageInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OtaInstallStatusTest {

    private val confirmations = mutableListOf<Unit>()
    private val reports = mutableListOf<Pair<String, String>>()

    private fun handle(status: Int, message: String? = null, confirm: () -> Boolean = { confirmations += Unit; true }) =
        OtaInstallStatus.handle(status, message, confirm) { kind, msg -> reports += kind to msg }

    @Test
    fun `a commit waiting for the user shows the Install confirmation`() {
        handle(PackageInstaller.STATUS_PENDING_USER_ACTION)
        assertEquals(1, confirmations.size)
        assertTrue(reports.isEmpty())
    }

    @Test
    fun `a confirmation that cannot be shown is reported, not swallowed`() {
        handle(PackageInstaller.STATUS_PENDING_USER_ACTION, confirm = { throw SecurityException("BAL") })
        handle(PackageInstaller.STATUS_PENDING_USER_ACTION, confirm = { false })
        assertEquals(
            listOf(
                "ota_install_failed" to "confirmation not shown: SecurityException",
                "ota_install_failed" to "confirmation missing from install status",
            ),
            reports,
        )
    }

    @Test
    fun `success needs nothing from the old process`() {
        handle(PackageInstaller.STATUS_SUCCESS)
        assertTrue(confirmations.isEmpty())
        assertTrue(reports.isEmpty())
    }

    @Test
    fun `a failed install is reported with its status and message`() {
        handle(PackageInstaller.STATUS_FAILURE_CONFLICT, "INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match")
        handle(PackageInstaller.STATUS_FAILURE_ABORTED)
        assertEquals(
            listOf(
                "ota_install_failed" to "install status ${PackageInstaller.STATUS_FAILURE_CONFLICT}: INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match",
                "ota_install_failed" to "install status ${PackageInstaller.STATUS_FAILURE_ABORTED}: no message",
            ),
            reports,
        )
        assertTrue(confirmations.isEmpty())
    }
}
