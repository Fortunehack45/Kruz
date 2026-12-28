package com.kruz.app.update

data class KruzAppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val downloadUrl: String,
    val sha256: String? = null,
    val releaseNotes: String = "",
    val mandatory: Boolean = false,
    val minVersionCode: Int = 0,
)

sealed interface KruzUpdateState {
    data object Idle : KruzUpdateState
    data object Checking : KruzUpdateState
    data object UpToDate : KruzUpdateState
    data class Available(val info: KruzAppUpdateInfo) : KruzUpdateState
    data class Downloading(val info: KruzAppUpdateInfo, val progress: Float) : KruzUpdateState
    data class ReadyToInstall(val info: KruzAppUpdateInfo, val filePath: String) : KruzUpdateState
    data class NeedsInstallPermission(val info: KruzAppUpdateInfo, val filePath: String) : KruzUpdateState
    data class Error(val info: KruzAppUpdateInfo?, val message: String) : KruzUpdateState
}
