package io.github.welel.fintracker.data.update

import android.content.Context
import android.content.pm.PackageManager
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class UpdateApk(private val context: Context) {
    private val packageManager = context.packageManager
    private val packageName = context.packageName
    private val signingFlags =
        PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())

    val installedVersion: Long
        get() = packageManager.getPackageInfo(packageName, signingFlags).longVersionCode

    val directory = File(context.cacheDir, "updates")

    suspend fun download(
        release: UpdateRelease,
        read: ((InputStream) -> Unit) -> Unit,
        onProgress: (Float) -> Unit,
    ): File {
        directory.mkdirs()
        val apk = File.createTempFile("update-", ".apk", directory)
        val digest = MessageDigest.getInstance("SHA-256")
        val coroutineContext = currentCoroutineContext()
        var verified = false
        try {
            read { input ->
                apk.outputStream().buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var bytesRead = 0L
                    var lastPercent = 0
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count == -1) break
                        bytesRead += count
                        if (bytesRead > release.apk.size)
                            throw IOException("APK exceeded expected size")
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        val percent = (100 * bytesRead / release.apk.size).toInt()
                        if (percent > lastPercent) {
                            lastPercent = percent
                            onProgress(percent / 100f)
                        }
                    }
                    if (bytesRead != release.apk.size) throw IOException("Incomplete APK")
                }
            }
            if (digest.digest().toHexString() != release.apkSha256) {
                throw IOException("APK checksum mismatch")
            }
            verify(apk, release.versionCode)
            verified = true
            return apk
        } finally {
            if (!verified) apk.delete()
        }
    }

    fun verify(apk: File, expectedVersion: Long) {
        val installed = packageManager.getPackageInfo(packageName, signingFlags)
        val candidate = packageManager.getPackageArchiveInfo(apk.absolutePath, signingFlags)
        val installedSigners = installed.signingInfo?.apkContentsSigners?.toSet()
        val candidateSigners = candidate?.signingInfo?.apkContentsSigners?.toSet()
        if (
            candidate == null ||
                candidate.packageName != packageName ||
                candidate.longVersionCode != expectedVersion ||
                candidate.longVersionCode <= installed.longVersionCode ||
                installedSigners.isNullOrEmpty() ||
                candidateSigners != installedSigners
        ) {
            throw IOException("APK package, version or signing certificate mismatch")
        }
    }
}
