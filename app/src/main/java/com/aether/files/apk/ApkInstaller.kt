package com.aether.files.apk

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import com.aether.files.privileged.PrivilegeMode
import com.aether.files.privileged.PrivilegedFileSystem
import com.aether.files.privileged.PrivilegedShellManager
import com.aether.files.util.FileClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipFile

object ApkInstallErrorMapper {
    fun explain(statusCode: Int, rawMessage: String?): String {
        val raw = rawMessage.orEmpty()
        return when {
            raw.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE", ignoreCase = true) ||
                raw.contains("INSTALL_PARSE_FAILED_INCONSISTENT_CERTIFICATES", ignoreCase = true) ||
                statusCode == PackageInstaller.STATUS_FAILURE_CONFLICT ->
                "簽章衝突或套件衝突：已安裝版本的簽章與此 APK 不同，須先解除安裝舊版才能安裝。"
            raw.contains("INSTALL_FAILED_VERSION_DOWNGRADE", ignoreCase = true) ->
                "版本太舊（禁止降版）：已安裝版本高於此 APK，Android 預設不允許直接降版覆蓋。"
            raw.contains("INSTALL_FAILED_INSUFFICIENT_STORAGE", ignoreCase = true) ||
                statusCode == PackageInstaller.STATUS_FAILURE_STORAGE ->
                "儲存空間不足，請釋放裝置空間後重試。"
            raw.contains("INSTALL_PARSE_FAILED", ignoreCase = true) ||
                statusCode == PackageInstaller.STATUS_FAILURE_INVALID ->
                "APK 解析錯誤：檔案可能損壞、不完整或缺少必要分包。"
            raw.contains("INSTALL_FAILED_NO_MATCHING_ABIS", ignoreCase = true) ->
                "處理器架構（ABI）不相容，此 APK 不支援本裝置 CPU 架構。"
            raw.contains("INSTALL_FAILED_OLDER_SDK", ignoreCase = true) ->
                "系統版本過舊，此 APK 需要較新的 Android 版本。"
            raw.contains("INSTALL_FAILED_USER_RESTRICTED", ignoreCase = true) ||
                statusCode == PackageInstaller.STATUS_FAILURE_BLOCKED ->
                "安裝被系統或裝置管理政策阻擋。"
            statusCode == PackageInstaller.STATUS_FAILURE_ABORTED ->
                "使用者已取消安裝。"
            statusCode == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                "應用程式與本裝置不相容。"
            raw.isNotBlank() -> "安裝失敗：$raw"
            else -> "安裝失敗（錯誤代碼 $statusCode）"
        }
    }
}

