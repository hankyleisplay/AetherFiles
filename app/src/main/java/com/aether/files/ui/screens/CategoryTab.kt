package com.aether.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.SortField
import com.aether.files.model.ViewMode
import com.aether.files.ui.AetherFilesUiState
import com.aether.files.ui.components.FileGridCard
import com.aether.files.ui.components.FileListRow
import com.aether.files.ui.components.SortAndSearchBar
import com.aether.files.ui.components.iconForCategory
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.util.FormatUtils

@Composable
fun CategoryTab(
    state: AetherFilesUiState,
    onSelectCategory: (FileCategory) -> Unit,
    onQueryChange: (String) -> Unit,
    onSortFieldSelected: (SortField) -> Unit,
    onToggleSortOrder: () -> Unit,
    onToggleViewMode: () -> Unit,
    onRefresh: () -> Unit,
    onRequestMediaPermission: () -> Unit,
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
    modifier: Modifier = Modifier
) {
    val extended = AetherTheme.colors
    val items = state.displayedCategoryItems
    val totalCategoryBytes = items.sumOf { it.sizeBytes }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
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
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                IconButton(onClick = onSelectAll) {
                    Icon(Icons.Rounded.SelectAll, contentDescription = "全選")
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "分類檢視",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${state.selectedCategory.labelZh} · ${items.size} 個檔案 · ${FormatUtils.formatFileSize(totalCategoryBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "重新掃描",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Scrollable 6 category chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FileCategory.browsableCategories.forEach { cat ->
                val count = state.categoryFiles[cat]?.size ?: 0
                FilterChip(
                    selected = state.selectedCategory == cat,
                    onClick = { onSelectCategory(cat) },
                    leadingIcon = {
                        Icon(
                            imageVector = iconForCategory(cat),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("${cat.labelZh} ($count)") }
                )
            }
        }

        if (!state.hasMediaPermission) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = extended.cyanSoftBg,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "授予媒體讀取權限以自動掃描裝置中的圖片、影片、音樂與文件。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(onClick = onRequestMediaPermission) {
                        Text("授權")
                    }
                }
            }
        }

        SortAndSearchBar(
            query = state.categorySearchQuery,
            placeholder = "搜尋「${state.selectedCategory.labelZh}」中的檔案…",
            sortConfig = state.sortConfig,
            viewMode = state.viewMode,
            onQueryChange = onQueryChange,
            onSortFieldSelected = onSortFieldSelected,
            onToggleSortOrder = onToggleSortOrder,
            onToggleViewMode = onToggleViewMode,
            onEnterSelection = if (!state.isSelectionMode && items.isNotEmpty()) onEnterSelection else null
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isScanningCategories && items.isEmpty() -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                items.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = iconForCategory(state.selectedCategory),
                            contentDescription = null,
                            tint = extended.colorFor(state.selectedCategory).copy(alpha = 0.55f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "目前沒有找到${state.selectedCategory.labelZh}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "可授權更多資料夾或授予媒體權限後重新掃描",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                }
                state.viewMode == ViewMode.LIST -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(items, key = { it.id }) { item ->
                            FileListRow(
                                item = item,
                                isSelected = item.id in state.selectedIds,
                                isSelectionMode = state.isSelectionMode,
                                showRelativePath = true,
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
                        contentPadding = PaddingValues(bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(items, key = { it.id }) { item ->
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
