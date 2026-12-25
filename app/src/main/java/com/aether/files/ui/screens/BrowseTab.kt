package com.aether.files.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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

@Composable
fun BrowseTab(
    state: AetherFilesUiState,
    onSelectRoot: (StorageRoot) -> Unit,
    onAuthorizeFolder: () -> Unit,
    onBreadcrumbClick: (Int) -> Unit,
    onQueryChange: (String) -> Unit,
    onSortFieldSelected: (SortField) -> Unit,
    onToggleSortOrder: () -> Unit,
    onToggleViewMode: () -> Unit,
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
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (!state.isSelectionMode) {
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
                Text(
                    text = "檔案瀏覽",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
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
                    onClick = onAuthorizeFolder,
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
                onEnterSelection = if (!state.isSelectionMode) onEnterSelection else null
            )

            // Paste clipboard banner when moving/copying
            if (state.clipboard != null) {
                PasteClipboardBanner(
                    clipboard = state.clipboard,
                    onPasteHere = onPasteHere,
                    onCancel = onCancelClipboard
                )
            }

            // File list / grid body
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isLoadingBrowse -> {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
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
                                text = if (state.searchQuery.isNotBlank()) "試試看其他關鍵字" else "點擊右下角按鈕可新增資料夾",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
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
