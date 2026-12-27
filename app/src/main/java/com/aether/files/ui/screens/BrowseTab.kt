package com.aether.files.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aether.files.model.DirectoryRestriction
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.SortField
import com.aether.files.model.StorageRoot
import com.aether.files.model.ViewMode
import com.aether.files.privileged.PrivilegeMode
import com.aether.files.privileged.RootStatus
import com.aether.files.privileged.ShizukuStatus
import com.aether.files.ui.AetherFilesUiState
import com.aether.files.ui.components.BreadcrumbBar
import com.aether.files.ui.components.FileGridCard
import com.aether.files.ui.components.TooltipIconButton
import com.aether.files.ui.components.FileListRow
import com.aether.files.ui.components.PasteClipboardBanner
import com.aether.files.ui.components.SortAndSearchBar
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.util.FormatUtils

@Composable
fun BrowseTab(
    state: AetherFilesUiState,
    onSelectRoot: (StorageRoot) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onAuthorizeFolder: (String?) -> Unit,
    onBreadcrumbClick: (Int) -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleRecursiveSearch: (Boolean) -> Unit,
    onSelectSearchCategory: (FileCategory?) -> Unit,
    onSelectSearchMinSize: (Long) -> Unit,
    onSelectSearchMaxSize: (Long) -> Unit = {},
    onSelectSearchExtension: (String) -> Unit = {},
    onSelectSearchModifiedAfter: (Long) -> Unit,
    onClearSearchFilters: () -> Unit,
    onSortFieldSelected: (SortField) -> Unit,
    onToggleSortOrder: () -> Unit,
    onToggleViewMode: () -> Unit,
    onToggleHiddenFiles: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleDualPane: () -> Unit,
    onOpenTerminal: () -> Unit,
    onSwitchPrivilegeMode: (PrivilegeMode) -> Unit,
    onSelectSecondaryRoot: (StorageRoot) -> Unit,
    onSecondaryItemClick: (FileItem) -> Unit,
    onSecondaryUp: () -> Unit,
    onTransferToSecondary: (List<FileItem>, Boolean) -> Unit,
    onEnterSelection: () -> Unit,
    onExitSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onItemClick: (FileItem) -> Unit,
    onItemLongClick: (FileItem) -> Unit,
    onOpenSystem: (FileItem) -> Unit,
    onShare: (FileItem) -> Unit,
    onMoveToVault: (FileItem) -> Unit,
    onRename: (FileItem) -> Unit,
    onCopy: (FileItem) -> Unit,
    onMove: (FileItem) -> Unit,
    onCompress: (FileItem) -> Unit,
    onExtract: (FileItem) -> Unit,
    onDetails: (FileItem) -> Unit,
    onDelete: (FileItem) -> Unit,
    onNewFolder: () -> Unit,
    onNewFile: () -> Unit,
    onPasteHere: () -> Unit,
    onCancelClipboard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val canCreate = !state.isSelectionMode &&
        state.currentSegment != null &&
        !state.isCurrentDirectoryUnreadable &&
        state.currentDirectoryRestriction == null
    var fabMenuOpen by remember { mutableStateOf(false) }
    val activeItems = if (state.searchFilter.isRecursive) state.searchFilter.results else state.displayedItems
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val showDualPane = state.dualPaneEnabled && screenWidthDp >= 600

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (canCreate) {
                Box {
                    FloatingActionButton(
                        onClick = { fabMenuOpen = true },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Icon(imageVector = Icons.Rounded.Add, contentDescription = "新增")
                    }
                    DropdownMenu(expanded = fabMenuOpen, onDismissRequest = { fabMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("新增資料夾") },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                            onClick = { fabMenuOpen = false; onNewFolder() }
                        )
                        DropdownMenuItem(
                            text = { Text("新增檔案") },
                            leadingIcon = { Icon(Icons.Rounded.NoteAdd, null) },
                            onClick = { fabMenuOpen = false; onNewFile() }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header Row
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
                        Row {
                            if (showDualPane && state.selectedIds.isNotEmpty()) {
                                val selected = activeItems.filter { it.id in state.selectedIds }
                                TextButton(onClick = { onTransferToSecondary(selected, false) }) { Text("複製→") }
                                TextButton(onClick = { onTransferToSecondary(selected, true) }) { Text("移動→") }
                            }
                            IconButton(onClick = onSelectAll) {
                                Icon(Icons.Rounded.SelectAll, contentDescription = "全選")
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "檔案瀏覽",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = when (state.activePrivilegeMode) {
                                    PrivilegeMode.ROOT -> AetherTheme.colors.dangerSoftBg
                                    PrivilegeMode.SHIZUKU -> AetherTheme.colors.warningSoftBg
                                    PrivilegeMode.NORMAL -> AetherTheme.colors.cyanSoftBg
                                }
                            ) {
                                Text(
                                    text = state.activePrivilegeMode.badgeZh,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when (state.activePrivilegeMode) {
                                        PrivilegeMode.ROOT -> MaterialTheme.colorScheme.error
                                        PrivilegeMode.SHIZUKU -> AetherTheme.colors.warningColor
                                        PrivilegeMode.NORMAL -> MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (state.currentSegment != null) {
                                TooltipIconButton(
                                    icon = if (state.isCurrentFolderBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    label = "收藏資料夾",
                                    onClick = onToggleBookmark,
                                    tint = if (state.isCurrentFolderBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TooltipIconButton(
                                icon = Icons.Rounded.Terminal,
                                label = "在此開啟終端機",
                                onClick = onOpenTerminal
                            )
                            if (screenWidthDp >= 600) {
                                TooltipIconButton(
                                    icon = Icons.Rounded.VerticalSplit,
                                    label = "雙欄模式",
                                    onClick = onToggleDualPane,
                                    tint = if (state.dualPaneEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TooltipIconButton(
                                icon = if (state.showHiddenFiles) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                label = if (state.showHiddenFiles) "隱藏點開頭檔案" else "顯示隱藏檔案",
                                onClick = onToggleHiddenFiles,
                                tint = if (state.showHiddenFiles) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Storage roots & privilege mode switcher chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    state.allAvailableRoots.forEach { root ->
                        FilterChip(
                            selected = state.activeRoot?.uri == root.uri && state.activeRoot.source == root.source,
                            onClick = { onSelectRoot(root) },
                            label = { Text(root.label) }
                        )
                    }
                    if (state.shizukuStatus == ShizukuStatus.AUTHORIZED) {
                        AssistChip(
                            onClick = { onSwitchPrivilegeMode(PrivilegeMode.SHIZUKU) },
                            label = { Text("Shizuku") }
                        )
                    }
                    if (state.rootStatus == RootStatus.AUTHORIZED && state.rootModeEnabled) {
                        AssistChip(
                            onClick = { onSwitchPrivilegeMode(PrivilegeMode.ROOT) },
                            label = { Text("Root") }
                        )
                    }
                    AssistChip(
                        onClick = { onAuthorizeFolder(null) },
                        label = { Text("授權資料夾") },
                        leadingIcon = { Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp)) }
                    )
                }

                if (state.allAvailableRoots.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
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
                                Icon(Icons.Rounded.FolderSpecial, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                                Text("選擇儲存空間存取方式", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "開啟「所有檔案存取」可一次瀏覽整個內部儲存空間與 SD 卡；也可以改用 SAF 僅授權單一資料夾。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = onRequestAllFilesAccess, modifier = Modifier.weight(1f)) { Text("前往設定開啟") }
                                    OutlinedButton(onClick = { onAuthorizeFolder(null) }, modifier = Modifier.weight(1f)) { Text("先用資料夾授權") }
                                }
                            }
                        }
                    }
                } else {
                    BreadcrumbBar(segments = state.breadcrumbs, onSegmentClick = onBreadcrumbClick)

                    SortAndSearchBar(
                        query = state.searchQuery,
                        placeholder = if (state.searchFilter.isRecursive) "遞迴搜尋子資料夾檔案…" else "搜尋目前資料夾內的檔案名稱…",
                        sortConfig = state.sortConfig,
                        viewMode = state.viewMode,
                        onQueryChange = onQueryChange,
                        onSortFieldSelected = onSortFieldSelected,
                        onToggleSortOrder = onToggleSortOrder,
                        onToggleViewMode = onToggleViewMode,
                        onEnterSelection = if (!state.isSelectionMode && activeItems.isNotEmpty()) onEnterSelection else null
                    )

                    // Recursive search & filter chips
                    if (state.searchQuery.isNotBlank() || state.searchFilter.isRecursive) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = state.searchFilter.isRecursive,
                                onClick = { onToggleRecursiveSearch(!state.searchFilter.isRecursive) },
                                label = { Text("遞迴子資料夾") }
                            )
                            FilterChip(
                                selected = state.searchFilter.categoryFilter == FileCategory.IMAGES,
                                onClick = { onSelectSearchCategory(if (state.searchFilter.categoryFilter == FileCategory.IMAGES) null else FileCategory.IMAGES) },
                                label = { Text("圖片") }
                            )
                            FilterChip(
                                selected = state.searchFilter.categoryFilter == FileCategory.VIDEOS,
                                onClick = { onSelectSearchCategory(if (state.searchFilter.categoryFilter == FileCategory.VIDEOS) null else FileCategory.VIDEOS) },
                                label = { Text("影片") }
                            )
                            FilterChip(
                                selected = state.searchFilter.categoryFilter == FileCategory.DOCUMENTS,
                                onClick = { onSelectSearchCategory(if (state.searchFilter.categoryFilter == FileCategory.DOCUMENTS) null else FileCategory.DOCUMENTS) },
                                label = { Text("文件") }
                            )
                            FilterChip(
                                selected = state.searchFilter.minSizeBytes >= 10L * 1024L * 1024L,
                                onClick = { onSelectSearchMinSize(if (state.searchFilter.minSizeBytes >= 10L * 1024L * 1024L) 0L else 10L * 1024L * 1024L) },
                                label = { Text("> 10MB") }
                            )
                            FilterChip(
                                selected = state.searchFilter.modifiedAfterMillis > 0L,
                                onClick = {
                                    val sevenDaysAgo = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
                                    onSelectSearchModifiedAfter(if (state.searchFilter.modifiedAfterMillis > 0L) 0L else sevenDaysAgo)
                                },
                                label = { Text("近 7 天") }
                            )
                            FilterChip(
                                selected = state.searchFilter.maxSizeBytes in 1..(10L * 1024L * 1024L),
                                onClick = { onSelectSearchMaxSize(if (state.searchFilter.maxSizeBytes > 0L) 0L else 10L * 1024L * 1024L) },
                                label = { Text("< 10MB") }
                            )
                            listOf("apk", "zip", "mp4", "mp3", "pdf", "txt").forEach { ext ->
                                FilterChip(
                                    selected = state.searchFilter.extensionFilter.equals(ext, ignoreCase = true),
                                    onClick = { onSelectSearchExtension(if (state.searchFilter.extensionFilter.equals(ext, ignoreCase = true)) "" else ext) },
                                    label = { Text(".$ext") }
                                )
                            }
                            AssistChip(onClick = onClearSearchFilters, label = { Text("清除篩選") })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            var extInput by remember(state.searchFilter.extensionFilter) {
                                mutableStateOf(state.searchFilter.extensionFilter)
                            }
                            OutlinedTextField(
                                value = extInput,
                                onValueChange = { extInput = it.trim().trimStart('.') },
                                label = { Text("副檔名篩選（例如 mkv）") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = { onSelectSearchExtension(extInput) }) { Text("套用") }
                        }
                    }

                    if (state.clipboard != null) {
                        PasteClipboardBanner(
                            clipboard = state.clipboard,
                            onPasteHere = onPasteHere,
                            onCancel = onCancelClipboard
                        )
                    }

                    val restriction = state.currentDirectoryRestriction
                    if (restriction != null && activeItems.isNotEmpty() && !state.isCurrentDirectoryUnreadable) {
                        RestrictionBanner(restriction = restriction, onTrySaf = { onAuthorizeFolder(restriction.path) })
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            state.isLoadingBrowse || state.searchFilter.isSearching -> {
                                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                            }
                            restriction != null && (state.isCurrentDirectoryUnreadable || activeItems.isEmpty()) -> {
                                RestrictionFullCard(
                                    restriction = restriction,
                                    onTrySaf = { onAuthorizeFolder(restriction.path) },
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                            state.isCurrentDirectoryUnreadable -> {
                                Column(
                                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.Lock, null, tint = AetherTheme.colors.warningColor, modifier = Modifier.size(44.dp))
                                    Text("無法讀取此資料夾", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = state.currentDirectoryError ?: "系統未授予此目錄的讀取權限，請確認「所有檔案存取」、Shizuku 或 Root 模式設定。",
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
                            activeItems.isEmpty() -> {
                                Column(
                                    modifier = Modifier.align(Alignment.Center),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.FolderOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), modifier = Modifier.size(48.dp))
                                    Text(
                                        text = if (state.searchQuery.isNotBlank()) "找不到符合搜尋條件的項目" else "這個資料夾目前是空的",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            state.viewMode == ViewMode.LIST -> {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(bottom = 84.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(activeItems, key = { it.id }) { item ->
                                        FileListRow(
                                            item = item,
                                            isSelected = item.id in state.selectedIds,
                                            isSelectionMode = state.isSelectionMode,
                                            showRelativePath = state.searchFilter.isRecursive,
                                            folderSizeBytes = state.folderSizes[item.id],
                                            onClick = { onItemClick(item) },
                                            onLongClick = { onItemLongClick(item) },
                                            onOpenSystem = { onOpenSystem(item) },
                                            onShare = { onShare(item) },
                                            onMoveToVault = { onMoveToVault(item) },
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
                                    items(activeItems, key = { it.id }) { item ->
                                        FileGridCard(
                                            item = item,
                                            isSelected = item.id in state.selectedIds,
                                            isSelectionMode = state.isSelectionMode,
                                            folderSizeBytes = state.folderSizes[item.id],
                                            onClick = { onItemClick(item) },
                                            onLongClick = { onItemLongClick(item) },
                                            onOpenSystem = { onOpenSystem(item) },
                                            onShare = { onShare(item) },
                                            onMoveToVault = { onMoveToVault(item) },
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

            // Secondary Pane (Dual-pane tablet/landscape mode)
            if (showDualPane) {
                VerticalDivider()
                Column(
                    modifier = Modifier
                        .weight(0.9f)
                        .fillMaxHeight()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(onClick = onSecondaryUp, enabled = state.secondaryPane.breadcrumbs.size > 1) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "副欄上一層")
                        }
                        Text(
                            text = state.secondaryPane.breadcrumbs.joinToString("/") { it.label }.ifBlank { "副欄" },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.allAvailableRoots.forEach { root ->
                            FilterChip(
                                selected = state.secondaryPane.breadcrumbs.firstOrNull()?.uri == root.uri,
                                onClick = { onSelectSecondaryRoot(root) },
                                label = { Text(root.label) }
                            )
                        }
                    }
                    if (state.secondaryPane.isLoading) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    } else {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.secondaryPane.items, key = { "sec_${it.id}" }) { item ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth().clickable { onSecondaryItemClick(item) }
                                ) {
                                    Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = (if (item.isDirectory) "📁 " else "") + item.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (!item.isDirectory) {
                                            Text(FormatUtils.formatFileSize(item.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
}

@Composable
private fun RestrictionBanner(restriction: DirectoryRestriction, onTrySaf: () -> Unit) {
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
            Icon(Icons.Rounded.Lock, null, tint = extended.warningColor, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(restriction.titleZh, style = MaterialTheme.typography.labelLarge)
                Text("其他 App 的 Android/data 與 Android/obb 子資料夾受系統限制，可改用 Shizuku／Root 模式或嘗試 SAF 授權。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (restriction.canTrySaf) TextButton(onClick = onTrySaf) { Text("用 SAF 授權") }
        }
    }
}

@Composable
private fun RestrictionFullCard(restriction: DirectoryRestriction, onTrySaf: () -> Unit, modifier: Modifier = Modifier) {
    val extended = AetherTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp),
        shape = RoundedCornerShape(18.dp),
        color = extended.warningSoftBg,
        border = BorderStroke(1.dp, extended.warningColor.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.Lock, null, tint = extended.warningColor, modifier = Modifier.size(40.dp))
            Text(restriction.titleZh, style = MaterialTheme.typography.titleMedium)
            Text(restriction.messageZh, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (restriction.canTrySaf) {
                Spacer(modifier = Modifier.height(2.dp))
                FilledTonalButton(onClick = onTrySaf) { Text("用 SAF 授權此資料夾") }
            }
        }
    }
}
