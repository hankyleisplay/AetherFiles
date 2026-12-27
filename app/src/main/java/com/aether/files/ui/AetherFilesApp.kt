package com.aether.files.ui

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.aether.files.data.StorageVolumeManager
import com.aether.files.model.StorageSource
import com.aether.files.ui.components.MultiSelectActionBar
import com.aether.files.ui.components.TrashBatchActionBar
import com.aether.files.ui.dialogs.EmptyTrashConfirmDialog
import com.aether.files.ui.dialogs.FileDetailsDialog
import com.aether.files.ui.dialogs.ImagePreviewDialog
import com.aether.files.ui.dialogs.MoveToTrashConfirmDialog
import com.aether.files.ui.dialogs.NewFolderDialog
import com.aether.files.ui.dialogs.OperationProgressDialog
import com.aether.files.ui.dialogs.PermanentDeleteConfirmDialog
import com.aether.files.ui.dialogs.RenameDialog
import com.aether.files.ui.dialogs.SettingsDialog
import com.aether.files.ui.dialogs.TextPreviewDialog
import com.aether.files.ui.dialogs.UpdateDialog
import com.aether.files.ui.dialogs.ZipCompressDialog
import com.aether.files.ui.dialogs.ZipExtractDialog
import com.aether.files.ui.screens.BrowseTab
import com.aether.files.ui.screens.CategoryTab
import com.aether.files.ui.screens.OverviewTab
import com.aether.files.ui.screens.TrashTab
import com.aether.files.ui.theme.AetherFilesTheme

