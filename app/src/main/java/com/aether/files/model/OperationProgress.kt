package com.aether.files.model

enum class OperationType(val titleZh: String) {
    COPY("正在複製"),
    MOVE("正在移動"),
    TRASH("正在移至回收區"),
    RESTORE("正在還原"),
    PERMANENT_DELETE("正在永久刪除"),
    ZIP_COMPRESS("正在壓縮 ZIP"),
    ZIP_EXTRACT("正在解壓縮 ZIP"),
    ARCHIVE_EXTRACT("正在解壓縮封存檔"),
    BATCH_RENAME("正在批次重新命名"),
    VAULT_IMPORT("正在加密移入保險箱"),
    VAULT_EXPORT("正在解密匯出保險箱"),
    APK_EXTRACT("正在萃取 APK")
}

data class OperationProgress(
    val type: OperationType,
    val currentItemName: String,
    val completedItems: Int,
    val totalItems: Int,
    val bytesProcessed: Long = 0L,
    val totalBytes: Long = 0L,
    val isCancellable: Boolean = true
) {
    val fraction: Float?
        get() = when {
            totalBytes > 0L -> (bytesProcessed.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            totalItems > 0 -> (completedItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
            else -> null
        }
}

data class ClipboardState(
    val items: List<FileItem>,
    val isCut: Boolean
)
