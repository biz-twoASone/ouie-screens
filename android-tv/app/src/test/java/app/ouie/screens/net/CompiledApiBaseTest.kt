// android-tv/app/src/test/java/app/ouie/screens/net/CompiledApiBaseTest.kt
package app.ouie.screens.net

import app.ouie.screens.auth.DeviceTokens
import app.ouie.screens.errorbus.ErrorBus
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The base a default build compiles in, and how a server hint takes
 * precedence over it. Run against a default build (no
 * -PSCREENS_COMPILED_API_BASE_URL / -PSUPABASE_URL override).
 */
class CompiledApiBaseTest {

    @get:Rule val tmp = TemporaryFolder()

    private val new = "https://ouie.app/api/screens/v1/".toHttpUrl()
    private val other = "https://screens.example.invalid/api/screens/v1/".toHttpUrl()
    private val probed = mutableListOf<String>()

    private fun file() = File(tmp.root, "signage/api_base_url")

    private fun adopter(store: ApiBaseStore) = ApiBaseAdopter(
        store = store,
        probe = { base, _ -> probed += base.toString(); null },
        tokens = RecordingTokenSource(DeviceTokens("access-old", "refresh-old", "screen-1", 3600)),
        errorBus = ErrorBus(),
    )

    @Test
    fun `a default build talks to ouie's screens API, in the form the server advertises`() {
        assertEquals(new, ApiClient.compiledBaseUrl())
        // NEW's api_base_url hint is this same value, so it is never a move.
        assertEquals(new, ApiBaseUrl.parseHint(new.toString()))
    }

    @Test
    fun `a validated hint overrides the compiled base, across restarts, until the server unsets it`() = runBlocking {
        val store = ApiBaseStore(file(), ApiClient.compiledBaseUrl())
        assertEquals(new, store.current())

        assertEquals(ApiBaseAdopter.Outcome.Switched(other), adopter(store).reconcile(other.toString()))
        assertEquals(other, ApiBaseStore(file(), ApiClient.compiledBaseUrl()).current())

        val restarted = ApiBaseStore(file(), ApiClient.compiledBaseUrl())
        assertEquals(ApiBaseAdopter.Outcome.Switched(new), adopter(restarted).reconcile(null))
        assertEquals(new, restarted.current())
        assertEquals(listOf(other.toString(), new.toString()), probed)
    }

    @Test
    fun `NEW advertising itself, or nothing, keeps the screen on the compiled base without probing`() = runBlocking {
        val store = ApiBaseStore(file(), ApiClient.compiledBaseUrl())
        assertEquals(ApiBaseAdopter.Outcome.Unchanged, adopter(store).reconcile(new.toString()))
        assertEquals(ApiBaseAdopter.Outcome.Unchanged, adopter(store).reconcile(null))
        assertEquals(new, store.current())
        assertTrue(probed.isEmpty())
        assertTrue(!file().exists())
    }
}
