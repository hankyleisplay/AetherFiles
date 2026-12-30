package com.aether.files.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aether.files.model.FileItem
import com.aether.files.model.StorageSource
import com.aether.files.ui.CreateItemMode
import com.aether.files.util.BatchRenameRule
import com.aether.files.util.BatchRenamer
import com.aether.files.util.ConflictAction
import com.aether.files.util.FileHashes
import com.aether.files.util.FormatUtils
import com.aether.files.util.PathUtils

@Composable
fun CreateItemDialog(
    mode: CreateItemMode,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    val error = if (name.isNotEmpty()) PathUtils.validateFileName(name) else null
    val isFolder = mode == CreateItemMode.FOLDER

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isFolder) "新增資料夾" else "新增檔案") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(if (isFolder) "資料夾名稱" else "檔案名稱（例：notes.txt）") },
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
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
fun ConflictResolutionDialog(
    itemName: String,
    canOverwrite: Boolean,
    onResolve: (ConflictAction, Boolean) -> Unit
) {
    var applyAll by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { onResolve(ConflictAction.SKIP, false) },
        title = { Text("同名檔案衝突") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("目標資料夾已存在「$itemName」，請選擇處理方式：")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = applyAll, onCheckedChange = { applyAll = it })
                    Text("全部套用此決定", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { onResolve(ConflictAction.SKIP, applyAll) }) { Text("跳過") }
                OutlinedButton(onClick = { onResolve(ConflictAction.KEEP_BOTH, applyAll) }) { Text("保留兩份") }
                if (canOverwrite) {
                    Button(onClick = { onResolve(ConflictAction.OVERWRITE, applyAll) }) { Text("覆蓋") }
                }
            }
        }
    )
}

