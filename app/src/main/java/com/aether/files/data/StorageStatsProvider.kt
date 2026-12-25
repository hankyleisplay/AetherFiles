package com.aether.files.data

import android.os.Environment
import android.os.StatFs
import com.aether.files.model.CategoryStorageStat
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.StorageSummary

open class StorageStatsProvider {
    open fun buildSummary(categoryFiles: Map<FileCategory, List<FileItem>>): StorageSummary {
        val (totalBytes, availableBytes) = queryDeviceCapacity()
        val usedBytes = (totalBytes - availableBytes).coerceAtLeast(0L)

        val stats = FileCategory.browsableCategories.map { category ->
            val files = categoryFiles[category].orEmpty()
            val bytes = files.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            CategoryStorageStat(
                category = category,
                itemCount = files.size,
                totalBytes = bytes
            )
        }
        val categorizedBytes = stats.sumOf { it.totalBytes }
        val otherBytes = (usedBytes - categorizedBytes).coerceAtLeast(0L)

        return StorageSummary(
            totalBytes = totalBytes,
            usedBytes = usedBytes,
            availableBytes = availableBytes,
            categoryStats = stats,
            otherBytes = otherBytes
        )
    }

    private fun queryDeviceCapacity(): Pair<Long, Long> {
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes.coerceAtLeast(0L)
            val available = stat.availableBytes.coerceAtLeast(0L)
            total to available
        }.getOrElse { 0L to 0L }
    }
}
