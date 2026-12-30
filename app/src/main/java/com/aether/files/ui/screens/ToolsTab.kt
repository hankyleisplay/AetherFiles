package com.aether.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.aether.files.privileged.RootStatus
import com.aether.files.privileged.ShizukuStatus
import com.aether.files.ui.AetherFilesUiState
import com.aether.files.ui.ToolScreen
import com.aether.files.ui.theme.AetherTheme

private data class ToolEntry(
    val screen: ToolScreen,
    val title: String,
    val subtitle: String,
    val badge: String? = null,
    val icon: ImageVector,
    val tint: Color
)

@Composable
fun ToolsTab(
    state: AetherFilesUiState,
    onOpenTool: (ToolScreen) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenShizukuApp: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val extended = AetherTheme.colors
    val tools = listOf(
        ToolEntry(
            screen = ToolScreen.TRANSFERS,
            title = "檔案操作中心",
            subtitle = "查看複製與移動進度、取消操作或重試未完成項目",
            icon = Icons.Rounded.Sync,
            tint = MaterialTheme.colorScheme.primary
        ),
        ToolEntry(
            screen = ToolScreen.INSTALLED_APPS,
            title = "已安裝 App 管理",
            subtitle = "瀏覽使用者／系統 App、權限、萃取 APK／APKS 備份、停用與解除安裝",
            icon = Icons.Rounded.Apps,
            tint = extended.audio
        ),
        ToolEntry(
            screen = ToolScreen.STORAGE_ANALYZER,
            title = "儲存空間分析",
            subtitle = "資料夾大小排行、大檔案清單與 SHA-256 重複檔案偵測（絕不自動刪除）",
            icon = Icons.Rounded.Analytics,
            tint = MaterialTheme.colorScheme.primary
        ),
        ToolEntry(
            screen = ToolScreen.LAN_SERVER,
            title = "區網傳檔",
            subtitle = "內建 HTTP 網頁瀏覽器與 WebDAV 伺服器，QR Code 連線、帳號密碼與唯讀保護",
            badge = if (state.lanServerState.isRunning) "運行中" else "已關閉",
            icon = Icons.Rounded.Wifi,
            tint = extended.images
        ),
        ToolEntry(
            screen = ToolScreen.VAULT,
            title = "加密保險箱",
            subtitle = "AES-256-GCM 區塊加密 + Android Keystore 金鑰，PIN／指紋上鎖保護",
            badge = if (state.vaultState.isUnlocked) "已解鎖" else if (state.vaultState.isInitialized) "已上鎖" else "未設定",
            icon = Icons.Rounded.Lock,
            tint = extended.warningColor
        ),
        ToolEntry(
            screen = ToolScreen.TERMINAL,
            title = "內建終端機",
            subtitle = "於目前資料夾執行 shell 指令，支援歷史紀錄、Ctrl+C 與危險指令確認",
            badge = state.activePrivilegeMode.badgeZh,
            icon = Icons.Rounded.Terminal,
            tint = extended.documents
        )
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("進階工具", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = "Shizuku：${state.shizukuStatus.labelZh} · Root：${state.rootStatus.labelZh}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable(onClick = onOpenSettings)
                )
                if (state.shizukuStatus == ShizukuStatus.NOT_RUNNING) {
                    Button(onClick = onOpenShizukuApp, modifier = Modifier.fillMaxWidth()) {
                        Text("開啟 Shizuku 啟動服務")
                    }
                    Text(
                        text = "在 Shizuku 裡啟動服務後回來，這裡會自動重新偵測。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(tools) { tool ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onOpenTool(tool.screen) },
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extended.cardBorder),
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(tool.tint.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(tool.icon, null, tint = tool.tint, modifier = Modifier.size(24.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(tool.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            tool.badge?.let { badgeText ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = extended.cyanSoftBg
                                ) {
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(tool.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (state.shizukuStatus != ShizukuStatus.AUTHORIZED || state.rootStatus != RootStatus.AUTHORIZED) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenSettings),
                    color = extended.cyanSoftBg,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = "提示：點擊此處前往「設定」授權 Shizuku（shell 身分看 Android/data）或啟用 Root 模式（看 /data/data 私有目錄）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}
