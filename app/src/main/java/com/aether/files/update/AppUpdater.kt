package com.aether.files.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.aether.files.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

interface AppUpdater {
    suspend fun checkLatestRelease(currentVersionName: String): UpdateCheckResult
    suspend fun downloadAndVerify(
        release: ReleaseInfo,
        currentVersionCode: Long,
        onProgress: (UpdateDownloadProgress) -> Unit
    ): UpdateDownloadProgress

    fun canRequestPackageInstalls(): Boolean
    fun launchInstaller(apkPath: String): InstallerLaunchResult
    fun openUnknownSourcesSettings(): InstallerLaunchResult
}

class GitHubAppUpdater(
    context: Context,
    private val apkVerifier: (File, String, Long) -> ApkVerificationResult = { file, sha, vc ->
        AppUpdateVerifier.verifyDownloadedApk(context.applicationContext, file, sha, vc)
    }
) : AppUpdater {

    private val appContext = context.applicationContext

    override suspend fun checkLatestRelease(currentVersionName: String): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            try {
                val jsonBytes = fetchBytesWithRedirects(
                    urlString = LATEST_RELEASE_API_URL,
                    acceptHeader = "application/vnd.github+json",
                    maxBytes = MAX_API_BYTES,
                    urlValidator = UpdateUrlPolicy::isAllowedApiUrl
                )
                val body = jsonBytes.toString(Charsets.UTF_8)
                val release = GitHubReleaseParser.parseLatestRelease(body)
                    ?: return@withContext UpdateCheckResult.Failed("無法解析 GitHub Releases 版本資訊")

                if (AppVersionComparator.isNewer(release.tagName, currentVersionName)) {
                    UpdateCheckResult.UpdateAvailable(release)
                } else {
                    UpdateCheckResult.UpToDate(currentVersionName)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                UpdateCheckResult.Failed(friendlyNetworkError(e))
            } catch (e: SecurityException) {
                UpdateCheckResult.Failed("網路存取遭到拒絕：${e.message ?: "請檢查權限設定"}")
            }
        }

    override suspend fun downloadAndVerify(
        release: ReleaseInfo,
        currentVersionCode: Long,
        onProgress: (UpdateDownloadProgress) -> Unit
    ): UpdateDownloadProgress = withContext(Dispatchers.IO) {
        val checksumsUrl = release.checksumsDownloadUrl
            ?: return@withContext UpdateDownloadProgress.Failed("發布版本缺少 SHA256SUMS.txt，已中止下載與安裝")

        val updatesDir = File(appContext.cacheDir, UPDATES_DIR_NAME)
        if (!updatesDir.exists()) {
            updatesDir.mkdirs()
        }
        // Clear stale APKs before downloading a new release
        updatesDir.listFiles()?.forEach { file ->
            runCatching { file.delete() }
        }

        val expectedSha256 = try {
            onProgress(UpdateDownloadProgress.Downloading(percent = null, downloadedBytes = 0L, totalBytes = 0L))
            val sumsContent = fetchBytesWithRedirects(
                urlString = checksumsUrl,
                acceptHeader = "text/plain",
                maxBytes = MAX_CHECKSUMS_BYTES,
                urlValidator = UpdateUrlPolicy::isAllowedDownloadUrl
            ).toString(Charsets.UTF_8)
            Sha256SumsParser.findDigestForAsset(sumsContent, release.apkAssetName)
                ?: return@withContext UpdateDownloadProgress.Failed(
                    "SHA256SUMS.txt 中找不到 ${release.apkAssetName} 校驗值，已中止安裝"
                )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            return@withContext UpdateDownloadProgress.Failed("無法下載校驗檔：${friendlyNetworkError(e)}")
        }

        val targetApk = File(updatesDir, "AetherFiles-${release.versionName}.apk")
        try {
            downloadFileWithRedirects(
                urlString = release.apkDownloadUrl,
                destFile = targetApk,
                expectedSizeHint = release.apkSizeBytes,
                onProgress = onProgress
            )
        } catch (e: CancellationException) {
            targetApk.delete()
            throw e
        } catch (e: IOException) {
            targetApk.delete()
            return@withContext UpdateDownloadProgress.Failed("下載 APK 失敗：${friendlyNetworkError(e)}")
        }

        currentCoroutineContext().ensureActive()
        onProgress(UpdateDownloadProgress.Verifying)
        return@withContext when (val verification = apkVerifier(targetApk, expectedSha256, currentVersionCode)) {
            is ApkVerificationResult.Valid -> UpdateDownloadProgress.Verified(
                apkPath = targetApk.absolutePath,
                sha256 = verification.sha256,
                certSha256 = verification.certSha256
            )
            is ApkVerificationResult.Invalid -> UpdateDownloadProgress.Failed(verification.reason)
        }
    }

    override fun canRequestPackageInstalls(): Boolean {
        return runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
    }

    override fun launchInstaller(apkPath: String): InstallerLaunchResult {
        val apkFile = File(apkPath)
        if (!apkFile.exists()) {
            return InstallerLaunchResult(success = false, errorMessage = "找不到已驗證的 APK 檔案，請重新下載")
        }
        return try {
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            InstallerLaunchResult(success = true)
        } catch (_: ActivityNotFoundException) {
            InstallerLaunchResult(success = false, errorMessage = "找不到系統套件安裝器")
        } catch (e: IllegalArgumentException) {
            InstallerLaunchResult(success = false, errorMessage = e.message ?: "無法建立 APK 安裝 URI")
        } catch (e: SecurityException) {
            InstallerLaunchResult(success = false, errorMessage = e.message ?: "系統拒絕啟動套件安裝器")
        }
    }

    override fun openUnknownSourcesSettings(): InstallerLaunchResult {
        val specificIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            appContext.startActivity(specificIntent)
            InstallerLaunchResult(success = true)
        } catch (_: ActivityNotFoundException) {
            runCatching {
                val fallbackIntent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${appContext.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(fallbackIntent)
                InstallerLaunchResult(success = true)
            }.getOrElse {
                InstallerLaunchResult(success = false, errorMessage = "無法開啟「安裝未知應用程式」設定頁")
            }
        }
    }

    private fun openValidatedConnection(
        urlString: String,
        acceptHeader: String,
        urlValidator: (String) -> Boolean
    ): HttpURLConnection {
        var currentUrl = urlString
        repeat(MAX_REDIRECTS) {
            if (!urlValidator(currentUrl)) {
                throw IOException("已封鎖非官方或非 HTTPS 的網址：$currentUrl")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("User-Agent", "AetherFiles/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in 301..308) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IOException("重新導向缺少 Location 標頭")
                currentUrl = URL(URL(currentUrl), location).toString()
                return@repeat
            }
            if (code !in 200..299) {
                conn.disconnect()
                val hint = when (code) {
                    403, 429 -> "GitHub API 請求受限，請稍後再試（HTTP $code）"
                    404 -> "找不到發布版本資訊（HTTP 404）"
                    in 500..599 -> "GitHub 伺服器暫時異常（HTTP $code）"
                    else -> "HTTP $code"
                }
                throw IOException(hint)
            }
            return conn
        }
        throw IOException("重新導向次數過多")
    }

    private suspend fun fetchBytesWithRedirects(
        urlString: String,
        acceptHeader: String,
        maxBytes: Int,
        urlValidator: (String) -> Boolean
    ): ByteArray {
        val conn = openValidatedConnection(urlString, acceptHeader, urlValidator)
        try {
            val output = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) throw IOException("回應大小超過安全上限")
                    output.write(buffer, 0, read)
                }
            }
            return output.toByteArray()
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun downloadFileWithRedirects(
        urlString: String,
        destFile: File,
        expectedSizeHint: Long,
        onProgress: (UpdateDownloadProgress) -> Unit
    ) {
        val conn = openValidatedConnection(
            urlString = urlString,
            acceptHeader = "application/octet-stream",
            urlValidator = UpdateUrlPolicy::isAllowedDownloadUrl
        )
        try {
            val contentLength = conn.contentLengthLong.takeIf { it > 0L }
                ?: expectedSizeHint.takeIf { it > 0L }
                ?: 0L
            if (contentLength > MAX_APK_BYTES) {
                throw IOException("APK 檔案大小超過安全上限")
            }
            conn.inputStream.use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var lastReportedPercent = -1
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        downloaded += read
                        if (downloaded > MAX_APK_BYTES) {
                            throw IOException("APK 檔案大小超過安全上限")
                        }
                        output.write(buffer, 0, read)
                        val percent = if (contentLength > 0L) {
                            ((downloaded * 100L) / contentLength).toInt().coerceIn(0, 100)
                        } else {
                            null
                        }
                        if (percent == null || percent != lastReportedPercent) {
                            lastReportedPercent = percent ?: -1
                            onProgress(
                                UpdateDownloadProgress.Downloading(
                                    percent = percent,
                                    downloadedBytes = downloaded,
                                    totalBytes = contentLength
                                )
                            )
                        }
                    }
                    output.flush()
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun friendlyNetworkError(e: IOException): String = when (e) {
        is UnknownHostException -> "目前無法連線至 GitHub，請確認網路連線後再試"
        is SocketTimeoutException -> "連線 GitHub 逾時，請稍後再試"
        is SSLException -> "安全連線（HTTPS）驗證失敗，已中止操作"
        else -> e.message ?: "網路連線失敗，請稍後再試"
    }

    companion object {
        const val LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/hankyleisplay/AetherFiles/releases/latest"
        const val UPDATES_DIR_NAME = "apk_updates"
        private const val MAX_REDIRECTS = 5
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 20_000
        private const val MAX_API_BYTES = 512 * 1024
        private const val MAX_CHECKSUMS_BYTES = 16 * 1024
        private const val MAX_APK_BYTES = 150L * 1024L * 1024L
    }
}