@Composable
fun AetherFilesApp(
    viewModel: AetherFilesViewModel,
    onRequestAllFilesAccess: () -> Unit,
    onRequestAuthorizeFolder: (Uri?) -> Unit,
    onRequestMediaPermissions: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val message = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearSnackbar()
    }

    AetherFilesTheme(themeMode = state.themeMode) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                when {
                    state.isSelectionMode && state.activeTab == AppTab.TRASH -> {
                        TrashBatchActionBar(
                            selectedCount = state.selectedIds.size,
                            onRestore = { viewModel.restoreTrashEntries(viewModel.selectedTrashEntries()) },
                            onPermanentDelete = { viewModel.requestPermanentDelete(viewModel.selectedTrashEntries()) }
                        )
                    }
                    state.isSelectionMode && (state.activeTab == AppTab.BROWSE || state.activeTab == AppTab.CATEGORY) -> {
                        val selectedItems = viewModel.selectedFileItems()
                        val canMutate = selectedItems.isNotEmpty() && selectedItems.all { it.source != StorageSource.MEDIA_STORE }
                        MultiSelectActionBar(
                            selectedCount = selectedItems.size,
                            canRename = selectedItems.size == 1,
                            canMutate = canMutate,
                            onCopy = { viewModel.stageClipboard(selectedItems, isCut = false) },
                            onMove = { viewModel.stageClipboard(selectedItems, isCut = true) },
                            onCompress = { viewModel.requestCompressToZip(selectedItems) },
                            onRename = { selectedItems.singleOrNull()?.let(viewModel::requestRename) },
                            onDelete = { viewModel.requestMoveToTrash(selectedItems) }
                        )
                    }
                    else -> {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            val navItems = listOf(
                                Triple(AppTab.OVERVIEW, "總覽", Icons.Rounded.PieChart),
                                Triple(AppTab.BROWSE, "瀏覽", Icons.Rounded.Folder),
                                Triple(AppTab.CATEGORY, "分類", Icons.Rounded.Category),
                                Triple(AppTab.TRASH, "回收區", Icons.Rounded.DeleteOutline)
                            )
                            navItems.forEach { (tab, label, icon) ->
                                NavigationBarItem(
                                    selected = state.activeTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (state.activeTab) {
                    AppTab.OVERVIEW -> OverviewTab(
                        state = state,
                        onCycleTheme = viewModel::cycleThemeQuick,
                        onOpenSettings = viewModel::openSettingsDialog,
                        onCategoryClick = viewModel::openCategoryFromOverview,
                        onRootClick = viewModel::selectRoot,
                        onRequestAllFilesAccess = onRequestAllFilesAccess,
                        onAuthorizeFolder = { onRequestAuthorizeFolder(null) },
                        onRequestMediaPermission = onRequestMediaPermissions,
                        onOpenTrash = { viewModel.selectTab(AppTab.TRASH) },
                        onDismissStartupWarning = viewModel::dismissStartupWarning,
                        onOpenUpdateDialog = viewModel::openUpdateDialog,
                        onDismissUpdateBanner = viewModel::dismissUpdateBanner
                    )
                    AppTab.BROWSE -> BrowseTab(
                        state = state,
                        onSelectRoot = viewModel::selectRoot,
                        onRequestAllFilesAccess = onRequestAllFilesAccess,
                        onAuthorizeFolder = { targetPath ->
                            val initialUri = targetPath?.let(StorageVolumeManager::buildSafInitialUriForPath)
                            onRequestAuthorizeFolder(initialUri)
                        },
                        onBreadcrumbClick = viewModel::navigateToBreadcrumb,
                        onQueryChange = viewModel::updateSearchQuery,
                        onSortFieldSelected = viewModel::setSortField,
                        onToggleSortOrder = viewModel::toggleSortOrder,
                        onToggleViewMode = viewModel::toggleViewMode,
                        onToggleHiddenFiles = { viewModel.setShowHiddenFiles(!state.showHiddenFiles) },
                        onEnterSelection = viewModel::toggleSelectionMode,
                        onExitSelection = viewModel::exitSelectionMode,
                        onSelectAll = viewModel::selectAllVisible,
                        onItemClick = viewModel::onItemClick,
                        onItemLongClick = { viewModel.startSelectionWith(it.id) },
                        onOpenSystem = viewModel::openWithSystemApp,
                        onRename = viewModel::requestRename,
                        onCopy = { viewModel.stageClipboard(listOf(it), isCut = false) },
                        onMove = { viewModel.stageClipboard(listOf(it), isCut = true) },
                        onCompress = { viewModel.requestCompressToZip(listOf(it)) },
                        onExtract = viewModel::openZipInspectDialog,
                        onDetails = viewModel::openDetailsDialog,
                        onDelete = { viewModel.requestMoveToTrash(listOf(it)) },
                        onNewFolder = viewModel::openNewFolderDialog,
                        onPasteHere = viewModel::pasteClipboardHere,
                        onCancelClipboard = viewModel::clearClipboard
                    )
                    AppTab.CATEGORY -> CategoryTab(
                        state = state,
                        onSelectCategory = viewModel::selectCategory,
                        onQueryChange = viewModel::updateCategorySearchQuery,
                        onSortFieldSelected = viewModel::setSortField,
                        onToggleSortOrder = viewModel::toggleSortOrder,
                        onToggleViewMode = viewModel::toggleViewMode,
                        onRefresh = viewModel::refreshAll,
                        onRequestMediaPermission = onRequestMediaPermissions,
                        onEnterSelection = viewModel::toggleSelectionMode,
                        onExitSelection = viewModel::exitSelectionMode,
                        onSelectAll = viewModel::selectAllVisible,
                        onItemClick = viewModel::onItemClick,
                        onItemLongClick = { viewModel.startSelectionWith(it.id) },
                        onOpenSystem = viewModel::openWithSystemApp,
                        onRename = viewModel::requestRename,
                        onCopy = { viewModel.stageClipboard(listOf(it), isCut = false) },
                        onMove = { viewModel.stageClipboard(listOf(it), isCut = true) },
                        onCompress = { viewModel.requestCompressToZip(listOf(it)) },
                        onExtract = viewModel::openZipInspectDialog,
                        onDetails = viewModel::openDetailsDialog,
                        onDelete = { viewModel.requestMoveToTrash(listOf(it)) }
                    )
                    AppTab.TRASH -> TrashTab(
                        state = state,
                        onEmptyTrash = viewModel::requestEmptyTrash,
                        onRestoreEntry = { viewModel.restoreTrashEntries(listOf(it)) },
                        onPermanentDeleteEntry = { viewModel.requestPermanentDelete(listOf(it)) },
                        onEntryClick = { entry ->
                            if (state.isSelectionMode) viewModel.toggleSelection(entry.id)
                        },
                        onEntryLongClick = { entry -> viewModel.startSelectionWith(entry.id) },
                        onExitSelection = viewModel::exitSelectionMode,
                        onSelectAll = viewModel::selectAllVisible
                    )
                }
            }
        }

        // Modal Dialogs & Previews
        if (state.newFolderDialogOpen) {
            NewFolderDialog(
                onDismiss = viewModel::dismissNewFolderDialog,
                onCreate = viewModel::createFolder
            )
        }

        state.renameTarget?.let { target ->
            RenameDialog(
                item = target,
                onDismiss = viewModel::dismissRenameDialog,
                onRename = { newName -> viewModel.renameItem(target, newName) }
            )
        }

        if (state.deleteConfirmItems.isNotEmpty()) {
            MoveToTrashConfirmDialog(
                items = state.deleteConfirmItems,
                onDismiss = viewModel::dismissDeleteConfirmDialog,
                onConfirm = viewModel::confirmMoveToTrash
            )
        }

        if (state.permanentDeleteConfirmEntries.isNotEmpty()) {
            PermanentDeleteConfirmDialog(
                entries = state.permanentDeleteConfirmEntries,
                onDismiss = viewModel::dismissPermanentDeleteConfirm,
                onConfirm = viewModel::confirmPermanentDelete
            )
        }

        if (state.emptyTrashConfirmOpen) {
            EmptyTrashConfirmDialog(
                count = state.trashEntries.size,
                onDismiss = viewModel::dismissEmptyTrashConfirm,
                onConfirm = viewModel::confirmEmptyTrash
            )
        }

        state.detailsTarget?.let { target ->
            FileDetailsDialog(
                item = target,
                onDismiss = viewModel::dismissDetailsDialog
            )
        }

        if (state.zipCompressItems.isNotEmpty()) {
            ZipCompressDialog(
                items = state.zipCompressItems,
                onDismiss = viewModel::dismissZipCompressDialog,
                onConfirm = { zipName -> viewModel.compressItemsToZip(state.zipCompressItems, zipName) }
            )
        }

        state.zipExtractState?.let { extractState ->
            ZipExtractDialog(
                state = extractState,
                onDismiss = viewModel::dismissZipExtractDialog,
                onExtract = { folderName -> viewModel.extractZip(extractState.item, folderName) },
                onOpenSystem = { viewModel.openWithSystemApp(extractState.item) }
            )
        }

        state.operationProgress?.let { progress ->
            OperationProgressDialog(
                progress = progress,
                onCancel = viewModel::cancelCurrentOperation
            )
        }

        state.imagePreviewItem?.let { item ->
            ImagePreviewDialog(
                item = item,
                onDismiss = viewModel::dismissImagePreview,
                onOpenSystem = { viewModel.openWithSystemApp(item) }
            )
        }

        state.textPreviewState?.let { previewState ->
            TextPreviewDialog(
                state = previewState,
                onDismiss = viewModel::dismissTextPreview,
                onOpenSystem = { viewModel.openWithSystemApp(previewState.item) },
                onCopiedMessage = { /* clipboard updated */ }
            )
        }

        if (state.settingsDialogOpen) {
            SettingsDialog(
                themeMode = state.themeMode,
                hasAllFilesAccess = state.hasAllFilesAccess,
                showHiddenFiles = state.showHiddenFiles,
                autoCheckUpdates = state.autoCheckUpdates,
                updateState = state.updateState,
                authorizedRoots = state.authorizedRoots,
                onSelectTheme = viewModel::setThemeMode,
                onRequestAllFilesAccess = {
                    viewModel.dismissSettingsDialog()
                    onRequestAllFilesAccess()
                },
                onToggleShowHiddenFiles = viewModel::setShowHiddenFiles,
                onToggleAutoCheckUpdates = viewModel::setAutoCheckUpdates,
                onCheckUpdatesNow = viewModel::checkForUpdatesManually,
                onOpenUpdateDialog = {
                    viewModel.dismissSettingsDialog()
                    viewModel.openUpdateDialog()
                },
                onAuthorizeFolder = {
                    viewModel.dismissSettingsDialog()
                    onRequestAuthorizeFolder(null)
                },
                onRevokeRoot = viewModel::revokeSafRoot,
                onDismiss = viewModel::dismissSettingsDialog
            )
        }

        if (state.updateState.showUpdateDialog && state.updateState.availableRelease != null) {
            UpdateDialog(
                updateState = state.updateState,
                onStartDownload = viewModel::startUpdateDownloadAndInstall,
                onCancelDownload = viewModel::cancelUpdateDownload,
                onOpenInstallPermissionSettings = viewModel::openInstallPermissionSettings,
                onRetryInstall = viewModel::installVerifiedApk,
                onDismiss = viewModel::dismissUpdateDialog
            )
        }
    }
}
