package com.aether.files.update

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val releaseNotes: String,
    val releaseNotesSummary: String,
    val htmlUrl: String,
    val apkAssetName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val checksumsDownloadUrl: String?
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

sealed interface UpdateDownloadProgress {
    data class Downloading(
        val percent: Int?,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateDownloadProgress

    data object Verifying : UpdateDownloadProgress

    data class Verified(
        val apkPath: String,
        val sha256: String,
        val certSha256: String
    ) : UpdateDownloadProgress

    data class Failed(val message: String) : UpdateDownloadProgress
}

sealed interface UpdateStatusFeedback {
    data object Idle : UpdateStatusFeedback
    data class UpToDate(val currentVersion: String) : UpdateStatusFeedback
    data class Available(val tagName: String) : UpdateStatusFeedback
    data class Error(val message: String) : UpdateStatusFeedback
}

data class UpdateUiState(
    val isChecking: Boolean = false,
    val availableRelease: ReleaseInfo? = null,
    val showUpdateDialog: Boolean = false,
    val bannerDismissed: Boolean = false,
    val statusFeedback: UpdateStatusFeedback = UpdateStatusFeedback.Idle,
    val downloadProgress: UpdateDownloadProgress? = null,
    val verifiedApkPath: String? = null,
    val needsInstallPermission: Boolean = false,
    val awaitingInstallPermission: Boolean = false,
    val installErrorMessage: String? = null
)

data class InstallerLaunchResult(
    val success: Boolean,
    val errorMessage: String? = null
)
