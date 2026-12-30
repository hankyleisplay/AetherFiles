package com.aether.files.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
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
import com.aether.files.privileged.PrivilegedShellManager
import com.aether.files.ui.components.MultiSelectActionBar
import com.aether.files.ui.components.TrashBatchActionBar
import com.aether.files.ui.dialogs.ApkInspectorDialog
import com.aether.files.ui.dialogs.ArchiveBrowserDialog
import com.aether.files.ui.dialogs.BatchApkInstallDialog
import com.aether.files.ui.dialogs.BatchRenameDialog
import com.aether.files.ui.dialogs.ConflictResolutionDialog
import com.aether.files.ui.dialogs.CreateItemDialog
import com.aether.files.ui.dialogs.EmptyTrashConfirmDialog
import com.aether.files.ui.dialogs.EnhancedFileDetailsDialog
import com.aether.files.ui.dialogs.ImagePreviewDialog
import com.aether.files.ui.dialogs.MediaPlayerDialog
import com.aether.files.ui.dialogs.MoveToTrashConfirmDialog
import com.aether.files.ui.dialogs.OpenAsDialog
import com.aether.files.ui.dialogs.OperationProgressDialog
import com.aether.files.ui.dialogs.PdfViewerDialog
import com.aether.files.ui.dialogs.PermanentDeleteConfirmDialog
import com.aether.files.ui.dialogs.RenameDialog
import com.aether.files.ui.dialogs.SettingsDialog
import com.aether.files.ui.dialogs.SystemDeleteConfirmDialog
import com.aether.files.ui.dialogs.TextEditorDialog
import com.aether.files.ui.dialogs.UpdateDialog
import com.aether.files.ui.dialogs.WelcomeTourDialog
import com.aether.files.ui.dialogs.ZipCompressDialog
import com.aether.files.ui.screens.BrowseTab
import com.aether.files.ui.screens.CategoryTab
import com.aether.files.ui.screens.FileTransfersScreen
import com.aether.files.ui.screens.InstalledAppsScreen
import com.aether.files.ui.screens.LanServerScreen
import com.aether.files.ui.screens.OverviewTab
import com.aether.files.ui.screens.StorageAnalyzerScreen
import com.aether.files.ui.screens.TerminalScreen
import com.aether.files.ui.screens.ToolsTab
import com.aether.files.ui.screens.TrashTab
import com.aether.files.ui.screens.VaultScreen
import com.aether.files.ui.theme.AetherFilesTheme
import com.aether.files.util.FileClassifier

