package com.aether.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aether.files.model.DirectoryRestriction
import com.aether.files.model.FileItem
import com.aether.files.model.SortField
import com.aether.files.model.StorageRoot
import com.aether.files.model.ViewMode
import com.aether.files.ui.AetherFilesUiState
import com.aether.files.ui.components.BreadcrumbBar
import com.aether.files.ui.components.FileGridCard
import com.aether.files.ui.components.FileListRow
import com.aether.files.ui.components.PasteClipboardBanner
import com.aether.files.ui.components.SortAndSearchBar
import com.aether.files.ui.theme.AetherTheme

@Composable
fun BrowseTab(
    state: AetherFilesUiState,
    onSelectRoot: (StorageRoot) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onAuthorizeFolder: (String?) -> Unit,
    onBreadcrumbClick: (Int) -> Unit,
    onQueryChange: (String) -> Unit,
    onSortFieldSelected: (SortField) -> Unit,
    onToggleSortOrder: () -> Unit,
    onToggleViewMode: () -> Unit,
    onToggleHiddenFiles: () -> Unit,
    onEnterSelection: () -> Unit,
    onExitSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onItemClick: (FileItem) -> Unit,
    onItemLongClick: (FileItem) -> Unit,
    onOpenSystem: (FileItem) -> Unit,
    onRename: (FileItem) -> Unit,
    onCopy: (FileItem) -> Unit,
    onMove: (FileItem) -> Unit,
    onCompress: (FileItem) -> Unit,
    onExtract: (FileItem) -> Unit,
    onDetails: (FileItem) -> Unit,
    onDelete: (FileItem) -> Unit,
    onNewFolder: () -> Unit,
    onPasteHere: () -> Unit,
    onCancelClipboard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val canCreateFolder = !state.isSelectionMode &&
        state.currentSegment != null &&
        !state.isCurrentDirectoryUnreadable &&
        state.currentDirectoryRestriction == null

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (canCreateFolder) {
                FloatingActionButton(
                    onClick = onNewFolder,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = "新增資料夾"
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Title or Selection Top Row
            if (state.isSelectionMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onExitSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = "取消選取")
                        }
                        Text(
                            text = "已選取 ${state.selectedIds.size} 項",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = onSelectAll) {
                        Icon(Icons.Rounded.SelectAll, contentDescription = "全選")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "檔案瀏覽",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onToggleHiddenFiles) {
                        Icon(
                            imageVector = if (state.showHiddenFiles) {
                                Icons.Rounded.Visibility
                            } else {
                                Icons.Rounded.VisibilityOff
                            },
                            contentDescription = if (state.showHiddenFiles) "隱藏點開頭檔案" else "顯示隱藏檔案",
                            tint = if (state.showHiddenFiles) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            // Storage root switcher chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.allAvailableRoots.forEach { root ->
                    FilterChip(
                        selected = state.activeRoot?.uri == root.uri,
                        onClick = { onSelectRoot(root) },
                        label = { Text(root.label) }
                    )
                }
                AssistChip(
                    onClick = { onAuthorizeFolder(null) },
                    label = { Text("授權資料夾") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            if (state.allAvailableRoots.isEmpty()) {
                // Onboarding state: neither All Files Access nor any SAF folder authorized yet
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = AetherTheme.colors.cyanSoftBg,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderSpecial,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "選擇儲存空間存取方式",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "開啟「所有檔案存取」可一次瀏覽整個內部儲存空間與 SD 卡；也可以改用 SAF 僅授權單一資料夾。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onRequestAllFilesAccess,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("前往設定開啟")
                                }
                                OutlinedButton(
                                    onClick = { onAuthorizeFolder(null) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("先用資料夾授權")
                                }
                            }
                        }
                    }
                }
            } else {
                // Breadcrumb navigation
                BreadcrumbBar(
                    segments = state.breadcrumbs,
                    onSegmentClick = onBreadcrumbClick
                )

                // Search & Sort controls
                SortAndSearchBar(
                    query = state.searchQuery,
                    placeholder = "搜尋目前資料夾內的檔案名稱…",
                    sortConfig = state.sortConfig,
                    viewMode = state.viewMode,
                    onQueryChange = onQueryChange,
                    onSortFieldSelected = onSortFieldSelected,
                    onToggleSortOrder = onToggleSortOrder,
                    onToggleViewMode = onToggleViewMode,
                    onEnterSelection = if (!state.isSelectionMode && state.displayedItems.isNotEmpty()) onEnterSelection else null
                )

                // Paste clipboard banner when moving/copying
                if (state.clipboard != null) {
                    PasteClipboardBanner(
                        clipboard = state.clipboard,
                        onPasteHere = onPasteHere,
                        onCancel = onCancelClipboard
                    )
                }

                // Compact restriction banner when some entries (e.g. own package) are still visible
                val restriction = state.currentDirectoryRestriction
                if (restriction != null && state.displayedItems.isNotEmpty() && !state.isCurrentDirectoryUnreadable) {
                    RestrictionBanner(
                        restriction = restriction,
                        onTrySaf = { onAuthorizeFolder(restriction.path) }
                    )
                }

                // File list / grid body
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        state.isLoadingBrowse -> {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }
                        restriction != null && (state.isCurrentDirectoryUnreadable || state.displayedItems.isEmpty()) -> {
                            RestrictionFullCard(
                                restriction = restriction,
                                onTrySaf = { onAuthorizeFolder(restriction.path) },
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        state.isCurrentDirectoryUnreadable -> {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = AetherTheme.colors.warningColor,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = "無法讀取此資料夾",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "系統未授予此目錄的讀取權限，請確認「所有檔案存取」已開啟，或嘗試透過 SAF 授權。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                state.currentSegment?.let { seg ->
                                    FilledTonalButton(onClick = { onAuthorizeFolder(seg.uri) }) {
                                        Text("用 SAF 授權此資料夾")
                                    }
                                }
                            }
                        }
                        state.displayedItems.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(48.dp)
                                )
                                Text(
                                    text = if (state.searchQuery.isNotBlank()) "找不到符合搜尋條件的項目" else "這個資料夾目前是空的",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = when {
                                        state.searchQuery.isNotBlank() -> "試試看其他關鍵字"
                                        !state.showHiddenFiles && state.currentItems.isNotEmpty() -> "資料夾內僅有隱藏檔案，可於右上角眼睛圖示切換顯示"
                                        else -> "點擊右下角按鈕可新增資料夾"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        state.viewMode == ViewMode.LIST -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 84.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(state.displayedItems, key = { it.id }) { item ->
                                    FileListRow(
                                        item = item,
                                        isSelected = item.id in state.selectedIds,
                                        isSelectionMode = state.isSelectionMode,
                                        onClick = { onItemClick(item) },
                                        onLongClick = { onItemLongClick(item) },
                                        onOpenSystem = { onOpenSystem(item) },
                                        onRename = { onRename(item) },
                                        onCopy = { onCopy(item) },
                                        onMove = { onMove(item) },
                                        onCompress = { onCompress(item) },
                                        onExtract = { onExtract(item) },
                                        onDetails = { onDetails(item) },
                                        onDelete = { onDelete(item) }
                                    )
                                }
                            }
                        }
                        else -> {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 84.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(state.displayedItems, key = { it.id }) { item ->
                                    FileGridCard(
                                        item = item,
                                        isSelected = item.id in state.selectedIds,
                                        isSelectionMode = state.isSelectionMode,
                                        onClick = { onItemClick(item) },
                                        onLongClick = { onItemLongClick(item) },
                                        onOpenSystem = { onOpenSystem(item) },
                                        onRename = { onRename(item) },
                                        onCopy = { onCopy(item) },
                                        onMove = { onMove(item) },
                                        onCompress = { onCompress(item) },
                                        onExtract = { onExtract(item) },
                                        onDetails = { onDetails(item) },
                                        onDelete = { onDelete(item) }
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

@Composable
private fun RestrictionBanner(
    restriction: DirectoryRestriction,
    onTrySaf: () -> Unit
) {
    val extended = AetherTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = extended.warningSoftBg,
        border = BorderStroke(1.dp, extended.warningColor.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = extended.warningColor,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = restriction.titleZh,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "其他 App 的 Android/data 與 Android/obb 子資料夾受系統限制，無法直接列出。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (restriction.canTrySaf) {
                TextButton(onClick = onTrySaf) {
                    Text("用 SAF 授權")
                }
            }
        }
    }
}

@Composable
private fun RestrictionFullCard(
    restriction: DirectoryRestriction,
    onTrySaf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = AetherTheme.colors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        shape = RoundedCornerShape(18.dp),
        color = extended.warningSoftBg,
        border = BorderStroke(1.dp, extended.warningColor.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = extended.warningColor,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = restriction.titleZh,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = restriction.messageZh,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (restriction.canTrySaf) {
                Spacer(modifier = Modifier.height(2.dp))
                FilledTonalButton(onClick = onTrySaf) {
                    Text("用 SAF 授權此資料夾")
                }
            }
        }
    }
}
