package com.aether.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aether.files.ui.StorageAnalyzerUiState
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.util.FormatUtils
import java.io.File

@Composable
fun StorageAnalyzerScreen(
    state: StorageAnalyzerUiState,
    onBack: () -> Unit,
    onThresholdChange: (Int) -> Unit,
    onStartScan: () -> Unit,
    onCancelScan: () -> Unit,
    onDeleteSelectedDuplicates: (List<File>) -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }
    val selectedDupPaths = remember { mutableStateMapOf<String, File>() }
    val extended = AetherTheme.colors

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
                Text("儲存空間分析", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extended.cardBorder)
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("大檔案門檻：", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(10, 50, 100, 500).forEach { mb ->
                        FilterChip(state.largeFileThresholdMb == mb, { onThresholdChange(mb) }, label = { Text("${mb}MB") })
                    }
                }
                if (state.isScanning) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("已掃描 ${state.scannedFiles} 個檔案…", style = MaterialTheme.typography.bodySmall)
                    Text(state.currentPath, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = onCancelScan, modifier = Modifier.fillMaxWidth()) { Text("取消掃描") }
                } else {
                    Button(onClick = onStartScan, modifier = Modifier.fillMaxWidth()) { Text("開始分析儲存空間") }
                }
                state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        }

        val report = state.report
        if (report != null && report.skippedTinyDuplicateGroups > 0) {
            Text(
                text = "已跳過 ${report.skippedTinyDuplicateGroups} 組超多同大小小檔的重複雜湊（加速掃描，可省空間極小）。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp)
            )
        }
        if (report != null) {
            PrimaryTabRow(selectedTabIndex = activeTab) {
                Tab(activeTab == 0, { activeTab = 0 }, text = { Text("資料夾排行") })
                Tab(activeTab == 1, { activeTab = 1 }, text = { Text("大檔案 (${report.largeFiles.size})") })
                Tab(activeTab == 2, { activeTab = 2 }, text = { Text("重複 (${report.duplicateGroups.size})") })
            }

            if (activeTab == 2 && selectedDupPaths.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("已勾選 ${selectedDupPaths.size} 個重複檔案", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = {
                        val targets = selectedDupPaths.values.toList()
                        selectedDupPaths.clear()
                        onDeleteSelectedDuplicates(targets)
                    }) { Text("移至回收區") }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (activeTab) {
                    0 -> {
                        val maxFolderBytes = report.folderRankings.firstOrNull()?.sizeBytes?.coerceAtLeast(1L) ?: 1L
                        items(report.folderRankings, key = { it.path }) { folder ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, extended.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(folder.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Text(FormatUtils.formatFileSize(folder.sizeBytes), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                    }
                                    LinearProgressIndicator(
                                        progress = { (folder.sizeBytes.toFloat() / maxFolderBytes.toFloat()).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text("${folder.fileCount} 個檔案 · ${folder.path}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    1 -> {
                        if (report.largeFiles.isEmpty()) {
                            item { Text("沒有超過 ${state.largeFileThresholdMb} MB 的大檔案。", style = MaterialTheme.typography.bodySmall) }
                        } else {
                            items(report.largeFiles, key = { it.path }) { file ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, extended.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(file.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text(FormatUtils.formatFileSize(file.sizeBytes), style = MaterialTheme.typography.labelLarge, color = extended.warningColor)
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        item {
                            Text("重複檔案僅列出供您自行勾選，AetherFiles 絕不會自動刪除任何檔案。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (report.duplicateGroups.isEmpty()) {
                            item { Text("未偵測到內容完全相同的重複檔案。", style = MaterialTheme.typography.bodySmall) }
                        } else {
                            items(report.duplicateGroups, key = { it.sha256 }) { group ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, extended.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = "相同檔案 ${group.files.size} 份 · 單檔 ${FormatUtils.formatFileSize(group.fileSizeBytes)}（可釋放 ${FormatUtils.formatFileSize(group.wastedBytes)}）",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        group.files.forEach { file ->
                                            val checked = file.absolutePath in selectedDupPaths
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Checkbox(
                                                    checked = checked,
                                                    onCheckedChange = {
                                                        if (it) selectedDupPaths[file.absolutePath] = file
                                                        else selectedDupPaths.remove(file.absolutePath)
                                                    }
                                                )
                                                Text(file.absolutePath, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
