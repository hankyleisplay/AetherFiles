package com.aether.files.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aether.files.ui.FileTransfer
import com.aether.files.ui.FileTransferStatus
import com.aether.files.util.FormatUtils

@Composable
fun FileTransfersScreen(
    transfers: List<FileTransfer>,
    onBack: () -> Unit,
    onCancel: (Long) -> Unit,
    onRetry: (Long) -> Unit,
    onClearHistory: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
                Text("檔案操作中心", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (transfers.any {
                    it.status == FileTransferStatus.COMPLETED || it.status == FileTransferStatus.FAILED ||
                        it.status == FileTransferStatus.CANCELLED
                }) {
                    TextButton(onClick = onClearHistory) { Text("清除紀錄") }
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (transfers.isEmpty()) {
                item { Text("在瀏覽頁執行複製或移動後，操作會顯示在這裡。") }
            }
            items(transfers, key = { it.id }) { transfer ->
                FileTransferCard(transfer, onCancel, onRetry)
            }
        }
    }
}

@Composable
private fun FileTransferCard(transfer: FileTransfer, onCancel: (Long) -> Unit, onRetry: (Long) -> Unit) {
    val verb = if (transfer.isMove) "移動" else "複製"
    val total = transfer.items.size
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("$verb $total 個項目", style = MaterialTheme.typography.titleMedium)
            Text("目的地　${transfer.destination.label}", style = MaterialTheme.typography.bodyMedium)
            Text(transfer.status.label, color = MaterialTheme.colorScheme.primary)
            Text("已處理 ${transfer.handledItems} / $total 個項目")
            transfer.successfulItems?.let { count ->
                Text("成功 $count 個，跳過 ${total - count} 個")
            }
            transfer.progress?.takeIf { it.completedItems < total }?.let { progress ->
                Text(progress.currentItemName, style = MaterialTheme.typography.bodySmall)
                if (progress.bytesProcessed > 0) {
                    val sent = FormatUtils.formatFileSize(progress.bytesProcessed)
                    val size = progress.totalBytes.takeIf { it > 0 }?.let(FormatUtils::formatFileSize)
                    Text(if (size == null) "目前項目已傳輸 $sent" else "目前項目已傳輸 $sent / $size")
                }
                val inProgress = if (progress.totalBytes > 0) progress.fraction ?: 0f else 0f
                LinearProgressIndicator(
                    progress = { ((progress.completedItems + inProgress) / total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            transfer.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (transfer.status == FileTransferStatus.RUNNING || transfer.status == FileTransferStatus.QUEUED) {
                TextButton(onClick = { onCancel(transfer.id) }) { Text("取消") }
            } else if (transfer.canRetry) {
                TextButton(onClick = { onRetry(transfer.id) }) { Text("重試未完成項目") }
            }
        }
    }
}
