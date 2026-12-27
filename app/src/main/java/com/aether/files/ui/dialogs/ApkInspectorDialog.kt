package com.aether.files.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aether.files.apk.ApkInstallOutcome
import com.aether.files.apk.BatchApkInstallItem
import com.aether.files.apk.BatchInstallStatus
import com.aether.files.apk.VersionCompareState
import com.aether.files.privileged.PrivilegeMode
import com.aether.files.privileged.RootStatus
import com.aether.files.privileged.ShizukuStatus
import com.aether.files.ui.ApkInspectorUiState
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.util.FormatUtils

@Composable
fun ApkInspectorDialog(
    state: ApkInspectorUiState,
    shizukuStatus: ShizukuStatus,
    rootStatus: RootStatus,
    defaultExtractDirPath: String = "",
    onDismiss: () -> Unit,
    onInstallNormal: () -> Unit,
    onInstallPrivileged: (PrivilegeMode, Boolean) -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onLaunchInstalledApp: (String) -> Unit,
    onOpenExternal: () -> Unit,
    onExtractSingleEntry: (entryName: String, targetDirPath: String?) -> Unit,
    onExtractAll: (targetDirPath: String?) -> Unit,
    onToggleSplitEntry: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var fileQuery by remember { mutableStateOf("") }
    var extractDirPath by remember(state.item.id, defaultExtractDirPath) { mutableStateOf(defaultExtractDirPath) }
    var confirmPrivMode by remember { mutableStateOf<PrivilegeMode?>(null) }
    var allowDowngrade by remember { mutableStateOf(false) }
    val extended = AetherTheme.colors

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "關閉")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.inspection?.appName ?: state.item.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (state.inspection?.isSplitContainer == true) "分割 APK 容器檢視器" else "APK 檢視與安裝器",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onOpenExternal) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = "用其他 App 開啟", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                when {
                    state.isLoading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator()
                                Text("正在解析 APK 資訊…", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    state.errorMessage != null -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
                                Text("APK 解析失敗", style = MaterialTheme.typography.titleMedium)
                                Text(state.errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedButton(onClick = onOpenExternal) { Text("改用其他 App 開啟") }
                            }
                        }
                    }
                    state.inspection != null -> {
                        val insp = state.inspection
                        // Summary card
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, extended.cardBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (insp.iconBitmap != null) {
                                    Image(
                                        bitmap = insp.iconBitmap.asImageBitmap(),
                                        contentDescription = insp.appName,
                                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(extended.cyanSoftBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Android, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(insp.appName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(insp.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "v${insp.versionName} (${insp.versionCode}) · SDK ${insp.minSdk}–${insp.targetSdk} · ${FormatUtils.formatFileSize(insp.fileSizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val badgeColor = when (insp.versionCompareState) {
                                        VersionCompareState.DOWNGRADE -> MaterialTheme.colorScheme.error
                                        VersionCompareState.UPGRADE -> extended.audio
                                        else -> MaterialTheme.colorScheme.primary
                                    }
                                    val compareText = buildString {
                                        append(insp.versionCompareState.labelZh)
                                        if (insp.installedVersionName != null && insp.installedVersionCode != null) {
                                            append("（已安裝 v${insp.installedVersionName} / ${insp.installedVersionCode}）")
                                        }
                                    }
                                    Text(compareText, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = badgeColor)
                                }
                            }
                        }

                        // Outcome or unknown sources alert
                        if (state.needsUnknownSourcesPermission) {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = extended.warningSoftBg,
                                border = BorderStroke(1.dp, extended.warningColor.copy(alpha = 0.5f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.WarningAmber, null, tint = extended.warningColor)
                                    Text("需要開啟「安裝未知應用程式」權限", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    TextButton(onClick = onOpenUnknownSourcesSettings) { Text("前往設定") }
                                }
                            }
                        }

                        state.installOutcome?.let { outcome ->
                            val isSuccess = outcome is ApkInstallOutcome.Success
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSuccess) extended.audio.copy(alpha = 0.14f) else extended.dangerSoftBg
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (isSuccess) extended.audio else MaterialTheme.colorScheme.error
                                    )
                                    val msg = when (outcome) {
                                        is ApkInstallOutcome.Success -> outcome.message
                                        is ApkInstallOutcome.Failure -> "${outcome.reasonZh}（code=${outcome.statusCode}）"
                                        ApkInstallOutcome.Cancelled -> "已取消安裝"
                                        ApkInstallOutcome.PendingUserAction -> "請於系統安裝對話框完成確認"
                                    }
                                    Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    if (isSuccess) {
                                        TextButton(onClick = { onLaunchInstalledApp(insp.packageName) }) { Text("開啟 App") }
                                    }
                                }
                            }
                        }

                        // Action buttons
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onInstallNormal,
                                enabled = !state.isInstalling,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (state.isInstalling) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                } else {
                                    Icon(Icons.Rounded.InstallMobile, null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.size(6.dp))
                                Text(if (insp.isSplitContainer) "安裝分割包" else "安裝")
                            }
                            if (shizukuStatus == ShizukuStatus.AUTHORIZED) {
                                FilledTonalButton(
                                    onClick = { confirmPrivMode = PrivilegeMode.SHIZUKU },
                                    enabled = !state.isInstalling
                                ) {
                                    Text("Shizuku 安裝")
                                }
                            } else if (rootStatus == RootStatus.AUTHORIZED) {
                                FilledTonalButton(
                                    onClick = { confirmPrivMode = PrivilegeMode.ROOT },
                                    enabled = !state.isInstalling
                                ) {
                                    Text("Root 安裝")
                                }
                            }
                            OutlinedButton(onClick = { onExtractAll(extractDirPath.trim().takeIf { it.isNotEmpty() }) }) {
                                Text("解壓全部")
                            }
                        }

                        var editingExtractDir by remember { mutableStateOf(false) }
                        if (editingExtractDir) {
                            OutlinedTextField(
                                value = extractDirPath,
                                onValueChange = { extractDirPath = it },
                                label = { Text("解壓目標目錄路徑") },
                                singleLine = true,
                                trailingIcon = {
                                    TextButton(onClick = { editingExtractDir = false }) { Text("完成") }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 2.dp)
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "解壓至：${extractDirPath.ifBlank { "預設目錄" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { editingExtractDir = true }) {
                                    Text("指定資料夾", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        // Tabs
                        val tabs = buildList {
                            add("權限 (${insp.permissions.size})")
                            add("元件")
                            add("簽章憑證")
                            if (insp.isSplitContainer) add("分包 (${insp.splitEntries.size})")
                            add("內部檔案 (${insp.internalEntries.size})")
                        }
                        PrimaryScrollableTabRow(selectedTabIndex = selectedTab.coerceIn(0, tabs.lastIndex)) {
                            tabs.forEachIndexed { idx, title ->
                                Tab(
                                    selected = selectedTab == idx,
                                    onClick = { selectedTab = idx },
                                    text = { Text(title, maxLines = 1) }
                                )
                            }
                        }

                        val tabName = tabs.getOrElse(selectedTab) { tabs.first() }
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when {
                                tabName.startsWith("權限") -> {
                                    if (insp.permissions.isEmpty()) {
                                        item { Text("此 APK 未宣告任何權限", style = MaterialTheme.typography.bodySmall) }
                                    } else {
                                        items(insp.permissions) { perm ->
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (perm.isDangerous) extended.dangerSoftBg else MaterialTheme.colorScheme.surfaceContainer,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (perm.isDangerous) Icons.Rounded.WarningAmber else Icons.Rounded.Security,
                                                        contentDescription = null,
                                                        tint = if (perm.isDangerous) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = perm.name.substringAfterLast('.'),
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = if (perm.isDangerous) FontWeight.SemiBold else FontWeight.Normal
                                                        )
                                                        Text(
                                                            text = buildString {
                                                                if (perm.isDangerous) append("危險權限 · ")
                                                                perm.descriptionZh?.let { append("$it · ") }
                                                                append(perm.name)
                                                            },
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                tabName == "元件" -> {
                                    item { ComponentSection("Activity", insp.activities) }
                                    item { ComponentSection("Service", insp.services) }
                                    item { ComponentSection("Receiver", insp.receivers) }
                                    item { ComponentSection("Provider", insp.providers) }
                                }
                                tabName == "簽章憑證" -> {
                                    if (insp.certificates.isEmpty()) {
                                        item { Text("無法讀取簽章憑證資訊", style = MaterialTheme.typography.bodySmall) }
                                    } else {
                                        items(insp.certificates) { cert ->
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainer,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Text("主體：${cert.subject}", style = MaterialTheme.typography.bodySmall)
                                                    Text("發行者：${cert.issuer}", style = MaterialTheme.typography.bodySmall)
                                                    Text("有效期：${FormatUtils.formatDateTime(cert.validFromMillis)} ～ ${FormatUtils.formatDateTime(cert.validUntilMillis)}", style = MaterialTheme.typography.labelSmall)
                                                    Text("SHA-256：${cert.sha256}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                                                }
                                            }
                                        }
                                    }
                                }
                                tabName.startsWith("分包") -> {
                                    items(insp.splitEntries) { split ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = split.recommended,
                                                    enabled = !split.isBase,
                                                    onCheckedChange = { onToggleSplitEntry(split.entryName) }
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(split.entryName.substringAfterLast('/'), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text("${split.categoryTag} · ${FormatUtils.formatFileSize(split.sizeBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    item {
                                        OutlinedTextField(
                                            value = fileQuery,
                                            onValueChange = { fileQuery = it },
                                            label = { Text("搜尋 APK 內部檔案（如 .so / assets / dex）") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    val filtered = insp.internalEntries.filter {
                                        fileQuery.isBlank() || it.name.contains(fileQuery, ignoreCase = true)
                                    }
                                    items(filtered.take(250)) { entry ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Rounded.FolderZip, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(entry.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (!entry.isDirectory) {
                                                    Text(FormatUtils.formatFileSize(entry.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                            if (!entry.isDirectory) {
                                                IconButton(
                                                    onClick = {
                                                        onExtractSingleEntry(
                                                            entry.name,
                                                            extractDirPath.trim().takeIf { it.isNotEmpty() }
                                                        )
                                                    },
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(Icons.Rounded.Download, contentDescription = "解壓此檔案", modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                        HorizontalDivider()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Explicit permission confirmation before Shizuku/Root silent install
    confirmPrivMode?.let { mode ->
        val insp = state.inspection
        val dangerousPerms = insp?.permissions?.filter { it.isDangerous }.orEmpty()
        AlertDialog(
            onDismissRequest = { confirmPrivMode = null },
            title = { Text("確認透過 ${mode.badgeZh} 安裝？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("AetherFiles 絕不會在您不知情的情況下靜默安裝應用程式。請先確認此 APK 要求的權限：")
                    if (insp?.versionCompareState == VersionCompareState.DOWNGRADE) {
                        Text(
                            "⚠️ 此操作為降版安裝（v${insp.installedVersionName} → v${insp.versionName}），可能導致 App 資料遺失。",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        text = if (dangerousPerms.isEmpty()) "無特別危險權限。"
                        else "包含 ${dangerousPerms.size} 項危險權限：" + dangerousPerms.take(8).joinToString("、") { it.descriptionZh ?: it.name.substringAfterLast('.') },
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (insp?.versionCompareState == VersionCompareState.DOWNGRADE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = allowDowngrade, onCheckedChange = { allowDowngrade = it })
                            Text("允許降版 (-d)", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val m = mode
                        val d = allowDowngrade
                        confirmPrivMode = null
                        onInstallPrivileged(m, d)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("確認安裝")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmPrivMode = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ComponentSection(title: String, itemsList: List<String>) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("$title (${itemsList.size})", style = MaterialTheme.typography.titleSmall)
            if (itemsList.isEmpty()) {
                Text("無", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                itemsList.take(40).forEach { name ->
                    Text(name, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (itemsList.size > 40) {
                    Text("… 其餘 ${itemsList.size - 40} 項", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun BatchApkInstallDialog(
    queue: List<BatchApkInstallItem>,
    isRunning: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isRunning) onDismiss() },
        title = { Text(if (isRunning) "批次安裝 APK 中…" else "批次安裝結果") },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(queue) { item ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (item.status) {
                                BatchInstallStatus.INSTALLING -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                BatchInstallStatus.SUCCESS -> Icon(Icons.Rounded.CheckCircle, null, tint = AetherTheme.colors.audio, modifier = Modifier.size(18.dp))
                                BatchInstallStatus.FAILED -> Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                else -> Icon(Icons.Rounded.Android, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.displayName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = item.message ?: item.status.labelZh,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (item.status == BatchInstallStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isRunning) "停止佇列" else "完成")
            }
        }
    )
}
