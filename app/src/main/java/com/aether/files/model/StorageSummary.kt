package com.aether.files.model

data class CategoryStorageStat(
    val category: FileCategory,
    val itemCount: Int,
    val totalBytes: Long
)

data class StorageSummary(
    val totalBytes: Long,
    val usedBytes: Long,
    val availableBytes: Long,
    val categoryStats: List<CategoryStorageStat>,
    val otherBytes: Long
) {
    val usedFraction: Float
        get() = if (totalBytes <= 0L) 0f else (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)

    companion object {
        val EMPTY = StorageSummary(
            totalBytes = 0L,
            usedBytes = 0L,
            availableBytes = 0L,
            categoryStats = FileCategory.browsableCategories.map {
                CategoryStorageStat(it, 0, 0L)
            },
            otherBytes = 0L
        )
    }
}
