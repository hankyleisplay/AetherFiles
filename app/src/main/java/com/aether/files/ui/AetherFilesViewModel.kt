package com.aether.files.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aether.files.BuildConfig
import com.aether.files.data.FileRepository
import com.aether.files.data.LegacyDemoCleanup
import com.aether.files.data.MediaStoreScanner
import com.aether.files.data.StorageStatsProvider
import com.aether.files.data.StorageVolumeManager
import com.aether.files.data.TextPreviewContent
import com.aether.files.data.UserPreferences
import com.aether.files.data.UserPreferencesRepository
import com.aether.files.model.ClipboardState
import com.aether.files.model.DirectoryRestriction
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.OperationProgress
import com.aether.files.model.PathSegment
import com.aether.files.model.SortConfig
import com.aether.files.model.SortField
import com.aether.files.model.SortOrder
import com.aether.files.model.StorageRoot
import com.aether.files.model.StorageSource
import com.aether.files.model.StorageSummary
import com.aether.files.model.TrashEntry
import com.aether.files.model.ViewMode
import com.aether.files.ui.theme.ThemeMode
import com.aether.files.update.AppUpdater
import com.aether.files.update.GitHubAppUpdater
import com.aether.files.update.UpdateCheckResult
import com.aether.files.update.UpdateDownloadProgress
import com.aether.files.update.UpdateStatusFeedback
import com.aether.files.update.UpdateUiState
import com.aether.files.util.FileClassifier
import com.aether.files.util.FileSorter
import com.aether.files.util.ZipEntryInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppTab(val labelZh: String) {
    OVERVIEW("總覽"),
    BROWSE("瀏覽"),
    CATEGORY("分類"),
    TRASH("回收區")
}

