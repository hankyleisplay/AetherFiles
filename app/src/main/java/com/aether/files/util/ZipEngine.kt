package com.aether.files.util

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ZipEntryInfo(
    val name: String,
    val sizeBytes: Long,
    val isDirectory: Boolean
)

data class ZipInputEntry(
    val relativePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val openStream: (() -> InputStream?)? = null
)

object ZipEngine {
    private const val BUFFER_SIZE = 64 * 1024

    suspend fun listEntries(inputStream: InputStream): List<ZipEntryInfo> {
        val entries = mutableListOf<ZipEntryInfo>()
        ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = zis.nextEntry ?: break
                entries.add(
                    ZipEntryInfo(
                        name = entry.name,
                        sizeBytes = entry.size.coerceAtLeast(0L),
                        isDirectory = entry.isDirectory
                    )
                )
                zis.closeEntry()
            }
        }
        return entries
    }

    suspend fun compressFiles(
        sources: List<File>,
        outputStream: OutputStream,
        onProgress: (currentName: String, completed: Int, total: Int) -> Unit = { _, _, _ -> }
    ): Int {
        val entries = mutableListOf<ZipInputEntry>()
        for (source in sources) {
            if (!source.exists()) continue
            collectFileEntries(source, source.name, entries)
        }
        return compressEntries(entries, outputStream, onProgress)
    }

    private fun collectFileEntries(
        file: File,
        relativePath: String,
        target: MutableList<ZipInputEntry>
    ) {
        val normalized = relativePath.replace('\\', '/').trim('/')
        if (file.isDirectory) {
            val children = file.listFiles().orEmpty().sortedBy { it.name.lowercase() }
            if (children.isEmpty()) {
                target.add(
                    ZipInputEntry(
                        relativePath = "$normalized/",
                        isDirectory = true
                    )
                )
            } else {
                for (child in children) {
                    collectFileEntries(child, "$normalized/${child.name}", target)
                }
            }
        } else {
            target.add(
                ZipInputEntry(
                    relativePath = normalized,
                    isDirectory = false,
                    sizeBytes = file.length().coerceAtLeast(0L),
                    openStream = { FileInputStream(file) }
                )
            )
        }
    }

    suspend fun compressEntries(
        entries: List<ZipInputEntry>,
        outputStream: OutputStream,
        onProgress: (currentName: String, completed: Int, total: Int) -> Unit = { _, _, _ -> }
    ): Int {
        val total = entries.size
        var completed = 0
        val buffer = ByteArray(BUFFER_SIZE)

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
            for (item in entries) {
                currentCoroutineContext().ensureActive()
                val safePath = item.relativePath.replace('\\', '/').trimStart('/')
                if (safePath.isEmpty()) continue
                val entryName = if (item.isDirectory && !safePath.endsWith("/")) "$safePath/" else safePath
                val displayName = safePath.trimEnd('/').substringAfterLast('/')
                onProgress(displayName, completed, total)

                zos.putNextEntry(ZipEntry(entryName))
                if (!item.isDirectory) {
                    item.openStream?.invoke()?.use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            zos.write(buffer, 0, read)
                        }
                    }
                }
                zos.closeEntry()
                completed++
                onProgress(displayName, completed, total)
            }
        }
        return completed
    }

    suspend fun extractToDirectory(
        inputStream: InputStream,
        destDir: File,
        onProgress: (currentName: String, completed: Int) -> Unit = { _, _ -> }
    ): Int {
        if (!destDir.exists()) {
            destDir.mkdirs()
        }
        var count = 0
        val buffer = ByteArray(BUFFER_SIZE)

        ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = zis.nextEntry ?: break
                val targetFile = PathUtils.resolveSafeZipEntryFile(destDir, entry.name)
                val displayName = targetFile.name
                if (entry.isDirectory) {
                    targetFile.mkdirs()
                } else {
                    targetFile.parentFile?.let { parent ->
                        if (!parent.exists()) parent.mkdirs()
                    }
                    FileOutputStream(targetFile).use { fos ->
                        BufferedOutputStream(fos).use { bos ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = zis.read(buffer)
                                if (read <= 0) break
                                bos.write(buffer, 0, read)
                            }
                        }
                    }
                }
                zis.closeEntry()
                count++
                onProgress(displayName, count)
            }
        }
        return count
    }

    suspend fun extractWithSink(
        inputStream: InputStream,
        createDir: suspend (relativePath: String) -> Unit,
        createFile: suspend (relativePath: String, input: InputStream) -> Unit,
        onProgress: (currentName: String, completed: Int) -> Unit = { _, _ -> }
    ): Int {
        var count = 0
        ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = zis.nextEntry ?: break
                val safeRelative = PathUtils.sanitizeZipRelativePath(entry.name)
                val displayName = safeRelative.substringAfterLast('/')
                if (entry.isDirectory) {
                    createDir(safeRelative)
                } else {
                    createFile(safeRelative, NonClosingInputStream(zis))
                }
                zis.closeEntry()
                count++
                onProgress(displayName, count)
            }
        }
        return count
    }

    suspend fun extractSingleEntry(
        inputStream: InputStream,
        entryName: String,
        destFile: File
    ): Boolean {
        val targetNormalized = entryName.replace('\\', '/').trimStart('/')
        val buffer = ByteArray(BUFFER_SIZE)
        ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = zis.nextEntry ?: break
                val currentNormalized = entry.name.replace('\\', '/').trimStart('/')
                if (currentNormalized == targetNormalized && !entry.isDirectory) {
                    destFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
                    FileOutputStream(destFile).use { fos ->
                        BufferedOutputStream(fos).use { bos ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = zis.read(buffer)
                                if (read <= 0) break
                                bos.write(buffer, 0, read)
                            }
                        }
                    }
                    zis.closeEntry()
                    return true
                }
                zis.closeEntry()
            }
        }
        return false
    }

    private class NonClosingInputStream(private val delegate: InputStream) : InputStream() {
        override fun read(): Int = delegate.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int = delegate.read(b, off, len)
        override fun close() {
            // Do not close underlying ZipInputStream; caller closes current entry.
        }
    }
}
