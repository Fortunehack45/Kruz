package com.kruz.app.update

import android.content.Context
import com.kruz.app.BuildConfig

/**
 * Google Play distribution build implementation.
 * Contains zero self-update downloading or installer code to stay strictly Play-compliant.
 */
object KruzAppUpdater {
    const val isSupported: Boolean = false
    const val distributionLabel: String = "Google Play"
    val currentVersionName: String get() = BuildConfig.VERSION_NAME
    val currentVersionCode: Int get() = BuildConfig.VERSION_CODE

    suspend fun checkForUpdate(context: Context, force: Boolean = false): KruzUpdateState =
        KruzUpdateState.Idle

    suspend fun downloadUpdate(
        context: Context,
        info: KruzAppUpdateInfo,
        onProgress: (Float) -> Unit,
        onBytesProgress: ((Float, Long, Long) -> Unit)? = null,
    ): Result<String> = Result.failure(UnsupportedOperationException("Updates are managed by Google Play"))

    fun getPendingDownloadedUpdate(context: Context): KruzPendingUpdate? = null

    fun setAwaitingInstallPermission(context: Context, awaiting: Boolean) {}

    fun clearPendingUpdate(context: Context) {}

    fun canInstallPackages(context: Context): Boolean = false

    fun openInstallPermissionSettings(context: Context) {}

    fun launchInstaller(context: Context, filePath: String): Boolean = false

    fun openDownloadInBrowser(context: Context, url: String): Boolean = false

    fun dismissVersion(context: Context, versionCode: Int) {}

    fun clearCachedUpdates(context: Context) {}
}
