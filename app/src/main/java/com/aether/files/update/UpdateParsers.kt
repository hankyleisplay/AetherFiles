package com.aether.files.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.FileInputStream
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null
) : Comparable<SemanticVersion> {
    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        return when {
            preRelease == null && other.preRelease == null -> 0
            preRelease == null -> 1
            other.preRelease == null -> -1
            else -> preRelease.compareTo(other.preRelease)
        }
    }
}

object AppVersionComparator {
    private val VERSION_REGEX = Regex("^[vV]?(\\d+)\\.(\\d+)\\.(\\d+)(?:-([0-9A-Za-z.-]+))?$")

    fun parse(raw: String): SemanticVersion? {
        val match = VERSION_REGEX.matchEntire(raw.trim()) ?: return null
        return SemanticVersion(
            major = match.groupValues[1].toIntOrNull() ?: return null,
            minor = match.groupValues[2].toIntOrNull() ?: return null,
            patch = match.groupValues[3].toIntOrNull() ?: return null,
            preRelease = match.groupValues[4].takeIf { it.isNotBlank() }
        )
    }

    fun isNewer(remoteTag: String, currentVersion: String): Boolean {
        val remote = parse(remoteTag) ?: return false
        val current = parse(currentVersion) ?: return false
        return remote > current
    }
}

object UpdateUrlPolicy {
    private const val ALLOWED_API_HOST = "api.github.com"
    private val ALLOWED_DOWNLOAD_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    fun isAllowedApiUrl(rawUrl: String): Boolean {
        val host = parseHttpsHost(rawUrl) ?: return false
        return host == ALLOWED_API_HOST
    }

    fun isAllowedDownloadUrl(rawUrl: String): Boolean {
        val host = parseHttpsHost(rawUrl) ?: return false
        return host in ALLOWED_DOWNLOAD_HOSTS
    }

    private fun parseHttpsHost(rawUrl: String): String? {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        return uri.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
    }
}

object GitHubReleaseParser {
    private val jsonParser = Json { ignoreUnknownKeys = true }

    fun parseLatestRelease(json: String): ReleaseInfo? {
        val root = runCatching { jsonParser.parseToJsonElement(json) as? JsonObject }.getOrNull()
            ?: return null

        val isDraft = root.booleanField("draft") ?: false
        val isPreRelease = root.booleanField("prerelease") ?: false
        if (isDraft || isPreRelease) return null

        val tagName = root.stringField("tag_name")?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val title = root.stringField("name")?.trim()?.takeIf { it.isNotBlank() } ?: tagName
        val body = root.stringField("body").orEmpty()
        val htmlUrl = root.stringField("html_url").orEmpty()
        val assets = root["assets"] as? JsonArray ?: return null

        var apkName: String? = null
        var apkUrl: String? = null
        var apkSize = 0L
        var sumsUrl: String? = null

        for (element in assets) {
            val asset = element as? JsonObject ?: continue
            val name = asset.stringField("name")?.trim() ?: continue
            val downloadUrl = asset.stringField("browser_download_url")?.trim() ?: continue
            if (!UpdateUrlPolicy.isAllowedDownloadUrl(downloadUrl)) continue
            val size = asset.longField("size") ?: 0L

            when {
                name.equals("SHA256SUMS.txt", ignoreCase = true) -> {
                    sumsUrl = downloadUrl
                }
                name.endsWith(".apk", ignoreCase = true) -> {
                    val isPreferred = name.startsWith("AetherFiles-", ignoreCase = true)
                    if (apkName == null || isPreferred) {
                        apkName = name
                        apkUrl = downloadUrl
                        apkSize = size
                    }
                }
            }
        }

        if (apkName == null || apkUrl == null) return null

        val versionName = tagName.removePrefix("v").removePrefix("V")
        return ReleaseInfo(
            tagName = tagName,
            versionName = versionName,
            title = title,
            releaseNotes = body.trim(),
            releaseNotesSummary = summarizeReleaseNotes(body),
            htmlUrl = htmlUrl,
            apkAssetName = apkName,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = apkSize,
            checksumsDownloadUrl = sumsUrl
        )
    }

