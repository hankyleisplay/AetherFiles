package com.aether.files.data

import com.aether.files.model.StorageSource
import com.aether.files.model.TRASH_RETENTION_MILLIS
import com.aether.files.model.TrashEntry
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

open class TrashRepository(
    private val trashRootDir: File,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val indexFile: File = File(trashRootDir, "trash_index.json")
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    @Synchronized
    open fun listEntries(): List<TrashEntry> {
        ensureRootDir()
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<TrashEntry>>(indexFile.readText(Charsets.UTF_8))
                .sortedByDescending { it.trashedAtMillis }
        }.getOrElse { emptyList() }
    }

    @Synchronized
    open fun purgeExpired(nowMillis: Long = clock()): Int {
        val current = listEntries()
        val (expired, retained) = current.partition { it.isExpired(nowMillis) }
        if (expired.isEmpty()) return 0

        for (entry in expired) {
            entryDir(entry.id).deleteRecursively()
        }
        saveEntries(retained)
        return expired.size
    }

    suspend fun stageFileToTrash(
        sourceFile: File,
        originalParentUri: String,
        originalDisplayPath: String,
        source: StorageSource = StorageSource.LOCAL_FILE,
        mimeType: String = "application/octet-stream",
        onBytesCopied: (Long) -> Unit = {}
    ): TrashEntry {
        if (!sourceFile.exists()) {
            throw IllegalStateException("找不到要刪除的項目：${sourceFile.name}")
        }
        ensureRootDir()
        val id = UUID.randomUUID().toString()
        val now = clock()
        val targetPayload = payloadFileFor(id)
        val isDirectory = sourceFile.isDirectory
        val totalSize = computeSize(sourceFile)

        try {
            copyRecursivelyCancellable(sourceFile, targetPayload, onBytesCopied)
            val deleted = if (isDirectory) {
                sourceFile.deleteRecursively()
            } else {
                sourceFile.delete()
            }
            if (!deleted && sourceFile.exists()) {
                throw IllegalStateException("無法移除原始項目：${sourceFile.name}")
            }
        } catch (t: Throwable) {
            entryDir(id).deleteRecursively()
            throw t
        }

        val entry = TrashEntry(
            id = id,
            originalName = sourceFile.name,
            originalUri = sourceFile.absolutePath,
            originalParentUri = originalParentUri,
            originalDisplayPath = originalDisplayPath,
            sourceName = source.name,
            isDirectory = isDirectory,
            sizeBytes = totalSize,
            mimeType = mimeType,
            trashedAtMillis = now,
            expiresAtMillis = now + TRASH_RETENTION_MILLIS
        )
        addEntry(entry)
        return entry
    }

    suspend fun stageStreamToTrash(
        originalName: String,
        originalUri: String,
        originalParentUri: String,
        originalDisplayPath: String,
        source: StorageSource,
        isDirectory: Boolean,
        sizeBytes: Long,
        mimeType: String,
        writePayload: suspend (File) -> Unit,
        deleteOriginal: suspend () -> Boolean
    ): TrashEntry {
        ensureRootDir()
        val id = UUID.randomUUID().toString()
        val now = clock()
        val targetPayload = payloadFileFor(id)
        targetPayload.parentFile?.mkdirs()

        try {
            writePayload(targetPayload)
            val actualSize = if (sizeBytes > 0L) sizeBytes else computeSize(targetPayload)
            val removed = deleteOriginal()
            if (!removed) {
                throw IllegalStateException("無法移除原始項目：$originalName")
            }
            val entry = TrashEntry(
                id = id,
                originalName = originalName,
                originalUri = originalUri,
                originalParentUri = originalParentUri,
                originalDisplayPath = originalDisplayPath,
                sourceName = source.name,
                isDirectory = isDirectory,
                sizeBytes = actualSize,
                mimeType = mimeType,
                trashedAtMillis = now,
                expiresAtMillis = now + TRASH_RETENTION_MILLIS
            )
            addEntry(entry)
            return entry
        } catch (t: Throwable) {
            entryDir(id).deleteRecursively()
            throw t
        }
    }

    fun payloadFileFor(entryId: String): File = File(entryDir(entryId), "payload")

    @Synchronized
    fun removeEntry(entryId: String): Boolean {
        val current = listEntries()
        val updated = current.filterNot { it.id == entryId }
        val existed = updated.size != current.size
        entryDir(entryId).deleteRecursively()
        if (existed) {
            saveEntries(updated)
        }
        return existed
    }

    @Synchronized
    fun emptyTrash(): Int {
        val current = listEntries()
        for (entry in current) {
            entryDir(entry.id).deleteRecursively()
        }
        // Clean any orphaned folders inside trash root
        trashRootDir.listFiles().orEmpty()
            .filter { it.isDirectory }
            .forEach { it.deleteRecursively() }
        saveEntries(emptyList())
        return current.size
    }

    @Synchronized
    private fun addEntry(entry: TrashEntry) {
        val current = listEntries().toMutableList()
        current.add(0, entry)
        saveEntries(current)
    }

    @Synchronized
    private fun saveEntries(entries: List<TrashEntry>) {
        ensureRootDir()
        val tmp = File(trashRootDir, "trash_index.json.tmp")
        tmp.writeText(json.encodeToString(entries), Charsets.UTF_8)
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeText(json.encodeToString(entries), Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun entryDir(entryId: String): File = File(trashRootDir, entryId)

    private fun ensureRootDir() {
        if (!trashRootDir.exists()) {
            trashRootDir.mkdirs()
        }
    }

    private suspend fun copyRecursivelyCancellable(
        source: File,
        target: File,
        onBytesCopied: (Long) -> Unit
    ) {
        currentCoroutineContext().ensureActive()
        if (source.isDirectory) {
            if (!target.exists() && !target.mkdirs()) {
                throw IllegalStateException("無法建立回收區暫存資料夾：${source.name}")
            }
            for (child in source.listFiles().orEmpty()) {
                copyRecursivelyCancellable(child, File(target, child.name), onBytesCopied)
            }
        } else {
            target.parentFile?.let { parent ->
                if (!parent.exists()) parent.mkdirs()
            }
            val buffer = ByteArray(64 * 1024)
            FileInputStream(source).use { input ->
                FileOutputStream(target).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        onBytesCopied(read.toLong())
                    }
                }
            }
        }
    }

    private fun computeSize(file: File): Long {
        if (!file.exists()) return 0L
        if (!file.isDirectory) return file.length().coerceAtLeast(0L)
        return file.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length().coerceAtLeast(0L) }
    }
}
