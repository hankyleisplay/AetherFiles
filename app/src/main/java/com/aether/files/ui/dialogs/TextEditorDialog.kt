package com.aether.files.ui.dialogs

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aether.files.data.TextVersionEntry
import com.aether.files.ui.TextPreviewUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.util.FormatUtils

@Composable
fun TextEditorDialog(
    state: TextPreviewUiState,
    autoBackupEnabled: Boolean,
    onTextChange: (String) -> Unit,
    onReplaceAll: (find: String, replace: String) -> Int,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    onOpenSystem: () -> Unit,
    onPreviewVersion: (TextVersionEntry) -> Unit = {},
    onRestoreVersion: (TextVersionEntry) -> Unit = {},
    onDismissVersionPreview: () -> Unit = {}
) {
    var showLineNumbers by remember { mutableStateOf(true) }
    var fontSizeSp by remember { mutableFloatStateOf(13f) }
    var showSearchBar by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var replaceNotice by remember { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    fun requestClose() {
        if (state.isDirty) confirmDiscard = true else onDismiss()
    }

    Dialog(
        onDismissRequest = ::requestClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = ::requestClose) {
                            Icon(Icons.Rounded.Close, contentDescription = "關閉")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = (if (state.isDirty) "● " else "") + state.item.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = buildString {
                                append(FormatUtils.formatFileSize(state.item.sizeBytes))
                                state.content?.let {
                                    append(" · ${it.charsetName}")
                                    if (autoBackupEnabled) append(" · .bak")
                                }
                            }
                            Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { showSearchBar = !showSearchBar }) {
                            Icon(Icons.Rounded.FindReplace, "搜尋與取代", tint = if (showSearchBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { showHistory = !showHistory }) {
                            Icon(Icons.Rounded.History, contentDescription = "版本紀錄", tint = if (showHistory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { showLineNumbers = !showLineNumbers }) {
                            Icon(Icons.Rounded.FormatListNumbered, "行號", tint = if (showLineNumbers) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { fontSizeSp = (fontSizeSp - 1.5f).coerceAtLeast(10f) }) {
                            Icon(Icons.Rounded.TextDecrease, "縮小字體")
                        }
                        IconButton(onClick = { fontSizeSp = (fontSizeSp + 1.5f).coerceAtMost(24f) }) {
                            Icon(Icons.Rounded.TextIncrease, "放大字體")
                        }
                        IconButton(
                            onClick = { clipboard.setText(AnnotatedString(state.editedText)) }
                        ) {
                            Icon(Icons.Rounded.ContentCopy, "複製全部")
                        }
                        IconButton(onClick = onSave, enabled = !state.isSaving && state.content != null && !state.content.isTruncated) {
                            if (state.isSaving) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Save, "儲存", tint = if (state.isDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = onOpenSystem) {
                            Icon(Icons.Rounded.OpenInNew, "其他 App", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                state.saveMessage?.let { message ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = if (state.saveFailed) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            AetherTheme.colors.cyanSoftBg
                        }
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.saveFailed) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }

                if (showSearchBar) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = findQuery,
                                    onValueChange = { findQuery = it; replaceNotice = null },
                                    label = { Text("搜尋") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = replaceQuery,
                                    onValueChange = { replaceQuery = it; replaceNotice = null },
                                    label = { Text("取代為") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = replaceNotice ?: if (findQuery.isNotEmpty()) {
                                        "找到 ${Regex(Regex.escape(findQuery), RegexOption.IGNORE_CASE).findAll(state.editedText).count()} 處符合"
                                    } else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = {
                                        val count = onReplaceAll(findQuery, replaceQuery)
                                        replaceNotice = "已取代 $count 處"
                                    },
                                    enabled = findQuery.isNotEmpty()
                                ) {
                                    Text("全部取代")
                                }
                            }
                        }
                    }
                }

                if (showHistory) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("版本紀錄（每次存檔自動建立，最新在前）", style = MaterialTheme.typography.labelLarge)
                            if (state.versions.isEmpty()) {
                                Text(
                                    "尚無版本點：修改後按儲存，下次就能在這裡還原。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                val fmt = remember { SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.TAIWAN) }
                                state.versions.take(10).forEach { entry ->
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            "${fmt.format(Date(entry.savedAtMillis))} · ${FormatUtils.formatFileSize(entry.sizeBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = { onPreviewVersion(entry) }) { Text("預覽") }
                                        TextButton(onClick = { onRestoreVersion(entry) }) { Text("還原") }
                                    }
                                }
                            }
                        }
                    }
                }
                when {
                    state.isLoading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.errorMessage != null -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(state.errorMessage, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    state.content != null -> {
                        if (state.content.isTruncated) {
                            Surface(modifier = Modifier.fillMaxWidth(), color = AetherTheme.colors.warningSoftBg) {
                                Text(
                                    text = "檔案超過 512 KB，僅提供唯讀前段預覽以免覆寫截斷；請改用外部 App 編輯。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AetherTheme.colors.warningColor,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                        val vScroll = rememberScrollState()
                        val hScroll = rememberScrollState()
                        val lineCount = remember(state.editedText) {
                            (state.editedText.count { it == '\n' } + 1).coerceAtLeast(1)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(vScroll)
                                .padding(10.dp)
                        ) {
                            if (showLineNumbers) {
                                Column(
                                    modifier = Modifier.width(38.dp).padding(end = 6.dp),
                                    horizontalAlignment = Alignment.End
                                ) {
                                    for (line in 1..lineCount) {
                                        Text(
                                            text = "$line",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = fontSizeSp.sp,
                                            lineHeight = (fontSizeSp * 1.45f).sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                        )
                                    }
                                }
                            }
                            BasicTextField(
                                value = state.editedText,
                                onValueChange = { if (!state.content.isTruncated) onTextChange(it) },
                                readOnly = state.content.isTruncated,
                                textStyle = TextStyle(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = fontSizeSp.sp,
                                    lineHeight = (fontSizeSp * 1.45f).sp
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(hScroll)
                            )
                        }
                    }
                }
            }
        }
    }

    state.versionPreview?.let { (entry, text) ->
        AlertDialog(
            onDismissRequest = onDismissVersionPreview,
            title = { Text("版本預覽") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val fmt = remember { SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.TAIWAN) }
                    Text(
                        "${fmt.format(Date(entry.savedAtMillis))} · ${FormatUtils.formatFileSize(entry.sizeBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Text(text.take(20000), style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp))
                    }
                }
            },
            confirmButton = {
                Button(onClick = { onRestoreVersion(entry) }) { Text("還原此版本") }
            },
            dismissButton = {
                TextButton(onClick = onDismissVersionPreview) { Text("關閉") }
            }
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("有尚未儲存的變更") },
            text = { Text("確定要放棄編輯內容並離開嗎？") },
            confirmButton = {
                Button(onClick = { confirmDiscard = false; onDismiss() }) { Text("放棄變更") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false; onSave() }) { Text("先儲存") }
            }
        )
    }
}
