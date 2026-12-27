package com.aether.files.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.StorageSource
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.util.FileClassifier
import com.aether.files.util.FormatUtils
import java.io.File

fun iconForCategory(category: FileCategory): ImageVector = when (category) {
    FileCategory.IMAGES -> Icons.Rounded.Image
    FileCategory.VIDEOS -> Icons.Rounded.Movie
    FileCategory.AUDIO -> Icons.Rounded.AudioFile
    FileCategory.DOCUMENTS -> Icons.Rounded.Description
    FileCategory.APK -> Icons.Rounded.Android
    FileCategory.ARCHIVES -> Icons.Rounded.FolderZip
    FileCategory.OTHER -> Icons.Rounded.InsertDriveFile
}

@Composable
fun FileThumbnail(
    item: FileItem,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val extended = AetherTheme.colors
    val tint = if (item.isDirectory) extended.folderTint else extended.colorFor(item.category)
    val icon = if (item.isDirectory) Icons.Rounded.Folder else iconForCategory(item.category)
    val isPreviewImage = !item.isDirectory && FileClassifier.isPreviewableImage(item.name, item.mimeType)

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = if (extended.isDark) 0.16f else 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.56f)
        )
        if (isPreviewImage && item.uri.isNotBlank()) {
            val model: Any = if (item.source == StorageSource.LOCAL_FILE) File(item.uri) else item.uri
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(model)
                    .size(256)
                    .memoryCacheKey("${item.uri}|${item.lastModifiedMillis}|256")
                    .diskCacheKey("${item.uri}|${item.lastModifiedMillis}|256")
                    .crossfade(true)
                    .build(),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (isMediaThumbnailCandidate(item)) {
            MediaThumbnailImage(item = item, modifier = Modifier.fillMaxSize())
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileListRow(
    item: FileItem,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    showRelativePath: Boolean = false,
    folderSizeBytes: Long? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenSystem: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onCompress: () -> Unit,
    onExtract: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    onShare: (() -> Unit)? = null,
    onMoveToVault: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val extended = AetherTheme.colors
    val canMutate = item.source != StorageSource.MEDIA_STORE
    val isArchive = !item.isDirectory && (
        FileClassifier.isZipArchive(item.name, item.mimeType) ||
            FileClassifier.isSupportedArchive(item.name, item.mimeType) ||
            FileClassifier.isRarArchive(item.name, item.mimeType)
    )

    val subtitle = buildString {
        if (showRelativePath) {
            val parentDir = item.displayPath.substringBeforeLast('/', "").ifBlank { "" }
            if (parentDir.isNotEmpty()) {
                append(parentDir)
                append(" · ")
            }
        }
        if (item.isDirectory) {
            if (item.childCount != null) append("${item.childCount} 個項目") else append("資料夾")
            if (folderSizeBytes != null) {
                append(" · ")
                append(FormatUtils.formatFileSize(folderSizeBytes))
            }
        } else {
            append(FormatUtils.formatFileSize(item.sizeBytes))
        }
        item.permissions?.let {
            append(" · ")
            append(it)
        }
        if (item.lastModifiedMillis > 0L) {
            append(" · ")
            append(FormatUtils.formatDateTime(item.lastModifiedMillis))
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        color = if (isSelected) extended.cyanSoftBg else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else extended.cardBorder
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isSelectionMode) {
                Icon(
                    imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (isSelected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }

            FileThumbnail(item = item, size = 46.dp)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!isSelectionMode) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "更多操作",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FileActionMenu(
                        expanded = menuExpanded,
                        isDirectory = item.isDirectory,
                        isArchive = isArchive,
                        canMutate = canMutate,
                        isPrivileged = item.source == StorageSource.SHIZUKU || item.source == StorageSource.ROOT,
                        onDismiss = { menuExpanded = false },
                        onOpenSystem = onOpenSystem,
                        onShare = onShare,
                        onMoveToVault = onMoveToVault,
                        onRename = onRename,
                        onCopy = onCopy,
                        onMove = onMove,
                        onCompress = onCompress,
                        onExtract = onExtract,
                        onDetails = onDetails,
                        onDelete = onDelete
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileGridCard(
    item: FileItem,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenSystem: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onCompress: () -> Unit,
    onExtract: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    onShare: (() -> Unit)? = null,
    onMoveToVault: (() -> Unit)? = null,
    folderSizeBytes: Long? = null,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val extended = AetherTheme.colors
    val tint = if (item.isDirectory) extended.folderTint else extended.colorFor(item.category)
    val canMutate = item.source != StorageSource.MEDIA_STORE
    val isArchive = !item.isDirectory && (
        FileClassifier.isZipArchive(item.name, item.mimeType) ||
            FileClassifier.isSupportedArchive(item.name, item.mimeType) ||
            FileClassifier.isRarArchive(item.name, item.mimeType)
    )
    val isPreviewImage = !item.isDirectory && FileClassifier.isPreviewableImage(item.name, item.mimeType)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        color = if (isSelected) extended.cyanSoftBg else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else extended.cardBorder
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.3f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tint.copy(alpha = if (extended.isDark) 0.14f else 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (item.isDirectory) Icons.Rounded.Folder else iconForCategory(item.category),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(40.dp)
                )
                if (isPreviewImage && item.uri.isNotBlank()) {
                    val model: Any = if (item.source == StorageSource.LOCAL_FILE) File(item.uri) else item.uri
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(model)
                            .size(512)
                            .memoryCacheKey("${item.uri}|${item.lastModifiedMillis}|512")
                            .diskCacheKey("${item.uri}|${item.lastModifiedMillis}|512")
                            .crossfade(true)
                            .build(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (isMediaThumbnailCandidate(item)) {
                    MediaThumbnailImage(item = item, modifier = Modifier.fillMaxSize())
                }

                if (isSelectionMode) {
                    Icon(
                        imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else Color.White,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(22.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                    ) {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "更多操作",
                                tint = if (isPreviewImage) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FileActionMenu(
                            expanded = menuExpanded,
                            isDirectory = item.isDirectory,
                            isArchive = isArchive,
                            canMutate = canMutate,
                            isPrivileged = item.source == StorageSource.SHIZUKU || item.source == StorageSource.ROOT,
                            onDismiss = { menuExpanded = false },
                            onOpenSystem = onOpenSystem,
                            onShare = onShare,
                            onMoveToVault = onMoveToVault,
                            onRename = onRename,
                            onCopy = onCopy,
                            onMove = onMove,
                            onCompress = onCompress,
                            onExtract = onExtract,
                            onDetails = onDetails,
                            onDelete = onDelete
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (item.isDirectory) {
                    val base = item.childCount?.let { "$it 個項目" } ?: "資料夾"
                    if (folderSizeBytes != null) "$base · ${FormatUtils.formatFileSize(folderSizeBytes)}" else base
                } else {
                    FormatUtils.formatFileSize(item.sizeBytes)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FileActionMenu(
    expanded: Boolean,
    isDirectory: Boolean,
    isArchive: Boolean,
    canMutate: Boolean,
    isPrivileged: Boolean = false,
    onDismiss: () -> Unit,
    onOpenSystem: () -> Unit,
    onShare: (() -> Unit)?,
    onMoveToVault: (() -> Unit)?,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onCompress: () -> Unit,
    onExtract: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (!isDirectory) {
            DropdownMenuItem(
                text = { Text("以其他 App 開啟") },
                onClick = { onDismiss(); onOpenSystem() }
            )
            onShare?.let { share ->
                DropdownMenuItem(
                    text = { Text("分享") },
                    onClick = { onDismiss(); share() }
                )
            }
        }
        if (isArchive) {
            DropdownMenuItem(
                text = { Text("檢視與解壓縮封存檔") },
                onClick = { onDismiss(); onExtract() }
            )
        }
        DropdownMenuItem(
            text = { Text("複製") },
            onClick = { onDismiss(); onCopy() }
        )
        if (canMutate) {
            DropdownMenuItem(
                text = { Text("移動") },
                onClick = { onDismiss(); onMove() }
            )
            DropdownMenuItem(
                text = { Text("重新命名") },
                onClick = { onDismiss(); onRename() }
            )
        }
        if (!isDirectory && onMoveToVault != null && !isPrivileged) {
            DropdownMenuItem(
                text = { Text("加密移入保險箱") },
                onClick = { onDismiss(); onMoveToVault() }
            )
        }
        DropdownMenuItem(
            text = { Text("壓縮為 ZIP") },
            onClick = { onDismiss(); onCompress() }
        )
        DropdownMenuItem(
            text = { Text("詳細資訊與雜湊") },
            onClick = { onDismiss(); onDetails() }
        )
        if (canMutate) {
            HorizontalDivider()
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (isPrivileged) "永久刪除（系統確認）" else "移至回收區",
                        color = MaterialTheme.colorScheme.error
                    )
                },
                onClick = { onDismiss(); onDelete() }
            )
        }
    }
}
