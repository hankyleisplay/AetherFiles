package com.aether.files.ui

import com.aether.files.model.FileItem
import com.aether.files.model.OperationProgress
import com.aether.files.model.PathSegment

enum class FileTransferStatus(val label: String) {
    QUEUED("等待中"),
    RUNNING("處理中"),
    CANCELLING("正在取消"),
    COMPLETED("已完成"),
    FAILED("未完成"),
    CANCELLED("已取消")
}

data class FileTransfer(
    val id: Long,
    val items: List<FileItem>,
    val destination: PathSegment,
    val isMove: Boolean,
    val status: FileTransferStatus = FileTransferStatus.QUEUED,
    val handledItems: Int = 0,
    val successfulItems: Int? = null,
    val progress: OperationProgress? = null,
    val error: String? = null
) {
    val canRetry: Boolean
        get() = (status == FileTransferStatus.FAILED || status == FileTransferStatus.CANCELLED) &&
            handledItems < items.size
}
