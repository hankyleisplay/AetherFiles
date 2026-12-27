package com.aether.files.privileged

import com.aether.files.model.FileItem
import com.aether.files.model.StorageSource
import com.aether.files.util.FileClassifier
import com.aether.files.util.PathUtils
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

class PrivilegedFileSystem(private val shellManager: PrivilegedShellManager) {
    companion object {
        private val SYSTEM_CRITICAL_PREFIXES = listOf(
            "/system", "/vendor", "/product", "/system_ext", "/odm", "/apex",
            "/boot", "/recovery", "/firmware", "/etc", "/bin", "/sbin", "/lib", "/lib64",
            "/proc", "/sys", "/dev", "/data/system", "/data/app", "/data/adb", "/data/data"
        )

        private val LS_DATE_ISO = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

        fun shellQuote(raw: String): String {
            return "'" + raw.replace("'", "'\"'\"'") + "'"
        }

        fun isSystemCriticalPath(path: String): Boolean {
            val norm = PathUtils.normalizePath(path)
            if (norm == "/") return true
            return SYSTEM_CRITICAL_PREFIXES.any { prefix ->
                norm == prefix || norm.startsWith("$prefix/")
            }
        }

        /**
         * Parses toybox/GNU `ls -la --full-time` or `ls -la` output lines into [FileItem] entries.
         */
        fun parseLsLongOutput(
            output: String,
            parentPath: String,
            source: StorageSource,
            includeHidden: Boolean
        ): List<FileItem> {
            val normParent = PathUtils.normalizePath(parentPath)
            val result = mutableListOf<FileItem>()

            for (rawLine in output.lineSequence()) {
                val line = rawLine.trimEnd()
                if (line.isBlank() || line.startsWith("total ")) continue
                val parsed = parseSingleLsLine(line) ?: continue
                if (parsed.name == "." || parsed.name == "..") continue
                if (!includeHidden && parsed.name.startsWith(".")) continue

                val fullPath = if (normParent == "/") "/${parsed.name}" else "$normParent/${parsed.name}"
                val isDir = parsed.perms.startsWith("d") ||
                    (parsed.perms.startsWith("l") && parsed.symlinkTarget?.endsWith("/") == true)
                val category = FileClassifier.classify(parsed.name, null, isDir)
                val mime = if (isDir) "vnd.android.document/directory" else FileClassifier.mimeTypeFor(parsed.name)

                result.add(
                    FileItem(
                        id = "${source.name}:$fullPath",
                        name = parsed.name,
                        uri = fullPath,
                        parentUri = normParent,
                        displayPath = fullPath,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else parsed.sizeBytes,
                        lastModifiedMillis = parsed.modifiedMillis,
                        mimeType = mime,
                        category = category,
                        source = source,
                        permissions = parsed.perms,
                        owner = parsed.owner,
                        symlinkTarget = parsed.symlinkTarget
                    )
                )
            }
            return result
        }

        private data class ParsedLsEntry(
            val perms: String,
            val owner: String,
            val sizeBytes: Long,
            val modifiedMillis: Long,
            val name: String,
            val symlinkTarget: String?
        )

        private val LS_FULL_TIME_REGEX = Regex(
            """^([drwxlcbpsSTt-]{10,})\s+\d+\s+(\S+)\s+(\S+)\s+(?:\d+,\s*)?(\d+)\s+(\d{4}-\d{2}-\d{2})\s+(\d{2}:\d{2})(?::\d{2}(?:\.\d+)?)?\s+(?:[+-]\d{4}\s+)?(.+)$"""
        )

        private val LS_SIMPLE_REGEX = Regex(
            """^([drwxlcbpsSTt-]{10,})\s+\d+\s+(\S+)\s+(\S+)\s+(?:\d+,\s*)?(\d+)\s+([A-Z][a-z]{2}\s+\d{1,2}\s+(?:\d{2}:\d{2}|\d{4}))\s+(.+)$"""
        )

        private fun parseSingleLsLine(line: String): ParsedLsEntry? {
            LS_FULL_TIME_REGEX.matchEntire(line)?.let { match ->
                val perms = match.groupValues[1]
                val owner = "${match.groupValues[2]}:${match.groupValues[3]}"
                val size = match.groupValues[4].toLongOrNull() ?: 0L
                val dateTime = "${match.groupValues[5]} ${match.groupValues[6]}"
                val millis = runCatching { LS_DATE_ISO.parse(dateTime)?.time ?: 0L }.getOrDefault(0L)
                val nameAndTarget = match.groupValues[7]
                val (name, target) = splitSymlink(nameAndTarget, perms.startsWith("l"))
                return ParsedLsEntry(perms, owner, size, millis, name, target)
            }

            LS_SIMPLE_REGEX.matchEntire(line)?.let { match ->
                val perms = match.groupValues[1]
                val owner = "${match.groupValues[2]}:${match.groupValues[3]}"
                val size = match.groupValues[4].toLongOrNull() ?: 0L
                val nameAndTarget = match.groupValues[6]
                val (name, target) = splitSymlink(nameAndTarget, perms.startsWith("l"))
                return ParsedLsEntry(perms, owner, size, 0L, name, target)
            }

            return null
        }

        private fun splitSymlink(raw: String, isLink: Boolean): Pair<String, String?> {
            if (!isLink || !raw.contains(" -> ")) return raw to null
            val idx = raw.lastIndexOf(" -> ")
            return raw.substring(0, idx) to raw.substring(idx + 4)
        }
    }

