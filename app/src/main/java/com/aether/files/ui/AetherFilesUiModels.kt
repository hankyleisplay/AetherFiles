package com.aether.files.ui

import com.aether.files.analysis.StorageAnalysisReport
import com.aether.files.apk.ApkInspectionResult
import com.aether.files.apk.ApkInstallOutcome
import com.aether.files.apk.BatchApkInstallItem
import com.aether.files.apps.AppSortField
import com.aether.files.apps.InstalledAppInfo
import com.aether.files.archive.ArchiveEntryInfo
import com.aether.files.archive.ArchiveFormat
import com.aether.files.data.BookmarkItem
import com.aether.files.data.RecentFileItem
import com.aether.files.data.TextVersionEntry
import com.aether.files.data.TextPreviewContent
import com.aether.files.lan.LanServerState
import com.aether.files.model.ClipboardState
import com.aether.files.model.DirectoryRestriction
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.OperationProgress
import com.aether.files.model.PathSegment
import com.aether.files.model.SortConfig
import com.aether.files.model.StorageRoot
import com.aether.files.model.StorageSummary
import com.aether.files.model.TrashEntry
import com.aether.files.model.ViewMode
import com.aether.files.privileged.PrivilegeMode
import com.aether.files.privileged.RootStatus
import com.aether.files.privileged.ShizukuStatus
import com.aether.files.ui.theme.ThemeMode
import com.aether.files.update.UpdateUiState
import com.aether.files.util.FileHashes
import com.aether.files.util.FileSorter
import com.aether.files.util.ZipEntryInfo
import com.aether.files.vault.VaultEntry
import java.io.File

enum class AppTab(val labelZh: String) {
    OVERVIEW("總覽"),
    BROWSE("瀏覽"),
    CATEGORY("分類"),
    TRASH("回收區"),
    TOOLS("工具")
}

enum class ToolScreen(val titleZh: String) {
    TRANSFERS("檔案操作中心"),
    INSTALLED_APPS("已安裝 App 管理"),
    STORAGE_ANALYZER("儲存空間分析"),
    LAN_SERVER("區網傳檔"),
    VAULT("加密保險箱"),
    TERMINAL("內建終端機")
}

enum class CreateItemMode {
    FOLDER,
    FILE
}

data class TextPreviewUiState(
    val item: FileItem,
    val content: TextPreviewContent? = null,
    val editedText: String = "",
    val isDirty: Boolean = false,
    val isSaving: Boolean = false,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val saveMessage: String? = null,
    val saveFailed: Boolean = false,
    val versions: List<TextVersionEntry> = emptyList(),
    val versionPreview: Pair<TextVersionEntry, String>? = null
)

