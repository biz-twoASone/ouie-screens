// android-tv/app/src/test/java/app/ouie/screens/boot/RelaunchTest.kt
package app.ouie.screens.boot

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelaunchTest {

    private val calls = mutableListOf<String>()

    private fun broadcast(
        action: String?,
        service: () -> Unit = { calls += "service" },
        activity: () -> Unit = { calls += "activity" },
    ) = Relaunch.onBroadcast(action, service, activity, log = { msg, _ -> calls += "log: $msg" })

    @Test
    fun `a self-update brings back the service, then the player`() {
        assertTrue(broadcast(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertEquals(listOf("service", "activity"), calls)
    }

    @Test
    fun `boot broadcasts relaunch exactly as before`() {
        for (action in listOf(Intent.ACTION_BOOT_COMPLETED, "android.intent.action.QUICKBOOT_POWERON")) {
            calls.clear()
            assertTrue(action, broadcast(action))
            assertEquals(action, listOf("service", "activity"), calls)
        }
    }

    @Test
    fun `a refused activity start still leaves the service running`() {
        assertTrue(broadcast(Intent.ACTION_MY_PACKAGE_REPLACED, activity = { throw SecurityException("BAL") }))
        assertEquals(listOf("service", "log: activity start refused after ${Intent.ACTION_MY_PACKAGE_REPLACED}"), calls)
    }

    @Test
    fun `a refused service start still tries the player and never crashes the receiver`() {
        assertTrue(broadcast(Intent.ACTION_MY_PACKAGE_REPLACED, service = { throw IllegalStateException("fgs") }))
        assertEquals(listOf("log: service start refused after ${Intent.ACTION_MY_PACKAGE_REPLACED}", "activity"), calls)
    }

    @Test
    fun `other broadcasts start nothing`() {
        for (action in listOf(null, Intent.ACTION_PACKAGE_REPLACED, "app.ouie.screens.OTA_INSTALL_STATUS")) {
            assertFalse("$action", broadcast(action))
        }
        assertTrue(calls.isEmpty())
    }
}