data class TextPreviewUiState(
    val item: FileItem,
    val content: TextPreviewContent? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

data class ZipExtractUiState(
    val item: FileItem,
    val entries: List<ZipEntryInfo> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

data class AetherFilesUiState(
    val activeTab: AppTab = AppTab.OVERVIEW,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val sortConfig: SortConfig = SortConfig(),
    val viewMode: ViewMode = ViewMode.LIST,
    val showHiddenFiles: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val updateState: UpdateUiState = UpdateUiState(),
    val storageSummary: StorageSummary = StorageSummary.EMPTY,
    val hasAllFilesAccess: Boolean = false,
    val hasMediaPermission: Boolean = false,
    val volumeRoots: List<StorageRoot> = emptyList(),
    val authorizedRoots: List<StorageRoot> = emptyList(),
    val activeRoot: StorageRoot? = null,
    val breadcrumbs: List<PathSegment> = emptyList(),
    val currentItems: List<FileItem> = emptyList(),
    val displayedItems: List<FileItem> = emptyList(),
    val currentDirectoryRestriction: DirectoryRestriction? = null,
    val isCurrentDirectoryUnreadable: Boolean = false,
    val searchQuery: String = "",
    val isLoadingBrowse: Boolean = false,
    val selectedCategory: FileCategory = FileCategory.IMAGES,
    val categoryFiles: Map<FileCategory, List<FileItem>> = emptyMap(),
    val categorySearchQuery: String = "",
    val isScanningCategories: Boolean = false,
    val trashEntries: List<TrashEntry> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val isSelectionMode: Boolean = false,
    val clipboard: ClipboardState? = null,
    val operationProgress: OperationProgress? = null,
    val newFolderDialogOpen: Boolean = false,
    val renameTarget: FileItem? = null,
    val deleteConfirmItems: List<FileItem> = emptyList(),
    val permanentDeleteConfirmEntries: List<TrashEntry> = emptyList(),
    val emptyTrashConfirmOpen: Boolean = false,
    val detailsTarget: FileItem? = null,
    val zipCompressItems: List<FileItem> = emptyList(),
    val zipExtractState: ZipExtractUiState? = null,
    val imagePreviewItem: FileItem? = null,
    val textPreviewState: TextPreviewUiState? = null,
    val settingsDialogOpen: Boolean = false,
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
        get() = volumeRoots + authorizedRoots
}

class AetherFilesViewModel(
    application: Application,
    private val fileRepository: FileRepository = FileRepository(application),
    private val preferencesRepository: UserPreferencesRepository = UserPreferencesRepository(application),
    private val statsProvider: StorageStatsProvider = StorageStatsProvider(),
    initialStateOverride: AetherFilesUiState? = null,
    private val hasMediaPermissionProvider: (Application) -> Boolean = {
        MediaStoreScanner.hasMediaReadPermission(it)
    },
    private val hasAllFilesAccessProvider: (Application) -> Boolean = {
        StorageVolumeManager.hasAllFilesAccess(it)
    },
    private val volumeRootsProvider: (Application, Boolean) -> List<StorageRoot> = { app, hasAll ->
        StorageVolumeManager.discoverStorageRoots(app, hasAll)
    },
    private val legacyDemoCleaner: suspend (Application) -> Int = { app ->
        withContext(Dispatchers.IO) { LegacyDemoCleanup.cleanupLegacyWorkspaces(app) }
    },
    private val appUpdater: AppUpdater = GitHubAppUpdater(application),
    private val currentVersionName: String = BuildConfig.VERSION_NAME,
    private val currentVersionCode: Long = BuildConfig.VERSION_CODE.toLong(),
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() }
) : AndroidViewModel(application) {

    /**
     * Genuine public JVM constructor `<init>(Landroid/app/Application;)V` required by
     * `ViewModelProvider.AndroidViewModelFactory` (used by `by viewModels()` / `viewModel()`).
     * Kotlin primary constructors with default parameters only emit a synthetic multi-arg constructor.
     */
    constructor(application: Application) : this(
        application = application,
        fileRepository = FileRepository(application),
        preferencesRepository = UserPreferencesRepository(application),
        statsProvider = StorageStatsProvider(),
        initialStateOverride = null
    )

    companion object {
        const val UPDATE_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    }

    private val _uiState = MutableStateFlow(initialStateOverride ?: AetherFilesUiState())
    val uiState: StateFlow<AetherFilesUiState> = _uiState.asStateFlow()

    private var activeOperationJob: Job? = null
    private var bootstrapJob: Job? = null
    private var resumeJob: Job? = null
    private var loadDirectoryJob: Job? = null
    private var refreshCategoriesJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var startupUpdateCheckAttempted = false

    init {
        if (initialStateOverride == null) {
            bootstrap()
        }
    }

    private fun bootstrap() {
        bootstrapJob = viewModelScope.launch {
            val startupWarnings = mutableListOf<String>()

            // 1. Preferences
            val prefs = runCatching { preferencesRepository.preferencesFlow.first() }
                .onFailure { startupWarnings.add("無法讀取偏好設定，已套用預設值") }
                .getOrElse { UserPreferences() }

            // 2. One-time cleanup of legacy v0.1.0/v0.1.1 demo items (never touches user files or trash)
            if (!prefs.hasCleanedLegacyDemo) {
                val cleanupResult = runCatching { legacyDemoCleaner(getApplication()) }
                val err = cleanupResult.exceptionOrNull()
                if (err is CancellationException) throw err
                if (cleanupResult.isSuccess) {
                    runCatching { preferencesRepository.markLegacyDemoCleaned() }
                } else {
                    startupWarnings.add("無法清理舊版示範項目，已略過")
                }
            }

            // 3. Trash auto-purge (30-day retention)
            val purged = withContext(Dispatchers.IO) {
                runCatching { fileRepository.trashRepository.purgeExpired() }
                    .onFailure { startupWarnings.add("無法自動清理逾期回收區項目") }
                    .getOrDefault(0)
            }

            // 4. Trash list load
            val initialTrash = withContext(Dispatchers.IO) {
                runCatching { fileRepository.trashRepository.listEntries() }
                    .onFailure { startupWarnings.add("無法讀取回收區清單") }
                    .getOrDefault(emptyList())
            }

            // 5. All Files Access check & storage volume discovery
            val hasAllFiles = runCatching { hasAllFilesAccessProvider(getApplication()) }
                .onFailure { startupWarnings.add("無法檢查所有檔案存取權限") }
                .getOrDefault(false)

            val volumes = if (hasAllFiles) {
                runCatching { volumeRootsProvider(getApplication(), true) }
                    .onFailure { startupWarnings.add("無法列舉儲存裝置卷冊") }
                    .getOrDefault(emptyList())
            } else {
                emptyList()
            }

            // 6. Media permission check
            val hasMediaPerm = runCatching { hasMediaPermissionProvider(getApplication()) }
                .onFailure { startupWarnings.add("無法檢查媒體權限，請於需要時手動授權") }
                .getOrDefault(false)

            val combinedWarning = startupWarnings.takeIf { it.isNotEmpty() }?.joinToString("；")
            val initialSnackbar = when {
                combinedWarning != null -> combinedWarning
                purged > 0 -> "已自動清除 $purged 個超過 30 天的回收區項目"
                else -> null
            }

            val initialRoot = when {
                hasAllFiles && volumes.isNotEmpty() -> volumes.first()
                prefs.safRoots.isNotEmpty() -> prefs.safRoots.first()
                else -> null
            }
            val initialTab = if (hasAllFiles && volumes.isNotEmpty()) AppTab.BROWSE else AppTab.OVERVIEW
            val initialBreadcrumbs = initialRoot?.let {
                listOf(PathSegment(it.label, it.uri, it.source))
            }.orEmpty()

            _uiState.update { state ->
                state.copy(
                    activeTab = initialTab,
                    themeMode = prefs.themeMode,
                    sortConfig = prefs.sortConfig,
                    viewMode = prefs.viewMode,
                    showHiddenFiles = prefs.showHiddenFiles,
                    autoCheckUpdates = prefs.autoCheckUpdates,
                    hasAllFilesAccess = hasAllFiles,
                    hasMediaPermission = hasMediaPerm,
                    volumeRoots = volumes,
                    authorizedRoots = prefs.safRoots,
                    activeRoot = initialRoot,
                    breadcrumbs = initialBreadcrumbs,
                    trashEntries = initialTrash,
                    startupWarningMessage = combinedWarning,
                    snackbarMessage = initialSnackbar,
                    isBootstrapped = true
                )
            }

            if (initialRoot != null) {
                loadDirectory(
                    uri = initialRoot.uri,
                    source = initialRoot.source,
                    displayPath = initialRoot.label,
                    resetTo = initialBreadcrumbs
                )
            }
            refreshCategoriesAndStorage()
            maybeCheckUpdatesOnStartup(prefs.autoCheckUpdates, prefs.lastUpdateCheckEpochMs)
        }
    }

    fun onAppResumed() {
        resumeJob?.cancel()
        resumeJob = viewModelScope.launch {
            bootstrapJob?.join()
            val prevState = _uiState.value
            val newHasAllFiles = runCatching { hasAllFilesAccessProvider(getApplication()) }
                .getOrDefault(prevState.hasAllFilesAccess)
            val newVolumes = if (newHasAllFiles) {
                runCatching { volumeRootsProvider(getApplication(), true) }
                    .getOrDefault(prevState.volumeRoots)
            } else {
                emptyList()
            }
            val newMediaPerm = runCatching { hasMediaPermissionProvider(getApplication()) }
                .getOrDefault(prevState.hasMediaPermission)

            when {
                !prevState.hasAllFilesAccess && newHasAllFiles && newVolumes.isNotEmpty() -> {
                    val primary = newVolumes.first()
                    val crumbs = listOf(PathSegment(primary.label, primary.uri, primary.source))
                    _uiState.update {
                        it.copy(
                            hasAllFilesAccess = true,
                            hasMediaPermission = newMediaPerm,
                            volumeRoots = newVolumes,
                            activeTab = AppTab.BROWSE,
                            activeRoot = primary,
                            breadcrumbs = crumbs,
                            searchQuery = "",
                            selectedIds = emptySet(),
                            isSelectionMode = false,
                            snackbarMessage = "已開啟所有檔案存取，現可瀏覽完整儲存空間"
                        )
                    }
                    loadDirectory(primary.uri, primary.source, primary.label, resetTo = crumbs)
                    refreshCategoriesAndStorage()
                }
                prevState.hasAllFilesAccess && !newHasAllFiles -> {
                    val fallbackRoot = prevState.authorizedRoots.firstOrNull()
                    val fallbackCrumbs = fallbackRoot?.let {
                        listOf(PathSegment(it.label, it.uri, it.source))
                    }.orEmpty()
                    _uiState.update {
                        it.copy(
                            hasAllFilesAccess = false,
                            hasMediaPermission = newMediaPerm,
                            volumeRoots = emptyList(),
                            activeRoot = fallbackRoot,
                            breadcrumbs = fallbackCrumbs,
                            currentItems = emptyList(),
                            displayedItems = emptyList(),
                            currentDirectoryRestriction = null,
                            isCurrentDirectoryUnreadable = false,
                            activeTab = AppTab.OVERVIEW,
                            snackbarMessage = "已關閉所有檔案存取，已切換回資料夾授權模式"
                        )
                    }
                    if (fallbackRoot != null) {
                        loadDirectory(fallbackRoot.uri, fallbackRoot.source, fallbackRoot.label, resetTo = fallbackCrumbs)
                    }
                    refreshCategoriesAndStorage()
                }
                newHasAllFiles != prevState.hasAllFilesAccess ||
                    newVolumes != prevState.volumeRoots ||
                    newMediaPerm != prevState.hasMediaPermission -> {
                    val activeStillExists = prevState.activeRoot?.let { active ->
                        (newVolumes + prevState.authorizedRoots).any { it.uri == active.uri }
                    } ?: false
                    val nextActive = if (activeStillExists) {
                        prevState.activeRoot
                    } else {
                        (newVolumes + prevState.authorizedRoots).firstOrNull()
                    }
                    _uiState.update {
                        it.copy(
                            hasAllFilesAccess = newHasAllFiles,
                            hasMediaPermission = newMediaPerm,
                            volumeRoots = newVolumes,
                            activeRoot = nextActive
                        )
                    }
                    if (!activeStillExists && nextActive != null) {
                        selectRoot(nextActive)
                    }
                    refreshCategoriesAndStorage()
                }
            }

            val updateSnapshot = _uiState.value.updateState
            if (updateSnapshot.awaitingInstallPermission) {
                _uiState.update {
                    it.copy(updateState = it.updateState.copy(awaitingInstallPermission = false))
                }
                if (appUpdater.canRequestPackageInstalls() && updateSnapshot.verifiedApkPath != null) {
                    installVerifiedApk()
                }
            }
        }
    }

    private fun computeDisplayedItems(
        items: List<FileItem>,
        query: String,
        sortConfig: SortConfig,
        showHiddenFiles: Boolean
    ): List<FileItem> {
        val visible = FileSorter.filterHidden(items, showHiddenFiles)
        val filtered = FileSorter.filterByName(visible, query)
        return FileSorter.sort(filtered, sortConfig)
    }

    fun selectTab(tab: AppTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                selectedIds = emptySet(),
                isSelectionMode = false
            )
        }
        if (tab == AppTab.TRASH) {
            refreshTrash()
        }
    }

    fun openCategoryFromOverview(category: FileCategory) {
        _uiState.update {
            it.copy(
                activeTab = AppTab.CATEGORY,
                selectedCategory = category,
                selectedIds = emptySet(),
                isSelectionMode = false
            )
        }
    }

    fun selectCategory(category: FileCategory) {
        _uiState.update {
            it.copy(
                selectedCategory = category,
                selectedIds = emptySet(),
                isSelectionMode = false
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
        viewModelScope.launch {
            runCatching { preferencesRepository.setThemeMode(mode) }
        }
    }

    fun cycleThemeQuick() {
        val next = when (_uiState.value.themeMode) {
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.SYSTEM -> ThemeMode.DARK
        }
        setThemeMode(next)
    }

    fun setSortField(field: SortField) {
        val current = _uiState.value.sortConfig
        val updated = if (current.field == field) {
            current.copy(order = current.order.toggled())
        } else {
            SortConfig(field = field, order = SortOrder.ASCENDING)
        }
        applySortConfig(updated)
    }

    fun toggleSortOrder() {
        val current = _uiState.value.sortConfig
        applySortConfig(current.copy(order = current.order.toggled()))
    }

    private fun applySortConfig(config: SortConfig) {
        _uiState.update { state ->
            state.copy(
                sortConfig = config,
                displayedItems = computeDisplayedItems(
                    state.currentItems,
                    state.searchQuery,
                    config,
                    state.showHiddenFiles
                )
            )
        }
        viewModelScope.launch {
            runCatching { preferencesRepository.setSortConfig(config) }
        }
    }

    fun setShowHiddenFiles(show: Boolean) {
        _uiState.update { state ->
            state.copy(
                showHiddenFiles = show,
                displayedItems = computeDisplayedItems(
                    state.currentItems,
                    state.searchQuery,
                    state.sortConfig,
                    show
                )
            )
        }
        viewModelScope.launch {
            runCatching { preferencesRepository.setShowHiddenFiles(show) }
        }
        refreshCategoriesAndStorage()
    }

    fun toggleViewMode() {
        val next = if (_uiState.value.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
        _uiState.update { it.copy(viewMode = next) }
        viewModelScope.launch {
            runCatching { preferencesRepository.setViewMode(next) }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                displayedItems = computeDisplayedItems(
                    state.currentItems,
                    query,
                    state.sortConfig,
                    state.showHiddenFiles
                )
            )
        }
    }

    fun updateCategorySearchQuery(query: String) {
        _uiState.update { it.copy(categorySearchQuery = query) }
    }

    fun onMediaPermissionResult() {
        val granted = runCatching { hasMediaPermissionProvider(getApplication()) }
            .onFailure { appendStartupWarning("無法檢查媒體權限，請於需要時手動授權") }
            .getOrDefault(false)
        _uiState.update {
            it.copy(
                hasMediaPermission = granted,
                snackbarMessage = if (granted) "已授予媒體讀取權限，正在更新分類與容量統計" else "未授予媒體權限，仍可透過 SAF 授權資料夾瀏覽檔案"
            )
        }
        refreshCategoriesAndStorage()
    }

    fun onSafTreeGranted(treeUri: Uri) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                ctx.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            val label = DocumentFile.fromTreeUri(ctx, treeUri)?.name?.takeIf { it.isNotBlank() }
                ?: "已授權資料夾"
            val root = StorageRoot(
                id = "saf:${treeUri}",
                label = label,
                uri = treeUri.toString(),
                source = StorageSource.SAF_DOCUMENT,
                subtitle = "SAF 授權資料夾"
            )
            runCatching { preferencesRepository.addSafRoot(root) }
            _uiState.update { state ->
                val updated = state.authorizedRoots.filterNot { it.uri == root.uri } + root
                state.copy(
                    authorizedRoots = updated,
                    activeTab = AppTab.BROWSE,
                    snackbarMessage = "已新增授權資料夾「$label」"
                )
            }
            selectRoot(root)
            refreshCategoriesAndStorage()
        }
    }

    fun revokeSafRoot(root: StorageRoot) {
        viewModelScope.launch {
            runCatching {
                val ctx = getApplication<Application>()
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                ctx.contentResolver.releasePersistableUriPermission(Uri.parse(root.uri), flags)
            }
            runCatching { preferencesRepository.removeSafRoot(root.uri) }
            val currentState = _uiState.value
            val remainingAuthorized = currentState.authorizedRoots.filterNot { it.uri == root.uri }
            val switchingAway = currentState.activeRoot?.uri == root.uri
            val fallbackRoot = (currentState.volumeRoots + remainingAuthorized).firstOrNull()
            _uiState.update { state ->
                state.copy(
                    authorizedRoots = remainingAuthorized,
                    activeRoot = if (switchingAway) fallbackRoot else state.activeRoot,
                    breadcrumbs = if (switchingAway && fallbackRoot == null) emptyList() else state.breadcrumbs,
                    currentItems = if (switchingAway && fallbackRoot == null) emptyList() else state.currentItems,
                    displayedItems = if (switchingAway && fallbackRoot == null) emptyList() else state.displayedItems,
                    currentDirectoryRestriction = if (switchingAway && fallbackRoot == null) null else state.currentDirectoryRestriction,
                    isCurrentDirectoryUnreadable = if (switchingAway && fallbackRoot == null) false else state.isCurrentDirectoryUnreadable,
                    snackbarMessage = "已取消授權「${root.label}」"
                )
            }
            if (switchingAway && fallbackRoot != null) {
                selectRoot(fallbackRoot)
            }
            refreshCategoriesAndStorage()
        }
    }

    fun selectRoot(root: StorageRoot) {
        val segment = PathSegment(label = root.label, uri = root.uri, source = root.source)
        _uiState.update {
            it.copy(
                activeTab = AppTab.BROWSE,
                activeRoot = root,
                breadcrumbs = listOf(segment),
                searchQuery = "",
                selectedIds = emptySet(),
                isSelectionMode = false
            )
        }
        loadDirectory(root.uri, root.source, root.label, resetTo = listOf(segment))
    }

    fun navigateToBreadcrumb(index: Int) {
        val state = _uiState.value
        if (index < 0 || index >= state.breadcrumbs.size) return
        val newTrail = state.breadcrumbs.take(index + 1)
        val target = newTrail.last()
        val displayPath = newTrail.joinToString("/") { it.label }
        _uiState.update {
            it.copy(
                searchQuery = "",
                selectedIds = emptySet(),
                isSelectionMode = false
            )
        }
        loadDirectory(target.uri, target.source, displayPath, resetTo = newTrail)
    }

    fun navigateUpDirectory(): Boolean {
        val trail = _uiState.value.breadcrumbs
        if (trail.size <= 1) return false
        navigateToBreadcrumb(trail.lastIndex - 1)
        return true
    }

    fun onItemClick(item: FileItem) {
        val state = _uiState.value
        if (state.isSelectionMode) {
            toggleSelection(item.id)
            return
        }
        if (item.isDirectory) {
            val newSegment = PathSegment(label = item.name, uri = item.uri, source = item.source)
            val newTrail = state.breadcrumbs + newSegment
            val displayPath = newTrail.joinToString("/") { it.label }
            _uiState.update {
                it.copy(
                    searchQuery = "",
                    selectedIds = emptySet(),
                    isSelectionMode = false
                )
            }
            loadDirectory(item.uri, item.source, displayPath, resetTo = newTrail)
            return
        }
        openFile(item)
    }

    fun openFile(item: FileItem) {
        when {
            FileClassifier.isPreviewableImage(item.name, item.mimeType) -> {
                _uiState.update { it.copy(imagePreviewItem = item) }
            }
            FileClassifier.isZipArchive(item.name, item.mimeType) -> {
                openZipInspectDialog(item)
            }
            FileClassifier.isPreviewableText(item.name, item.mimeType) -> {
                openTextPreview(item)
            }
            else -> {
                openWithSystemApp(item)
            }
        }
    }

    fun openWithSystemApp(item: FileItem) {
        val ok = fileRepository.openWithSystemApp(item)
        if (!ok) {
            showMessage("找不到可開啟此檔案類型的系統應用程式")
        }
    }

    private fun openTextPreview(item: FileItem) {
        _uiState.update { it.copy(textPreviewState = TextPreviewUiState(item = item, isLoading = true)) }
        viewModelScope.launch {
            val result = fileRepository.readTextPreview(item)
            result.onSuccess { content ->
                _uiState.update {
                    it.copy(
                        textPreviewState = TextPreviewUiState(
                            item = item,
                            content = content,
                            isLoading = false
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        textPreviewState = TextPreviewUiState(
                            item = item,
                            isLoading = false,
                            errorMessage = err.message ?: "無法讀取文字檔案"
                        )
                    )
                }
            }
        }
    }

    fun dismissImagePreview() {
        _uiState.update { it.copy(imagePreviewItem = null) }
    }

    fun dismissTextPreview() {
        _uiState.update { it.copy(textPreviewState = null) }
    }

    fun openZipInspectDialog(item: FileItem) {
        _uiState.update { it.copy(zipExtractState = ZipExtractUiState(item = item, isLoading = true)) }
        viewModelScope.launch {
            val res = fileRepository.inspectZip(item)
            res.onSuccess { entries ->
                _uiState.update {
                    it.copy(
                        zipExtractState = ZipExtractUiState(
                            item = item,
                            entries = entries,
                            isLoading = false
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        zipExtractState = ZipExtractUiState(
                            item = item,
                            isLoading = false,
                            errorMessage = err.message ?: "無法讀取 ZIP 壓縮檔內容"
                        )
                    )
                }
            }
        }
    }

    fun dismissZipExtractDialog() {
        _uiState.update { it.copy(zipExtractState = null) }
    }

    private fun resolveActionDestination(): Pair<String, StorageSource>? {
        val state = _uiState.value
        val currentSeg = state.currentSegment
        if (state.activeTab == AppTab.BROWSE && currentSeg != null) {
            return currentSeg.uri to currentSeg.source
        }
        val fallbackRoot = state.activeRoot ?: state.allAvailableRoots.firstOrNull()
        return fallbackRoot?.let { it.uri to it.source }
    }

    fun extractZip(item: FileItem, targetFolderName: String) {
        val dest = resolveActionDestination()
        if (dest == null) {
            dismissZipExtractDialog()
            showMessage("請先開啟「所有檔案存取」或授權一個資料夾後再解壓縮")
            return
        }
        val (destParentUri, destSource) = dest

        dismissZipExtractDialog()
        runCancellableOperation(
            onSuccessMessage = { count -> "已解壓縮 $count 個項目至「$targetFolderName」" },
            action = { onProgress ->
                fileRepository.extractZip(item, destParentUri, destSource, targetFolderName, onProgress)
                    .getOrThrow()
            }
        )
    }

    fun requestCompressToZip(items: List<FileItem>) {
        if (items.isEmpty()) return
        _uiState.update { it.copy(zipCompressItems = items) }
    }

    fun dismissZipCompressDialog() {
        _uiState.update { it.copy(zipCompressItems = emptyList()) }
    }

    fun compressItemsToZip(items: List<FileItem>, zipName: String) {
        val dest = resolveActionDestination()
        if (dest == null) {
            dismissZipCompressDialog()
            showMessage("請先開啟「所有檔案存取」或授權一個資料夾後再壓縮")
            return
        }
        val (destParentUri, destSource) = dest

        dismissZipCompressDialog()
        exitSelectionMode()
        runCancellableOperation(
            onSuccessMessage = { "已建立壓縮檔「${zipName.removeSuffix(".zip")}.zip」" },
            action = { onProgress ->
                fileRepository.compressToZip(items, destParentUri, destSource, zipName, onProgress)
                    .getOrThrow()
                items.size
            }
        )
    }

    // Selection & Clipboard
    fun toggleSelectionMode() {
        _uiState.update { state ->
            val entering = !state.isSelectionMode
            state.copy(
                isSelectionMode = entering,
                selectedIds = if (entering) state.selectedIds else emptySet()
            )
        }
    }

    fun startSelectionWith(itemId: String) {
        _uiState.update { state ->
            state.copy(
                isSelectionMode = true,
                selectedIds = state.selectedIds + itemId
            )
        }
    }

    fun toggleSelection(itemId: String) {
        _uiState.update { state ->
            val updated = if (itemId in state.selectedIds) {
                state.selectedIds - itemId
            } else {
                state.selectedIds + itemId
            }
            state.copy(
                selectedIds = updated,
                isSelectionMode = updated.isNotEmpty()
            )
        }
    }

    fun selectAllVisible() {
        _uiState.update { state ->
            val visibleIds = when (state.activeTab) {
                AppTab.BROWSE -> state.displayedItems.map { it.id }
                AppTab.CATEGORY -> state.displayedCategoryItems.map { it.id }
                AppTab.TRASH -> state.trashEntries.map { it.id }
                AppTab.OVERVIEW -> emptyList()
            }
            state.copy(
                isSelectionMode = visibleIds.isNotEmpty(),
                selectedIds = visibleIds.toSet()
            )
        }
    }

    fun exitSelectionMode() {
        _uiState.update {
            it.copy(
                isSelectionMode = false,
                selectedIds = emptySet()
            )
        }
    }

    fun stageClipboard(items: List<FileItem>, isCut: Boolean) {
        if (items.isEmpty()) return
        val actionLabel = if (isCut) "移動" else "複製"
        _uiState.update {
            it.copy(
                clipboard = ClipboardState(items = items, isCut = isCut),
                isSelectionMode = false,
                selectedIds = emptySet(),
                snackbarMessage = "已選取 ${items.size} 個項目等待$actionLabel，請前往目標資料夾後點選「貼上至此」"
            )
        }
    }

    fun clearClipboard() {
        _uiState.update { it.copy(clipboard = null) }
    }

    fun pasteClipboardHere() {
        val clipboard = _uiState.value.clipboard ?: return
        val destSeg = _uiState.value.currentSegment ?: return
        if (destSeg.source == StorageSource.MEDIA_STORE) {
            showMessage("請切換至「瀏覽」中的資料夾後貼上")
            return
        }
        _uiState.update { it.copy(clipboard = null) }
        val verb = if (clipboard.isCut) "移動" else "複製"
        runCancellableOperation(
            onSuccessMessage = { count -> "已成功$verb $count 個項目" },
            action = { onProgress ->
                fileRepository.copyOrMoveItems(
                    items = clipboard.items,
                    destParentUri = destSeg.uri,
                    destSource = destSeg.source,
                    isMove = clipboard.isCut,
                    onProgress = onProgress
                ).getOrThrow()
            }
        )
    }

    // Folder creation, rename, details, dialogs
    fun openNewFolderDialog() {
        _uiState.update { it.copy(newFolderDialogOpen = true) }
    }

    fun dismissNewFolderDialog() {
        _uiState.update { it.copy(newFolderDialogOpen = false) }
    }

    fun createFolder(name: String) {
        val seg = _uiState.value.currentSegment ?: return
        dismissNewFolderDialog()
        viewModelScope.launch {
            fileRepository.createFolder(seg.uri, seg.source, name)
                .onSuccess {
                    showMessage("已建立資料夾「${name.trim()}」")
                    reloadCurrentDirectory()
                }
                .onFailure { err ->
                    showMessage(err.message ?: "建立資料夾失敗")
                }
        }
    }

    fun requestRename(item: FileItem) {
        _uiState.update { it.copy(renameTarget = item) }
    }

    fun dismissRenameDialog() {
        _uiState.update { it.copy(renameTarget = null) }
    }

    fun renameItem(item: FileItem, newName: String) {
        dismissRenameDialog()
        exitSelectionMode()
        viewModelScope.launch {
            fileRepository.renameItem(item, newName)
                .onSuccess {
                    showMessage("已重新命名為「${newName.trim()}」")
                    reloadCurrentDirectory()
                    refreshCategoriesAndStorage()
                }
                .onFailure { err ->
                    showMessage(err.message ?: "重新命名失敗")
                }
        }
    }

    fun openDetailsDialog(item: FileItem) {
        _uiState.update { it.copy(detailsTarget = item) }
    }

    fun dismissDetailsDialog() {
        _uiState.update { it.copy(detailsTarget = null) }
    }

    fun openSettingsDialog() {
        _uiState.update { it.copy(settingsDialogOpen = true) }
    }

    fun dismissSettingsDialog() {
        _uiState.update { it.copy(settingsDialogOpen = false) }
    }

    // In-App Auto-Update (GitHub Releases, strictly verified before install)
    private fun maybeCheckUpdatesOnStartup(autoCheckEnabled: Boolean, lastCheckEpochMs: Long) {
        if (startupUpdateCheckAttempted || !autoCheckEnabled) return
        val now = clockEpochMs()
        if (lastCheckEpochMs > 0L && now - lastCheckEpochMs < UPDATE_CHECK_INTERVAL_MS) return
        startupUpdateCheckAttempted = true
        viewModelScope.launch {
            _uiState.update { it.copy(updateState = it.updateState.copy(isChecking = true)) }
            val result = runCatching { appUpdater.checkLatestRelease(currentVersionName) }
                .getOrElse { err ->
                    if (err is CancellationException) throw err
                    UpdateCheckResult.Failed(err.message ?: "檢查更新失敗")
                }
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    runCatching { preferencesRepository.setLastUpdateCheckEpochMs(now) }
                    _uiState.update {
                        it.copy(
                            updateState = it.updateState.copy(
                                isChecking = false,
                                availableRelease = result.release,
                                bannerDismissed = false,
                                statusFeedback = UpdateStatusFeedback.Available(result.release.tagName)
                            )
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    runCatching { preferencesRepository.setLastUpdateCheckEpochMs(now) }
                    _uiState.update {
                        it.copy(
                            updateState = it.updateState.copy(
                                isChecking = false,
                                statusFeedback = UpdateStatusFeedback.UpToDate(currentVersionName)
                            )
                        )
                    }
                }
                is UpdateCheckResult.Failed -> {
                    // Startup auto-check failures stay silent so offline browsing is never interrupted
                    _uiState.update { it.copy(updateState = it.updateState.copy(isChecking = false)) }
                }
            }
        }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        _uiState.update { it.copy(autoCheckUpdates = enabled) }
        viewModelScope.launch {
            runCatching { preferencesRepository.setAutoCheckUpdates(enabled) }
        }
    }

    fun checkForUpdatesManually() {
        if (_uiState.value.updateState.isChecking) return
        val now = clockEpochMs()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    updateState = it.updateState.copy(
                        isChecking = true,
                        statusFeedback = UpdateStatusFeedback.Idle,
                        installErrorMessage = null
                    )
                )
            }
            val result = runCatching { appUpdater.checkLatestRelease(currentVersionName) }
                .getOrElse { err ->
                    if (err is CancellationException) throw err
                    UpdateCheckResult.Failed(err.message ?: "無法連線至 GitHub，請稍後再試")
                }
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    runCatching { preferencesRepository.setLastUpdateCheckEpochMs(now) }
                    _uiState.update {
                        it.copy(
                            updateState = it.updateState.copy(
                                isChecking = false,
                                availableRelease = result.release,
                                showUpdateDialog = true,
                                bannerDismissed = false,
                                statusFeedback = UpdateStatusFeedback.Available(result.release.tagName)
                            )
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    runCatching { preferencesRepository.setLastUpdateCheckEpochMs(now) }
                    _uiState.update {
                        it.copy(
                            updateState = it.updateState.copy(
                                isChecking = false,
                                availableRelease = null,
                                showUpdateDialog = false,
                                bannerDismissed = false,
                                statusFeedback = UpdateStatusFeedback.UpToDate(currentVersionName)
                            )
                        )
                    }
                }
                is UpdateCheckResult.Failed -> {
                    _uiState.update {
                        it.copy(
                            updateState = it.updateState.copy(
                                isChecking = false,
                                statusFeedback = UpdateStatusFeedback.Error(result.message)
                            )
                        )
                    }
                }
            }
        }
    }

    fun openUpdateDialog() {
        if (_uiState.value.updateState.availableRelease != null) {
            _uiState.update {
                it.copy(
                    updateState = it.updateState.copy(
                        showUpdateDialog = true,
                        installErrorMessage = null
                    )
                )
            }
        }
    }

    fun dismissUpdateDialog() {
        val progress = _uiState.value.updateState.downloadProgress
        if (progress is UpdateDownloadProgress.Downloading || progress is UpdateDownloadProgress.Verifying) {
            return
        }
        _uiState.update {
            it.copy(
                updateState = it.updateState.copy(
                    showUpdateDialog = false,
                    installErrorMessage = null,
                    needsInstallPermission = false,
                    awaitingInstallPermission = false
                )
            )
        }
    }

    fun dismissUpdateBanner() {
        _uiState.update {
            it.copy(updateState = it.updateState.copy(bannerDismissed = true))
        }
    }

    fun startUpdateDownloadAndInstall() {
        val release = _uiState.value.updateState.availableRelease ?: return
        val progress = _uiState.value.updateState.downloadProgress
        if (progress is UpdateDownloadProgress.Downloading || progress is UpdateDownloadProgress.Verifying) {
            return
        }
        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    updateState = it.updateState.copy(
                        downloadProgress = UpdateDownloadProgress.Downloading(null, 0L, release.apkSizeBytes),
                        verifiedApkPath = null,
                        needsInstallPermission = false,
                        awaitingInstallPermission = false,
                        installErrorMessage = null
                    )
                )
            }
            try {
                val finalState = appUpdater.downloadAndVerify(
                    release = release,
                    currentVersionCode = currentVersionCode,
                    onProgress = { p ->
                        _uiState.update {
                            it.copy(updateState = it.updateState.copy(downloadProgress = p))
                        }
                    }
                )
                when (finalState) {
                    is UpdateDownloadProgress.Verified -> {
                        _uiState.update {
                            it.copy(
                                updateState = it.updateState.copy(
                                    downloadProgress = finalState,
                                    verifiedApkPath = finalState.apkPath
                                )
                            )
                        }
                        installVerifiedApk()
                    }
                    is UpdateDownloadProgress.Failed -> {
                        _uiState.update {
                            it.copy(
                                updateState = it.updateState.copy(
                                    downloadProgress = finalState,
                                    verifiedApkPath = null,
                                    installErrorMessage = finalState.message
                                )
                            )
                        }
                    }
                    else -> Unit
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        updateState = it.updateState.copy(
                            downloadProgress = null,
                            installErrorMessage = null
                        )
                    )
                }
            } finally {
                updateDownloadJob = null
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiState.update {
            it.copy(
                updateState = it.updateState.copy(
                    downloadProgress = null,
                    installErrorMessage = null
                )
            )
        }
    }

    fun installVerifiedApk() {
        val apkPath = _uiState.value.updateState.verifiedApkPath ?: return
        if (!appUpdater.canRequestPackageInstalls()) {
            _uiState.update {
                it.copy(
                    updateState = it.updateState.copy(
                        needsInstallPermission = true,
                        installErrorMessage = null
                    )
                )
            }
            return
        }
        val launchRes = appUpdater.launchInstaller(apkPath)
        if (launchRes.success) {
            // Dismiss dialog cleanly so cancelling the system installer produces no error or repeated popup
            _uiState.update {
                it.copy(
                    updateState = it.updateState.copy(
                        showUpdateDialog = false,
                        downloadProgress = null,
                        needsInstallPermission = false,
                        awaitingInstallPermission = false,
                        installErrorMessage = null
                    )
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    updateState = it.updateState.copy(
                        needsInstallPermission = false,
                        installErrorMessage = launchRes.errorMessage
                    )
                )
            }
        }
    }

    fun openInstallPermissionSettings() {
        _uiState.update {
            it.copy(updateState = it.updateState.copy(awaitingInstallPermission = true))
        }
        val res = appUpdater.openUnknownSourcesSettings()
        if (!res.success) {
            _uiState.update {
                it.copy(
                    updateState = it.updateState.copy(
                        awaitingInstallPermission = false,
                        installErrorMessage = res.errorMessage
                    )
                )
            }
        }
    }

    // Delete (always confirm -> 30-day Recycle Bin)
    fun requestMoveToTrash(items: List<FileItem>) {
        if (items.isEmpty()) return
        _uiState.update { it.copy(deleteConfirmItems = items) }
    }

    fun dismissDeleteConfirmDialog() {
        _uiState.update { it.copy(deleteConfirmItems = emptyList()) }
    }

    fun confirmMoveToTrash() {
        val targets = _uiState.value.deleteConfirmItems
        if (targets.isEmpty()) return
        dismissDeleteConfirmDialog()
        exitSelectionMode()
        runCancellableOperation(
            onSuccessMessage = { count -> "已將 $count 個項目移至回收區（保留 30 天）" },
            action = { onProgress ->
                fileRepository.moveToTrash(targets, onProgress).getOrThrow()
            }
        )
    }

    // Recycle Bin actions
    fun restoreTrashEntries(entries: List<TrashEntry>) {
        if (entries.isEmpty()) return
        exitSelectionMode()
        runCancellableOperation(
            onSuccessMessage = { count -> "已還原 $count 個項目" },
            action = { onProgress ->
                fileRepository.restoreFromTrash(entries, onProgress).getOrThrow()
            }
        )
    }

    fun requestPermanentDelete(entries: List<TrashEntry>) {
        if (entries.isEmpty()) return
        _uiState.update { it.copy(permanentDeleteConfirmEntries = entries) }
    }

    fun dismissPermanentDeleteConfirm() {
        _uiState.update { it.copy(permanentDeleteConfirmEntries = emptyList()) }
    }

    fun confirmPermanentDelete() {
        val entries = _uiState.value.permanentDeleteConfirmEntries
        if (entries.isEmpty()) return
        dismissPermanentDeleteConfirm()
        exitSelectionMode()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                entries.forEach { fileRepository.trashRepository.removeEntry(it.id) }
            }
            refreshTrash()
            showMessage("已永久刪除 ${entries.size} 個項目")
        }
    }

    fun requestEmptyTrash() {
        if (_uiState.value.trashEntries.isEmpty()) return
        _uiState.update { it.copy(emptyTrashConfirmOpen = true) }
    }

    fun dismissEmptyTrashConfirm() {
        _uiState.update { it.copy(emptyTrashConfirmOpen = false) }
    }

    fun confirmEmptyTrash() {
        dismissEmptyTrashConfirm()
        exitSelectionMode()
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                fileRepository.trashRepository.emptyTrash()
            }
            refreshTrash()
            showMessage("已清空回收區（共永久刪除 $count 個項目）")
        }
    }

    fun cancelCurrentOperation() {
        activeOperationJob?.cancel()
        activeOperationJob = null
        _uiState.update {
            it.copy(
                operationProgress = null,
                snackbarMessage = "操作已取消"
            )
        }
        reloadCurrentDirectory()
        refreshTrash()
    }

    fun refreshAll() {
        reloadCurrentDirectory()
        refreshTrash()
        refreshCategoriesAndStorage()
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun dismissStartupWarning() {
        _uiState.update { it.copy(startupWarningMessage = null) }
    }

    private fun appendStartupWarning(message: String) {
        _uiState.update { state ->
            val current = state.startupWarningMessage
            val updated = when {
                current.isNullOrBlank() -> message
                current.contains(message) -> current
                else -> "$current；$message"
            }
            state.copy(
                startupWarningMessage = updated,
                snackbarMessage = state.snackbarMessage ?: message
            )
        }
    }

    private fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    private fun runCancellableOperation(
        onSuccessMessage: (Int) -> String,
        action: suspend (onProgress: (OperationProgress) -> Unit) -> Int
    ) {
        activeOperationJob?.cancel()
        activeOperationJob = viewModelScope.launch {
            try {
                val resultCount = action { progress ->
                    _uiState.update { it.copy(operationProgress = progress) }
                }
                _uiState.update {
                    it.copy(
                        operationProgress = null,
                        snackbarMessage = onSuccessMessage(resultCount)
                    )
                }
                reloadCurrentDirectory()
                refreshTrash()
                refreshCategoriesAndStorage()
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        operationProgress = null,
                        snackbarMessage = "操作已取消"
                    )
                }
                reloadCurrentDirectory()
                refreshTrash()
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        operationProgress = null,
                        snackbarMessage = err.message ?: "操作發生錯誤"
                    )
                }
                reloadCurrentDirectory()
                refreshTrash()
            } finally {
                activeOperationJob = null
            }
        }
    }

    private fun loadDirectory(
        uri: String,
        source: StorageSource,
        displayPath: String,
        resetTo: List<PathSegment>
    ) {
        loadDirectoryJob?.cancel()
        loadDirectoryJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingBrowse = true,
                    breadcrumbs = resetTo,
                    currentDirectoryRestriction = null,
                    isCurrentDirectoryUnreadable = false
                )
            }
            val result = runCatching { fileRepository.listDirectoryDetailed(uri, source, displayPath) }
            val err = result.exceptionOrNull()
            if (err is CancellationException) throw err
            val detailed = result.getOrElse {
                appendStartupWarning("無法載入資料夾「$displayPath」，已顯示空白清單")
                com.aether.files.data.DirectoryListResult(items = emptyList(), isUnreadable = true)
            }
            _uiState.update { state ->
                state.copy(
                    isLoadingBrowse = false,
                    currentItems = detailed.items,
                    currentDirectoryRestriction = detailed.restriction,
                    isCurrentDirectoryUnreadable = detailed.isUnreadable,
                    displayedItems = computeDisplayedItems(
                        detailed.items,
                        state.searchQuery,
                        state.sortConfig,
                        state.showHiddenFiles
                    )
                )
            }
        }
    }

    private fun reloadCurrentDirectory() {
        val state = _uiState.value
        val seg = state.currentSegment ?: return
        val displayPath = state.breadcrumbs.joinToString("/") { it.label }
        loadDirectory(seg.uri, seg.source, displayPath, resetTo = state.breadcrumbs)
    }

    private fun refreshTrash() {
        viewModelScope.launch {
            val purgeResult = withContext(Dispatchers.IO) {
                runCatching { fileRepository.trashRepository.purgeExpired() }
            }
            val purgeErr = purgeResult.exceptionOrNull()
            if (purgeErr is CancellationException) throw purgeErr
            if (purgeResult.isFailure) {
                appendStartupWarning("無法自動清理逾期回收區項目")
            }

            val listResult = withContext(Dispatchers.IO) {
                runCatching { fileRepository.trashRepository.listEntries() }
            }
            val listErr = listResult.exceptionOrNull()
            if (listErr is CancellationException) throw listErr
            val entries = listResult.getOrElse {
                appendStartupWarning("無法讀取回收區清單")
                emptyList()
            }
            _uiState.update { it.copy(trashEntries = entries) }
        }
    }

    private fun refreshCategoriesAndStorage() {
        refreshCategoriesJob?.cancel()
        refreshCategoriesJob = viewModelScope.launch {
            _uiState.update { it.copy(isScanningCategories = true) }
            val currentState = _uiState.value
            val roots = currentState.allAvailableRoots
            val includeHidden = currentState.showHiddenFiles
            val scanResult = runCatching { fileRepository.scanAllCategories(roots, includeHidden) }
            val scanErr = scanResult.exceptionOrNull()
            if (scanErr is CancellationException) throw scanErr
            val scanned = scanResult.getOrElse {
                appendStartupWarning("無法掃描檔案分類，已略過")
                emptyMap()
            }

            val summaryResult = withContext(Dispatchers.IO) {
                runCatching { statsProvider.buildSummary(scanned) }
            }
            val summaryErr = summaryResult.exceptionOrNull()
            if (summaryErr is CancellationException) throw summaryErr
            val summary = summaryResult.getOrElse {
                appendStartupWarning("無法讀取儲存空間統計")
                StorageSummary.EMPTY
            }

            _uiState.update {
                it.copy(
                    isScanningCategories = false,
                    categoryFiles = scanned,
                    storageSummary = summary
                )
            }
        }
    }

    fun selectedFileItems(): List<FileItem> {
        val state = _uiState.value
        val pool = when (state.activeTab) {
            AppTab.BROWSE -> state.currentItems
            AppTab.CATEGORY -> state.categoryFiles[state.selectedCategory].orEmpty()
            else -> emptyList()
        }
        return pool.filter { it.id in state.selectedIds }
    }

    fun selectedTrashEntries(): List<TrashEntry> {
        val state = _uiState.value
        return state.trashEntries.filter { it.id in state.selectedIds }
    }

    fun handleBackPress(): Boolean {
        val state = _uiState.value
        return when {
            state.imagePreviewItem != null -> {
                dismissImagePreview(); true
            }
            state.textPreviewState != null -> {
                dismissTextPreview(); true
            }
            state.isSelectionMode -> {
                exitSelectionMode(); true
            }
            state.activeTab == AppTab.BROWSE && navigateUpDirectory() -> true
            state.activeTab != AppTab.OVERVIEW -> {
                selectTab(AppTab.OVERVIEW); true
            }
            else -> false
        }
    }
}
