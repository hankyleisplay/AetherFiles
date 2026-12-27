package com.aether.files.apk

import android.graphics.Bitmap
import java.io.File

data class ApkPermissionInfo(
    val name: String,
    val isDangerous: Boolean,
    val descriptionZh: String? = null
)

data class ApkCertificateInfo(
    val subject: String,
    val issuer: String,
    val sha256: String,
    val validFromMillis: Long,
    val validUntilMillis: Long
)

data class ApkEntryItem(
    val name: String,
    val sizeBytes: Long,
    val compressedSizeBytes: Long,
    val isDirectory: Boolean
)

data class SplitPackageEntry(
    val entryName: String,
    val sizeBytes: Long,
    val isBase: Boolean,
    val isObb: Boolean,
    val obbPackageDir: String? = null,
    val recommended: Boolean = true,
    val categoryTag: String = "split"
)

enum class VersionCompareState(val labelZh: String) {
    FRESH_INSTALL("全新安裝"),
    UPGRADE("可升級"),
    SAME_VERSION("相同版本（重新安裝）"),
    DOWNGRADE("警告：降版安裝")
}

data class ApkInspectionResult(
    val sourceFile: File,
    val isSplitContainer: Boolean,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val fileSizeBytes: Long,
    val iconBitmap: Bitmap? = null,
    val permissions: List<ApkPermissionInfo> = emptyList(),
    val activities: List<String> = emptyList(),
    val services: List<String> = emptyList(),
    val receivers: List<String> = emptyList(),
    val providers: List<String> = emptyList(),
    val certificates: List<ApkCertificateInfo> = emptyList(),
    val internalEntries: List<ApkEntryItem> = emptyList(),
    val splitEntries: List<SplitPackageEntry> = emptyList(),
    val installedVersionName: String? = null,
    val installedVersionCode: Long? = null,
    val versionCompareState: VersionCompareState = VersionCompareState.FRESH_INSTALL
)

enum class BatchInstallStatus(val labelZh: String) {
    PENDING("等待中"),
    INSTALLING("安裝中"),
    SUCCESS("安裝成功"),
    FAILED("安裝失敗"),
    CANCELLED("已取消")
}

data class BatchApkInstallItem(
    val file: File,
    val displayName: String,
    val packageName: String? = null,
    val status: BatchInstallStatus = BatchInstallStatus.PENDING,
    val message: String? = null
)

sealed interface ApkInstallOutcome {
    data class Success(val packageName: String?, val message: String) : ApkInstallOutcome
    data class Failure(val statusCode: Int, val reasonZh: String, val rawDetail: String? = null) : ApkInstallOutcome
    data object PendingUserAction : ApkInstallOutcome
    data object Cancelled : ApkInstallOutcome
}
