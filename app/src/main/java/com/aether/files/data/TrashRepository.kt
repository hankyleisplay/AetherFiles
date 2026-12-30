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
    private val pendingDeletes = mutableSetOf<String>()
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    @Synchronized
    open fun listEntries(): List<TrashEntry> {
        ensureRootDir()
        return runCatching { readEntries().filterNot { it.id in pendingDeletes } }.getOrDefault(emptyList())
    }

    private fun readEntries(): List<TrashEntry> {
        if (!indexFile.exists()) return emptyList()
        return json.decodeFromString<List<TrashEntry>>(indexFile.readText(Charsets.UTF_8))
            .sortedByDescending { it.trashedAtMillis }
    }

    @Synchronized
    open fun purgeExpired(nowMillis: Long = clock()): Int {
        val current = readEntries()
        val removed = current.filter {
            it.id !in pendingDeletes && it.isExpired(nowMillis) && entryDir(it.id).deleteTreeWithoutFollowingLinks()
        }
        if (removed.isNotEmpty()) saveEntries(current - removed.toSet())
        return removed.size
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
        return stageStreamToTrash(
            originalName = sourceFile.name,
            originalUri = sourceFile.absolutePath,
            originalParentUri = originalParentUri,
            originalDisplayPath = originalDisplayPath,
            source = source,
            isDirectory = sourceFile.isDirectory,
            sizeBytes = 0,
            mimeType = mimeType,
            writePayload = { copyRecursivelyCancellable(sourceFile, it, onBytesCopied) },
            deleteOriginal = { sourceFile.deleteTreeWithoutFollowingLinks() }
        )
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

        var indexed = false
        try {
            writePayload(targetPayload)
            val actualSize = if (sizeBytes > 0L) sizeBytes else computeSize(targetPayload)
            currentCoroutineContext().ensureActive()
            check(targetPayload.exists()) { "找不到回收區備份：$originalName" }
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
            registerPendingDelete(entry)
            indexed = true
            check(deleteOriginal()) {
                "無法完整移除「$originalName」，備份已保留在回收區"
            }
            return entry
        } catch (t: Throwable) {
            if (!indexed) entryDir(id).deleteRecursively()
            throw t
        } finally {
            synchronized(this) { pendingDeletes.remove(id) }
        }
    }

    fun payloadFileFor(entryId: String): File = File(entryDir(entryId), "payload")

    @Synchronized
    fun removeEntry(entryId: String): Boolean {
        check(entryId !in pendingDeletes) { "此項目正在移至回收區" }
        val current = readEntries()
        val updated = current.filterNot { it.id == entryId }
        val existed = updated.size != current.size
        check(entryDir(entryId).deleteTreeWithoutFollowingLinks()) { "無法完整刪除回收區項目" }
        if (existed) {
            saveEntries(updated)
        }
        return existed
    }

    @Synchronized
    fun emptyTrash(): Int {
        val current = readEntries()
        val removable = current.filterNot { it.id in pendingDeletes }
        val removed = removable.filter { entryDir(it.id).deleteTreeWithoutFollowingLinks() }
        if (removed.isNotEmpty()) saveEntries(current - removed.toSet())
        check(removed.size == removable.size) { "已刪除 ${removed.size} 個項目，部分回收區項目無法完整移除" }
        return removed.size
    }

    @Synchronized
    private fun registerPendingDelete(entry: TrashEntry) {
        saveEntries(listOf(entry) + readEntries())
        pendingDeletes.add(entry.id)
    }

    @Synchronized
    private fun saveEntries(entries: List<TrashEntry>) {
        ensureRootDir()
        val tmp = File(trashRootDir, "trash_index.json.tmp")
        FileOutputStream(tmp).use { output ->
            output.write(json.encodeToString(entries).toByteArray(Charsets.UTF_8))
            output.fd.sync()
        }
        check(tmp.renameTo(indexFile)) { "無法儲存回收區索引" }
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
        check(!java.nio.file.Files.isSymbolicLink(source.toPath())) { "無法備份符號連結：${source.name}" }
        if (source.isDirectory) {
            if (!target.exists() && !target.mkdirs()) {
                throw IllegalStateException("無法建立回收區暫存資料夾：${source.name}")
            }
            val children = source.listFiles() ?: error("無法讀取資料夾：${source.name}")
            for (child in children) {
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
