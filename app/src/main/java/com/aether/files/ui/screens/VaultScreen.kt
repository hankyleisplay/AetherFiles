package com.aether.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aether.files.ui.VaultUiState
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.util.FormatUtils
import com.aether.files.vault.VaultEntry

@Composable
fun VaultScreen(
    state: VaultUiState,
    autoLockSeconds: Int,
    onBack: () -> Unit,
    onSetupPin: (pin: String, enableBiometric: Boolean) -> Unit,
    onUnlockPin: (pin: String) -> Unit,
    onRequestBiometric: (onSuccess: () -> Unit, onError: (String) -> Unit) -> Unit,
    onBiometricSuccess: () -> Unit,
    onLock: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onChangeAutoLockSeconds: (Int) -> Unit,
    onPreviewEntry: (VaultEntry) -> Unit,
    onExportEntry: (VaultEntry, Boolean) -> Unit,
    onDeleteEntry: (VaultEntry) -> Unit
) {
    var pinInput by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var bioToggle by remember { mutableStateOf(false) }
    var bioError by remember { mutableStateOf<String?>(null) }
    val extended = AetherTheme.colors

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
                Text("加密保險箱（AES-256-GCM）", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (state.isUnlocked) {
                    IconButton(onClick = onLock) { Icon(Icons.Rounded.Lock, "立即上鎖") }
                }
            }
        }

        when {
            !state.isInitialized -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = extended.warningSoftBg,
                        border = BorderStroke(1.dp, extended.warningColor.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.WarningAmber, null, tint = extended.warningColor)
                            Text(
                                text = "重要提醒：金鑰由裝置 Android Keystore 保護，絕不離開本機、不做雲端備份。若忘記 PIN 碼，將無法復原保險箱內檔案！",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it.filter(Char::isDigit).take(12) },
                        label = { Text("設定 PIN 碼（至少 4 位數）") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { confirmPin = it.filter(Char::isDigit).take(12) },
                        label = { Text("再次確認 PIN 碼") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("啟用指紋／生物辨識解鎖", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = bioToggle, onCheckedChange = { bioToggle = it })
                    }
                    state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Button(
                        onClick = { onSetupPin(pinInput, bioToggle) },
                        enabled = pinInput.length >= 4 && pinInput == confirmPin,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("建立加密保險箱")
                    }
                }
            }
            !state.isUnlocked -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
                    Spacer(Modifier.size(12.dp))
                    Text("保險箱已上鎖", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.size(16.dp))
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it.filter(Char::isDigit).take(12) },
                        label = { Text("輸入 PIN 碼") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    (state.errorMessage ?: bioError)?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    }
                    Spacer(Modifier.size(12.dp))
                    Button(
                        onClick = { onUnlockPin(pinInput); pinInput = "" },
                        enabled = pinInput.length >= 4,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.LockOpen, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("解鎖")
                    }
                    if (state.biometricEnabled) {
                        Spacer(Modifier.size(8.dp))
                        OutlinedButton(
                            onClick = {
                                bioError = null
                                onRequestBiometric(onBiometricSuccess) { err -> bioError = err }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Fingerprint, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("使用生物辨識解鎖")
                        }
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, extended.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("生物辨識解鎖", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = state.biometricEnabled, onCheckedChange = onToggleBiometric)
                                }
                                Text("離開 App 自動上鎖逾時：", style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(30 to "30 秒", 60 to "1 分鐘", 300 to "5 分鐘").forEach { (sec, label) ->
                                        FilterChip(autoLockSeconds == sec, { onChangeAutoLockSeconds(sec) }, label = { Text(label) })
                                    }
                                }
                                Text(
                                    text = "移入方式：在「瀏覽」頁面長按檔案多選或透過選單移入保險箱；移入即以 AES-256-GCM 加密，上鎖後自動清除暫存預覽檔。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (state.entries.isEmpty()) {
                        item { Text("保險箱目前是空的。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    } else {
                        items(state.entries, key = { it.id }) { entry ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, extended.cardBorder),
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPreviewEntry(entry) }
                            ) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text(entry.originalName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${FormatUtils.formatFileSize(entry.originalSizeBytes)} · ${FormatUtils.formatDateTime(entry.addedAtMillis)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { onExportEntry(entry, true) }) {
                                        Icon(Icons.Rounded.FileDownload, "解密移出")
                                    }
                                    IconButton(onClick = { onDeleteEntry(entry) }) {
                                        Icon(Icons.Rounded.DeleteOutline, "刪除", tint = MaterialTheme.colorScheme.error)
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
