package io.github.nikolaevichsmor.avel.update

data class UpdateAsset(
    val name: String,
    val url: String,
    val sha256: String,
    val size: Long,
)

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val tag: String,
    val minSdk: Int,
    val notes: String,
    val asset: UpdateAsset,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Checking(val manual: Boolean) : UpdateState
    data class UpToDate(val checkedAtEpochSec: Long) : UpdateState
    data class Available(val info: AppUpdateInfo) : UpdateState
    data class Downloading(
        val info: AppUpdateInfo,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateState
    data class Verifying(val info: AppUpdateInfo) : UpdateState
    data class ReadyToInstall(val info: AppUpdateInfo, val apkPath: String) : UpdateState
    data class Error(val message: String, val manual: Boolean) : UpdateState
}
