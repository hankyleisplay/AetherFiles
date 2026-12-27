package com.aether.files.analysis

import com.aether.files.util.HashUtils
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

data class FolderSizeEntry(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val fileCount: Int
)

data class LargeFileEntry(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long
)

data class DuplicateFileGroup(
    val sha256: String,
    val fileSizeBytes: Long,
    val files: List<File>
) {
    val wastedBytes: Long get() = fileSizeBytes * (files.size - 1).coerceAtLeast(0)
}

data class StorageAnalysisReport(
    val rootPath: String,
    val folderRankings: List<FolderSizeEntry>,
    val largeFiles: List<LargeFileEntry>,
    val duplicateGroups: List<DuplicateFileGroup>,
    val scannedFileCount: Int,
    val scannedBytes: Long,
    val skippedTinyDuplicateGroups: Int = 0
)

object StorageAnalyzer {
    suspend fun analyze(
        rootDir: File,
        largeFileThresholdBytes: Long = 50L * 1024L * 1024L,
        maxLargeFiles: Int = 60,
        maxFolderRankings: Int = 30,
        scanDuplicates: Boolean = true,
        onProgress: (scannedFiles: Int, currentPath: String) -> Unit = { _, _ -> }
    ): StorageAnalysisReport {
        val topFolders = mutableListOf<FolderSizeEntry>()
        val largeFiles = mutableListOf<LargeFileEntry>()
        val bySize = mutableMapOf<Long, MutableList<File>>()
        var scannedFiles = 0
        var scannedBytes = 0L

        // 迭代式走訪（不用遞迴）：超多小檔資料夾（如 RetroArch cheats 兩萬多檔）
        // 不會爆堆疊，取消檢查與進度回報也降頻，避免掃描本身變成瓶頸。
        suspend fun walkDir(root: File): Pair<Long, Int> {
            var totalBytes = 0L
            var totalCount = 0
            val stack = ArrayDeque<File>()
            stack.addLast(root)
            while (stack.isNotEmpty()) {
                val dir = stack.removeLast()
                val children = dir.listFiles() ?: continue
                for (child in children) {
                    if (child.isDirectory) {
                        stack.addLast(child)
                    } else if (child.isFile) {
                        val len = child.length().coerceAtLeast(0L)
                        totalBytes += len
                        totalCount++
                        scannedFiles++
                        scannedBytes += len
                        if (scannedFiles % 500 == 0) {
                            currentCoroutineContext().ensureActive()
                            onProgress(scannedFiles, child.absolutePath)
                        }
                        if (len >= largeFileThresholdBytes) {
                            largeFiles.add(LargeFileEntry(child.absolutePath, child.name, len, child.lastModified()))
                        }
                        if (scanDuplicates && len > 0L) {
                            bySize.getOrPut(len) { mutableListOf() }.add(child)
                        }
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            onProgress(scannedFiles, root.absolutePath)
            return totalBytes to totalCount
        }

        val children = rootDir.listFiles().orEmpty()
        for (child in children) {
            currentCoroutineContext().ensureActive()
            if (child.isDirectory) {
                val (size, count) = walkDir(child)
                topFolders.add(FolderSizeEntry(child.absolutePath, child.name, size, count))
            } else if (child.isFile) {
                val len = child.length().coerceAtLeast(0L)
                scannedFiles++
                scannedBytes += len
                if (len >= largeFileThresholdBytes) {
                    largeFiles.add(LargeFileEntry(child.absolutePath, child.name, len, child.lastModified()))
                }
                if (scanDuplicates && len > 0L) {
                    bySize.getOrPut(len) { mutableListOf() }.add(child)
                }
            }
        }

        val (duplicateGroups, skippedTiny) = if (scanDuplicates) {
            detectDuplicates(bySize) { currentPath ->
                onProgress(scannedFiles, currentPath)
            }
        } else {
            emptyList<DuplicateFileGroup>() to 0
        }

        return StorageAnalysisReport(
            rootPath = rootDir.absolutePath,
            folderRankings = topFolders.sortedByDescending { it.sizeBytes }.take(maxFolderRankings),
            largeFiles = largeFiles.sortedByDescending { it.sizeBytes }.take(maxLargeFiles),
            duplicateGroups = duplicateGroups,
            scannedFileCount = scannedFiles,
            scannedBytes = scannedBytes,
            skippedTinyDuplicateGroups = skippedTiny
        )
    }

    suspend fun detectDuplicatesInDirectory(
        rootDir: File,
        onProgress: (scannedFiles: Int, currentPath: String) -> Unit = { _, _ -> }
    ): List<DuplicateFileGroup> {
        val bySize = mutableMapOf<Long, MutableList<File>>()
        var count = 0
        suspend fun walk(dir: File) {
            currentCoroutineContext().ensureActive()
            val children = dir.listFiles() ?: return
            for (child in children) {
                currentCoroutineContext().ensureActive()
                if (child.isDirectory) walk(child)
                else if (child.isFile && child.length() > 0L) {
                    count++
                    bySize.getOrPut(child.length()) { mutableListOf() }.add(child)
                    if (count % 50 == 0) onProgress(count, child.absolutePath)
                }
            }
        }
        walk(rootDir)
        return detectDuplicates(bySize) { onProgress(count, it) }.first
    }

    private suspend fun detectDuplicates(
        bySize: Map<Long, List<File>>,
        onHashing: (String) -> Unit
    ): Pair<List<DuplicateFileGroup>, Int> {
        val groups = mutableListOf<DuplicateFileGroup>()
        var skippedTiny = 0
        for ((size, candidates) in bySize) {
            currentCoroutineContext().ensureActive()
            if (candidates.size < 2) continue
            // 超多同大小小檔（cheats/快取類）逐一雜湊是掃描最慢的一段，
            // 且可省空間極小；跳過並在報告誠實標示跳過組數。
            if (size < 64L * 1024L && candidates.size > 200) {
                skippedTiny++
                continue
            }

            // Stage 1: quick partial hash (head + tail 64KB)
            val byPartial = mutableMapOf<String, MutableList<File>>()
            for (file in candidates) {
                currentCoroutineContext().ensureActive()
                val partial = runCatching { HashUtils.computeQuickPartialHash(file) }.getOrNull() ?: continue
                byPartial.getOrPut(partial) { mutableListOf() }.add(file)
            }

            // Stage 2: full SHA-256 verification
            for ((_, partialGroup) in byPartial) {
                if (partialGroup.size < 2) continue
                val byFull = mutableMapOf<String, MutableList<File>>()
                for (file in partialGroup) {
                    currentCoroutineContext().ensureActive()
                    onHashing(file.absolutePath)
                    val full = runCatching {
                        HashUtils.computeFileHashes(file).sha256
                    }.getOrNull() ?: continue
                    byFull.getOrPut(full) { mutableListOf() }.add(file)
                }
                for ((hash, exact) in byFull) {
                    if (exact.size >= 2) {
                        groups.add(
                            DuplicateFileGroup(
                                sha256 = hash,
                                fileSizeBytes = size,
                                files = exact.sortedBy { it.absolutePath }
                            )
                        )
                    }
                }
            }
        }
        return groups.sortedByDescending { it.wastedBytes } to skippedTiny
    }
}
