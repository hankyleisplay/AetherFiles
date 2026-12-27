package com.aether.files.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aether.files.BuildConfig
import com.aether.files.model.StorageRoot
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.ui.theme.ThemeMode
import com.aether.files.update.UpdateStatusFeedback
import com.aether.files.update.UpdateUiState

@Composable
fun SettingsDialog(
    themeMode: ThemeMode,
    hasAllFilesAccess: Boolean,
    showHiddenFiles: Boolean,
    autoCheckUpdates: Boolean,
    autoBackupOnSave: Boolean,
    shizukuStatus: com.aether.files.privileged.ShizukuStatus,
    rootStatus: com.aether.files.privileged.RootStatus,
    rootModeEnabled: Boolean,
    rootPermissionDenied: Boolean,
    updateState: UpdateUiState,
    authorizedRoots: List<StorageRoot>,
    onSelectTheme: (ThemeMode) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onToggleShowHiddenFiles: (Boolean) -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    onToggleAutoBackupOnSave: (Boolean) -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuWebsite: () -> Unit,
    onOpenShizukuApp: () -> Unit = {},
    onReopenWelcomeTour: () -> Unit = {},
    onToggleRootMode: (Boolean) -> Unit,
    onCheckUpdatesNow: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onAuthorizeFolder: () -> Unit,
    onRevokeRoot: (StorageRoot) -> Unit,
    onDismiss: () -> Unit
) {
    val extended = AetherTheme.colors

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("設定與隱私") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // App Update section
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "應用程式更新",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "目前版本 v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "自動檢查更新",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "預設開啟，最多每 24 小時自動檢查 GitHub Releases 一次，絕不靜默下載",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoCheckUpdates,
                            onCheckedChange = onToggleAutoCheckUpdates
                        )
                    }

                    when (val feedback = updateState.statusFeedback) {
                        is UpdateStatusFeedback.UpToDate -> {
                            Text(
                                text = "目前已是最新版本（v${feedback.currentVersion}）",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.audio
                            )
                        }
                        is UpdateStatusFeedback.Available -> {
                            Text(
                                text = "發現新版本 ${feedback.tagName}，可點選查看並確認更新",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        is UpdateStatusFeedback.Error -> {
                            Text(
                                text = feedback.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.warningColor
                            )
                        }
                        UpdateStatusFeedback.Idle -> Unit
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onCheckUpdatesNow,
                            enabled = !updateState.isChecking
                        ) {
                            if (updateState.isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .padding(end = 6.dp)
                                        .size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Text("檢查中…")
                            } else {
                                Text("檢查更新")
                            }
                        }
                        if (updateState.availableRelease != null) {
                            TextButton(onClick = onOpenUpdateDialog) {
                                Text("查看新版本")
                            }
                        }
                    }
                }

                HorizontalDivider()

                // All Files Access status row
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "所有檔案存取",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (hasAllFilesAccess) {
                                extended.audio.copy(alpha = 0.16f)
                            } else {
                                extended.warningSoftBg
                            }
                        ) {
                            Text(
                                text = if (hasAllFilesAccess) "已開啟" else "未開啟",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (hasAllFilesAccess) extended.audio else extended.warningColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(
                        text = "開啟後可直接瀏覽整個內部儲存空間與 SD 卡。Android 11+ 仍限制其他 App 的 Android/data 與 Android/obb；可使用下方 Shizuku 模式或 Root 模式存取。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = onRequestAllFilesAccess) {
                        Text(if (hasAllFilesAccess) "前往系統設定管理" else "前往設定開啟")
                    }
                }

                HorizontalDivider()

                // Shizuku Mode
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Shizuku 模式", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = shizukuStatus.labelZh,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (shizukuStatus == com.aether.files.privileged.ShizukuStatus.AUTHORIZED) extended.audio else extended.warningColor
                        )
                    }
                    Text(
                        text = "授權後以 shell（uid 2000）身分瀏覽 /、Android/data、Android/obb 等目錄並支援靜默安裝確認。請注意 Shizuku 不是 Root，/data/data/<package> 多數仍無法讀取。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (shizukuStatus) {
                            com.aether.files.privileged.ShizukuStatus.NOT_INSTALLED -> {
                                OutlinedButton(onClick = onOpenShizukuWebsite) { Text("前往 Shizuku 官網") }
                            }
                            com.aether.files.privileged.ShizukuStatus.NOT_RUNNING -> {
                                OutlinedButton(onClick = onOpenShizukuApp) { Text("開啟 Shizuku 啟動服務") }
                            }
                            com.aether.files.privileged.ShizukuStatus.UNAUTHORIZED -> {
                                OutlinedButton(onClick = onRequestShizukuPermission) { Text("請求 Shizuku 授權") }
                            }
                            else -> Unit
                        }
                    }
                }

                HorizontalDivider()

                // Root Mode
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Root 模式（su）", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "狀態：${rootStatus.labelZh}。支援瀏覽 /data/data 與 chmod／chown。" +
                                    if (rootPermissionDenied) "（先前已拒絕，需在 Magisk/KernelSU/APatch 中手動允許）" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = rootModeEnabled,
                            onCheckedChange = onToggleRootMode
                        )
                    }
                }

                HorizontalDivider()

                // Hidden files & Text Editor backup toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "顯示隱藏檔案",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "顯示以「.」開頭的隱藏檔案與資料夾",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = showHiddenFiles,
                        onCheckedChange = onToggleShowHiddenFiles
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("文字編輯器自動備份 .bak（另有版本紀錄）", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "存檔前在同目錄保留 .bak 備份檔；編輯器內另有版本紀錄可預覽還原",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoBackupOnSave,
                        onCheckedChange = onToggleAutoBackupOnSave
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("歡迎導覽", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "重新看一次主要功能與按鈕說明",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(onClick = onReopenWelcomeTour) { Text("重看導覽") }
                }

                HorizontalDivider()

                // Theme switcher
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "外觀主題",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = mode == themeMode,
                                onClick = { onSelectTheme(mode) },
                                label = { Text(mode.labelZh) }
                            )
                        }
                    }
                }

                HorizontalDivider()

                // Authorized SAF Folders
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "已授權資料夾 (SAF)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        TextButton(onClick = onAuthorizeFolder) {
                            Icon(
                                Icons.Rounded.AddCircleOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(" 新增")
                        }
                    }
                    if (authorizedRoots.isEmpty()) {
                        Text(
                            text = "尚未授權任何額外的 SAF 資料夾。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        authorizedRoots.forEach { root ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = root.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onRevokeRoot(root) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "取消授權",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Privacy & Permission Disclosure Card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = extended.cyanSoftBg,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "隱私與權限說明",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "本機優先、無廣告、無追蹤、絕不上傳您的檔案。INTERNET 僅用於 GitHub 官方更新與使用者手動啟動的區網伺服器；REQUEST_INSTALL_PACKAGES／REQUEST_DELETE_PACKAGES／QUERY_ALL_PACKAGES 用於 APK 檢視安裝與已安裝 App 管理；FOREGROUND_SERVICE_DATA_SYNC 與 POST_NOTIFICATIONS 用於區網伺服器通知；USE_BIOMETRIC 用於保險箱生物辨識。本專案透過 GitHub 發布（非 Google Play）。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    text = "AetherFiles v${BuildConfig.VERSION_NAME} · GNU AGPL-3.0 開源授權",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        }
    )
}