    fun summarizeReleaseNotes(body: String, maxChars: Int = 600): String {
        val compact = body
            .replace("\r\n", "\n")
            .lineSequence()
            .map { it.trimEnd() }
            .fold(mutableListOf<String>()) { acc, line ->
                if (line.isBlank()) {
                    if (acc.isNotEmpty() && acc.last().isNotBlank()) acc.add("")
                } else {
                    acc.add(line)
                }
                acc
            }
            .joinToString("\n")
            .trim()
        return if (compact.length > maxChars) {
            compact.take(maxChars - 1).trimEnd() + "…"
        } else {
            compact
        }
    }

    private fun JsonObject.stringField(key: String): String? =
        runCatching { this[key]?.jsonPrimitive?.takeIf { it.isString }?.contentOrNull }.getOrNull()

    private fun JsonObject.booleanField(key: String): Boolean? =
        runCatching { this[key]?.jsonPrimitive?.booleanOrNull }.getOrNull()

    private fun JsonObject.longField(key: String): Long? =
        runCatching { this[key]?.jsonPrimitive?.longOrNull }.getOrNull()
}

object Sha256SumsParser {
    private val LINE_REGEX = Regex("^([0-9a-fA-F]{64})\\s+\\*?(.+)$")

    fun parseAll(content: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        content.lineSequence().forEach { original ->
            val line = original.trim()
            if (line.isEmpty()) return@forEach
            val match = LINE_REGEX.matchEntire(line) ?: return@forEach
            val digest = match.groupValues[1].lowercase(Locale.ROOT)
            val fileName = match.groupValues[2].trim().removePrefix("./")
            map[fileName] = digest
        }
        return map
    }

    fun findDigestForAsset(content: String, assetFileName: String): String? {
        val cleanName = assetFileName.trim().removePrefix("./")
        return parseAll(content)[cleanName]
    }
}

data class ApkMetadata(
    val packageName: String,
    val versionCode: Long,
    val signingCertSha256s: List<String>
)

sealed interface ApkVerificationResult {
    data class Valid(val sha256: String, val certSha256: String) : ApkVerificationResult
    data class Invalid(val reason: String) : ApkVerificationResult
}

object AppUpdateVerifier {
    private val HEX_64_REGEX = Regex("^[0-9a-f]{64}$")

    fun verifySha256(computedHex: String, expectedHex: String): Boolean {
        val c = computedHex.trim().lowercase(Locale.ROOT)
        val e = expectedHex.trim().lowercase(Locale.ROOT)
        if (!HEX_64_REGEX.matches(c) || !HEX_64_REGEX.matches(e)) return false
        return MessageDigest.isEqual(c.toByteArray(Charsets.US_ASCII), e.toByteArray(Charsets.US_ASCII))
    }

    fun verifySigningCertificates(
        apkCertSha256s: List<String>,
        currentAppCertSha256s: List<String>
    ): Boolean {
        if (apkCertSha256s.isEmpty() || currentAppCertSha256s.isEmpty()) return false
        val normalizedApk = apkCertSha256s.map { it.trim().lowercase(Locale.ROOT) }
        val normalizedCurrent = currentAppCertSha256s.map { it.trim().lowercase(Locale.ROOT) }
        if (normalizedApk.any { !HEX_64_REGEX.matches(it) } ||
            normalizedCurrent.any { !HEX_64_REGEX.matches(it) }
        ) {
            return false
        }
        return normalizedApk.toSet() == normalizedCurrent.toSet()
    }

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { stream ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHexLower()
    }

    /**
     * Pure 4-point APK verification core:
     * 1. SHA-256 digest matches SHA256SUMS.txt
     * 2. Package name matches installed app
     * 3. versionCode is strictly greater than currentVersionCode (blocks downgrade/same version)
     * 4. Signing certificate SHA-256 set matches installed app
     *
     * Deletes [apkFile] on every failure.
     */
    fun verifyApkMetadata(
        apkFile: File,
        expectedSha256: String,
        expectedPackageName: String,
        currentVersionCode: Long,
        currentSigningCertSha256s: List<String>,
        archiveInspector: (File) -> ApkMetadata?
    ): ApkVerificationResult {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            return ApkVerificationResult.Invalid("下載的 APK 檔案不存在或為空，已中止安裝")
        }