data class ZipExtractUiState(
    val item: FileItem,
    val entries: List<ZipEntryInfo> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

data class ArchiveBrowserUiState(
    val item: FileItem,
    val localFile: File? = null,
    val format: ArchiveFormat = ArchiveFormat.UNKNOWN,
    val entries: List<ArchiveEntryInfo> = emptyList(),
    val isLoading: Boolean = true,
    val isUnsupportedRar: Boolean = false,
    val needsPassword: Boolean = false,
    val errorMessage: String? = null,
    val previewEntryName: String? = null,
    val previewImageBytes: ByteArray? = null,
    val previewText: String? = null,
    val previewError: String? = null,
    val isPreviewLoading: Boolean = false
)

data class ApkInspectorUiState(
    val item: FileItem,
    val inspection: ApkInspectionResult? = null,
    val isLoading: Boolean = true,
    val isInstalling: Boolean = false,
    val installOutcome: ApkInstallOutcome? = null,
    val needsUnknownSourcesPermission: Boolean = false,
    val errorMessage: String? = null
)

data class MediaPlayerUiState(
    val item: FileItem,
    val localUri: String,
    val isVideo: Boolean,
    val playlist: List<FileItem> = emptyList(),
    val currentIndex: Int = 0
)

data class PdfViewerUiState(
    val item: FileItem,
    val localFile: File? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

data class ConflictPromptState(
    val itemName: String,
    val canOverwrite: Boolean
)

data class SearchFilterState(
    val isRecursive: Boolean = false,
    val isSearching: Boolean = false,
    val categoryFilter: FileCategory? = null,
    val minSizeBytes: Long = 0L,
    val maxSizeBytes: Long = 0L,
    val extensionFilter: String = "",
    val modifiedAfterMillis: Long = 0L,
    val results: List<FileItem> = emptyList()
)

data class SecondaryPaneState(
    val activeRoot: StorageRoot? = null,
    val breadcrumbs: List<PathSegment> = emptyList(),
    val items: List<FileItem> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
) {
    val currentSegment: PathSegment? get() = breadcrumbs.lastOrNull()
}

data class InstalledAppsUiState(
    val includeSystem: Boolean = false,
    val apps: List<InstalledAppInfo> = emptyList(),
    val isLoading: Boolean = false,
    val searchQuery: String = "",
    val sortField: AppSortField = AppSortField.NAME,
    val selectedApp: InstalledAppInfo? = null,
    val errorMessage: String? = null,
    val hasUsageAccess: Boolean = false
) {
    val filteredApps: List<InstalledAppInfo>
        get() {
            val query = searchQuery.trim()
            val matched = if (query.isEmpty()) apps else apps.filter {
                it.label.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
            }
            return when (sortField) {
                AppSortField.NAME -> matched.sortedBy { it.label.lowercase() }
                AppSortField.SIZE -> matched.sortedByDescending { it.totalSizeBytes }
                AppSortField.INSTALL_DATE -> matched.sortedByDescending { it.firstInstallTimeMillis }
            }
        }
}

data class StorageAnalyzerUiState(
    val isScanning: Boolean = false,
    val scannedFiles: Int = 0,
    val currentPath: String = "",
    val largeFileThresholdMb: Int = 50,
    val report: StorageAnalysisReport? = null,
    val errorMessage: String? = null
)

data class VaultUiState(
    val isInitialized: Boolean = false,
    val isUnlocked: Boolean = false,
    val biometricEnabled: Boolean = false,
    val biometricAvailable: Boolean = false,
    val biometricUnavailableReason: String? = null,
    val entries: List<VaultEntry> = emptyList(),
    val errorMessage: String? = null,
    val isBusy: Boolean = false,
    val showImportPicker: Boolean = false
)

data class TerminalLine(
    val text: String,
    val isCommand: Boolean = false,
    val isError: Boolean = false
)

data class TerminalUiState(
    val cwd: String = "/storage/emulated/0",
    val mode: PrivilegeMode = PrivilegeMode.NORMAL,
    val lines: List<TerminalLine> = emptyList(),
    val history: List<String> = emptyList(),
    val isRunning: Boolean = false,
    val pendingDangerousCommand: String? = null,
    val pendingDangerousReason: String? = null
)

data class AetherFilesUiState(
    val activeTab: AppTab = AppTab.OVERVIEW,
    val activeToolScreen: ToolScreen? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val sortConfig: SortConfig = SortConfig(),
    val viewMode: ViewMode = ViewMode.LIST,
    val showHiddenFiles: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val autoBackupOnSave: Boolean = true,
    val rootModeEnabled: Boolean = false,
    val rootPermissionDenied: Boolean = false,
    val vaultAutoLockSeconds: Int = 60,
    val updateState: UpdateUiState = UpdateUiState(),
    val storageSummary: StorageSummary = StorageSummary.EMPTY,
    val hasAllFilesAccess: Boolean = false,
    val hasMediaPermission: Boolean = false,
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_INSTALLED,
    val rootStatus: RootStatus = RootStatus.UNKNOWN,
    val activePrivilegeMode: PrivilegeMode = PrivilegeMode.NORMAL,
    val volumeRoots: List<StorageRoot> = emptyList(),
    val authorizedRoots: List<StorageRoot> = emptyList(),
    val activeRoot: StorageRoot? = null,
    val breadcrumbs: List<PathSegment> = emptyList(),
    val currentItems: List<FileItem> = emptyList(),
    val displayedItems: List<FileItem> = emptyList(),
    val currentDirectoryRestriction: DirectoryRestriction? = null,
    val isCurrentDirectoryUnreadable: Boolean = false,
    val currentDirectoryError: String? = null,
    val searchQuery: String = "",
    val searchFilter: SearchFilterState = SearchFilterState(),
    val isLoadingBrowse: Boolean = false,
    val dualPaneEnabled: Boolean = false,
    val secondaryPane: SecondaryPaneState = SecondaryPaneState(),
    val selectedCategory: FileCategory = FileCategory.IMAGES,
    val categoryFiles: Map<FileCategory, List<FileItem>> = emptyMap(),
    val categorySearchQuery: String = "",
    val isScanningCategories: Boolean = false,
    val trashEntries: List<TrashEntry> = emptyList(),
    val bookmarks: List<BookmarkItem> = emptyList(),
    val recentFiles: List<RecentFileItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val isSelectionMode: Boolean = false,
    val clipboard: ClipboardState? = null,
    val operationProgress: OperationProgress? = null,
    val fileTransfers: List<FileTransfer> = emptyList(),
    val conflictPrompt: ConflictPromptState? = null,
    val newFolderDialogOpen: Boolean = false,
    val createItemMode: CreateItemMode = CreateItemMode.FOLDER,
    val renameTarget: FileItem? = null,
    val batchRenameTargets: List<FileItem> = emptyList(),
    val deleteConfirmItems: List<FileItem> = emptyList(),
    val systemDeleteConfirmItems: List<FileItem> = emptyList(),
    val permanentDeleteConfirmEntries: List<TrashEntry> = emptyList(),
    val emptyTrashConfirmOpen: Boolean = false,
    val detailsTarget: FileItem? = null,
    val detailsHashes: FileHashes? = null,
    val isComputingHashes: Boolean = false,
    val openAsTarget: FileItem? = null,
    val zipCompressItems: List<FileItem> = emptyList(),
    val zipExtractState: ZipExtractUiState? = null,
    val archiveBrowserState: ArchiveBrowserUiState? = null,
    val apkInspectorState: ApkInspectorUiState? = null,
    val batchInstallQueue: List<BatchApkInstallItem> = emptyList(),
    val batchInstallDialogOpen: Boolean = false,
    val isBatchInstalling: Boolean = false,
    val imagePreviewItem: FileItem? = null,
    val imagePreviewSiblings: List<FileItem> = emptyList(),
    val mediaPlayerState: MediaPlayerUiState? = null,
    val pdfViewerState: PdfViewerUiState? = null,
    val textPreviewState: TextPreviewUiState? = null,
    val installedAppsState: InstalledAppsUiState = InstalledAppsUiState(),
    val analyzerState: StorageAnalyzerUiState = StorageAnalyzerUiState(),
    val lanServerState: LanServerState = LanServerState(),
    val vaultState: VaultUiState = VaultUiState(),
    val terminalState: TerminalUiState = TerminalUiState(),
    val settingsDialogOpen: Boolean = false,
    val showWelcomeTour: Boolean = false,
    val folderSizes: Map<String, Long> = emptyMap(),
    val snackbarMessage: String? = null,
    val startupWarningMessage: String? = null,
    val isBootstrapped: Boolean = false
) {
    val currentSegment: PathSegment?
        get() = breadcrumbs.lastOrNull()

    val displayedCategoryItems: List<FileItem>
        get() {
            val raw = categoryFiles[selectedCategory].orEmpty()
            val visible = FileSorter.filterHidden(raw, showHiddenFiles)
            val filtered = FileSorter.filterByName(visible, categorySearchQuery)
            return FileSorter.sort(filtered, sortConfig)
        }

    val allAvailableRoots: List<StorageRoot>
        get() = buildList {
            addAll(volumeRoots)
            addAll(authorizedRoots)
            if (shizukuStatus == ShizukuStatus.AUTHORIZED) {
                add(
                    StorageRoot(
                        id = "shizuku:/",
                        label = "根目錄 (Shizuku)",
                        uri = "/",
                        source = com.aether.files.model.StorageSource.SHIZUKU,
                        subtitle = "Shell 身分（非 Root）"
                    )
                )
            }
            if (rootStatus == RootStatus.AUTHORIZED && rootModeEnabled) {
                add(
                    StorageRoot(
                        id = "root:/",
                        label = "根目錄 (Root)",
                        uri = "/",
                        source = com.aether.files.model.StorageSource.ROOT,
                        subtitle = "超級使用者 (uid 0)"
                    )
                )
            }
        }

    val isCurrentFolderBookmarked: Boolean
        get() {
            val seg = currentSegment ?: return false
            return bookmarks.any { it.uri == seg.uri && it.source == seg.source.name }
        }
}
