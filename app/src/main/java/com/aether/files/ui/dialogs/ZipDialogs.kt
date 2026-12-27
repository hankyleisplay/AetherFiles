package com.aether.files.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aether.files.model.FileItem
import com.aether.files.ui.ZipExtractUiState
import com.aether.files.util.FormatUtils
import com.aether.files.util.PathUtils

@Composable
fun ZipCompressDialog(
    items: List<FileItem>,
    onDismiss: () -> Unit,
    onConfirm: (zipName: String, password: String?) -> Unit
) {
    val defaultName = if (items.size == 1) {
        items.first().name.substringBeforeLast('.')
    } else {
        "AetherArchive"
    }
    var zipName by remember(items) { mutableStateOf(defaultName) }
    var password by remember(items) { mutableStateOf("") }
    val normalized = zipName.trim().let { if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip" }
    val error = if (zipName.isNotEmpty()) PathUtils.validateFileName(normalized) else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("壓縮為 ZIP") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "將壓縮選取的 ${items.size} 個項目到目前資料夾。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = zipName,
                    onValueChange = { zipName = it },
                    label = { Text("壓縮檔名稱") },
                    suffix = { if (!zipName.endsWith(".zip", ignoreCase = true)) Text(".zip") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密碼保護（選填，AES-256）") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(normalized, password.takeIf { it.isNotEmpty() }) },
                enabled = PathUtils.validateFileName(normalized) == null
            ) {
                Text("開始壓縮")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun ZipExtractDialog(
    state: ZipExtractUiState,
    onDismiss: () -> Unit,
    onExtract: (String) -> Unit,
    onOpenSystem: () -> Unit
) {
    val defaultFolder = state.item.name.removeSuffix(".zip").ifBlank { "已解壓縮" }
    var targetFolder by remember(state.item.id) { mutableStateOf(defaultFolder) }
    val validationError = if (targetFolder.isNotEmpty()) PathUtils.validateFileName(targetFolder) else null
    val totalUncompressed = state.entries.sumOf { it.sizeBytes }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = state.item.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when {
                    state.isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    state.errorMessage != null -> {
                        Text(
                            text = state.errorMessage,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    else -> {
                        Text(
                            text = "內含 ${state.entries.size} 個項目" +
                                if (totalUncompressed > 0L) " · 預估 ${FormatUtils.formatFileSize(totalUncompressed)}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider()
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(state.entries.take(80)) { entry ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (entry.isDirectory) Icons.Rounded.Folder
                                        else Icons.Rounded.InsertDriveFile,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = entry.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!entry.isDirectory && entry.sizeBytes > 0L) {
                                        Text(
                                            text = FormatUtils.formatFileSize(entry.sizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (state.entries.size > 80) {
                                item {
                                    Text(
                                        text = "… 以及其餘 ${state.entries.size - 80} 個項目",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        OutlinedTextField(
                            value = targetFolder,
                            onValueChange = { targetFolder = it },
                            label = { Text("解壓縮至資料夾") },
                            singleLine = true,
                            isError = validationError != null,
                            supportingText = validationError?.let { { Text(it) } },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onExtract(targetFolder.trim()) },
                enabled = !state.isLoading && state.errorMessage == null && PathUtils.validateFileName(targetFolder) == null
            ) {
                Text("解壓縮至此")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onDismiss(); onOpenSystem() }) {
                    Text("其他 App")
                }
                TextButton(onClick = onDismiss) {
                    Text("關閉")
                }
            }
        }
    )
}
