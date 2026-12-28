// android-tv/app/src/test/java/app/ouie/screens/heartbeat/HeartbeatSchedulerUptimeTest.kt
// Intent: uptime_seconds reports how long the app process has been running,
// including across SignageService restarts, which build a new scheduler.
package app.ouie.screens.heartbeat

import app.ouie.screens.errorbus.ErrorBus
import app.ouie.screens.fcm.FcmReceiptTracker
import app.ouie.screens.fcm.FcmTokenSource
import app.ouie.screens.net.HeartbeatApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response

class HeartbeatSchedulerUptimeTest {

    private class RecordingApi : HeartbeatApi {
        val uptimes = mutableListOf<Long>()
        override suspend fun post(body: HeartbeatPayload): Response<Unit> {
            uptimes += body.uptime_seconds
            return Response.success(Unit)
        }
    }

    // The real forceRefresh() needs Google Play services.
    private class OfflineTokenSource(scope: CoroutineScope) : FcmTokenSource(scope) {
        override suspend fun forceRefresh() = Unit
    }

    @Test fun `a restarted scheduler keeps counting from process start`() {
        val scope = CoroutineScope(UnconfinedTestDispatcher())
        val api = RecordingApi()
        // Milliseconds of elapsed realtime: the process started 2 h after boot.
        val processStart = 7_200_000L
        var now = processStart

        fun sendOneHeartbeat() {
            val scheduler = HeartbeatScheduler(
                scope = scope,
                api = api,
                configRepo = newStubConfigRepository(),
                skewTracker = ClockSkewTracker(),
                playlistSource = { null },
                pickProvider = { null },
                errorBus = ErrorBus(),
                fcmTokenSource = OfflineTokenSource(scope),
                preloadStatusSource = StubPreloadStatusSource,
                fcmReceiptTracker = FcmReceiptTracker(),
                playbackStateSource = StubPlaybackStateSource,
                nowMs = { now },
                processStartMs = { processStart },
            )
            scheduler.start()
            scheduler.stop()
        }

        now = processStart + 45_000
        sendOneHeartbeat()
        now = processStart + 3_600_000
        sendOneHeartbeat()
        scope.cancel()

        assertEquals(listOf(45L, 3_600L), api.uptimes)
    }
}
