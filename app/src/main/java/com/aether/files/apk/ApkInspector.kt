package com.aether.files.apk

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import com.aether.files.util.FileClassifier
import com.aether.files.util.HashUtils.toHexLower
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.zip.ZipFile

object DangerousPermissionCatalog {
    private val map = mapOf(
        "android.permission.CAMERA" to "相機",
        "android.permission.RECORD_AUDIO" to "麥克風錄音",
        "android.permission.READ_CONTACTS" to "讀取聯絡人",
        "android.permission.WRITE_CONTACTS" to "修改聯絡人",
        "android.permission.GET_ACCOUNTS" to "存取帳戶",
        "android.permission.ACCESS_FINE_LOCATION" to "精確位置",
        "android.permission.ACCESS_COARSE_LOCATION" to "約略位置",
        "android.permission.ACCESS_BACKGROUND_LOCATION" to "背景位置",
        "android.permission.READ_PHONE_STATE" to "讀取通話狀態",
        "android.permission.CALL_PHONE" to "撥打電話",
        "android.permission.READ_CALL_LOG" to "讀取通話紀錄",
        "android.permission.WRITE_CALL_LOG" to "修改通話紀錄",
        "android.permission.SEND_SMS" to "傳送簡訊",
        "android.permission.RECEIVE_SMS" to "接收簡訊",
        "android.permission.READ_SMS" to "讀取簡訊",
        "android.permission.READ_CALENDAR" to "讀取行事曆",
        "android.permission.WRITE_CALENDAR" to "修改行事曆",
        "android.permission.READ_EXTERNAL_STORAGE" to "讀取儲存空間",
        "android.permission.WRITE_EXTERNAL_STORAGE" to "寫入儲存空間",
        "android.permission.MANAGE_EXTERNAL_STORAGE" to "管理所有檔案（高權限）",
        "android.permission.READ_MEDIA_IMAGES" to "讀取圖片",
        "android.permission.READ_MEDIA_VIDEO" to "讀取影片",
        "android.permission.READ_MEDIA_AUDIO" to "讀取音訊",
        "android.permission.POST_NOTIFICATIONS" to "發送通知",
        "android.permission.BODY_SENSORS" to "身體感測器",
        "android.permission.BLUETOOTH_CONNECT" to "連線藍牙裝置",
        "android.permission.BLUETOOTH_SCAN" to "掃描藍牙裝置",
        "android.permission.NEARBY_WIFI_DEVICES" to "附近 Wi-Fi 裝置",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "安裝其他應用程式（高風險）",
        "android.permission.SYSTEM_ALERT_WINDOW" to "顯示於其他應用程式上層（高風險）",
        "android.permission.WRITE_SETTINGS" to "修改系統設定（高風險）",
        "android.permission.QUERY_ALL_PACKAGES" to "查詢所有已安裝應用程式"
    )

    fun isDangerous(permission: String): Boolean = permission in map

    fun descriptionZh(permission: String): String? = map[permission]
}

object SplitApkSelector {
    private val knownAbis = mapOf(
        "arm64_v8a" to "arm64-v8a",
        "armeabi_v7a" to "armeabi-v7a",
        "armeabi" to "armeabi",
        "x86_64" to "x86_64",
        "x86" to "x86"
    )

    private val densityTokens = setOf("ldpi", "mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi", "tvdpi", "nodpi")

    fun classifyAndRecommend(
        entryNamesWithSizes: List<Pair<String, Long>>,
        supportedAbis: Array<String>,
        deviceLanguage: String
    ): List<SplitPackageEntry> {
        val langLower = deviceLanguage.lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
        return entryNamesWithSizes.mapNotNull { (rawName, size) ->
            val lower = rawName.lowercase(Locale.ROOT)
            val fileName = rawName.substringAfterLast('/')
            when {
                lower.endsWith(".obb") -> {
                    val obbMatch = Regex("android/obb/([^/]+)/", RegexOption.IGNORE_CASE).find(rawName)
                    SplitPackageEntry(
                        entryName = rawName,
                        sizeBytes = size,
                        isBase = false,
                        isObb = true,
                        obbPackageDir = obbMatch?.groupValues?.getOrNull(1),
                        recommended = true,
                        categoryTag = "OBB"
                    )
                }
                lower.endsWith(".apk") -> {
                    val baseName = fileName.lowercase(Locale.ROOT)
                    val isBase = baseName == "base.apk" ||
                        baseName == "base-master.apk" ||
                        !baseName.contains("split_config") && !baseName.startsWith("config.") && entryNamesWithSizes.count { it.first.lowercase().endsWith(".apk") } == 1
                    val normalizedToken = baseName
                        .removeSuffix(".apk")
                        .removePrefix("split_config.")
                        .removePrefix("config.")

                    val abiMatch = knownAbis.entries.firstOrNull { (k, _) ->
                        normalizedToken == k || normalizedToken.endsWith(".$k")
                    }
                    val isDensity = normalizedToken in densityTokens
                    val isLikelyLang = normalizedToken.matches(Regex("^[a-z]{2}(-[a-z]{2})?$")) && !isBase

                    val (recommended, tag) = when {
                        isBase -> true to "base"
                        abiMatch != null -> (abiMatch.value in supportedAbis) to "ABI:${abiMatch.value}"
                        isDensity -> true to "DPI:$normalizedToken"
                        isLikelyLang -> (normalizedToken == langLower || normalizedToken == "zh" || normalizedToken == "en") to "LANG:$normalizedToken"
                        else -> true to "split"
                    }

                    SplitPackageEntry(
                        entryName = rawName,
                        sizeBytes = size,
                        isBase = isBase,
                        isObb = false,
                        recommended = recommended,
                        categoryTag = tag
                    )
                }
                else -> null
            }
        }.sortedWith(
            compareByDescending<SplitPackageEntry> { it.isBase }
                .thenBy { it.isObb }
                .thenBy { it.entryName.lowercase() }
        )
    }
}

