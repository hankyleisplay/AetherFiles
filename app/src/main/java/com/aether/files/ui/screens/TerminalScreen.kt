package com.aether.files.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.files.privileged.PrivilegeMode
import com.aether.files.privileged.RootStatus
import com.aether.files.privileged.ShizukuStatus
import com.aether.files.ui.TerminalUiState

@Composable
fun TerminalScreen(
    state: TerminalUiState,
    shizukuStatus: ShizukuStatus,
    rootStatus: RootStatus,
    onBack: () -> Unit,
    onSelectMode: (PrivilegeMode) -> Unit,
    onSubmitCommand: (String, Boolean) -> Unit,
    onInterrupt: () -> Unit,
    onClearOutput: () -> Unit,
    onDismissDangerous: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(imeVisible) {
        if (imeVisible && state.lines.isNotEmpty()) {
            listState.animateScrollToItem(state.lines.lastIndex)
        }
    }
    LaunchedEffect(state.lines.size) {
        if (state.lines.isNotEmpty()) {
            listState.animateScrollToItem(state.lines.lastIndex)
        }
    }

    val quickCommands = listOf("ls -la", "pwd", "id", "df -h", "du -sh *", "uname -a", "getprop ro.build.version.release")

    Column(modifier = Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
                Column(Modifier.weight(1f)) {
                    Text("內建終端機", style = MaterialTheme.typography.titleMedium)
                    Text("${state.mode.badgeZh} · ${state.cwd}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = {
                    val text = state.lines.joinToString("\n") { it.text }
                    clipboard.setText(AnnotatedString(text))
                }) { Icon(Icons.Rounded.ContentCopy, "複製全部輸出") }
                IconButton(onClick = onClearOutput) { Icon(Icons.Rounded.DeleteSweep, "清除畫面") }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(state.mode == PrivilegeMode.NORMAL, { onSelectMode(PrivilegeMode.NORMAL) }, label = { Text("一般 Shell") })
            FilterChip(
                selected = state.mode == PrivilegeMode.SHIZUKU,
                enabled = shizukuStatus == ShizukuStatus.AUTHORIZED,
                onClick = { onSelectMode(PrivilegeMode.SHIZUKU) },
                label = { Text("Shizuku") }
            )
            FilterChip(
                selected = state.mode == PrivilegeMode.ROOT,
                enabled = rootStatus == RootStatus.AUTHORIZED,
                onClick = { onSelectMode(PrivilegeMode.ROOT) },
                label = { Text("Root (su)") }
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF070C16))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            items(state.lines) { line ->
                Text(
                    text = line.text,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = when {
                        line.isError -> Color(0xFFF87171)
                        line.isCommand -> Color(0xFF22D3EE)
                        else -> Color(0xFFE2E8F0)
                    }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickCommands.forEach { cmd ->
                AssistChip(onClick = { input = cmd }, label = { Text(cmd, fontFamily = FontFamily.Monospace) })
            }
            if (state.history.isNotEmpty()) {
                state.history.take(5).forEach { hist ->
                    AssistChip(onClick = { input = hist }, label = { Text("↺ $hist", fontFamily = FontFamily.Monospace) })
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("輸入指令…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    val cmd = input
                    input = ""
                    onSubmitCommand(cmd, false)
                }),
                modifier = Modifier.weight(1f)
            )
            if (state.isRunning) {
                IconButton(onClick = onInterrupt) {
                    Icon(Icons.Rounded.Stop, "Ctrl+C 中斷", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(28.dp))
                }
            } else {
                IconButton(onClick = {
                    val cmd = input
                    input = ""
                    onSubmitCommand(cmd, false)
                }) {
                    Icon(Icons.AutoMirrored.Rounded.Send, "執行", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    state.pendingDangerousCommand?.let { dangerousCmd ->
        AlertDialog(
            onDismissRequest = onDismissDangerous,
            title = { Text("⚠️ 危險指令確認") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(state.pendingDangerousReason ?: "此指令可能造成不可逆的資料遺失或系統損壞。")
                    Text(dangerousCmd, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(
                    onClick = { onSubmitCommand(dangerousCmd, true) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("確定執行") }
            },
            dismissButton = { TextButton(onClick = onDismissDangerous) { Text("取消") } }
        )
    }
}
