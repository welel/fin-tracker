package io.github.welel.fintracker.feature.update

import android.app.Application
import android.content.Context
import android.util.Log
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

    data class Available(val release: UpdateRelease) : UpdateState

    data class Downloading(val progress: Float) : UpdateState

    data class DownloadFailed(val release: UpdateRelease) : UpdateState

    data class Ready(val apk: File) : UpdateState

    data class AwaitingPermission(val apk: File) : UpdateState

    data class Installing(val apk: File) : UpdateState

    data object InstallFailed : UpdateState
}

internal class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val source = GitHubUpdateSource()
    private val apkStore = UpdateApk(application)
    private val preferences =
        application.getSharedPreferences("release_updates", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = mutableState.asStateFlow()

    fun check() {
        if (mutableState.value != UpdateState.Idle) return
        val now = System.currentTimeMillis()
        val lastCheck = preferences.getLong("last_check", 0)
        if (now - lastCheck in 0 until UPDATE_CHECK_INTERVAL_MS) return
        preferences.edit().putLong("last_check", now).apply()
        viewModelScope.launch {
            try {
                val release =
                    withContext(Dispatchers.IO) { source.latestUpdate(apkStore.installedVersion) }
                if (release != null && !isDeferred(release, now)) {
                    mutableState.value = UpdateState.Available(release)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("ReleaseUpdates", "Release check failed", error)
            }
        }
    }

    private fun isDeferred(release: UpdateRelease, now: Long): Boolean {
        val deferredAt = preferences.getLong("deferred_at", 0)
        return preferences.getLong("deferred_version", 0) == release.versionCode &&
            now - deferredAt in 0 until LATER_INTERVAL_MS
    }

    fun later(release: UpdateRelease) {
        preferences
            .edit()
            .putLong("deferred_version", release.versionCode)
            .putLong("deferred_at", System.currentTimeMillis())
            .apply()
        mutableState.value = UpdateState.Idle
    }

    fun download(release: UpdateRelease) {
        val current = mutableState.value
        if (current !is UpdateState.Available && current !is UpdateState.DownloadFailed) return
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
        mutableState.value = UpdateState.Idle
    }
}
