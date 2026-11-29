package io.github.welel.fintracker

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.welel.fintracker.data.update.selectUpdate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReleaseUpdateTest {
    @Test
    fun offersNewerStableReleaseWithBothAssets() {
        val selected =
            selectUpdate(release(), 8) { uri ->
                assertEquals("$downloadBase/fin-tracker-update.json", uri.toString())
                metadata()
            }

        assertEquals(9L, selected?.versionCode)
        assertEquals("0.2.0", selected?.versionName)
        assertEquals("$downloadBase/fin-tracker.apk", selected?.apk?.url.toString())
    }

    @Test
    fun ignoresSameVersionOlderAndInvalidMetadata() {
        assertNull(selectUpdate(release(), 9) { metadata() })
        assertNull(selectUpdate(release(), 10) { metadata() })
        assertNull(selectUpdate(release(), 8) { metadata().put("versionName", "0.3.0") })
        assertNull(selectUpdate(release(), 8) { metadata().put("apkSha256", "invalid") })
    }

    @Test
    fun skipsDraftPrereleaseAndMissingOrUnuploadedApkBeforeReadingMetadata() {
        val rejected =
            listOf(
                release().put("draft", true),
                release().put("prerelease", true),
                release(assetNames = listOf("fin-tracker-update.json")),
                release().also {
                    it.getJSONArray("assets").getJSONObject(0).put("state", "starter")
                },
            )
        rejected.forEach { candidate ->
            assertNull(selectUpdate(candidate, 8) { error("Unexpected metadata request") })
        }
    }

    private fun release(
        assetNames: List<String> = listOf("fin-tracker.apk", "fin-tracker-update.json")
    ) =
        JSONObject()
            .put("tag_name", "v0.2.0")
            .put("draft", false)
            .put("prerelease", false)
            .put(
                "assets",
                JSONArray(
                    assetNames.map { name ->
                        JSONObject()
                            .put("name", name)
                            .put("state", "uploaded")
                            .put("size", 256)
                            .put("browser_download_url", "$downloadBase/$name")
                    }
                ),
            )

    private fun metadata() =
        JSONObject()
            .put("versionCode", 9)
            .put("versionName", "0.2.0")
            .put("apkSha256", "a".repeat(64))

    private val downloadBase = "https://github.com/welel/fin-tracker/releases/download/v0.2.0"
}