        val computedSha256 = runCatching { computeFileSha256(apkFile) }.getOrElse { e ->
            apkFile.delete()
            return ApkVerificationResult.Invalid("無法計算 APK SHA-256：${e.message ?: "讀取錯誤"}")
        }
        if (!verifySha256(computedSha256, expectedSha256)) {
            apkFile.delete()
            return ApkVerificationResult.Invalid("APK SHA-256 校驗不符，已中止安裝並刪除檔案")
        }

        if (currentSigningCertSha256s.isEmpty()) {
            apkFile.delete()
            return ApkVerificationResult.Invalid("無法取得目前應用程式的簽章憑證，已中止安裝並刪除檔案")
        }

        val meta = runCatching { archiveInspector(apkFile) }.getOrNull()
        if (meta == null) {
            apkFile.delete()
            return ApkVerificationResult.Invalid("無法解析下載的 APK 封裝資訊，已中止安裝並刪除檔案")
        }

        if (meta.packageName != expectedPackageName) {
            apkFile.delete()
            return ApkVerificationResult.Invalid("APK 套件名稱不符（${meta.packageName}），已中止安裝並刪除檔案")
        }

        if (meta.versionCode <= currentVersionCode) {
            apkFile.delete()
            return ApkVerificationResult.Invalid(
                "APK 版本代碼（${meta.versionCode}）未高於目前版本（$currentVersionCode），已中止安裝並刪除檔案"
            )
        }

        if (!verifySigningCertificates(meta.signingCertSha256s, currentSigningCertSha256s)) {
            apkFile.delete()
            return ApkVerificationResult.Invalid("APK 簽章憑證指紋與目前應用程式不符，已中止安裝並刪除檔案")
        }

        return ApkVerificationResult.Valid(
            sha256 = computedSha256,
            certSha256 = meta.signingCertSha256s.first().lowercase(Locale.ROOT)
        )
    }

    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        expectedSha256: String,
        currentVersionCode: Long
    ): ApkVerificationResult {
        val currentCerts = readInstalledSigningCertSha256s(context)
        return verifyApkMetadata(
            apkFile = apkFile,
            expectedSha256 = expectedSha256,
            expectedPackageName = context.packageName,
            currentVersionCode = currentVersionCode,
            currentSigningCertSha256s = currentCerts,
            archiveInspector = { file -> readArchiveMetadata(context, file) }
        )
    }

    fun readInstalledSigningCertSha256s(context: Context): List<String> {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
            }
        }.getOrNull() ?: return emptyList()

        return extractSigningCertSha256s(pkgInfo.signingInfo)
    }

    private fun readArchiveMetadata(context: Context, apkFile: File): ApkMetadata? {
        val pm = context.packageManager
        val archiveInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
            }
        }.getOrNull() ?: return null

        val pkgName = archiveInfo.packageName ?: return null
        val certs = extractSigningCertSha256s(archiveInfo.signingInfo)
        return ApkMetadata(
            packageName = pkgName,
            versionCode = archiveInfo.longVersionCode,
            signingCertSha256s = certs
        )
    }

    private fun extractSigningCertSha256s(signingInfo: android.content.pm.SigningInfo?): List<String> {
        val certBytes = when {
            signingInfo == null -> emptyList()
            signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners.map { it.toByteArray() }
            else -> signingInfo.signingCertificateHistory?.map { it.toByteArray() }.orEmpty()
        }
        return certBytes.map { bytes ->
            MessageDigest.getInstance("SHA-256").digest(bytes).toHexLower()
        }
    }

    private fun ByteArray.toHexLower(): String {
        val chars = "0123456789abcdef"
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = chars[v ushr 4]
            out[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(out)
    }
}