    suspend fun listDirectory(
        path: String,
        mode: PrivilegeMode,
        includeHidden: Boolean
    ): Result<List<FileItem>> {
        val norm = PathUtils.normalizePath(path)
        val qPath = shellQuote(norm)
        val lsFlag = if (includeHidden) "-la" else "-l"
        val res = shellManager.exec("ls $lsFlag --full-time $qPath 2>/dev/null || ls $lsFlag $qPath", "/", mode)
        if (!res.isSuccess && res.stdout.isBlank()) {
            return Result.failure(IllegalStateException(res.combinedError))
        }
        val source = if (mode == PrivilegeMode.ROOT) StorageSource.ROOT else StorageSource.SHIZUKU
        return Result.success(parseLsLongOutput(res.stdout, norm, source, includeHidden))
    }

    suspend fun createDirectory(parentPath: String, name: String, mode: PrivilegeMode): Result<Unit> {
        val target = joinPath(parentPath, name)
        val res = shellManager.exec("mkdir -p ${shellQuote(target)}", "/", mode)
        return if (res.isSuccess) Result.success(Unit) else Result.failure(IllegalStateException(res.combinedError))
    }

    suspend fun createFile(parentPath: String, name: String, mode: PrivilegeMode): Result<Unit> {
        val target = joinPath(parentPath, name)
        val res = shellManager.exec("touch ${shellQuote(target)}", "/", mode)
        return if (res.isSuccess) Result.success(Unit) else Result.failure(IllegalStateException(res.combinedError))
    }

    suspend fun rename(oldPath: String, newName: String, mode: PrivilegeMode): Result<Unit> {
        val parent = PathUtils.normalizePath(oldPath).substringBeforeLast('/').ifBlank { "/" }
        val newPath = joinPath(parent, newName)
        val res = shellManager.exec("mv ${shellQuote(oldPath)} ${shellQuote(newPath)}", "/", mode)
        return if (res.isSuccess) Result.success(Unit) else Result.failure(IllegalStateException(res.combinedError))
    }

    suspend fun delete(path: String, mode: PrivilegeMode): Result<Unit> {
        val norm = PathUtils.normalizePath(path)
        if (norm == "/") return Result.failure(IllegalArgumentException("禁止刪除根目錄 /"))
        val res = shellManager.exec("rm -rf ${shellQuote(norm)}", "/", mode)
        return if (res.isSuccess) Result.success(Unit) else Result.failure(IllegalStateException(res.combinedError))
    }

    suspend fun copy(sourcePath: String, destDirPath: String, mode: PrivilegeMode): Result<Unit> {
        val res = shellManager.exec("cp -a ${shellQuote(sourcePath)} ${shellQuote(destDirPath)}/", "/", mode)
        return if (res.isSuccess) Result.success(Unit) else Result.failure(IllegalStateException(res.combinedError))
    }

