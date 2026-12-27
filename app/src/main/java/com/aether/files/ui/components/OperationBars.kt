package com.aether.files.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aether.files.model.ClipboardState
import com.aether.files.ui.theme.AetherTheme

@Composable
fun PasteClipboardBanner(
    clipboard: ClipboardState,
    onPasteHere: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = AetherTheme.colors
    val modeLabel = if (clipboard.isCut) "移動" else "複製"
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = extended.cyanSoftBg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ContentPaste,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "待$modeLabel ${clipboard.items.size} 個項目",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = onPasteHere) {
                Text("貼上至此")
            }
            IconButton(
                onClick = onCancel,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "取消",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun MultiSelectActionBar(
    selectedCount: Int,
    canRename: Boolean,
    canBatchRename: Boolean = false,
    hasApkSelection: Boolean = false,
    canMutate: Boolean,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onCompress: () -> Unit,
    onRename: () -> Unit,
    onBatchRename: () -> Unit = {},
    onShare: () -> Unit = {},
    onBatchInstallApk: () -> Unit = {},
    onMoveToVault: () -> Unit = {},
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, AetherTheme.colors.cardBorder),
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionBarButton(Icons.Rounded.ContentCopy, "複製", onCopy, enabled = selectedCount > 0)
            if (canMutate) {
                ActionBarButton(Icons.Rounded.DriveFileMove, "移動", onMove, enabled = selectedCount > 0)
            }
            ActionBarButton(Icons.Rounded.FolderZip, "壓縮", onCompress, enabled = selectedCount > 0)
            if (canMutate && canRename) {
                ActionBarButton(Icons.Rounded.DriveFileRenameOutline, "更名", onRename, enabled = true)
            } else if (canMutate && canBatchRename) {
                ActionBarButton(Icons.Rounded.DriveFileRenameOutline, "批次名", onBatchRename, enabled = true)
            }
            ActionBarButton(Icons.Rounded.Share, "分享", onShare, enabled = selectedCount > 0)
            if (canMutate) {
                ActionBarButton(Icons.Rounded.Lock, "保險箱", onMoveToVault, enabled = selectedCount > 0)
            }
            if (hasApkSelection) {
                ActionBarButton(
                    icon = Icons.Rounded.InstallMobile,
                    label = "批次裝",
                    onClick = onBatchInstallApk,
                    enabled = true,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            if (canMutate) {
                ActionBarButton(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "刪除",
                    onClick = onDelete,
                    enabled = selectedCount > 0,
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
fun TrashBatchActionBar(
    selectedCount: Int,
    onRestore: () -> Unit,
    onPermanentDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, AetherTheme.colors.cardBorder),
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionBarButton(
                icon = Icons.Rounded.RestoreFromTrash,
                label = "還原 ($selectedCount)",
                onClick = onRestore,
                enabled = selectedCount > 0,
                tint = MaterialTheme.colorScheme.primary
            )
            ActionBarButton(
                icon = Icons.Rounded.DeleteOutline,
                label = "永久刪除 ($selectedCount)",
                onClick = onPermanentDelete,
                enabled = selectedCount > 0,
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun ActionBarButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
    tint: Color = MaterialTheme.colorScheme.onSurface
) {
    val resolvedTint = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = resolvedTint,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = resolvedTint
        )
    }
}
