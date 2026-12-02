package io.github.welel.fintracker.feature.update

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.annotation.MainThread
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.data.update.GitHubUpdateSource
import io.github.welel.fintracker.data.update.UpdateApk
import io.github.welel.fintracker.data.update.UpdateRelease
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val UPDATE_CHECK_INTERVAL_MS = Duration.ofHours(6).toMillis()
private val LATER_INTERVAL_MS = Duration.ofHours(24).toMillis()

internal sealed interface UpdateState {
    data object Idle : UpdateState

    data class Checking(val manual: Boolean) : UpdateState

    data object UpToDate : UpdateState

    data object CheckFailed : UpdateState

    data class Available(val release: UpdateRelease, val automatic: Boolean) : UpdateState

    data class Downloading(val progress: Float) : UpdateState

    data class DownloadFailed(val release: UpdateRelease) : UpdateState

    data class Ready(val apk: File) : UpdateState

    data class AwaitingPermission(val apk: File) : UpdateState

    data class Installing(val apk: File) : UpdateState

    data object InstallFailed : UpdateState
}

internal class UpdateViewModel
@JvmOverloads
constructor(
    application: Application,
    private val source: GitHubUpdateSource = GitHubUpdateSource(),
    private val latestUpdate: suspend (Long) -> UpdateRelease? = { version ->
        withContext(Dispatchers.IO) { source.latestUpdate(version) }
    },
) : AndroidViewModel(application) {
    private val apkStore = UpdateApk(application)
    val installedPackage =
        application.packageManager.getPackageInfo(
            application.packageName,
            PackageManager.PackageInfoFlags.of(0),
        )
    private val preferences =
        application.getSharedPreferences("release_updates", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = mutableState.asStateFlow()

    @MainThread fun checkAutomatically() = check(manual = false)

    @MainThread fun checkManually() = check(manual = true)

    private fun check(manual: Boolean) {
        val previous = mutableState.value
        when (previous) {
            is UpdateState.Checking -> {
                if (manual) mutableState.value = UpdateState.Checking(manual = true)
                return
            }
            is UpdateState.Available -> if (previous.automatic) return
            UpdateState.Idle,
            UpdateState.UpToDate,
            UpdateState.CheckFailed -> Unit
            else -> return
        }
        val now = System.currentTimeMillis()
        if (!manual) {
            val lastCheck = preferences.getLong("last_check", 0)
            if (now - lastCheck in 0 until UPDATE_CHECK_INTERVAL_MS) return
            preferences.edit().putLong("last_check", now).apply()
        }
        mutableState.value = UpdateState.Checking(manual)
        viewModelScope.launch {
            try {
                val release = latestUpdate(installedPackage.longVersionCode)
                val requestedManually = (mutableState.value as UpdateState.Checking).manual
                mutableState.value =
                    when {
                        requestedManually && release == null -> UpdateState.UpToDate
                        requestedManually && release != null ->
                            UpdateState.Available(release, automatic = false)
                        release != null && !isDeferred(release, now) ->
                            UpdateState.Available(release, automatic = true)
                        release == null && previous is UpdateState.Available -> UpdateState.UpToDate
                        else -> previous
                    }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("ReleaseUpdates", "Release check failed", error)
                val requestedManually = (mutableState.value as UpdateState.Checking).manual
                mutableState.value = if (requestedManually) UpdateState.CheckFailed else previous
            }
        }
    }

    private fun isDeferred(release: UpdateRelease, now: Long): Boolean {
        val deferredAt = preferences.getLong("deferred_at", 0)
        return preferences.getLong("deferred_version", 0) == release.versionCode &&
            now - deferredAt in 0 until LATER_INTERVAL_MS
    }

    fun later(release: UpdateRelease) {
        if (selectedRelease() != release) return
        preferences
            .edit()
            .putLong("deferred_version", release.versionCode)
            .putLong("deferred_at", System.currentTimeMillis())
            .apply()
        mutableState.value = UpdateState.Idle
    }

    fun download(release: UpdateRelease) {
        if (selectedRelease() != release) return
        mutableState.value = UpdateState.Downloading(0f)
        viewModelScope.launch {
            try {
                val apk =
                    withContext(Dispatchers.IO) {
                        apkStore.directory.listFiles()?.forEach { it.delete() }
                        apkStore.download(release, { source.readApk(release.apk, it) }) { progress
                            ->
                            mutableState.value = UpdateState.Downloading(progress)
                        }
                    }
                mutableState.value = UpdateState.Ready(apk)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("ReleaseUpdates", "APK download or verification failed", error)
                mutableState.value = UpdateState.DownloadFailed(release)
            }
        }
    }

    private fun selectedRelease(): UpdateRelease? =
        when (val current = mutableState.value) {
            is UpdateState.Available -> current.release
            is UpdateState.DownloadFailed -> current.release
            else -> null
        }

    fun awaitingPermission(apk: File) {
        mutableState.value = UpdateState.AwaitingPermission(apk)
    }

    fun permissionReturned(allowed: Boolean) {
        val current = mutableState.value as? UpdateState.AwaitingPermission ?: return
        if (allowed) {
            mutableState.value = UpdateState.Ready(current.apk)
        } else {
            installationFinished(current.apk)
        }
    }

    fun installing(apk: File) {
        mutableState.value = UpdateState.Installing(apk)
    }

    fun installerReturned(failed: Boolean) {
        val current = mutableState.value as? UpdateState.Installing ?: return
        installationFinished(current.apk, failed)
    }

    fun installationFinished(apk: File, failed: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) { apk.delete() }
        mutableState.value = if (failed) UpdateState.InstallFailed else UpdateState.Idle
    }

    fun dismissFailure() {
        if (mutableState.value == UpdateState.InstallFailed) mutableState.value = UpdateState.Idle
    }
}
