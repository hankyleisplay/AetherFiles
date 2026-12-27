package com.aether.files.ui.dialogs

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aether.files.ui.ArchiveBrowserUiState
import com.aether.files.util.FormatUtils
import com.aether.files.util.PathUtils

@Composable
fun ArchiveBrowserDialog(
    state: ArchiveBrowserUiState,
    defaultExtractDirPath: String = "",
    onRetryWithPassword: (String) -> Unit,
    onExtractAll: (targetFolderName: String, password: String?, targetDirPath: String?) -> Unit,
    onExtractSingle: (entryName: String, password: String?, targetDirPath: String?) -> Unit,
    onOpenSystem: () -> Unit,
    onDismiss: () -> Unit,
    onPreviewEntry: (entryName: String, password: String?) -> Unit = { _, _ -> },
    onDismissPreview: () -> Unit = {}
) {
    val defaultFolder = state.item.name
        .removeSuffix(".tar.gz").removeSuffix(".tar.bz2").removeSuffix(".tar.xz")
        .substringBeforeLast('.')
        .ifBlank { "已解壓縮" }
    var targetFolder by remember(state.item.id) { mutableStateOf(defaultFolder) }
    var targetDirPath by remember(state.item.id, defaultExtractDirPath) { mutableStateOf(defaultExtractDirPath) }
    var password by remember(state.item.id) { mutableStateOf("") }
    var filter by remember(state.item.id) { mutableStateOf("") }
    val folderError = if (targetFolder.isNotEmpty()) PathUtils.validateFileName(targetFolder) else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "${state.format.displayName} · ${state.item.name}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    state.isLoading -> {
                        Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.isUnsupportedRar -> {
                        Text(
                            text = state.errorMessage ?: "RAR 格式受專有授權限制，不支援內建解壓，請改用外部 App 開啟。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    state.needsPassword -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(state.errorMessage ?: "此壓縮檔受密碼保護", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("輸入壓縮檔密碼") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(onClick = { onRetryWithPassword(password) }, enabled = password.isNotEmpty()) {
                            Text("解鎖並檢視")
                        }
                    }
                    state.errorMessage != null -> {
                        Text(state.errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    else -> {
                        Text(
                            text = "內含 ${state.entries.size} 個項目 · ${FormatUtils.formatFileSize(state.item.sizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = filter,
                            onValueChange = { filter = it },
                            label = { Text("篩選檔案名稱") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        HorizontalDivider()
                        val filtered = state.entries.filter { filter.isBlank() || it.name.contains(filter, ignoreCase = true) }
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(filtered.take(150)) { entry ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = entry.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!entry.isDirectory) {
                                        if (entry.sizeBytes > 0L) {
                                            Text(FormatUtils.formatFileSize(entry.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        IconButton(
                                            onClick = {
                                                onPreviewEntry(entry.name, password.takeIf { it.isNotEmpty() })
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Rounded.Visibility, "不解壓預覽", modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                onExtractSingle(
                                                    entry.name,
                                                    password.takeIf { it.isNotEmpty() },
                                                    targetDirPath.trim().takeIf { it.isNotEmpty() }
                                                )
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Rounded.Download, "解壓此檔", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = targetDirPath,
                            onValueChange = { targetDirPath = it },
                            label = { Text("解壓目標目錄路徑（留空用預設目錄）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = targetFolder,
                            onValueChange = { targetFolder = it },
                            label = { Text("解壓縮全部至子資料夾") },
                            singleLine = true,
                            isError = folderError != null,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (!state.isUnsupportedRar && !state.needsPassword && !state.isLoading && state.errorMessage == null) {
                Button(
                    onClick = {
                        onExtractAll(
                            targetFolder.trim(),
                            password.takeIf { it.isNotEmpty() },
                            targetDirPath.trim().takeIf { it.isNotEmpty() }
                        )
                    },
                    enabled = PathUtils.validateFileName(targetFolder) == null
                ) {
                    Text("解壓全部")
                }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onDismiss(); onOpenSystem() }) { Text("其他 App") }
                TextButton(onClick = onDismiss) { Text("關閉") }
            }
        }
    )

    if (state.previewEntryName != null) {
        AlertDialog(
            onDismissRequest = onDismissPreview,
            title = {
                Text(
                    text = state.previewEntryName.substringAfterLast('/'),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        state.isPreviewLoading -> {
                            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        state.previewError != null -> {
                            Text(state.previewError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        state.previewImageBytes != null -> {
                            val bitmap = remember(state.previewImageBytes) {
                                runCatching {
                                    android.graphics.BitmapFactory.decodeByteArray(
                                        state.previewImageBytes, 0, state.previewImageBytes.size
                                    )
                                }.getOrNull()
                            }
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = state.previewEntryName,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxWidth().fillMaxHeight()
                                )
                            } else {
                                Text("圖片解碼失敗（可能超過 2MB 預覽上限）", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        state.previewText != null -> {
                            Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                                Text(state.previewText.take(30000), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissPreview) { Text("關閉預覽") }
            }
        )
    }
}