@Composable
fun BatchRenameDialog(
    items: List<FileItem>,
    onDismiss: () -> Unit,
    onConfirm: (BatchRenameRule) -> Unit
) {
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var useSequence by remember { mutableStateOf(true) }
    var startNumText by remember { mutableStateOf("1") }
    var padText by remember { mutableStateOf("2") }

    val rule = BatchRenameRule(
        prefix = prefix,
        suffix = suffix,
        find = find,
        replace = replace,
        useSequence = useSequence,
        startNumber = startNumText.toIntOrNull() ?: 1,
        paddingDigits = padText.toIntOrNull() ?: 2
    )
    val previews = remember(items, rule) { BatchRenamer.preview(items.map { it.name }, rule) }
    val hasError = previews.any { it.isInvalid || it.isDuplicate }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("批次重新命名（${items.size} 項）") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(prefix, { prefix = it }, label = { Text("前綴") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(suffix, { suffix = it }, label = { Text("後綴") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(find, { find = it }, label = { Text("尋找") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(replace, { replace = it }, label = { Text("取代") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(checked = useSequence, onCheckedChange = { useSequence = it })
                    Text("加上序號", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(startNumText, { startNumText = it.filter(Char::isDigit) }, label = { Text("起始") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(padText, { padText = it.filter(Char::isDigit) }, label = { Text("位數") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                HorizontalDivider()
                Text("預覽：", style = MaterialTheme.typography.labelLarge)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 150.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(previews) { p ->
                        Text(
                            text = "${p.originalName} → ${p.newName}" + when {
                                p.isInvalid -> "（無效）"
                                p.isDuplicate -> "（重複）"
                                else -> ""
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (p.isInvalid || p.isDuplicate) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(rule) }, enabled = !hasError) { Text("套用更名") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
fun OpenAsDialog(
    item: FileItem,
    onSelectType: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        "text" to "文字／編輯器",
        "image" to "圖片檢視",
        "video" to "影片播放器",
        "audio" to "音訊播放器",
        "pdf" to "PDF 檢視器",
        "archive" to "壓縮檔瀏覽",
        "apk" to "APK 檢視／安裝",
        "other" to "交給其他系統 App"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("選擇開啟方式") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                options.forEach { (key, label) ->
                    OutlinedButton(onClick = { onSelectType(key) }, modifier = Modifier.fillMaxWidth()) {
                        Text(label)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
fun SystemDeleteConfirmDialog(
    items: List<FileItem>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    var acknowledged by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("⚠️ 確定刪除系統／特權路徑檔案？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("此操作會直接執行刪除（不會經過回收區），請再次核對完整路徑：")
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 150.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(items) { item ->
                        Text(
                            text = item.uri,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = acknowledged, onCheckedChange = { acknowledged = it })
                    Text("我確認上述路徑無誤，並承擔刪除風險", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = acknowledged,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("永久刪除")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
fun EnhancedFileDetailsDialog(
    item: FileItem,
    hashes: FileHashes?,
    isComputingHashes: Boolean,
    onComputeHashes: () -> Unit,
    onChmod: (String) -> Unit,
    onChown: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var permsInput by remember(item.id) { mutableStateOf("644") }
    var ownerInput by remember(item.id) { mutableStateOf(item.owner ?: "system:system") }
    val isPrivileged = item.source == StorageSource.ROOT || item.source == StorageSource.SHIZUKU
    val localAttrs = remember(item.id, item.uri, item.source) {
        if (item.source == StorageSource.LOCAL_FILE) {
            runCatching {
                val path = java.io.File(item.uri).toPath()
                val basic = runCatching {
                    java.nio.file.Files.readAttributes(path, java.nio.file.attribute.BasicFileAttributes::class.java)
                }.getOrNull()
                val posix = runCatching {
                    java.nio.file.Files.readAttributes(path, java.nio.file.attribute.PosixFileAttributes::class.java)
                }.getOrNull()
                val createdMs = basic?.creationTime()?.toMillis()?.takeIf { it > 0L }
                val permsStr = posix?.permissions()?.let {
                    java.nio.file.attribute.PosixFilePermissions.toString(it)
                }
                createdMs to permsStr
            }.getOrNull()
        } else {
            null
        }
    }
    val displayPerms = item.permissions ?: localAttrs?.second

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("檔案屬性與雜湊") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EnhancedDetailRow("名稱", item.name)
                EnhancedDetailRow("完整路徑", item.uri)
                EnhancedDetailRow("類型", if (item.isDirectory) "資料夾" else item.category.labelZh)
                EnhancedDetailRow("MIME", item.mimeType)
                if (!item.isDirectory) {
                    EnhancedDetailRow("大小", "${FormatUtils.formatFileSize(item.sizeBytes)} (${item.sizeBytes} bytes)")
                }
                localAttrs?.first?.let { createdMs ->
                    EnhancedDetailRow("建立時間", FormatUtils.formatDateTime(createdMs))
                }
                EnhancedDetailRow("修改時間", FormatUtils.formatDateTime(item.lastModifiedMillis))
                displayPerms?.let { EnhancedDetailRow("權限位元", it) }
                item.owner?.let { EnhancedDetailRow("擁有者", it) }
                item.symlinkTarget?.let { EnhancedDetailRow("符號連結", it) }

                if (!item.isDirectory) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("檔案雜湊值", style = MaterialTheme.typography.titleSmall)
                        if (isComputingHashes) {
                            CircularProgressIndicator(modifier = Modifier.padding(4.dp), strokeWidth = 2.dp)
                        } else if (hashes == null) {
                            TextButton(onClick = onComputeHashes) { Text("計算 MD5/SHA") }
                        }
                    }
                    hashes?.let { h ->
                        HashCopyRow("MD5", h.md5) { clipboard.setText(AnnotatedString(h.md5)) }
                        HashCopyRow("SHA-1", h.sha1) { clipboard.setText(AnnotatedString(h.sha1)) }
                        HashCopyRow("SHA-256", h.sha256) { clipboard.setText(AnnotatedString(h.sha256)) }
                    }
                }

                if (isPrivileged && item.source == StorageSource.ROOT) {
                    HorizontalDivider()
                    Text("Root 權限／擁有者調整", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(permsInput, { permsInput = it }, label = { Text("chmod") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { onChmod(permsInput) }) { Text("套用") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(ownerInput, { ownerInput = it }, label = { Text("chown") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { onChown(ownerInput) }) { Text("套用") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("關閉") } }
    )
}

@Composable
private fun EnhancedDetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(0.28f))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun HashCopyRow(label: String, hex: String, onCopy: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onCopy) { Text("複製") }
        }
        Text(hex, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
    }
}
