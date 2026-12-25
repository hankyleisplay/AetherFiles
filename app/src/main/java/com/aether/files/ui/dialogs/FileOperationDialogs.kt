package com.aether.files.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aether.files.model.FileItem
import com.aether.files.model.OperationProgress
import com.aether.files.model.TrashEntry
import com.aether.files.util.FormatUtils
import com.aether.files.util.PathUtils

@Composable
fun NewFolderDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    val error = if (name.isNotEmpty()) PathUtils.validateFileName(name) else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新增資料夾") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("資料夾名稱") },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name.trim()) },
                enabled = PathUtils.validateFileName(name) == null
            ) {
                Text("建立")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun RenameDialog(
    item: FileItem,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit
) {
    var name by remember(item.id) { mutableStateOf(item.name) }
    val error = if (name.isNotEmpty()) PathUtils.validateFileName(name) else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重新命名") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("新名稱") },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onRename(name.trim()) },
                enabled = PathUtils.validateFileName(name) == null
            ) {
                Text("確定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun MoveToTrashConfirmDialog(
    items: List<FileItem>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val totalBytes = items.filterNot { it.isDirectory }.sumOf { it.sizeBytes }
    val title = if (items.size == 1) "確定移至回收區？" else "確定刪除 ${items.size} 個項目？"
    val body = buildString {
        if (items.size == 1) {
            append("「${items.first().name}」將會先移至回收區，")
        } else {
            append("選取的 ${items.size} 個項目（已知大小共 ${FormatUtils.formatFileSize(totalBytes)}）將會先移至回收區，")
        }
        append("系統會為您保留 30 天，期間隨時可於「回收區」還原。")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("移至回收區")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun PermanentDeleteConfirmDialog(
    entries: List<TrashEntry>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val title = if (entries.size == 1) "確定永久刪除？" else "確定永久刪除 ${entries.size} 個項目？"
    val body = if (entries.size == 1) {
        "「${entries.first().originalName}」將被永久移除，此操作無法復原。"
    } else {
        "選取的 ${entries.size} 個回收區項目將被永久移除，此操作無法復原。"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("永久刪除")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun EmptyTrashConfirmDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("清空回收區？") },
        text = { Text("這將會永久刪除回收區內的全部 $count 個項目，此操作無法復原。") },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("確定清空")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun FileDetailsDialog(
    item: FileItem,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("詳細資訊") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailRow("名稱", item.name)
                DetailRow("類型", if (item.isDirectory) "資料夾" else item.category.labelZh)
                DetailRow("MIME", item.mimeType)
                if (!item.isDirectory) {
                    DetailRow("大小", "${FormatUtils.formatFileSize(item.sizeBytes)} (${item.sizeBytes} bytes)")
                } else if (item.childCount != null) {
                    DetailRow("項目數量", "${item.childCount} 個項目")
                }
                DetailRow("修改時間", FormatUtils.formatDateTime(item.lastModifiedMillis))
                DetailRow("路徑", item.displayPath)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("關閉") }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(0.28f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun OperationProgressDialog(
    progress: OperationProgress,
    onCancel: () -> Unit
) {
    val fraction = progress.fraction
    AlertDialog(
        onDismissRequest = { /* Keep modal while running; use Cancel button */ },
        title = { Text(progress.type.titleZh) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = progress.currentItemName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (progress.totalItems > 0) {
                        "進度：${progress.completedItems} / ${progress.totalItems} 個項目"
                    } else {
                        "已處理：${progress.completedItems} 個項目"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            if (progress.isCancellable) {
                TextButton(onClick = onCancel) {
                    Text("取消")
                }
            }
        }
    )
}
