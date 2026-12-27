package com.aether.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aether.files.apps.AppSortField
import com.aether.files.apps.InstalledAppInfo
import com.aether.files.privileged.PrivilegeMode
import com.aether.files.ui.InstalledAppsUiState
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.util.FormatUtils

@Composable
fun InstalledAppsScreen(
    state: InstalledAppsUiState,
    activePrivilegeMode: PrivilegeMode,
    onBack: () -> Unit,
    onSwitchIncludeSystem: (Boolean) -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (AppSortField) -> Unit,
    onSelectApp: (InstalledAppInfo?) -> Unit,
    onExtractApk: (InstalledAppInfo) -> Unit,
    onUninstall: (InstalledAppInfo) -> Unit,
    onOpenAppInfo: (InstalledAppInfo) -> Unit,
    onSetEnabled: (InstalledAppInfo, Boolean) -> Unit,
    onForceStop: (InstalledAppInfo) -> Unit,
    onClearCache: (InstalledAppInfo) -> Unit,
    onClearData: (InstalledAppInfo) -> Unit,
    onRequestUsageAccess: () -> Unit = {}
) {
    var confirmClearDataApp by remember { mutableStateOf<InstalledAppInfo?>(null) }
    val extended = AetherTheme.colors

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
                Column(Modifier.weight(1f)) {
                    Text("已安裝 App 管理", style = MaterialTheme.typography.titleMedium)
                    Text("模式：${activePrivilegeMode.badgeZh} · ${state.filteredApps.size} 個 App", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { onSwitchIncludeSystem(state.includeSystem) }) {
                    Icon(Icons.Rounded.Refresh, "重新整理")
                }
            }
        }

        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!state.includeSystem, { onSwitchIncludeSystem(false) }, label = { Text("使用者 App") })
                FilterChip(state.includeSystem, { onSwitchIncludeSystem(true) }, label = { Text("系統 App") })
            }
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                label = { Text("搜尋名稱或套件名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppSortField.entries.forEach { field ->
                    FilterChip(state.sortField == field, { onSortChange(field) }, label = { Text(field.labelZh) })
                }
            }
            if (!state.hasUsageAccess) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = extended.warningSoftBg,
                    border = BorderStroke(1.dp, extended.warningColor.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "尚未授權「使用情況存取」，其他 App 的資料／快取大小無法讀取，會顯示為未知（不是 0 B）。",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(onClick = onRequestUsageAccess) {
                            Text("前往系統設定授權")
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.errorMessage != null -> Text(state.errorMessage, color = MaterialTheme.colorScheme.error, modifier = Modifier.align(Alignment.Center).padding(20.dp))
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.filteredApps, key = { it.packageName }) { app ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectApp(app) },
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, extended.cardBorder),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (app.iconBitmap != null) {
                                        Image(app.iconBitmap.asImageBitmap(), app.label, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
                                    } else {
                                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(extended.cyanSoftBg), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.Android, null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = app.label + if (!app.isEnabled) "（已停用）" else "",
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = "v${app.versionName} · APK ${FormatUtils.formatFileSize(app.apkSizeBytes)}" +
                                                (if (app.isSplitApp) " (Split)" else "") +
                                                " · 資料 ${formatSizeOrUnknown(app.dataSizeBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    state.selectedApp?.let { app ->
        AlertDialog(
            onDismissRequest = { onSelectApp(null) },
            title = { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text("套件：${app.packageName}", style = MaterialTheme.typography.bodySmall)
                        Text("版本：v${app.versionName} (${app.versionCode})", style = MaterialTheme.typography.bodySmall)
                        Text("大小：APK ${FormatUtils.formatFileSize(app.apkSizeBytes)} / 資料 ${formatSizeOrUnknown(app.dataSizeBytes)} / 快取 ${formatSizeOrUnknown(app.cacheSizeBytes)}", style = MaterialTheme.typography.bodySmall)
                        Text("安裝日期：${FormatUtils.formatDateTime(app.firstInstallTimeMillis)}", style = MaterialTheme.typography.bodySmall)
                        if (app.isSplitApp) {
                            Text("偵測到分割 APK（含 ${app.splitSourceDirs.size} 個分包），萃取時會打包為 .apks 容器。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        if (activePrivilegeMode == PrivilegeMode.NORMAL) {
                            Text("提示：停用／強制停止／清除快取或資料需切換至 Shizuku 或 Root 模式。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item {
                        HorizontalDivider()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onSelectApp(null); onExtractApk(app) }, modifier = Modifier.weight(1f)) {
                                Text(if (app.isSplitApp) "萃取 APKS" else "萃取 APK")
                            }
                            OutlinedButton(onClick = { onOpenAppInfo(app) }, modifier = Modifier.weight(1f)) {
                                Text("系統資訊頁")
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onSetEnabled(app, !app.isEnabled) }, modifier = Modifier.weight(1f)) {
                                Text(if (app.isEnabled) "停用" else "啟用")
                            }
                            OutlinedButton(onClick = { onForceStop(app) }, modifier = Modifier.weight(1f)) {
                                Text("強制停止")
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onClearCache(app) }, modifier = Modifier.weight(1f)) {
                                Text("清快取")
                            }
                            OutlinedButton(
                                onClick = { confirmClearDataApp = app },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("清除資料", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        OutlinedButton(onClick = { onSelectApp(null); onUninstall(app) }, modifier = Modifier.fillMaxWidth()) {
                            Text("解除安裝", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (app.permissions.isNotEmpty()) {
                        item { HorizontalDivider(); Text("宣告權限 (${app.permissions.size})", style = MaterialTheme.typography.titleSmall) }
                        items(app.permissions.take(40)) { perm ->
                            Text(perm, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { onSelectApp(null) }) { Text("關閉") } }
        )
    }

    confirmClearDataApp?.let { app ->
        AlertDialog(
            onDismissRequest = { confirmClearDataApp = null },
            title = { Text("確定清除「${app.label}」的所有資料？") },
            text = { Text("此操作會重置應用程式設定與本機資料，無法復原。") },
            confirmButton = {
                Button(
                    onClick = { confirmClearDataApp = null; onSelectApp(null); onClearData(app) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("確認清除") }
            },
            dismissButton = { TextButton(onClick = { confirmClearDataApp = null }) { Text("取消") } }
        )
    }
}

private fun formatSizeOrUnknown(bytes: Long?): String =
    bytes?.let { FormatUtils.formatFileSize(it) } ?: "未知（需授權）"