class ApkInstaller(
    private val context: Context,
    private val shellManager: PrivilegedShellManager
) {
    fun canRequestPackageInstalls(): Boolean {
        return runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
    }

    fun buildUnknownSourcesSettingsIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildLaunchAppIntent(packageName: String): Intent? {
        return context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun installViaSystemSession(
        sourceFile: File,
        selectedSplitEntries: List<SplitPackageEntry>? = null,
        copyObb: Boolean = true
    ): ApkInstallOutcome = withContext(Dispatchers.IO) {
        if (!canRequestPackageInstalls()) {
            return@withContext ApkInstallOutcome.Failure(
                statusCode = PackageInstaller.STATUS_FAILURE_BLOCKED,
                reasonZh = "尚未授權「安裝未知應用程式」權限，請先前往系統設定開啟。"
            )
        }

        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val sessionId = runCatching { installer.createSession(params) }.getOrElse { e ->
            return@withContext ApkInstallOutcome.Failure(
                statusCode = PackageInstaller.STATUS_FAILURE,
                reasonZh = ApkInstallErrorMapper.explain(PackageInstaller.STATUS_FAILURE, e.message),
                rawDetail = e.message
            )
        }

        return@withContext try {
            installer.openSession(sessionId).use { session ->
                if (FileClassifier.isSplitApkContainer(sourceFile.name)) {
                    ZipFile(sourceFile).use { zip ->
                        val chosen = selectedSplitEntries
                            ?.filter { !it.isObb && it.recommended }
                            .orEmpty()
                        val apkEntries = if (chosen.isNotEmpty()) {
                            chosen.mapNotNull { entry -> zip.getEntry(entry.entryName)?.let { entry to it } }
                        } else {
                            zip.entries().toList()
                                .filter { !it.isDirectory && it.name.lowercase().endsWith(".apk") }
                                .map { SplitPackageEntry(it.name, it.size.coerceAtLeast(0L), false, false) to it }
                        }
                        if (apkEntries.isEmpty()) {
                            throw IllegalStateException("分割 APK 容器中沒有可安裝的分包")
                        }
                        apkEntries.forEachIndexed { idx, (_, zipEntry) ->
                            val streamName = "split_$idx.apk"
                            val len = zipEntry.size.takeIf { it > 0L } ?: -1L
                            session.openWrite(streamName, 0, len).use { out ->
                                zip.getInputStream(zipEntry).use { input ->
                                    input.copyTo(out, 64 * 1024)
                                }
                                session.fsync(out)
                            }
                        }
                        if (copyObb) {
                            copyObbEntriesFromContainer(zip, selectedSplitEntries.orEmpty())
                        }
                    }
                } else {
                    session.openWrite("base.apk", 0, sourceFile.length()).use { out ->
                        FileInputStream(sourceFile).use { input ->
                            input.copyTo(out, 64 * 1024)
                        }
                        session.fsync(out)
                    }
                }

                val callbackIntent = Intent(context, ApkInstallResultReceiver::class.java).apply {
                    action = ApkInstallResultReceiver.ACTION_INSTALL_RESULT
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
                session.commit(pendingIntent.intentSender)
            }

            // Wait for terminal status (ignoring intermediate PENDING_USER_ACTION)
            val result = withTimeoutOrNull(180_000L) {
                ApkInstallResultReceiver.events
                    .filter { it.sessionId == sessionId && it.status != PackageInstaller.STATUS_PENDING_USER_ACTION }
                    .first()
            } ?: return@withContext ApkInstallOutcome.PendingUserAction

            when (result.status) {
                PackageInstaller.STATUS_SUCCESS -> ApkInstallOutcome.Success(
                    packageName = result.packageName,
                    message = "安裝成功"
                )
                PackageInstaller.STATUS_FAILURE_ABORTED -> ApkInstallOutcome.Cancelled
                else -> ApkInstallOutcome.Failure(
                    statusCode = result.status,
                    reasonZh = ApkInstallErrorMapper.explain(result.status, result.statusMessage),
                    rawDetail = result.statusMessage
                )
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            ApkInstallOutcome.Failure(
                statusCode = PackageInstaller.STATUS_FAILURE,
                reasonZh = ApkInstallErrorMapper.explain(PackageInstaller.STATUS_FAILURE, e.message),
                rawDetail = e.message
            )
        }
    }

    suspend fun installViaPrivilegedShell(
        sourceFile: File,
        mode: PrivilegeMode,
        allowDowngrade: Boolean = false,
        selectedSplitEntries: List<SplitPackageEntry>? = null
    ): ApkInstallOutcome = withContext(Dispatchers.IO) {
        if (mode == PrivilegeMode.NORMAL) {
            return@withContext installViaSystemSession(sourceFile, selectedSplitEntries)
        }
        val downgradeFlag = if (allowDowngrade) "-d " else ""
        val stageBase = context.externalCacheDir ?: context.cacheDir

        if (!FileClassifier.isSplitApkContainer(sourceFile.name)) {
            val tempDir = File(stageBase, "apk_install_${System.currentTimeMillis()}").apply { mkdirs() }
            return@withContext try {
                val staged = File(tempDir, "base.apk")
                sourceFile.copyTo(staged, overwrite = true)
                val qPath = PrivilegedFileSystem.shellQuote(staged.absolutePath)
                val res = shellManager.exec(
                    "pm install -r ${downgradeFlag}-S ${staged.length()} < $qPath",
                    "/",
                    mode
                )
                if (res.isSuccess && res.stdout.contains("Success", ignoreCase = true)) {
                    ApkInstallOutcome.Success(null, "已透過 ${mode.badgeZh} 完成安裝")
                } else {
                    ApkInstallOutcome.Failure(
                        statusCode = res.exitCode,
                        reasonZh = ApkInstallErrorMapper.explain(res.exitCode, res.combinedError),
                        rawDetail = res.combinedError
                    )
                }
            } finally {
                runCatching { tempDir.deleteRecursively() }
            }
        }

        // Split APK container install via pm install-create / write / commit
        val tempDir = File(stageBase, "split_install_${System.currentTimeMillis()}").apply { mkdirs() }
        return@withContext try {
            val extractedApks = mutableListOf<File>()
            ZipFile(sourceFile).use { zip ->
                val chosen = selectedSplitEntries?.filter { !it.isObb && it.recommended }.orEmpty()
                val targets = if (chosen.isNotEmpty()) {
                    chosen.mapNotNull { zip.getEntry(it.entryName) }
                } else {
                    zip.entries().toList().filter { !it.isDirectory && it.name.lowercase().endsWith(".apk") }
                }
                targets.forEachIndexed { idx, entry ->
                    val out = File(tempDir, "split_$idx.apk")
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(out).use { fos -> input.copyTo(fos) }
                    }
                    extractedApks.add(out)
                }
                copyObbEntriesFromContainer(zip, selectedSplitEntries.orEmpty())
            }

            if (extractedApks.isEmpty()) {
                return@withContext ApkInstallOutcome.Failure(-1, "分割容器內找不到可安裝的 APK")
            }
            val totalSize = extractedApks.sumOf { it.length() }
            val createRes = shellManager.exec("pm install-create -r ${downgradeFlag}-S $totalSize", "/", mode)
            val sessionMatch = Regex("\\[(\\d+)]").find(createRes.stdout)
                ?: return@withContext ApkInstallOutcome.Failure(
                    createRes.exitCode,
                    ApkInstallErrorMapper.explain(createRes.exitCode, createRes.combinedError),
                    createRes.combinedError
                )
            val sid = sessionMatch.groupValues[1]

            extractedApks.forEachIndexed { idx, apk ->
                val qApk = PrivilegedFileSystem.shellQuote(apk.absolutePath)
                val writeRes = shellManager.exec(
                    "pm install-write -S ${apk.length()} $sid split_$idx.apk - < $qApk",
                    "/",
                    mode
                )
                if (!writeRes.isSuccess) {
                    shellManager.exec("pm install-abandon $sid", "/", mode)
                    return@withContext ApkInstallOutcome.Failure(
                        writeRes.exitCode,
                        ApkInstallErrorMapper.explain(writeRes.exitCode, writeRes.combinedError),
                        writeRes.combinedError
                    )
                }
            }

            val commitRes = shellManager.exec("pm install-commit $sid", "/", mode)
            if (commitRes.isSuccess && commitRes.stdout.contains("Success", ignoreCase = true)) {
                ApkInstallOutcome.Success(null, "已透過 ${mode.badgeZh} 完成分割 APK 安裝")
            } else {
                ApkInstallOutcome.Failure(
                    commitRes.exitCode,
                    ApkInstallErrorMapper.explain(commitRes.exitCode, commitRes.combinedError),
                    commitRes.combinedError
                )
            }
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
    }

    private fun copyObbEntriesFromContainer(zip: ZipFile, entries: List<SplitPackageEntry>) {
        val obbEntries = entries.filter { it.isObb && it.recommended && !it.obbPackageDir.isNullOrBlank() }
        if (obbEntries.isEmpty()) return
        val obbRoot = File(Environment.getExternalStorageDirectory(), "Android/obb")
        for (item in obbEntries) {
            runCatching {
                val entry = zip.getEntry(item.entryName) ?: return@runCatching
                val targetDir = File(obbRoot, item.obbPackageDir!!)
                if (!targetDir.exists()) targetDir.mkdirs()
                val fileName = item.entryName.substringAfterLast('/')
                val dest = File(targetDir, fileName)
                zip.getInputStream(entry).use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                }
            }
        }
    }
}
