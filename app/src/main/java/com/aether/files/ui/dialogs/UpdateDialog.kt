package com.aether.files.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aether.files.BuildConfig
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.update.UpdateDownloadProgress
import com.aether.files.update.UpdateUiState
import com.aether.files.util.FormatUtils

@Composable
fun UpdateDialog(
    updateState: UpdateUiState,
    currentVersionName: String = BuildConfig.VERSION_NAME,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onRetryInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    val release = updateState.availableRelease ?: return
    val extended = AetherTheme.colors
    val progress = updateState.downloadProgress
    val isDownloading = progress is UpdateDownloadProgress.Downloading
    val isVerifying = progress is UpdateDownloadProgress.Verifying
    val isBusy = isDownloading || isVerifying

    AlertDialog(
        onDismissRequest = {
            if (!isBusy) onDismiss()
        },
        icon = {
            Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(text = "發現新版本 ${release.tagName}")
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = buildString {
                        append("目前版本 v")
                        append(currentVersionName)
                        append(" → 新版本 ")
                        append(release.tagName)
                        if (release.apkSizeBytes > 0L) {
                            append(" · ")
                            append(FormatUtils.formatFileSize(release.apkSizeBytes))
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )

                if (release.releaseNotesSummary.isNotBlank()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp, max = 200.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = release.releaseNotesSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                when (progress) {
                    is UpdateDownloadProgress.Downloading -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (progress.percent != null) {
                                LinearProgressIndicator(
                                    progress = { progress.percent / 100f },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            val sizeLabel = if (progress.totalBytes > 0L) {
                                "${FormatUtils.formatFileSize(progress.downloadedBytes)} / ${FormatUtils.formatFileSize(progress.totalBytes)}"
                            } else {
                                FormatUtils.formatFileSize(progress.downloadedBytes)
                            }
                            val pctLabel = progress.percent?.let { "（$it%）" }.orEmpty()
                            Text(
                                text = "正在從 GitHub 下載更新檔：$sizeLabel$pctLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    is UpdateDownloadProgress.Verifying -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "正在驗證 SHA-256、套件名稱、版本與簽章憑證…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> Unit
                }

                if (updateState.needsInstallPermission) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = extended.warningSoftBg,
                        border = BorderStroke(1.dp, extended.warningColor.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "需要開啟「安裝未知應用程式」權限",
                                style = MaterialTheme.typography.labelLarge,
                                color = extended.warningColor
                            )
                            Text(
                                text = "更新檔已通過完整安全驗證。請前往系統設定允許 AetherFiles 安裝更新，返回後即可交由系統安裝器安裝。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(onClick = onOpenInstallPermissionSettings) {
                                    Text("前往設定開啟")
                                }
                                OutlinedButton(onClick = onRetryInstall) {
                                    Text("已開啟，繼續安裝")
                                }
                            }
                        }
                    }
                }

                updateState.installErrorMessage?.let { errorMsg ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                Text(
                    text = "僅從 GitHub 官方 HTTPS 網域下載，安裝前會強制驗證 SHA-256、套件名稱、版本代碼與簽章憑證。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            when {
                isDownloading -> {
                    TextButton(onClick = onCancelDownload) {
                        Text("取消下載")
                    }
                }
                isVerifying -> Unit
                updateState.needsInstallPermission -> {
                    TextButton(onClick = onOpenInstallPermissionSettings) {
                        Text("前往設定開啟")
                    }
                }
                updateState.installErrorMessage != null -> {
                    Button(onClick = onStartDownload) {
                        Text("重試下載")
                    }
                }
                else -> {
                    Button(onClick = onStartDownload) {
                        Text("下載並安裝")
                    }
                }
            }
        },
        dismissButton = {
            if (!isBusy) {
                TextButton(onClick = onDismiss) {
                    Text("稍後再說")
                }
            }
        }
    )
}
