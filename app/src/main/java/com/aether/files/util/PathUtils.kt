package com.aether.files.util

import com.aether.files.model.PathSegment
import com.aether.files.model.StorageSource
import java.io.File

object PathUtils {
    /**
     * Converts a `file:` URI string (as produced by [File.toURI], e.g.
     * `file:/storage/emulated/0/Download/AetherFiles%20%E6%B8%AC%E8%A9%A6.mp4`)
     * back to a plain filesystem path with percent-encoding decoded.
     * Non-`file:` input is returned unchanged.
     */
    fun decodeFileUriToPath(uriString: String): String {
        if (!uriString.startsWith("file:")) return uriString
        val withoutScheme = uriString.removePrefix("file:")
        val path = when {
            withoutScheme.startsWith("//") -> {
                val afterAuthority = withoutScheme.removePrefix("//")
                val slash = afterAuthority.indexOf('/')
                if (slash >= 0) afterAuthority.substring(slash) else "/$afterAuthority"
            }
            else -> withoutScheme
        }
        return runCatching {
            java.net.URLDecoder.decode(path.replace("+", "%2B"), Charsets.UTF_8.name())
        }.getOrDefault(path)
    }

    private const val MAX_FILE_NAME_LENGTH = 255
    private val illegalChars = setOf('/', '\\', '\u0000')

