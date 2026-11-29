package io.github.welel.fintracker.data.update

import java.io.IOException
import java.io.InputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

private const val REPOSITORY = "welel/fin-tracker"
private const val APK_NAME = "fin-tracker.apk"
private const val METADATA_NAME = "fin-tracker-update.json"
private const val MAX_JSON_BYTES = 256 * 1024
private const val MAX_APK_BYTES = 250L * 1024 * 1024
private val stableTag = Regex("""v[0-9]+\.[0-9]+\.[0-9]+""")
private val sha256Pattern = Regex("[a-f0-9]{64}")

internal data class ReleaseAsset(val url: URI, val size: Long)

internal data class UpdateRelease(
    val versionCode: Long,
    val versionName: String,
    val apk: ReleaseAsset,
    val apkSha256: String,
)

internal class GitHubUpdateSource {
    fun latestUpdate(installedVersion: Long): UpdateRelease? {
        val release =
            readJson(
                URI("https://api.github.com/repos/$REPOSITORY/releases/latest"),
                allowMissing = true,
            ) ?: return null
        return selectUpdate(release, installedVersion) { readJson(it) }
    }

    fun <T> readApk(asset: ReleaseAsset, read: (InputStream) -> T): T =
        checkNotNull(request(asset.url, read = read))

    private fun readJson(url: URI, allowMissing: Boolean = false): JSONObject? =
        request(url, allowMissing) { input ->
            val bytes = input.readNBytes(MAX_JSON_BYTES + 1)
            if (bytes.size > MAX_JSON_BYTES) throw IOException("Release JSON exceeded size limit")
            JSONObject(bytes.toString(Charsets.UTF_8))
        }

    private fun <T> request(url: URI, allowMissing: Boolean = false, read: (InputStream) -> T): T? {
        var current = url
        repeat(5) {
            if (current.scheme != "https" || current.host == null || current.userInfo != null) {
                throw IOException("Invalid HTTPS release URL")
            }
            val connection = current.toURL().openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("User-Agent", "fin-tracker-android")
                if (current.host == "api.github.com") {
                    connection.setRequestProperty("Accept", "application/vnd.github+json")
                }
                when (val status = connection.responseCode) {
                    200 -> return connection.inputStream.use(read)
                    301,
                    302,
                    303,
                    307,
                    308 -> {
                        val location =
                            connection.getHeaderField("Location")
                                ?: throw IOException("Missing release redirect location")
                        current = current.resolve(location)
                    }
                    404 ->
                        if (allowMissing) return null
                        else throw IOException("Release asset missing")
                    else -> throw IOException("GitHub release request returned HTTP $status")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many release redirects")
    }
}

internal fun selectUpdate(
    release: JSONObject,
    installedVersion: Long,
    readMetadata: (URI) -> JSONObject?,
): UpdateRelease? {
    val tag = release.getString("tag_name")
    if (
        release.getBoolean("draft") || release.getBoolean("prerelease") || !stableTag.matches(tag)
    ) {
        return null
    }
    val apk = findAsset(release, tag, APK_NAME, MAX_APK_BYTES) ?: return null
    val metadata = findAsset(release, tag, METADATA_NAME, MAX_JSON_BYTES.toLong()) ?: return null
    val version = readMetadata(metadata.url) ?: return null
    return parseUpdateMetadata(version, tag, apk, installedVersion)
}

private fun findAsset(
    release: JSONObject,
    tag: String,
    name: String,
    maxSize: Long,
): ReleaseAsset? {
    val assets = release.getJSONArray("assets")
    for (index in 0 until assets.length()) {
        val asset = assets.getJSONObject(index)
        if (asset.optString("name") == name && asset.optString("state") == "uploaded") {
            val expectedUrl = "https://github.com/$REPOSITORY/releases/download/$tag/$name"
            val size = asset.optLong("size")
            if (asset.optString("browser_download_url") == expectedUrl && size in 1..maxSize) {
                return ReleaseAsset(URI(expectedUrl), size)
            }
        }
    }
    return null
}

private fun parseUpdateMetadata(
    metadata: JSONObject,
    tag: String,
    apk: ReleaseAsset,
    installedVersion: Long,
): UpdateRelease? {
    val versionCode = metadata.optLong("versionCode")
    val versionName = metadata.optString("versionName")
    val digest = metadata.optString("apkSha256")
    if (
        versionCode <= installedVersion ||
            versionCode > 2_100_000_000L ||
            "v$versionName" != tag ||
            !sha256Pattern.matches(digest)
    ) {
        return null
    }
    return UpdateRelease(versionCode, versionName, apk, digest)
}
