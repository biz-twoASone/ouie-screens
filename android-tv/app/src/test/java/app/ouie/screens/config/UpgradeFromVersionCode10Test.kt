// android-tv/app/src/test/java/app/ouie/screens/config/UpgradeFromVersionCode10Test.kt
package app.ouie.screens.config

import app.ouie.screens.net.ApiBaseStore
import app.ouie.screens.net.ApiClient
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The files a versionCode 10 build (`1.1.0-ouie+6f44af3`, the live TVs)
 * leaves in `filesDir`, read by this build after an in-place update. Pairing
 * (signage_tokens.xml) keeps the same file, keys and encryption, and the media
 * cache layout is unchanged, so these are the only on-disk formats that
 * differ.
 */
class UpgradeFromVersionCode10Test {

    @get:Rule val tmp = TemporaryFolder()

    // AppModule's Json, unchanged since 6f44af3.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    /** A config.json in the shape 6f44af3's ConfigStore.save writes (no api_base_url; nulls omitted). */
    private val v10ConfigJson =
        """{"version":"sha256:5f1c","device":{"id":"bf298dad-0000-4000-8000-000000000001","store_id":"db5ba3b4-0000-4000-8000-000000000002","timezone":"Asia/Jakarta"},""" +
            """"rules":[{"id":"r1","playlist_id":"p1","days_of_week":[1,2,3,4,5,6,7],"start_time":"10:00:00","end_time":"22:00:00","effective_at":"2026-11-01T00:00:00Z"}],""" +
            """"playlists":[{"id":"p1","name":"Menu","updated_at":"2026-11-01T00:00:00Z","items":[{"media_id":"m1","position":0}]}],""" +
            """"media":[{"id":"m1","kind":"video","size_bytes":1048576,"checksum":"ab12","video_duration_seconds":292.0,"url":"https://r2.example.invalid/m1?X-Amz-Signature=x"}]}"""

    private fun v10FilesDir(): File {
        val filesDir = tmp.newFolder("files")
        val configDir = File(filesDir, "signage/config").apply { mkdirs() }
        File(configDir, "config.json").writeText(v10ConfigJson)
        File(configDir, "config.etag").writeText("\"sha256:5f1c\"")
        return filesDir
    }

    @Test
    fun `the last good config survives the update, so the TV keeps playing what it played`() {
        val filesDir = v10FilesDir()
        val loaded = ConfigStore(File(filesDir, "signage/config"), json).loadConfig()

        assertEquals("sha256:5f1c", loaded?.version)
        assertEquals("bf298dad-0000-4000-8000-000000000001", loaded?.device?.id)
        assertEquals(listOf("m1"), loaded?.playlists?.single()?.items?.map { it.media_id })
        assertEquals(listOf("m1"), loaded?.media?.map { it.id })
        assertNull(loaded?.api_base_url)
    }

    @Test
    fun `the old ETag is dropped once, so the first poll on the new host fetches a full config`() {
        val configDir = File(v10FilesDir(), "signage/config")
        val store = ConfigStore(configDir, json)

        assertNull(store.loadETag())
        assertFalse(File(configDir, "config.etag").exists())
        assertEquals("sha256:5f1c", store.loadConfig()?.version)
    }

    @Test
    fun `with no adopted base on disk the updated TV uses the compiled NEW base`() {
        val filesDir = v10FilesDir()
        val store = ApiBaseStore(File(filesDir, "signage/api_base_url"), ApiClient.compiledBaseUrl())
        assertEquals("https://ouie.app/api/screens/v1/".toHttpUrl(), store.current())
    }
}
