// android-tv/app/src/test/java/app/ouie/screens/heartbeat/HeartbeatSchedulerFirstBootTest.kt
// Intent (Plan 5 Task 21): the FCM token is force-refreshed on the first
// heartbeat of the app process, not of each SignageService start.
package app.ouie.screens.heartbeat

import app.ouie.screens.errorbus.ErrorBus
import app.ouie.screens.fcm.FcmReceiptTracker
import app.ouie.screens.fcm.FcmTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Test

class HeartbeatSchedulerFirstBootTest {

    private class CountingTokenSource(scope: CoroutineScope) : FcmTokenSource(scope) {
        var forceRefreshCalls = 0
        override suspend fun forceRefresh() { forceRefreshCalls++ }
    }

    private fun newScheduler(tokenSource: FcmTokenSource): HeartbeatScheduler =
        HeartbeatScheduler(
            scope = CoroutineScope(Dispatchers.Unconfined),
            api = StubHeartbeatApi,
            configRepo = newStubConfigRepository(),
            skewTracker = ClockSkewTracker(),
            playlistSource = { null },
            pickProvider = { null },
            errorBus = ErrorBus(),
            fcmTokenSource = tokenSource,
            preloadStatusSource = StubPreloadStatusSource,
            fcmReceiptTracker = FcmReceiptTracker(),
            playbackStateSource = StubPlaybackStateSource,
            intervalMs = 60_000,
            nowMs = { 0L },
        )

    @Test fun `token is force-refreshed once even when the service restarts`() = runBlocking {
        val tokenScope = TestScope(UnconfinedTestDispatcher())
        val tokenSource = CountingTokenSource(tokenScope)
        val sched = newScheduler(tokenSource)

        sched.maybeForceFcmRefresh()
        sched.maybeForceFcmRefresh()
        // A service restart builds a new scheduler around the same process-wide token source.
        newScheduler(tokenSource).maybeForceFcmRefresh()

        assertEquals(1, tokenSource.forceRefreshCalls)
    }

    @Test fun `maybeForceFcmRefresh swallows forceRefresh failures`() = runBlocking {
        val tokenScope = TestScope(UnconfinedTestDispatcher())
        var attempts = 0
        val throwing = object : FcmTokenSource(tokenScope) {
            override suspend fun forceRefresh() {
                attempts++
                throw RuntimeException("gms angry")
            }
        }
        val sched = newScheduler(throwing)
        sched.maybeForceFcmRefresh()

        assertEquals(1, attempts)
    }
}