    suspend fun copyExact(sourcePath: String, destPath: String, mode: PrivilegeMode): Result<Unit> {
        val res = shellManager.exec("cp -a ${shellQuote(sourcePath)} ${shellQuote(destPath)}", "/", mode)
        return if (res.isSuccess) Result.success(Unit) else Result.failure(IllegalStateException(res.combinedError))
    }

    suspend fun move(sourcePath: String, destDirPath: String, mode: PrivilegeMode): Result<Unit> {
        val res = shellManager.exec("mv ${shellQuote(sourcePath)} ${shellQuote(destDirPath)}/", "/", mode)
        return if (res.isSuccess) Result.success(Unit) else Result.failure(IllegalStateException(res.combinedError))
    }

    suspend fun moveExact(sourcePath: String, destPath: String, mode: PrivilegeMode): Result<Unit> {
        val res = shellManager.exec("mv ${shellQuote(sourcePath)} ${shellQuote(destPath)}", "/", mode)
        return if (res.isSuccess) Result.success(Unit) else Result.failure(IllegalStateException(res.combinedError))
    }

    suspend fun copyOutToLocal(
        sourcePath: String,
        destFile: File,
        isDirectory: Boolean,
        mode: PrivilegeMode
    ): Result<File> {
        destFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
        if (destFile.exists()) {
            if (destFile.isDirectory) destFile.deleteRecursively() else destFile.delete()
        }
        val cmd = if (isDirectory) {
            "cp -r ${shellQuote(sourcePath)} ${shellQuote(destFile.absolutePath)}"
        } else {
            "cat ${shellQuote(sourcePath)} > ${shellQuote(destFile.absolutePath)}"
        }
        val res = shellManager.exec(cmd, "/", mode)
        return if (res.isSuccess && destFile.exists()) {
            Result.success(destFile)
        } else {
            Result.failure(IllegalStateException(res.combinedError))
        }
    }

    suspend fun copyToLocalTemp(sourcePath: String, tempFile: File, mode: PrivilegeMode): Result<File> {
        tempFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val cmd = "cat ${shellQuote(sourcePath)} > ${shellQuote(tempFile.absolutePath)}"
        val res = shellManager.exec(cmd, "/", mode)
        return if (res.isSuccess && tempFile.exists()) {
            Result.success(tempFile)
        } else {
            Result.failure(IllegalStateException(res.combinedError))
        }
    }

    suspend fun copyFromLocalTemp(localFile: File, destPath: String, mode: PrivilegeMode): Result<Unit> {
        val cmd = "cp ${shellQuote(localFile.absolutePath)} ${shellQuote(destPath)}"
        val res = shellManager.exec(cmd, "/", mode)
        return if (res.isSuccess) Result.success(Unit) else Result.failure(IllegalStateException(res.combinedError))
    }

    suspend fun chmod(path: String, octalOrSymbolic: String, mode: PrivilegeMode): Result<Unit> {
        val cleanMode = octalOrSymbolic.trim()
        if (!Regex("^[0-7]{3,4}$|^[ugoa]*[+-=][rwxXst]+$").matches(cleanMode)) {
            return Result.failure(IllegalArgumentException("無效的權限格式：$cleanMode（範例：644 或 0755）"))
        }
        val res = shellManager.exec("chmod $cleanMode ${shellQuote(path)}", "/", mode)
        return if (res.isSuccess) Result.success(Unit) else Result.failure(IllegalStateException(res.combinedError))
    }

    suspend fun chown(path: String, ownerSpec: String, mode: PrivilegeMode): Result<Unit> {
        val cleanOwner = ownerSpec.trim()
        if (!Regex("^[a-zA-Z0-9._-]+(:[a-zA-Z0-9._-]+)?$").matches(cleanOwner)) {
            return Result.failure(IllegalArgumentException("無效的擁有者格式：$cleanOwner（範例：system:system 或 0:0）"))
        }
        val res = shellManager.exec("chown $cleanOwner ${shellQuote(path)}", "/", mode)
        return if (res.isSuccess) Result.success(Unit) else Result.failure(IllegalStateException(res.combinedError))
    }

    private fun joinPath(parent: String, name: String): String {
        val norm = PathUtils.normalizePath(parent)
        return if (norm == "/") "/$name" else "$norm/$name"
    }
}