    fun normalizePath(path: String): String {
        val unified = path.replace('\\', '/')
        val isAbsolute = unified.startsWith("/")
        val parts = ArrayDeque<String>()
        for (segment in unified.split('/')) {
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> {
                    if (parts.isNotEmpty() && parts.last() != "..") {
                        parts.removeLast()
                    } else if (!isAbsolute) {
                        parts.addLast(segment)
                    }
                }
                else -> parts.addLast(segment)
            }
        }
        val joined = parts.joinToString("/")
        return when {
            isAbsolute -> "/$joined"
            joined.isEmpty() -> "."
            else -> joined
        }
    }

    fun buildBreadcrumbsFromPath(
        rootLabel: String,
        rootPath: String,
        currentPath: String,
        source: StorageSource
    ): List<PathSegment> {
        val normRoot = normalizePath(rootPath)
        val normCurrent = normalizePath(currentPath)
        val segments = mutableListOf(PathSegment(label = rootLabel, uri = normRoot, source = source))

        if (normCurrent == normRoot || normRoot == ".") {
            return segments
        }

        val rootPrefix = if (normRoot == "/") "/" else "$normRoot/"
        if (!normCurrent.startsWith(rootPrefix)) {
            return segments
        }

        val relative = normCurrent.removePrefix(rootPrefix)
        var runningPath = normRoot
        for (part in relative.split('/').filter { it.isNotBlank() }) {
            runningPath = if (runningPath == "/") "/$part" else "$runningPath/$part"
            segments.add(PathSegment(label = part, uri = runningPath, source = source))
        }
        return segments
    }

    fun validateFileName(name: String): String? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> "名稱不能為空白"
            trimmed == "." || trimmed == ".." -> "名稱不能為「.」或「..」"
            trimmed.any { it in illegalChars } -> "名稱不能包含「/」、「\\」或無效字元"
            trimmed.length > MAX_FILE_NAME_LENGTH -> "名稱長度不能超過 $MAX_FILE_NAME_LENGTH 個字元"
            else -> null
        }
    }

    fun resolveConflictName(
        desiredName: String,
        existingNames: Set<String>,
        isDirectory: Boolean
    ): String {
        val lowerExisting = existingNames.map { it.lowercase() }.toSet()
        if (desiredName.lowercase() !in lowerExisting) return desiredName

        val (base, extWithDot) = splitBaseAndExtension(desiredName, isDirectory)
        var counter = 1
        while (true) {
            val candidate = "$base ($counter)$extWithDot"
            if (candidate.lowercase() !in lowerExisting) {
                return candidate
            }
            counter++
        }
    }

    private fun splitBaseAndExtension(name: String, isDirectory: Boolean): Pair<String, String> {
        if (isDirectory) return name to ""
        val lastDot = name.lastIndexOf('.')
        if (lastDot <= 0 || lastDot == name.lastIndex) {
            return name to ""
        }
        return name.substring(0, lastDot) to name.substring(lastDot)
    }

    fun isSameOrDescendantPath(sourcePath: String, targetDirPath: String): Boolean {
        val normSource = normalizePath(sourcePath)
        val normTarget = normalizePath(targetDirPath)
        if (normSource == normTarget) return true
        val prefix = if (normSource == "/") "/" else "$normSource/"
        return normTarget.startsWith(prefix)
    }

    /**
     * Strict ZipSlip guard: validates that a normalized archive entry path stays strictly
     * inside [destDir]. Throws [SecurityException] on path traversal attempts.
     */
    fun resolveSafeZipEntryFile(destDir: File, entryName: String): File {
        val safeRelative = sanitizeZipRelativePath(entryName)
        val canonicalRoot = destDir.canonicalFile
        val target = File(canonicalRoot, safeRelative).canonicalFile
        val rootPath = canonicalRoot.path
        val targetPath = target.path
        val prefix = if (rootPath.endsWith(File.separator)) rootPath else "$rootPath${File.separator}"
        if (targetPath != rootPath && !targetPath.startsWith(prefix)) {
            throw SecurityException("偵測到不安全的壓縮檔路徑：$entryName")
        }
        return target
    }

    fun sanitizeZipRelativePath(entryName: String): String {
        val unified = entryName.replace('\\', '/').trimStart()
        if (unified.startsWith("/") || Regex("^[A-Za-z]:/").containsMatchIn(unified)) {
            throw SecurityException("不允許的絕對壓縮路徑：$entryName")
        }
        val segments = unified.split('/')
        val clean = mutableListOf<String>()
        for (segment in segments) {
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> throw SecurityException("偵測到上層目錄穿越路徑：$entryName")
                segment.contains('\u0000') -> throw SecurityException("偵測到無效字元路徑：$entryName")
                else -> clean.add(segment)
            }
        }
        if (clean.isEmpty()) {
            throw SecurityException("壓縮檔項目路徑無效：$entryName")
        }
        return clean.joinToString("/")
    }

    /**
     * Detects Android OS-level restricted directories:
     * - `/data/data` and `/data/user/<id>` require Root (not supported in v0.1.2).
     * - On Android 11+, `Android/data`, `Android/obb`, and other apps' subdirectories
     *   are restricted even with All Files Access (`MANAGE_EXTERNAL_STORAGE`).
     */
    fun detectDirectoryRestriction(
        path: String,
        ownPackageName: String,
        isAndroid11OrHigher: Boolean
    ): com.aether.files.model.DirectoryRestriction? {
        val norm = normalizePath(path)
        if (norm == "/data/data" ||
            norm.startsWith("/data/data/") ||
            Regex("^/data/user/[^/]+(/.*)?$").matches(norm)
        ) {
            return com.aether.files.model.DirectoryRestriction(
                type = com.aether.files.model.DirectoryRestrictionType.APP_PRIVATE_ROOT_REQUIRED,
                path = norm,
                titleZh = "需要 Root 權限",
                messageZh = "應用程式私有目錄（/data/data/<套件名稱>）受系統保護，需要 Root 權限才能存取。若裝置已取得 Root（Magisk／KernelSU／APatch），可在設定頁開啟「Root 模式」後瀏覽。",
                canTrySaf = false
            )
        }

        if (!isAndroid11OrHigher) return null

        val androidRestrictedMatch = Regex("^(.*/)?Android/(data|obb)(/([^/]+)(/.*)?)?$", RegexOption.IGNORE_CASE)
            .matchEntire(norm)
            ?: return null

        val packageSegment = androidRestrictedMatch.groupValues.getOrNull(4).orEmpty()
        if (packageSegment.isNotEmpty() && packageSegment == ownPackageName) {
            return null
        }

        return com.aether.files.model.DirectoryRestriction(
            type = com.aether.files.model.DirectoryRestrictionType.ANDROID_DATA_OR_OBB,
            path = norm,
            titleZh = "受 Android 11+ 系統限制",
            messageZh = "即使已開啟「所有檔案存取」，Android 11 以上系統仍限制檔案管理器直接讀寫其他應用程式的 Android/data 與 Android/obb 目錄。您可以改用「Shizuku 模式」或「Root 模式」瀏覽，或嘗試用 SAF 授權此資料夾（部分 Android 13+ 裝置仍可能由系統阻擋）。",
            canTrySaf = true
        )
    }
}
