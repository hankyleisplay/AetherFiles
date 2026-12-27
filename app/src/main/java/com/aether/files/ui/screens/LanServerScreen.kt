package com.aether.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.aether.files.lan.LanServerConfig
import com.aether.files.lan.LanServerState
import com.aether.files.lan.QrCodeGenerator
import com.aether.files.ui.theme.AetherTheme

@Composable
fun LanServerScreen(
    serverState: LanServerState,
    defaultRootPath: String,
    onBack: () -> Unit,
    onRequestNotificationPermission: () -> Boolean,
    onStartServer: (LanServerConfig) -> Unit,
    onStopServer: () -> Unit
) {
    var rootPath by remember(defaultRootPath) { mutableStateOf(defaultRootPath.ifBlank { "/storage/emulated/0" }) }
    var portText by remember { mutableStateOf("8080") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var readOnly by remember { mutableStateOf(false) }
    var showRiskConfirm by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val extended = AetherTheme.colors

    val qrBitmap = remember(serverState.serverUrl) {
        serverState.serverUrl?.let { QrCodeGenerator.generateBitmap(it, 480) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
                Text("區網傳檔（HTTP / WebDAV）", style = MaterialTheme.typography.titleMedium)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (serverState.isRunning && serverState.serverUrl != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = extended.cyanSoftBg,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("伺服器運行中", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(serverState.serverUrl, style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Monospace)
                        qrBitmap?.let { bmp ->
                            Image(bmp.asImageBitmap(), "QR Code", modifier = Modifier.size(200.dp))
                        }
                        Text(
                            text = "同一 Wi-Fi 下以瀏覽器或 WebDAV 客戶端開啟上方網址。模式：${if (serverState.readOnly) "唯讀" else "讀寫"} · 帳密：${if (serverState.requiresAuth) "已啟用" else "無"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(serverState.serverUrl)) }) {
                                Text("複製網址")
                            }
                            Button(onClick = onStopServer) { Text("停止伺服器") }
                        }
                    }
                }
            }

            serverState.errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extended.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("伺服器設定（預設關閉）", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(rootPath, { rootPath = it }, label = { Text("分享資料夾路徑") }, singleLine = true, enabled = !serverState.isRunning, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(portText, { portText = it.filter(Char::isDigit) }, label = { Text("連接埠（Port）") }, singleLine = true, enabled = !serverState.isRunning, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(username, { username = it }, label = { Text("帳號（選填）") }, singleLine = true, enabled = !serverState.isRunning, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(password, { password = it }, label = { Text("密碼（選填）") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, enabled = !serverState.isRunning, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("唯讀模式", style = MaterialTheme.typography.bodyMedium)
                            Text("停用上傳、建立資料夾與刪除", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = readOnly, onCheckedChange = { readOnly = it }, enabled = !serverState.isRunning)
                    }
                    if (!serverState.isRunning) {
                        Button(onClick = { showRiskConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("啟動區網伺服器")
                        }
                    }
                }
            }
        }
    }

    if (showRiskConfirm) {
        AlertDialog(
            onDismissRequest = { showRiskConfirm = false },
            icon = { Icon(Icons.Rounded.WarningAmber, null, tint = extended.warningColor) },
            title = { Text("區網連線安全提醒") },
            text = {
                Text("啟動後，連接到同一個 Wi-Fi 網路的其他裝置都能存取您所選的分享資料夾（建議在公共 Wi-Fi 設定帳號密碼或開啟唯讀模式，使用完畢請立即停止）。確定啟動嗎？")
            },
            confirmButton = {
                Button(onClick = {
                    showRiskConfirm = false
                    onRequestNotificationPermission()
                    val port = portText.toIntOrNull()?.takeIf { it in 1024..65535 } ?: 8080
                    onStartServer(
                        LanServerConfig(
                            port = port,
                            sharedRootPath = rootPath.trim(),
                            readOnly = readOnly,
                            username = username.trim(),
                            password = password
                        )
                    )
                }) { Text("確認啟動") }
            },
            dismissButton = { TextButton(onClick = { showRiskConfirm = false }) { Text("取消") } }
        )
    }
}