@Composable
fun AetherFilesApp(
    viewModel: AetherFilesViewModel,
    onRequestAllFilesAccess: () -> Unit,
    onRequestAuthorizeFolder: (Uri?) -> Unit,
    onRequestMediaPermissions: () -> Unit,
    onRequestNotificationPermission: () -> Boolean = { true },
    onTriggerBiometricUnlock: (onSuccess: () -> Unit, onError: (String) -> Unit) -> Unit = { _, onErr -> onErr("不支援生物辨識") },
    onLaunchIntent: (Intent) -> Boolean = { false },
    onOpenExternalUrl: (String) -> Unit = {}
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
                if (state.activeToolScreen != null) {
                    // Full-screen tool view hides main bottom bar
                } else when {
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
                        val hasApks = selectedItems.any { !it.isDirectory && FileClassifier.isApkOrSplitContainer(it.name) }
                        MultiSelectActionBar(
                            selectedCount = selectedItems.size,
                            canRename = selectedItems.size == 1,
                            canBatchRename = selectedItems.size >= 2,
                            hasApkSelection = hasApks,
                            canMutate = canMutate,
                            onCopy = { viewModel.stageClipboard(selectedItems, isCut = false) },
                            onMove = { viewModel.stageClipboard(selectedItems, isCut = true) },
                            onCompress = { viewModel.requestCompressToZip(selectedItems) },
                            onRename = { selectedItems.singleOrNull()?.let(viewModel::requestRename) },
                            onBatchRename = { viewModel.requestBatchRename(selectedItems) },
                            onShare = { viewModel.shareItems(selectedItems) },
                            onBatchInstallApk = { viewModel.enqueueBatchApkInstall(selectedItems, state.activePrivilegeMode) },
                            onMoveToVault = { viewModel.importFilesToVault(selectedItems, deleteOriginal = true) },
                            onDelete = { viewModel.requestMoveToTrash(selectedItems) }
                        )
                    }
                    else -> {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            val navItems = listOf(
                                Triple(AppTab.OVERVIEW, "總覽", Icons.Rounded.PieChart),
                                Triple(AppTab.BROWSE, "瀏覽", Icons.Rounded.Folder),
                                Triple(AppTab.CATEGORY, "分類", Icons.Rounded.Category),
                                Triple(AppTab.TRASH, "回收區", Icons.Rounded.DeleteOutline),
                                Triple(AppTab.TOOLS, "工具", Icons.Rounded.Build)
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
                val activeTool = state.activeToolScreen
                if (activeTool != null) {
                    when (activeTool) {
                        ToolScreen.TRANSFERS -> FileTransfersScreen(
                            transfers = state.fileTransfers,
                            onBack = viewModel::closeToolScreen,
                            onCancel = viewModel::cancelFileTransfer,
                            onRetry = viewModel::retryFileTransfer,
                            onClearHistory = viewModel::clearFileTransferHistory
                        )
                        ToolScreen.INSTALLED_APPS -> InstalledAppsScreen(
                            state = state.installedAppsState,
                            activePrivilegeMode = state.activePrivilegeMode,
                            onBack = viewModel::closeToolScreen,
                            onSwitchIncludeSystem = viewModel::loadInstalledApps,
                            onSearchChange = viewModel::updateAppSearchQuery,
                            onSortChange = viewModel::setAppSortField,
                            onSelectApp = viewModel::selectInstalledApp,
                            onExtractApk = viewModel::extractInstalledAppApk,
                            onUninstall = { app -> onLaunchIntent(viewModel.buildUninstallIntent(app.packageName)) },
                            onOpenAppInfo = { app -> onLaunchIntent(viewModel.buildAppInfoIntent(app.packageName)) },
                            onSetEnabled = viewModel::setInstalledAppEnabled,
                            onForceStop = viewModel::forceStopApp,
                            onClearCache = viewModel::clearAppCache,
                            onClearData = viewModel::clearAppData,
                            onRequestUsageAccess = { onLaunchIntent(viewModel.buildUsageAccessIntent()) }
                        )
                        ToolScreen.STORAGE_ANALYZER -> StorageAnalyzerScreen(
                            state = state.analyzerState,
                            onBack = viewModel::closeToolScreen,
                            onThresholdChange = viewModel::setLargeFileThresholdMb,
                            onStartScan = viewModel::startStorageAnalysis,
                            onCancelScan = viewModel::cancelStorageAnalysis,
                            onDeleteSelectedDuplicates = viewModel::deleteDuplicateFiles
                        )
                        ToolScreen.LAN_SERVER -> LanServerScreen(
                            serverState = state.lanServerState,
                            defaultRootPath = state.currentSegment?.takeIf { it.source == StorageSource.LOCAL_FILE }?.uri
                                ?: state.volumeRoots.firstOrNull()?.uri
                                ?: "/storage/emulated/0",
                            onBack = viewModel::closeToolScreen,
                            onRequestNotificationPermission = onRequestNotificationPermission,
                            onStartServer = viewModel::startLanServer,
                            onStopServer = viewModel::stopLanServer
                        )
                        ToolScreen.VAULT -> VaultScreen(
                            state = state.vaultState,
                            autoLockSeconds = state.vaultAutoLockSeconds,
                            onBack = viewModel::closeToolScreen,
                            onSetupPin = viewModel::setupVaultPin,
                            onUnlockPin = viewModel::unlockVaultWithPin,
                            onRequestBiometric = onTriggerBiometricUnlock,
                            onBiometricSuccess = viewModel::unlockVaultWithBiometricSuccess,
                            onLock = viewModel::lockVault,
                            onToggleBiometric = viewModel::setVaultBiometricEnabled,
                            onChangeAutoLockSeconds = viewModel::setVaultAutoLockSeconds,
                            onPreviewEntry = viewModel::previewVaultEntry,
                            onExportEntry = viewModel::exportVaultEntry,
                            onDeleteEntry = viewModel::deleteVaultEntry
                        )
                        ToolScreen.TERMINAL -> TerminalScreen(
                            state = state.terminalState,
                            shizukuStatus = state.shizukuStatus,
                            rootStatus = state.rootStatus,
                            onBack = viewModel::closeToolScreen,
                            onSelectMode = viewModel::setTerminalMode,
                            onSubmitCommand = viewModel::submitTerminalCommand,
                            onInterrupt = viewModel::interruptTerminalCommand,
                            onClearOutput = viewModel::clearTerminalOutput,
                            onDismissDangerous = viewModel::dismissDangerousCommandDialog
                        )
                    }
                } else when (state.activeTab) {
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
                        onOpenAnalyzer = { viewModel.openToolScreen(ToolScreen.STORAGE_ANALYZER) },
                        onOpenBookmark = viewModel::openBookmark,
                        onOpenRecent = viewModel::openRecentFile,
                        onClearRecents = viewModel::clearRecentFiles,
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
                        onToggleRecursiveSearch = viewModel::setSearchRecursive,
                        onSelectSearchCategory = { viewModel.updateSearchFilter(category = it) },
                        onSelectSearchMinSize = { viewModel.updateSearchFilter(minSizeBytes = it) },
                        onSelectSearchMaxSize = { viewModel.updateSearchFilter(maxSizeBytes = it) },
                        onSelectSearchExtension = { viewModel.updateSearchFilter(extensionFilter = it) },
                        onSelectSearchModifiedAfter = { viewModel.updateSearchFilter(modifiedAfterMillis = it) },
                        onClearSearchFilters = viewModel::clearSearchFilters,
                        onSortFieldSelected = viewModel::setSortField,
                        onToggleSortOrder = viewModel::toggleSortOrder,
                        onToggleViewMode = viewModel::toggleViewMode,
                        onToggleHiddenFiles = { viewModel.setShowHiddenFiles(!state.showHiddenFiles) },
                        onToggleBookmark = viewModel::toggleCurrentFolderBookmark,
                        onToggleDualPane = viewModel::toggleDualPane,
                        onOpenTerminal = { viewModel.openToolScreen(ToolScreen.TERMINAL) },
                        onSwitchPrivilegeMode = viewModel::switchPrivilegeMode,
                        onSelectSecondaryRoot = viewModel::selectSecondaryRoot,
                        onSecondaryItemClick = viewModel::navigateSecondaryTo,
                        onSecondaryUp = viewModel::navigateSecondaryUp,
                        onTransferToSecondary = viewModel::transferToSecondaryPane,
                        onEnterSelection = viewModel::toggleSelectionMode,
                        onExitSelection = viewModel::exitSelectionMode,
                        onSelectAll = viewModel::selectAllVisible,
                        onItemClick = viewModel::onItemClick,
                        onItemLongClick = { viewModel.startSelectionWith(it.id) },
                        onOpenSystem = { viewModel.openWithSystemApp(it) },
                        onShare = { viewModel.shareItems(listOf(it)) },
                        onMoveToVault = { viewModel.importFilesToVault(listOf(it), deleteOriginal = true) },
                        onRename = viewModel::requestRename,
                        onCopy = { viewModel.stageClipboard(listOf(it), isCut = false) },
                        onMove = { viewModel.stageClipboard(listOf(it), isCut = true) },
                        onCompress = { viewModel.requestCompressToZip(listOf(it)) },
                        onExtract = viewModel::openArchiveBrowser,
                        onDetails = viewModel::openDetailsDialog,
                        onDelete = { viewModel.requestMoveToTrash(listOf(it)) },
                        onNewFolder = viewModel::openNewFolderDialog,
                        onNewFile = viewModel::openNewFileDialog,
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
                        onOpenSystem = { viewModel.openWithSystemApp(it) },
                        onRename = viewModel::requestRename,
                        onCopy = { viewModel.stageClipboard(listOf(it), isCut = false) },
                        onMove = { viewModel.stageClipboard(listOf(it), isCut = true) },
                        onCompress = { viewModel.requestCompressToZip(listOf(it)) },
                        onExtract = viewModel::openArchiveBrowser,
                        onDetails = viewModel::openDetailsDialog,
                        onDelete = { viewModel.requestMoveToTrash(listOf(it)) }
                    )
                    AppTab.TRASH -> TrashTab(
                        state = state,
                        onEmptyTrash = viewModel::requestEmptyTrash,
                        onRestoreEntry = { viewModel.restoreTrashEntries(listOf(it)) },
                        onPermanentDeleteEntry = { viewModel.requestPermanentDelete(listOf(it)) },
                        onEntryClick = { entry -> if (state.isSelectionMode) viewModel.toggleSelection(entry.id) },
                        onEntryLongClick = { entry -> viewModel.startSelectionWith(entry.id) },
                        onExitSelection = viewModel::exitSelectionMode,
                        onSelectAll = viewModel::selectAllVisible
                    )
                    AppTab.TOOLS -> ToolsTab(
                        state = state,
                        onOpenTool = viewModel::openToolScreen,
                        onOpenSettings = viewModel::openSettingsDialog,
                        onOpenShizukuApp = {
                            viewModel.buildOpenShizukuAppIntent()?.let(onLaunchIntent)
                        }
                    )
                }
            }
        }

        // Modal Dialogs & Viewers
        if (state.newFolderDialogOpen) {
            CreateItemDialog(
                mode = state.createItemMode,
                onDismiss = viewModel::dismissNewFolderDialog,
                onCreate = { name ->
                    if (state.createItemMode == CreateItemMode.FOLDER) viewModel.createFolder(name)
                    else viewModel.createFile(name)
                }
            )
        }

        state.renameTarget?.let { target ->
            RenameDialog(
                item = target,
                onDismiss = viewModel::dismissRenameDialog,
                onRename = { newName -> viewModel.renameItem(target, newName) }
            )
        }

        if (state.batchRenameTargets.isNotEmpty()) {
            BatchRenameDialog(
                items = state.batchRenameTargets,
                onDismiss = viewModel::dismissBatchRenameDialog,
                onConfirm = { rule -> viewModel.executeBatchRename(state.batchRenameTargets, rule) }
            )
        }

        state.conflictPrompt?.let { prompt ->
            ConflictResolutionDialog(
                itemName = prompt.itemName,
                canOverwrite = prompt.canOverwrite,
                onResolve = viewModel::resolveConflict
            )
        }

        state.openAsTarget?.let { target ->
            OpenAsDialog(
                item = target,
                onSelectType = { type -> viewModel.openAsType(target, type) },
                onDismiss = viewModel::dismissOpenAsDialog
            )
        }

        if (state.deleteConfirmItems.isNotEmpty()) {
            MoveToTrashConfirmDialog(
                items = state.deleteConfirmItems,
                onDismiss = viewModel::dismissDeleteConfirmDialog,
                onConfirm = viewModel::confirmMoveToTrash
            )
        }

        if (state.systemDeleteConfirmItems.isNotEmpty()) {
            SystemDeleteConfirmDialog(
                items = state.systemDeleteConfirmItems,
                onDismiss = viewModel::dismissSystemDeleteConfirmDialog,
                onConfirm = viewModel::confirmSystemDelete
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
            EnhancedFileDetailsDialog(
                item = target,
                hashes = state.detailsHashes,
                isComputingHashes = state.isComputingHashes,
                onComputeHashes = { viewModel.computeDetailsHashes(target) },
                onChmod = { perms -> viewModel.chmodItem(target, perms) },
                onChown = { owner -> viewModel.chownItem(target, owner) },
                onDismiss = viewModel::dismissDetailsDialog
            )
        }

        if (state.zipCompressItems.isNotEmpty()) {
            ZipCompressDialog(
                items = state.zipCompressItems,
                onDismiss = viewModel::dismissZipCompressDialog,
                onConfirm = { zipName, password -> viewModel.compressItemsToZip(state.zipCompressItems, zipName, password) }
            )
        }

        state.archiveBrowserState?.let { archState ->
            ArchiveBrowserDialog(
                state = archState,
                defaultExtractDirPath = remember(archState.item.id) { viewModel.getDefaultExtractDirPath() },
                onRetryWithPassword = { pwd -> viewModel.openArchiveBrowser(archState.item, pwd) },
                onExtractAll = { folder, pwd, dir -> viewModel.extractArchiveAll(folder, pwd, dir) },
                onExtractSingle = { entry, pwd, dir -> viewModel.extractArchiveSingleEntry(entry, pwd, dir) },
                onOpenSystem = { viewModel.openWithSystemApp(archState.item) },
                onDismiss = viewModel::dismissArchiveBrowser,
                onPreviewEntry = { entry, pwd -> viewModel.previewArchiveEntry(entry, pwd) },
                onDismissPreview = viewModel::dismissArchivePreview
            )
        }

        state.apkInspectorState?.let { apkState ->
            ApkInspectorDialog(
                state = apkState,
                shizukuStatus = state.shizukuStatus,
                rootStatus = state.rootStatus,
                defaultExtractDirPath = remember(apkState.item.id) { viewModel.getDefaultExtractDirPath() },
                onDismiss = viewModel::dismissApkInspector,
                onInstallNormal = { viewModel.installInspectedApk(null, false) },
                onInstallPrivileged = { mode, allowDown -> viewModel.installInspectedApk(mode, allowDown) },
                onOpenUnknownSourcesSettings = { onLaunchIntent(viewModel.openUnknownSourcesSettingsIntent()) },
                onLaunchInstalledApp = { pkg -> viewModel.buildLaunchInstalledAppIntent(pkg)?.let(onLaunchIntent) },
                onOpenExternal = { viewModel.openWithSystemApp(apkState.item) },
                onExtractSingleEntry = { entry, dir -> viewModel.extractApkEntry(entry, dir) },
                onExtractAll = { dir -> viewModel.extractAllApkEntries(dir) },
                onToggleSplitEntry = viewModel::toggleSplitEntryRecommended
            )
        }

        if (state.batchInstallDialogOpen) {
            BatchApkInstallDialog(
                queue = state.batchInstallQueue,
                isRunning = state.isBatchInstalling,
                onDismiss = viewModel::dismissBatchInstallDialog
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
                siblings = state.imagePreviewSiblings,
                onDismiss = viewModel::dismissImagePreview,
                onOpenSystem = { active -> viewModel.openWithSystemApp(active) }
            )
        }

        state.mediaPlayerState?.let { mediaState ->
            MediaPlayerDialog(
                state = mediaState,
                onDismiss = viewModel::dismissMediaPlayer,
                onSwitchTrack = viewModel::switchMediaPlaylistItem,
                onOpenExternal = { viewModel.openWithSystemApp(mediaState.item) }
            )
        }

        state.pdfViewerState?.let { pdfState ->
            PdfViewerDialog(
                state = pdfState,
                onDismiss = viewModel::dismissPdfViewer,
                onOpenExternal = { viewModel.openWithSystemApp(pdfState.item) }
            )
        }

        state.textPreviewState?.let { previewState ->
            TextEditorDialog(
                state = previewState,
                autoBackupEnabled = state.autoBackupOnSave,
                onTextChange = viewModel::updateEditedText,
                onReplaceAll = viewModel::replaceAllInEditor,
                onSave = viewModel::saveEditedText,
                onDismiss = viewModel::dismissTextPreview,
                onOpenSystem = { viewModel.openWithSystemApp(previewState.item) },
                onPreviewVersion = viewModel::previewTextVersion,
                onRestoreVersion = viewModel::restoreTextVersion,
                onDismissVersionPreview = viewModel::dismissTextVersionPreview
            )
        }

        if (state.settingsDialogOpen) {
            SettingsDialog(
                themeMode = state.themeMode,
                hasAllFilesAccess = state.hasAllFilesAccess,
                showHiddenFiles = state.showHiddenFiles,
                autoCheckUpdates = state.autoCheckUpdates,
                autoBackupOnSave = state.autoBackupOnSave,
                shizukuStatus = state.shizukuStatus,
                rootStatus = state.rootStatus,
                rootModeEnabled = state.rootModeEnabled,
                rootPermissionDenied = state.rootPermissionDenied,
                updateState = state.updateState,
                authorizedRoots = state.authorizedRoots,
                onSelectTheme = viewModel::setThemeMode,
                onRequestAllFilesAccess = {
                    viewModel.dismissSettingsDialog()
                    onRequestAllFilesAccess()
                },
                onToggleShowHiddenFiles = viewModel::setShowHiddenFiles,
                onToggleAutoCheckUpdates = viewModel::setAutoCheckUpdates,
                onToggleAutoBackupOnSave = viewModel::setAutoBackupOnSave,
                onRequestShizukuPermission = viewModel::requestShizukuPermission,
                onOpenShizukuWebsite = { onOpenExternalUrl(PrivilegedShellManager.SHIZUKU_OFFICIAL_URL) },
                onOpenShizukuApp = {
                    viewModel.buildOpenShizukuAppIntent()?.let(onLaunchIntent)
                },
                onReopenWelcomeTour = viewModel::reopenWelcomeTour,
                onToggleRootMode = viewModel::toggleRootMode,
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

        if (state.showWelcomeTour) {
            WelcomeTourDialog(onDismiss = viewModel::dismissWelcomeTour)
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