class ApkInspector(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    fun compareVersions(newVersionCode: Long, installedVersionCode: Long?): VersionCompareState {
        return when {
            installedVersionCode == null -> VersionCompareState.FRESH_INSTALL
            newVersionCode > installedVersionCode -> VersionCompareState.UPGRADE
            newVersionCode == installedVersionCode -> VersionCompareState.SAME_VERSION
            else -> VersionCompareState.DOWNGRADE
        }
    }

    fun inspect(file: File): Result<ApkInspectionResult> = runCatching {
        if (!file.exists() || file.length() == 0L) {
            throw IllegalArgumentException("檔案不存在或大小為 0 位元組")
        }
        if (FileClassifier.isSplitApkContainer(file.name)) {
            inspectSplitContainer(file)
        } else {
            inspectSingleApk(file)
        }
    }

    private fun inspectSingleApk(file: File): ApkInspectionResult {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            PackageManager.GET_SIGNING_CERTIFICATES

        val pkgInfo = getPackageArchiveInfoCompat(pm, file.absolutePath, flags)
            ?: throw IllegalStateException("無法解析 APK 資訊，檔案可能已損壞或不完整")

        val appInfo = pkgInfo.applicationInfo
        if (appInfo != null) {
            appInfo.sourceDir = file.absolutePath
            appInfo.publicSourceDir = file.absolutePath
        }

        val appName = appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
            ?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
        val iconBitmap = appInfo?.let { runCatching { pm.getApplicationIcon(it).toBitmapSafe() }.getOrNull() }
        val packageName = pkgInfo.packageName ?: throw IllegalStateException("APK 缺少套件名稱")
        val versionName = pkgInfo.versionName ?: "—"
        val versionCode = pkgInfo.longVersionCode
        val minSdk = appInfo?.minSdkVersion ?: 0
        val targetSdk = appInfo?.targetSdkVersion ?: 0

        val permissions = pkgInfo.requestedPermissions.orEmpty().distinct().sorted().map { perm ->
            ApkPermissionInfo(
                name = perm,
                isDangerous = DangerousPermissionCatalog.isDangerous(perm),
                descriptionZh = DangerousPermissionCatalog.descriptionZh(perm)
            )
        }.sortedByDescending { it.isDangerous }

        val certificates = parseCertificates(pkgInfo)
        val internalEntries = readZipEntries(file)
        val installed = getInstalledPackageInfo(pm, packageName)

        return ApkInspectionResult(
            sourceFile = file,
            isSplitContainer = false,
            appName = appName,
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            fileSizeBytes = file.length(),
            iconBitmap = iconBitmap,
            permissions = permissions,
            activities = pkgInfo.activities.orEmpty().map { it.name }.sorted(),
            services = pkgInfo.services.orEmpty().map { it.name }.sorted(),
            receivers = pkgInfo.receivers.orEmpty().map { it.name }.sorted(),
            providers = pkgInfo.providers.orEmpty().map { it.name }.sorted(),
            certificates = certificates,
            internalEntries = internalEntries,
            installedVersionName = installed?.versionName,
            installedVersionCode = installed?.longVersionCode,
            versionCompareState = compareVersions(versionCode, installed?.longVersionCode)
        )
    }

    private fun inspectSplitContainer(file: File): ApkInspectionResult {
        val entries = mutableListOf<ApkEntryItem>()
        val zipEntriesRaw = mutableListOf<Pair<String, Long>>()
        var manifestJsonName: String? = null
        var manifestJsonVersion: String? = null
        var manifestJsonPkg: String? = null
        var manifestJsonCode: Long? = null

        ZipFile(file).use { zip ->
            val enum = zip.entries()
            while (enum.hasMoreElements()) {
                val entry = enum.nextElement()
                val size = entry.size.coerceAtLeast(0L)
                entries.add(
                    ApkEntryItem(
                        name = entry.name,
                        sizeBytes = size,
                        compressedSizeBytes = entry.compressedSize.coerceAtLeast(0L),
                        isDirectory = entry.isDirectory
                    )
                )
                if (!entry.isDirectory) {
                    zipEntriesRaw.add(entry.name to size)
                    val lowerName = entry.name.substringAfterLast('/').lowercase(Locale.ROOT)
                    if (lowerName == "manifest.json" || lowerName == "info.json") {
                        runCatching {
                            val text = zip.getInputStream(entry).bufferedReader().use { it.readText() }
                            val obj = json.parseToJsonElement(text).jsonObject
                            manifestJsonPkg = obj["package_name"]?.jsonPrimitive?.contentOrNull
                                ?: obj["pname"]?.jsonPrimitive?.contentOrNull
                            manifestJsonName = obj["name"]?.jsonPrimitive?.contentOrNull
                                ?: obj["app_name"]?.jsonPrimitive?.contentOrNull
                            manifestJsonVersion = obj["version_name"]?.jsonPrimitive?.contentOrNull
                                ?: obj["release_version"]?.jsonPrimitive?.contentOrNull
                            manifestJsonCode = obj["version_code"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                            val _unused = obj["split_apks"]?.jsonArray
                            _unused
                        }
                    }
                }
            }
        }

        val splitEntries = SplitApkSelector.classifyAndRecommend(
            entryNamesWithSizes = zipEntriesRaw,
            supportedAbis = Build.SUPPORTED_ABIS,
            deviceLanguage = Locale.getDefault().language
        )

        val baseSplit = splitEntries.firstOrNull { it.isBase }
            ?: splitEntries.firstOrNull { !it.isObb }
            ?: throw IllegalStateException("分割 APK 容器中找不到任何 .apk 檔案")

        // Temporarily extract base APK to read icon, permissions, components, and cert
        val tempDir = File(context.cacheDir, "apk_inspect_tmp").apply { mkdirs() }
        val tempBase = File(tempDir, "base_${System.currentTimeMillis()}.apk")
        return try {
            ZipFile(file).use { zip ->
                val baseEntry = zip.getEntry(baseSplit.entryName)
                    ?: throw IllegalStateException("無法讀取容器內的 base APK：${baseSplit.entryName}")
                zip.getInputStream(baseEntry).use { input ->
                    FileOutputStream(tempBase).use { out -> input.copyTo(out) }
                }
            }
            val baseInspection = inspectSingleApk(tempBase)
            baseInspection.copy(
                sourceFile = file,
                isSplitContainer = true,
                appName = manifestJsonName?.takeIf { it.isNotBlank() } ?: baseInspection.appName,
                packageName = manifestJsonPkg?.takeIf { it.isNotBlank() } ?: baseInspection.packageName,
                versionName = manifestJsonVersion?.takeIf { it.isNotBlank() } ?: baseInspection.versionName,
                versionCode = manifestJsonCode ?: baseInspection.versionCode,
                fileSizeBytes = file.length(),
                internalEntries = entries.sortedBy { it.name.lowercase() },
                splitEntries = splitEntries
            )
        } finally {
            runCatching { tempBase.delete() }
        }
    }

    private fun readZipEntries(file: File): List<ApkEntryItem> {
        val list = mutableListOf<ApkEntryItem>()
        ZipFile(file).use { zip ->
            val enum = zip.entries()
            while (enum.hasMoreElements()) {
                val e = enum.nextElement()
                list.add(
                    ApkEntryItem(
                        name = e.name,
                        sizeBytes = e.size.coerceAtLeast(0L),
                        compressedSizeBytes = e.compressedSize.coerceAtLeast(0L),
                        isDirectory = e.isDirectory
                    )
                )
            }
        }
        return list.sortedWith(compareBy<ApkEntryItem> { !it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun parseCertificates(pkgInfo: PackageInfo): List<ApkCertificateInfo> {
        val signingInfo = pkgInfo.signingInfo ?: return emptyList()
        val sigBytes = when {
            signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners.map { it.toByteArray() }
            else -> signingInfo.signingCertificateHistory?.map { it.toByteArray() }.orEmpty()
        }
        val cf = runCatching { CertificateFactory.getInstance("X.509") }.getOrNull() ?: return emptyList()
        return sigBytes.mapNotNull { bytes ->
            runCatching {
                val cert = cf.generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate
                val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).toHexLower()
                ApkCertificateInfo(
                    subject = cert.subjectX500Principal.name,
                    issuer = cert.issuerX500Principal.name,
                    sha256 = sha256,
                    validFromMillis = cert.notBefore.time,
                    validUntilMillis = cert.notAfter.time
                )
            }.getOrNull()
        }
    }

    private fun getPackageArchiveInfoCompat(
        pm: PackageManager,
        path: String,
        flags: Int
    ): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(path, flags)
            }
        }.getOrNull()
    }

    private fun getInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
        }.getOrNull()
    }

    private fun Drawable.toBitmapSafe(maxSize: Int = 192): Bitmap? {
        return runCatching {
            if (this is BitmapDrawable && bitmap != null) {
                return bitmap
            }
            val w = intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(maxSize) ?: 128
            val h = intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(maxSize) ?: 128
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            setBounds(0, 0, canvas.width, canvas.height)
            draw(canvas)
            bmp
        }.getOrNull()
    }
}
