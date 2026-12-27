package com.aether.files.archive

import com.aether.files.util.FileClassifier
import com.aether.files.util.PathUtils
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

enum class ArchiveFormat(val displayName: String) {
    ZIP("ZIP"),
    TAR("TAR"),
    TAR_GZ("TAR.GZ"),
    TAR_BZ2("TAR.BZ2"),
    TAR_XZ("TAR.XZ"),
    GZIP("GZIP"),
    BZIP2("BZIP2"),
    XZ("XZ"),
    SEVEN_Z("7Z"),
    RAR("RAR"),
    UNKNOWN("未知格式")
}

data class ArchiveEntryInfo(
    val name: String,
    val sizeBytes: Long,
    val compressedSizeBytes: Long = -1L,
    val isDirectory: Boolean,
    val isEncrypted: Boolean = false
)

class UnsupportedProprietaryArchiveException(message: String) : Exception(message)

class ArchivePasswordRequiredException(message: String = "此封存檔受密碼保護，請輸入密碼") : Exception(message)

object ArchiveEngine {
    private const val BUFFER_SIZE = 64 * 1024

    fun detectFormat(fileName: String): ArchiveFormat {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> ArchiveFormat.TAR_GZ
            lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") -> ArchiveFormat.TAR_BZ2
            lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> ArchiveFormat.TAR_XZ
            lower.endsWith(".zip") || lower.endsWith(".apk") || lower.endsWith(".apks") ||
                lower.endsWith(".xapk") || lower.endsWith(".apkm") -> ArchiveFormat.ZIP
            lower.endsWith(".tar") -> ArchiveFormat.TAR
            lower.endsWith(".gz") -> ArchiveFormat.GZIP
            lower.endsWith(".bz2") -> ArchiveFormat.BZIP2
            lower.endsWith(".xz") -> ArchiveFormat.XZ
            lower.endsWith(".7z") -> ArchiveFormat.SEVEN_Z
            FileClassifier.isRarArchive(fileName) -> ArchiveFormat.RAR
            else -> ArchiveFormat.UNKNOWN
        }
    }

    suspend fun listEntries(file: File, password: String? = null): List<ArchiveEntryInfo> {
        val format = detectFormat(file.name)
        if (format == ArchiveFormat.RAR) {
            throw UnsupportedProprietaryArchiveException(
                "RAR 為專有授權格式（unrar 授權限制），AetherFiles 不內建解壓，請改用外部 App 開啟。"
            )
        }
        return when (format) {
            ArchiveFormat.ZIP -> listZipEntries(file, password)
            ArchiveFormat.SEVEN_Z -> list7zEntries(file, password)
            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ ->
                listTarEntries(file, format)
            ArchiveFormat.GZIP, ArchiveFormat.BZIP2, ArchiveFormat.XZ -> {
                val strippedName = stripSingleCompressedExtension(file.name, format)
                listOf(
                    ArchiveEntryInfo(
                        name = strippedName,
                        sizeBytes = -1L,
                        compressedSizeBytes = file.length(),
                        isDirectory = false
                    )
                )
            }
            ArchiveFormat.UNKNOWN -> throw IllegalArgumentException("不支援的壓縮檔格式：${file.name}")
            ArchiveFormat.RAR -> emptyList()
        }
    }

    suspend fun extractAll(
        file: File,
        destDir: File,
        password: String? = null,
        onProgress: (currentName: String, completed: Int) -> Unit = { _, _ -> }
    ): Int {
        val format = detectFormat(file.name)
        if (format == ArchiveFormat.RAR) {
            throw UnsupportedProprietaryArchiveException(
                "RAR 為專有授權格式（unrar 授權限制），AetherFiles 不內建解壓，請改用外部 App 開啟。"
            )
        }
        if (!destDir.exists()) destDir.mkdirs()

        return when (format) {
            ArchiveFormat.ZIP -> extractZipAll(file, destDir, password, onProgress)
            ArchiveFormat.SEVEN_Z -> extract7zAll(file, destDir, password, onProgress)
            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ ->
                extractTarAll(file, format, destDir, onProgress)
            ArchiveFormat.GZIP, ArchiveFormat.BZIP2, ArchiveFormat.XZ ->
                extractSingleCompressed(file, format, destDir, onProgress)
            ArchiveFormat.UNKNOWN -> throw IllegalArgumentException("不支援的壓縮檔格式：${file.name}")
            ArchiveFormat.RAR -> 0
        }
    }

    suspend fun extractSingleEntry(
        file: File,
        entryName: String,
        destDir: File,
        password: String? = null
    ): File {
        val format = detectFormat(file.name)
        if (!destDir.exists()) destDir.mkdirs()
        val targetNormalized = entryName.replace('\\', '/').trimStart('/')
        val outFile = PathUtils.resolveSafeZipEntryFile(destDir, targetNormalized)
        outFile.parentFile?.let { if (!it.exists()) it.mkdirs() }

        when (format) {
            ArchiveFormat.ZIP -> {
                val zipFile = openZipFile(file, password)
                val header = zipFile.fileHeaders.firstOrNull {
                    it.fileName.replace('\\', '/').trimStart('/') == targetNormalized
                } ?: throw IllegalArgumentException("找不到封存項目：$entryName")
                try {
                    zipFile.getInputStream(header).use { input ->
                        copyStreamToFile(input, outFile)
                    }
                } catch (e: ZipException) {
                    if (isPasswordError(e)) throw ArchivePasswordRequiredException("密碼錯誤或需要密碼")
                    throw e
                }
            }
            ArchiveFormat.SEVEN_Z -> {
                open7zFile(file, password).use { sevenZ ->
                    var found = false
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val entry = sevenZ.nextEntry ?: break
                        val norm = entry.name.replace('\\', '/').trimStart('/')
                        if (norm == targetNormalized && !entry.isDirectory) {
                            FileOutputStream(outFile).use { fos ->
                                BufferedOutputStream(fos).use { bos ->
                                    val buffer = ByteArray(BUFFER_SIZE)
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val read = sevenZ.read(buffer)
                                        if (read <= 0) break
                                        bos.write(buffer, 0, read)
                                    }
                                }
                            }
                            found = true
                            break
                        }
                    }
                    if (!found) throw IllegalArgumentException("找不到封存項目：$entryName")
                }
            }
            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ -> {
                openTarStream(file, format).use { tar ->
                    var found = false
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val entry = tar.nextEntry ?: break
                        val norm = entry.name.replace('\\', '/').trimStart('/')
                        if (norm == targetNormalized && !entry.isDirectory) {
                            copyStreamToFile(tar, outFile)
                            found = true
                            break
                        }
                    }
                    if (!found) throw IllegalArgumentException("找不到封存項目：$entryName")
                }
            }
            ArchiveFormat.GZIP, ArchiveFormat.BZIP2, ArchiveFormat.XZ -> {
                extractSingleCompressed(file, format, destDir) { _, _ -> }
            }
            ArchiveFormat.RAR -> throw UnsupportedProprietaryArchiveException("RAR 格式受授權限制，不支援內建解壓")
            ArchiveFormat.UNKNOWN -> throw IllegalArgumentException("不支援的壓縮檔格式：${file.name}")
        }
        return outFile
    }

    /** 不解壓直接讀封存內單一項目內容（上限 maxBytes），供圖片/文字預覽。 */
    suspend fun readEntryPreview(
        file: File,
        entryName: String,
        password: String? = null,
        maxBytes: Int = 2 * 1024 * 1024
    ): ByteArray {
        val format = detectFormat(file.name)
        val targetNormalized = entryName.replace('\\', '/').trimStart('/')
        fun readLimited(input: InputStream): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(BUFFER_SIZE)
            while (out.size() < maxBytes) {
                val read = input.read(buffer, 0, minOf(buffer.size, maxBytes - out.size()))
                if (read <= 0) break
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
        return when (format) {
            ArchiveFormat.ZIP -> {
                val zipFile = openZipFile(file, password)
                val header = zipFile.fileHeaders.firstOrNull {
                    it.fileName.replace('\\', '/').trimStart('/') == targetNormalized
                } ?: throw IllegalArgumentException("找不到封存項目：$entryName")
                try {
                    zipFile.getInputStream(header).use { readLimited(it) }
                } catch (e: ZipException) {
                    if (isPasswordError(e)) throw ArchivePasswordRequiredException("密碼錯誤或需要密碼")
                    throw e
                }
            }
            ArchiveFormat.SEVEN_Z -> {
                open7zFile(file, password).use { sevenZ ->
                    var result: ByteArray? = null
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val entry = sevenZ.nextEntry ?: break
                        val norm = entry.name.replace('\\', '/').trimStart('/')
                        if (norm == targetNormalized && !entry.isDirectory) {
                            val out = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(BUFFER_SIZE)
                            while (out.size() < maxBytes) {
                                val read = sevenZ.read(buffer, 0, minOf(buffer.size, maxBytes - out.size()))
                                if (read <= 0) break
                                out.write(buffer, 0, read)
                            }
                            result = out.toByteArray()
                            break
                        }
                    }
                    result ?: throw IllegalArgumentException("找不到封存項目：$entryName")
                }
            }
            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ -> {
                openTarStream(file, format).use { tar ->
                    var result: ByteArray? = null
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val entry = tar.nextEntry ?: break
                        val norm = entry.name.replace('\\', '/').trimStart('/')
                        if (norm == targetNormalized && !entry.isDirectory) {
                            result = readLimited(tar)
                            break
                        }
                    }
                    result ?: throw IllegalArgumentException("找不到封存項目：$entryName")
                }
            }
            ArchiveFormat.GZIP, ArchiveFormat.BZIP2, ArchiveFormat.XZ -> {
                val input: InputStream = when (format) {
                    ArchiveFormat.GZIP -> GzipCompressorInputStream(BufferedInputStream(FileInputStream(file)))
                    ArchiveFormat.BZIP2 -> BZip2CompressorInputStream(BufferedInputStream(FileInputStream(file)))
                    else -> XZCompressorInputStream(BufferedInputStream(FileInputStream(file)))
                }
                input.use { readLimited(it) }
            }
            ArchiveFormat.RAR -> throw UnsupportedProprietaryArchiveException("RAR 格式受授權限制，不支援內建預覽")
            ArchiveFormat.UNKNOWN -> throw IllegalArgumentException("不支援的壓縮檔格式：${file.name}")
        }
    }

    suspend fun compressToZip(
        sources: List<File>,
        destZip: File,
        password: String? = null,
        onProgress: (currentName: String, completed: Int, total: Int) -> Unit = { _, _, _ -> }
    ): Int {
        if (destZip.exists()) destZip.delete()
        destZip.parentFile?.let { if (!it.exists()) it.mkdirs() }

        val validSources = sources.filter { it.exists() }
        val total = validSources.size.coerceAtLeast(1)
        val zipFile = if (!password.isNullOrEmpty()) {
            ZipFile(destZip, password.toCharArray())
        } else {
            ZipFile(destZip)
        }
        val params = ZipParameters().apply {
            compressionMethod = CompressionMethod.DEFLATE
            compressionLevel = CompressionLevel.NORMAL
            if (!password.isNullOrEmpty()) {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
        }

        var completed = 0
        for (source in validSources) {
            currentCoroutineContext().ensureActive()
            onProgress(source.name, completed, total)
            if (source.isDirectory) {
                zipFile.addFolder(source, params)
            } else {
                zipFile.addFile(source, params)
            }
            completed++
            onProgress(source.name, completed, total)
        }
        return completed
    }

    private fun listZipEntries(file: File, password: String?): List<ArchiveEntryInfo> {
        val zipFile = openZipFile(file, password)
        return zipFile.fileHeaders.map { header ->
            ArchiveEntryInfo(
                name = header.fileName,
                sizeBytes = header.uncompressedSize.coerceAtLeast(0L),
                compressedSizeBytes = header.compressedSize.coerceAtLeast(0L),
                isDirectory = header.isDirectory,
                isEncrypted = header.isEncrypted
            )
        }
    }

    private suspend fun extractZipAll(
        file: File,
        destDir: File,
        password: String?,
        onProgress: (String, Int) -> Unit
    ): Int {
        val zipFile = openZipFile(file, password)
        if (zipFile.isEncrypted && password.isNullOrEmpty()) {
            throw ArchivePasswordRequiredException()
        }
        var count = 0
        for (header in zipFile.fileHeaders) {
            currentCoroutineContext().ensureActive()
            val target = PathUtils.resolveSafeZipEntryFile(destDir, header.fileName)
            if (header.isDirectory) {
                target.mkdirs()
            } else {
                target.parentFile?.let { if (!it.exists()) it.mkdirs() }
                try {
                    zipFile.getInputStream(header).use { input ->
                        copyStreamToFile(input, target)
                    }
                } catch (e: ZipException) {
                    if (isPasswordError(e)) throw ArchivePasswordRequiredException("ZIP 密碼錯誤或檔案損壞")
                    throw e
                }
            }
            count++
            onProgress(target.name, count)
        }
        return count
    }

    private suspend fun list7zEntries(file: File, password: String?): List<ArchiveEntryInfo> {
        val entries = mutableListOf<ArchiveEntryInfo>()
        try {
            open7zFile(file, password).use { sevenZ ->
                for (entry in sevenZ.entries) {
                    currentCoroutineContext().ensureActive()
                    entries.add(
                        ArchiveEntryInfo(
                            name = entry.name,
                            sizeBytes = entry.size.coerceAtLeast(0L),
                            isDirectory = entry.isDirectory
                        )
                    )
                }
            }
        } catch (e: Exception) {
            if (e.javaClass.simpleName.contains("PasswordRequired", ignoreCase = true) ||
                e.message?.contains("password", ignoreCase = true) == true
            ) {
                throw ArchivePasswordRequiredException("此 7z 封存檔受密碼保護")
            }
            throw e
        }
        return entries
    }

    private suspend fun extract7zAll(
        file: File,
        destDir: File,
        password: String?,
        onProgress: (String, Int) -> Unit
    ): Int {
        var count = 0
        val buffer = ByteArray(BUFFER_SIZE)
        try {
            open7zFile(file, password).use { sevenZ ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val entry = sevenZ.nextEntry ?: break
                    val target = PathUtils.resolveSafeZipEntryFile(destDir, entry.name)
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.let { if (!it.exists()) it.mkdirs() }
                        FileOutputStream(target).use { fos ->
                            BufferedOutputStream(fos).use { bos ->
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = sevenZ.read(buffer)
                                    if (read <= 0) break
                                    bos.write(buffer, 0, read)
                                }
                            }
                        }
                    }
                    count++
                    onProgress(target.name, count)
                }
            }
        } catch (e: Exception) {
            if (e.javaClass.simpleName.contains("PasswordRequired", ignoreCase = true) ||
                e.message?.contains("password", ignoreCase = true) == true
            ) {
                throw ArchivePasswordRequiredException("7z 密碼錯誤或需要密碼")
            }
            throw e
        }
        return count
    }

    private suspend fun listTarEntries(file: File, format: ArchiveFormat): List<ArchiveEntryInfo> {
        val entries = mutableListOf<ArchiveEntryInfo>()
        openTarStream(file, format).use { tar ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = tar.nextEntry ?: break
                entries.add(
                    ArchiveEntryInfo(
                        name = entry.name,
                        sizeBytes = entry.size.coerceAtLeast(0L),
                        isDirectory = entry.isDirectory
                    )
                )
            }
        }
        return entries
    }

    private suspend fun extractTarAll(
        file: File,
        format: ArchiveFormat,
        destDir: File,
        onProgress: (String, Int) -> Unit
    ): Int {
        var count = 0
        openTarStream(file, format).use { tar ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = tar.nextEntry ?: break
                val target = PathUtils.resolveSafeZipEntryFile(destDir, entry.name)
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.let { if (!it.exists()) it.mkdirs() }
                    copyStreamToFile(tar, target)
                }
                count++
                onProgress(target.name, count)
            }
        }
        return count
    }

    private suspend fun extractSingleCompressed(
        file: File,
        format: ArchiveFormat,
        destDir: File,
        onProgress: (String, Int) -> Unit
    ): Int {
        val outName = stripSingleCompressedExtension(file.name, format)
        val outFile = PathUtils.resolveSafeZipEntryFile(destDir, outName)
        val raw = BufferedInputStream(FileInputStream(file))
        val decompressed: InputStream = when (format) {
            ArchiveFormat.GZIP -> GzipCompressorInputStream(raw)
            ArchiveFormat.BZIP2 -> BZip2CompressorInputStream(raw)
            ArchiveFormat.XZ -> XZCompressorInputStream(raw)
            else -> raw
        }
        decompressed.use { input ->
            copyStreamToFile(input, outFile)
        }
        onProgress(outFile.name, 1)
        return 1
    }

    private fun openZipFile(file: File, password: String?): ZipFile {
        return if (!password.isNullOrEmpty()) {
            ZipFile(file, password.toCharArray())
        } else {
            ZipFile(file)
        }
    }

    private fun open7zFile(file: File, password: String?): SevenZFile {
        val builder = SevenZFile.builder().setFile(file)
        if (!password.isNullOrEmpty()) {
            builder.setPassword(password.toCharArray())
        }
        return builder.get()
    }

    private fun openTarStream(file: File, format: ArchiveFormat): ArchiveInputStream<*> {
        val raw = BufferedInputStream(FileInputStream(file))
        val unwrapped: InputStream = when (format) {
            ArchiveFormat.TAR_GZ -> GzipCompressorInputStream(raw)
            ArchiveFormat.TAR_BZ2 -> BZip2CompressorInputStream(raw)
            ArchiveFormat.TAR_XZ -> XZCompressorInputStream(raw)
            else -> raw
        }
        return TarArchiveInputStream(unwrapped)
    }

    private fun stripSingleCompressedExtension(name: String, format: ArchiveFormat): String {
        val lower = name.lowercase()
        return when (format) {
            ArchiveFormat.GZIP -> if (lower.endsWith(".gz")) name.dropLast(3) else "$name.out"
            ArchiveFormat.BZIP2 -> if (lower.endsWith(".bz2")) name.dropLast(4) else "$name.out"
            ArchiveFormat.XZ -> if (lower.endsWith(".xz")) name.dropLast(3) else "$name.out"
            else -> "$name.out"
        }.ifBlank { "extracted.bin" }
    }

    private suspend fun copyStreamToFile(input: InputStream, dest: File) {
        val buffer = ByteArray(BUFFER_SIZE)
        FileOutputStream(dest).use { fos ->
            BufferedOutputStream(fos).use { bos ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    bos.write(buffer, 0, read)
                }
            }
        }
    }

    private fun isPasswordError(e: ZipException): Boolean {
        val type = e.type
        return type == ZipException.Type.WRONG_PASSWORD ||
            e.message?.contains("password", ignoreCase = true) == true
    }
}
