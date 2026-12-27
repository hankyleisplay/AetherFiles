package com.aether.files.apps

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import com.aether.files.privileged.PrivilegeMode
import com.aether.files.privileged.PrivilegedFileSystem
import com.aether.files.privileged.PrivilegedShellManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val isEnabled: Boolean,
    val isSplitApp: Boolean,
    val sourceDir: String,
    val splitSourceDirs: List<String>,
    val apkSizeBytes: Long,
    val dataSizeBytes: Long?,
    val cacheSizeBytes: Long?,
    val firstInstallTimeMillis: Long,
    val lastUpdateTimeMillis: Long,
    val permissions: List<String>,
    val iconBitmap: Bitmap? = null
) {
    val totalSizeBytes: Long get() = apkSizeBytes + (dataSizeBytes ?: 0L) + (cacheSizeBytes ?: 0L)
}

enum class AppSortField(val labelZh: String) {
    NAME("名稱"),
    SIZE("大小"),
    INSTALL_DATE("安裝日期")
}

class InstalledAppManager(
    private val context: Context,
    private val shellManager: PrivilegedShellManager
) {
    suspend fun loadInstalledApps(includeSystem: Boolean): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS
        val packages = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(flags)
            }
        }.getOrDefault(emptyList())

        val statsManager = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
        val usageAccess = hasUsageStatsAccess()

        packages.mapNotNull { pkg ->
            val appInfo = pkg.applicationInfo ?: return@mapNotNull null
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem != includeSystem) return@mapNotNull null

            val splitDirs = appInfo.splitSourceDirs?.toList().orEmpty()
            val apkSize = computeApkFilesSize(appInfo.sourceDir, splitDirs)
            val (dataSize, cacheSize) = queryDataAndCacheSizes(statsManager, appInfo, usageAccess)
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                .getOrDefault(pkg.packageName)
            val icon = runCatching { pm.getApplicationIcon(appInfo).toBitmapSafe() }.getOrNull()

            InstalledAppInfo(
                packageName = pkg.packageName,
                label = label,
                versionName = pkg.versionName ?: "—",
                versionCode = pkg.longVersionCode,
                isSystemApp = isSystem,
                isEnabled = appInfo.enabled,
                isSplitApp = splitDirs.isNotEmpty(),
                sourceDir = appInfo.sourceDir.orEmpty(),
                splitSourceDirs = splitDirs,
                apkSizeBytes = apkSize,
                dataSizeBytes = dataSize,
                cacheSizeBytes = cacheSize,
                firstInstallTimeMillis = pkg.firstInstallTime,
                lastUpdateTimeMillis = pkg.lastUpdateTime,
                permissions = pkg.requestedPermissions?.toList().orEmpty().sorted(),
                iconBitmap = icon
            )
        }.sortedBy { it.label.lowercase() }
    }

    suspend fun extractApk(app: InstalledAppInfo, destDir: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!destDir.exists()) destDir.mkdirs()
            val safeLabel = app.label.replace(Regex("[/\\\\:*?\"<>|]"), "_").take(40).ifBlank { app.packageName }
            val safeVer = app.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            if (!app.isSplitApp || app.splitSourceDirs.isEmpty()) {
                val outFile = File(destDir, "${safeLabel}_v${safeVer}.apk")
                FileInputStream(File(app.sourceDir)).use { input ->
                    FileOutputStream(outFile).use { out -> input.copyTo(out, 64 * 1024) }
                }
                outFile
            } else {
                val outFile = File(destDir, "${safeLabel}_v${safeVer}.apks")
                ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zos ->
                    val allApks = listOf(app.sourceDir to "base.apk") +
                        app.splitSourceDirs.map { path -> path to File(path).name }
                    for ((path, entryName) in allApks) {
                        val f = File(path)
                        if (!f.exists()) continue
                        zos.putNextEntry(ZipEntry(entryName))
                        FileInputStream(f).use { input -> input.copyTo(zos, 64 * 1024) }
                        zos.closeEntry()
                    }
                }
                outFile
            }
        }
    }

    fun hasUsageStatsAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = runCatching {
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }.getOrDefault(AppOpsManager.MODE_IGNORED)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun buildUsageAccessIntent(): Intent {
        return Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildUninstallIntent(packageName: String): Intent {
        return Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildAppInfoIntent(packageName: String): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    suspend fun setAppEnabled(packageName: String, enabled: Boolean, mode: PrivilegeMode): Result<String> {
        if (mode == PrivilegeMode.NORMAL) {
            return Result.failure(IllegalStateException("停用／啟用系統或其他應用程式需要 Shizuku 或 Root 模式。"))
        }
        val cmd = if (enabled) {
            "pm enable ${PrivilegedFileSystem.shellQuote(packageName)}"
        } else {
            "pm disable-user --user 0 ${PrivilegedFileSystem.shellQuote(packageName)}"
        }
        val res = shellManager.exec(cmd, "/", mode)
        return if (res.isSuccess) {
            Result.success(if (enabled) "已啟用 $packageName" else "已停用 $packageName")
        } else {
            Result.failure(IllegalStateException(res.combinedError))
        }
    }

    suspend fun forceStop(packageName: String, mode: PrivilegeMode): Result<String> {
        if (mode == PrivilegeMode.NORMAL) {
            return Result.failure(IllegalStateException("強制停止需要 Shizuku 或 Root 模式；您也可以前往「App 資訊頁」手動操作。"))
        }
        val res = shellManager.exec("am force-stop ${PrivilegedFileSystem.shellQuote(packageName)}", "/", mode)
        return if (res.isSuccess) Result.success("已強制停止 $packageName")
        else Result.failure(IllegalStateException(res.combinedError))
    }

    suspend fun clearCache(packageName: String, mode: PrivilegeMode): Result<String> {
        if (mode == PrivilegeMode.NORMAL) {
            return Result.failure(IllegalStateException("清除其他 App 快取需要 Root／Shizuku 權限；或前往系統 App 資訊頁清除。"))
        }
        val qPkg = PrivilegedFileSystem.shellQuote(packageName)
        val cmd = if (mode == PrivilegeMode.ROOT) {
            "rm -rf /data/data/$packageName/cache/* /storage/emulated/0/Android/data/$packageName/cache/*"
        } else {
            "pm clear --cache-only $qPkg"
        }
        val res = shellManager.exec(cmd, "/", mode)
        return if (res.isSuccess) Result.success("已嘗試清除快取")
        else Result.failure(IllegalStateException(res.combinedError))
    }

    suspend fun clearData(packageName: String, mode: PrivilegeMode): Result<String> {
        if (mode == PrivilegeMode.NORMAL) {
            return Result.failure(IllegalStateException("清除其他 App 資料需要 Shizuku 或 Root 模式；或前往系統 App 資訊頁清除。"))
        }
        val res = shellManager.exec("pm clear ${PrivilegedFileSystem.shellQuote(packageName)}", "/", mode)
        return if (res.isSuccess) Result.success("已清除 $packageName 的資料")
        else Result.failure(IllegalStateException(res.combinedError))
    }

    private fun computeApkFilesSize(sourceDir: String?, splitDirs: List<String>): Long {
        var total = 0L
        if (!sourceDir.isNullOrBlank()) {
            total += runCatching { File(sourceDir).length() }.getOrDefault(0L)
        }
        splitDirs.forEach { path ->
            total += runCatching { File(path).length() }.getOrDefault(0L)
        }
        return total
    }

    private fun queryDataAndCacheSizes(
        statsManager: StorageStatsManager?,
        appInfo: ApplicationInfo,
        usageAccess: Boolean
    ): Pair<Long?, Long?> {
        // Without usage-access permission, other apps' stats come back as
        // misleading zeros; report unknown instead of pretending 0 B.
        if (statsManager == null) return null to null
        if (!usageAccess && appInfo.packageName != context.packageName) return null to null
        return runCatching {
            val stats = statsManager.queryStatsForPackage(
                appInfo.storageUuid ?: StorageManager.UUID_DEFAULT,
                appInfo.packageName,
                Process.myUserHandle()
            )
            stats.dataBytes to stats.cacheBytes
        }.getOrDefault(null to null)
    }

    private fun Drawable.toBitmapSafe(maxSize: Int = 128): Bitmap? {
        return runCatching {
            if (this is BitmapDrawable && bitmap != null) return bitmap
            val w = intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(maxSize) ?: 96
            val h = intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(maxSize) ?: 96
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            setBounds(0, 0, canvas.width, canvas.height)
            draw(canvas)
            bmp
        }.getOrNull()
    }
}
