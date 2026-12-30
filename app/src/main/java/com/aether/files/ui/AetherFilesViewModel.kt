package com.aether.files.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.biometric.BiometricManager
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aether.files.BuildConfig
import com.aether.files.analysis.StorageAnalyzer
import com.aether.files.apk.ApkInspectionResult
import com.aether.files.apk.ApkInspector
import com.aether.files.apk.ApkInstallOutcome
import com.aether.files.apk.ApkInstaller
import com.aether.files.apk.BatchApkInstallItem
import com.aether.files.apk.BatchInstallStatus
import com.aether.files.apk.SplitPackageEntry
import com.aether.files.apps.AppSortField
import com.aether.files.apps.InstalledAppInfo
import com.aether.files.apps.InstalledAppManager
import com.aether.files.archive.ArchiveEngine
import com.aether.files.archive.ArchiveFormat
import com.aether.files.archive.ArchivePasswordRequiredException
import com.aether.files.archive.UnsupportedProprietaryArchiveException
import com.aether.files.data.BookmarkItem
import com.aether.files.data.DirectoryListResult
import com.aether.files.data.FileRepository
import com.aether.files.data.LegacyDemoCleanup
import com.aether.files.data.MediaStoreScanner
import com.aether.files.data.RecentFileItem
import com.aether.files.data.StorageStatsProvider
import com.aether.files.data.StorageVolumeManager
import com.aether.files.data.TextVersionEntry
import com.aether.files.data.TextVersionStore
import com.aether.files.data.UserPreferences
import com.aether.files.data.UserPreferencesRepository
import com.aether.files.lan.LanServerConfig
import com.aether.files.lan.LanServerService
import com.aether.files.model.ClipboardState
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.OperationProgress
import com.aether.files.model.OperationType
import com.aether.files.model.PathSegment
import com.aether.files.model.SortConfig
import com.aether.files.model.SortField
import com.aether.files.model.SortOrder
import com.aether.files.model.StorageRoot
import com.aether.files.model.StorageSource
import com.aether.files.model.StorageSummary
import com.aether.files.model.TrashEntry
import com.aether.files.model.ViewMode
import com.aether.files.privileged.DangerousCommandDetector
import com.aether.files.privileged.PrivilegeMode
import com.aether.files.privileged.PrivilegedFileSystem
import com.aether.files.privileged.PrivilegedShellManager
import com.aether.files.privileged.RootStatus
import com.aether.files.privileged.ShizukuStatus
import com.aether.files.ui.theme.ThemeMode
import com.aether.files.update.AppUpdater
import com.aether.files.update.GitHubAppUpdater
import com.aether.files.update.UpdateCheckResult
import com.aether.files.update.UpdateDownloadProgress
import com.aether.files.update.UpdateStatusFeedback
import com.aether.files.util.BatchRenameRule
import com.aether.files.util.BatchRenamer
import com.aether.files.util.ConflictAction
import com.aether.files.util.ConflictDecision
import com.aether.files.util.EmulatorDetector
import com.aether.files.util.FileClassifier
import com.aether.files.util.FileSorter
import com.aether.files.util.HashUtils
import com.aether.files.util.TextEncodingUtils
import com.aether.files.vault.VaultEntry
import com.aether.files.vault.VaultRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
    private val isEmulatorProvider: () -> Boolean = { EmulatorDetector.isEmulator() },
    private val welcomeTourDelayMs: Long = WELCOME_TOUR_DELAY_MS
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

        /**
         * First-run welcome tour auto-show delay. The tour overlay obscures
         * the home screen in the accessibility tree, so showing it instantly
         * on cold start hides the home UI from UI automation (and startles
         * the user before they have seen the home screen). Let the home
         * screen settle first; Settings -> 重看導覽 opens it immediately.
         */
        const val WELCOME_TOUR_DELAY_MS = 30_000L
    }

    private val shellManager = PrivilegedShellManager(application)
    private val privilegedFileSystem = PrivilegedFileSystem(shellManager).also {
        fileRepository.privilegedFileSystem = it
    }
    private val apkInspector = ApkInspector(application)
    private val apkInstaller = ApkInstaller(application, shellManager)
    private val installedAppManager = InstalledAppManager(application, shellManager)
    private val textVersionStore = TextVersionStore(File(application.filesDir, "text_versions"))
    private val vaultRepository = VaultRepository(
        vaultDir = File(application.filesDir, "aether_vault"),
        tempPreviewDir = File(application.cacheDir, "vault_preview_tmp")
    )

    private val _uiState = MutableStateFlow(initialStateOverride ?: AetherFilesUiState())
    val uiState: StateFlow<AetherFilesUiState> = _uiState.asStateFlow()

    private var activeOperationJob: Job? = null
    private var transferWorker: Job? = null
    private var nextTransferId = 0L
    private var bootstrapJob: Job? = null
    private var resumeJob: Job? = null
    private var loadDirectoryJob: Job? = null
    private var secondaryLoadJob: Job? = null
    private var refreshCategoriesJob: Job? = null
    private var searchJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var analyzerJob: Job? = null
    private var hashJob: Job? = null
    private var terminalJob: Job? = null
    private var batchInstallJob: Job? = null
    private var folderSizeJob: Job? = null
    private var conflictDeferred: CompletableDeferred<ConflictDecision>? = null
    private var startupUpdateCheckAttempted = false
    private var welcomeTourJob: Job? = null
    private var welcomeTourHandled = false
    private var lastBackgroundedAtMs: Long = 0L

    init {
        if (initialStateOverride == null) {
            bootstrap()
            observeLanServer()
        }
    }

    private fun observeLanServer() {
        viewModelScope.launch {
            LanServerService.state.collect { serverState ->
                _uiState.update { it.copy(lanServerState = serverState) }
            }
        }
    }

    private fun bootstrap() {
        bootstrapJob = viewModelScope.launch {
            val startupWarnings = mutableListOf<String>()

            // 1. Preferences
            val prefs = runCatching { preferencesRepository.preferencesFlow.first() }
                .onFailure { startupWarnings.add("無法讀取偏好設定，已套用預設值") }
                .getOrElse { UserPreferences() }

            // 2. One-time cleanup of legacy v0.1.0/v0.1.1 demo items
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

            // 5. All Files Access & storage volumes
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

            // 7. Privileged status & vault initialization (non-blocking, safe fallback)
            val shizukuStatus = runCatching { shellManager.refreshShizukuStatus() }
                .getOrDefault(ShizukuStatus.NOT_INSTALLED)
            val rootStatus = if (prefs.rootModeEnabled && !prefs.rootPermissionDenied) {
                runCatching { shellManager.detectAndRequestRoot(requestInteractive = false) }
                    .getOrDefault(RootStatus.UNKNOWN)
            } else {
                runCatching {
                    if (shellManager.isSuBinaryPresent()) RootStatus.UNKNOWN else RootStatus.NOT_AVAILABLE
                }.getOrDefault(RootStatus.NOT_AVAILABLE)
            }
            val vaultInit = runCatching { vaultRepository.isInitialized() }.getOrDefault(false)
            val vaultBio = if (vaultInit) {
                runCatching { vaultRepository.isBiometricEnabled() }.getOrDefault(false)
            } else false
            runCatching { vaultRepository.purgeTempPreviewFiles() }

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
                    autoBackupOnSave = prefs.autoBackupOnSave,
                    rootModeEnabled = prefs.rootModeEnabled,
                    rootPermissionDenied = prefs.rootPermissionDenied,
                    vaultAutoLockSeconds = prefs.vaultAutoLockSeconds,
                    bookmarks = prefs.bookmarks,
                    recentFiles = prefs.recentFiles,
                    hasAllFilesAccess = hasAllFiles,
                    hasMediaPermission = hasMediaPerm,
                    shizukuStatus = shizukuStatus,
                    rootStatus = rootStatus,
                    volumeRoots = volumes,
                    authorizedRoots = prefs.safRoots,
                    activeRoot = initialRoot,
                    breadcrumbs = initialBreadcrumbs,
                    trashEntries = initialTrash,
                    vaultState = state.vaultState.copy(
                        isInitialized = vaultInit,
                        biometricEnabled = vaultBio,
                        isUnlocked = false
                    ),
                    // Do not show the welcome tour instantly on cold start:
                    // its overlay obscures the home screen in the
                    // accessibility tree (breaking cold-start UI checks).
                    // scheduleWelcomeTourIfNeeded() shows it after a delay
                    // on real devices; emulators never auto-show it.
                    showWelcomeTour = false,
                    startupWarningMessage = combinedWarning,
                    snackbarMessage = initialSnackbar,
                    isBootstrapped = true
                )
            }

            scheduleWelcomeTourIfNeeded(prefs.hasSeenWelcomeTour)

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
            // Check vault auto-lock timeout
            val now = clockEpochMs()
            val lockTimeoutMs = _uiState.value.vaultAutoLockSeconds * 1000L
            if (lastBackgroundedAtMs > 0L && now - lastBackgroundedAtMs >= lockTimeoutMs) {
                lockVault()
            }
            lastBackgroundedAtMs = 0L

            refreshPrivilegedStatuses()
            if (_uiState.value.activeToolScreen == ToolScreen.INSTALLED_APPS) {
                loadInstalledApps(_uiState.value.installedAppsState.includeSystem)
            }
            if (_uiState.value.activeToolScreen == ToolScreen.VAULT) {
                refreshVaultMeta()
            }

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

            // Resume APK inspector install flow if returning from unknown sources settings
            val inspector = _uiState.value.apkInspectorState
            if (inspector != null && inspector.needsUnknownSourcesPermission && apkInstaller.canRequestPackageInstalls()) {
                _uiState.update {
                    it.copy(apkInspectorState = it.apkInspectorState?.copy(needsUnknownSourcesPermission = false))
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

    fun onAppBackgrounded() {
        lastBackgroundedAtMs = clockEpochMs()
        if (_uiState.value.vaultState.isUnlocked) {
            vaultRepository.purgeTempPreviewFiles()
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

    // Navigation & tabs
    fun selectTab(tab: AppTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                activeToolScreen = null,
                selectedIds = emptySet(),
                isSelectionMode = false
            )
        }
        if (tab == AppTab.TRASH) {
            refreshTrash()
        }
    }

    fun openToolScreen(screen: ToolScreen) {
        _uiState.update { it.copy(activeTab = AppTab.TOOLS, activeToolScreen = screen) }
        when (screen) {
            ToolScreen.INSTALLED_APPS -> loadInstalledApps(_uiState.value.installedAppsState.includeSystem)
            ToolScreen.TERMINAL -> initTerminalInCurrentFolder()
            ToolScreen.VAULT -> refreshVaultMeta()
            ToolScreen.STORAGE_ANALYZER -> Unit
            ToolScreen.LAN_SERVER, ToolScreen.TRANSFERS -> Unit
        }
    }

    fun closeToolScreen() {
        _uiState.update { it.copy(activeToolScreen = null) }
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

    // Theme, sort, view, settings
    fun setThemeMode(mode: ThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
        viewModelScope.launch { runCatching { preferencesRepository.setThemeMode(mode) } }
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
        viewModelScope.launch { runCatching { preferencesRepository.setSortConfig(config) } }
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
        viewModelScope.launch { runCatching { preferencesRepository.setShowHiddenFiles(show) } }
        reloadCurrentDirectory()
        refreshCategoriesAndStorage()
    }

    fun setAutoBackupOnSave(enabled: Boolean) {
        _uiState.update { it.copy(autoBackupOnSave = enabled) }
        viewModelScope.launch { runCatching { preferencesRepository.setAutoBackupOnSave(enabled) } }
    }

    fun setVaultAutoLockSeconds(seconds: Int) {
        _uiState.update { it.copy(vaultAutoLockSeconds = seconds) }
        viewModelScope.launch { runCatching { preferencesRepository.setVaultAutoLockSeconds(seconds) } }
    }

    fun toggleViewMode() {
        val next = if (_uiState.value.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
        _uiState.update { it.copy(viewMode = next) }
        viewModelScope.launch { runCatching { preferencesRepository.setViewMode(next) } }
    }

    // Search & recursive filter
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
        if (_uiState.value.searchFilter.isRecursive) {
            triggerRecursiveSearch()
        }
    }

    fun setSearchRecursive(enabled: Boolean) {
        _uiState.update {
            it.copy(searchFilter = it.searchFilter.copy(isRecursive = enabled, results = emptyList()))
        }
        if (enabled) triggerRecursiveSearch()
    }

    fun updateSearchFilter(
        category: FileCategory? = _uiState.value.searchFilter.categoryFilter,
        minSizeBytes: Long = _uiState.value.searchFilter.minSizeBytes,
        maxSizeBytes: Long = _uiState.value.searchFilter.maxSizeBytes,
        extensionFilter: String = _uiState.value.searchFilter.extensionFilter,
        modifiedAfterMillis: Long = _uiState.value.searchFilter.modifiedAfterMillis
    ) {
        _uiState.update {
            it.copy(
                searchFilter = it.searchFilter.copy(
                    categoryFilter = category,
                    minSizeBytes = minSizeBytes,
                    maxSizeBytes = maxSizeBytes,
                    extensionFilter = extensionFilter,
                    modifiedAfterMillis = modifiedAfterMillis,
                    isRecursive = true
                )
            )
        }
        triggerRecursiveSearch()
    }

    fun clearSearchFilters() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = "",
                searchFilter = SearchFilterState(),
                displayedItems = computeDisplayedItems(
                    it.currentItems,
                    "",
                    it.sortConfig,
                    it.showHiddenFiles
                )
            )
        }
    }

    private fun triggerRecursiveSearch() {
        val state = _uiState.value
        val seg = state.currentSegment ?: return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(searchFilter = it.searchFilter.copy(isSearching = true)) }
            val filter = _uiState.value.searchFilter
            val found = runCatching {
                fileRepository.recursiveSearch(
                    rootUri = seg.uri,
                    source = seg.source,
                    displayPath = state.breadcrumbs.joinToString("/") { it.label },
                    query = _uiState.value.searchQuery,
                    categoryFilter = filter.categoryFilter,
                    minSizeBytes = filter.minSizeBytes,
                    maxSizeBytes = filter.maxSizeBytes,
                    extensionFilter = filter.extensionFilter,
                    modifiedAfterMillis = filter.modifiedAfterMillis,
                    includeHidden = _uiState.value.showHiddenFiles
                )
            }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    searchFilter = it.searchFilter.copy(
                        isSearching = false,
                        results = FileSorter.sort(found, it.sortConfig)
                    )
                )
            }
        }
    }

    fun updateCategorySearchQuery(query: String) {
        _uiState.update { it.copy(categorySearchQuery = query) }
    }

    // Bookmarks & recents
    fun toggleCurrentFolderBookmark() {
        val seg = _uiState.value.currentSegment ?: return
        viewModelScope.launch {
            val item = BookmarkItem(
                uri = seg.uri,
                name = seg.label,
                displayPath = _uiState.value.breadcrumbs.joinToString("/") { it.label },
                source = seg.source.name
            )
            val added = runCatching { preferencesRepository.toggleBookmark(item) }.getOrDefault(false)
            val prefs = runCatching { preferencesRepository.preferencesFlow.first() }.getOrNull()
            if (prefs != null) {
                _uiState.update {
                    it.copy(
                        bookmarks = prefs.bookmarks,
                        snackbarMessage = if (added) "已加入書籤「${seg.label}」" else "已移除書籤「${seg.label}」"
                    )
                }
            }
        }
    }

    fun openBookmark(bookmark: BookmarkItem) {
        val source = runCatching { StorageSource.valueOf(bookmark.source) }.getOrDefault(StorageSource.LOCAL_FILE)
        val seg = PathSegment(bookmark.name, bookmark.uri, source)
        _uiState.update {
            it.copy(
                activeTab = AppTab.BROWSE,
                breadcrumbs = listOf(seg),
                searchQuery = "",
                selectedIds = emptySet(),
                isSelectionMode = false
            )
        }
        loadDirectory(bookmark.uri, source, bookmark.displayPath, resetTo = listOf(seg))
    }

    fun removeBookmark(uri: String) {
        viewModelScope.launch {
            runCatching { preferencesRepository.removeBookmark(uri) }
            _uiState.update { it.copy(bookmarks = it.bookmarks.filterNot { b -> b.uri == uri }) }
        }
    }

    fun openRecentFile(recent: RecentFileItem) {
        val source = runCatching { StorageSource.valueOf(recent.source) }.getOrDefault(StorageSource.LOCAL_FILE)
        val item = FileItem(
            id = "recent:${recent.uri}",
            name = recent.name,
            uri = recent.uri,
            parentUri = recent.uri.substringBeforeLast('/'),
            displayPath = recent.displayPath,
            isDirectory = false,
            sizeBytes = recent.sizeBytes,
            lastModifiedMillis = recent.openedAtMillis,
            mimeType = recent.mimeType,
            category = FileClassifier.classify(recent.name, recent.mimeType, false),
            source = source
        )
        openFile(item)
    }

    fun clearRecentFiles() {
        viewModelScope.launch {
            runCatching { preferencesRepository.clearRecentFiles() }
            _uiState.update { it.copy(recentFiles = emptyList(), snackbarMessage = "已清除最近開啟紀錄") }
        }
    }

    private fun recordRecent(item: FileItem) {
        if (item.isDirectory) return
        viewModelScope.launch {
            val entry = RecentFileItem(
                uri = item.uri,
                name = item.name,
                displayPath = item.displayPath,
                mimeType = item.mimeType,
                sizeBytes = item.sizeBytes,
                openedAtMillis = clockEpochMs(),
                source = item.source.name
            )
            runCatching { preferencesRepository.recordRecentFile(entry) }
            _uiState.update {
                it.copy(recentFiles = (listOf(entry) + it.recentFiles.filterNot { r -> r.uri == entry.uri }).take(25))
            }
        }
    }

    // Dual-pane mode
    fun toggleDualPane() {
        val enabling = !_uiState.value.dualPaneEnabled
        _uiState.update { it.copy(dualPaneEnabled = enabling) }
        if (enabling && _uiState.value.secondaryPane.currentSegment == null) {
            val defaultRoot = _uiState.value.allAvailableRoots.firstOrNull() ?: return
            selectSecondaryRoot(defaultRoot)
        }
    }

    fun selectSecondaryRoot(root: StorageRoot) {
        val seg = PathSegment(root.label, root.uri, root.source)
        loadSecondaryDirectory(root.uri, root.source, root.label, listOf(seg))
    }

    fun navigateSecondaryTo(item: FileItem) {
        if (!item.isDirectory) return
        val newTrail = _uiState.value.secondaryPane.breadcrumbs + PathSegment(item.name, item.uri, item.source)
        loadSecondaryDirectory(item.uri, item.source, newTrail.joinToString("/") { it.label }, newTrail)
    }

    fun navigateSecondaryUp() {
        val trail = _uiState.value.secondaryPane.breadcrumbs
        if (trail.size <= 1) return
        val next = trail.dropLast(1)
        val last = next.last()
        loadSecondaryDirectory(last.uri, last.source, next.joinToString("/") { it.label }, next)
    }

    fun transferToSecondaryPane(items: List<FileItem>, isMove: Boolean) {
        val trail = _uiState.value.secondaryPane.breadcrumbs
        val dest = trail.lastOrNull() ?: return
        enqueueFileTransfer(items, dest.copy(label = trail.joinToString(" / ") { it.label }), isMove)
    }

    private fun loadSecondaryDirectory(
        uri: String,
        source: StorageSource,
        displayPath: String,
        resetTo: List<PathSegment>
    ) {
        secondaryLoadJob?.cancel()
        secondaryLoadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(secondaryPane = it.secondaryPane.copy(isLoading = true, breadcrumbs = resetTo, errorMessage = null))
            }
            val result = fileRepository.listDirectoryDetailed(uri, source, displayPath, _uiState.value.showHiddenFiles)
            _uiState.update { state ->
                val sorted = computeDisplayedItems(result.items, "", state.sortConfig, state.showHiddenFiles)
                state.copy(
                    secondaryPane = state.secondaryPane.copy(
                        isLoading = false,
                        items = sorted,
                        errorMessage = result.errorMessage
                    )
                )
            }
        }
    }

    // Privileged modes (Shizuku & Root)
    fun refreshPrivilegedStatuses() {
        val shizuku = runCatching { shellManager.refreshShizukuStatus() }
            .getOrDefault(ShizukuStatus.NOT_INSTALLED)
        val root = shellManager.rootStatus.value
        val activeMode = when {
            shellManager.activeMode.value == PrivilegeMode.SHIZUKU && shizuku != ShizukuStatus.AUTHORIZED -> PrivilegeMode.NORMAL
            shellManager.activeMode.value == PrivilegeMode.ROOT && root != RootStatus.AUTHORIZED -> PrivilegeMode.NORMAL
            else -> shellManager.activeMode.value
        }
        _uiState.update {
            it.copy(shizukuStatus = shizuku, rootStatus = root, activePrivilegeMode = activeMode)
        }
    }

    fun requestShizukuPermission() {
        val started = shellManager.requestShizukuPermission()
        if (!started) {
            showMessage("無法向 Shizuku 請求授權，請確認 Shizuku 已啟動且為新版（v11+）")
        }
    }

    private fun scheduleWelcomeTourIfNeeded(hasSeenWelcomeTour: Boolean) {
        if (hasSeenWelcomeTour || welcomeTourHandled) return
        // Emulators (CI cold-start smoke test, Android Studio AVD) never
        // auto-show the tour; it stays available via Settings -> 重看導覽.
        if (runCatching { isEmulatorProvider() }.getOrDefault(false)) return
        welcomeTourJob?.cancel()
        welcomeTourJob = viewModelScope.launch {
            delay(welcomeTourDelayMs)
            if (!welcomeTourHandled) {
                _uiState.update { it.copy(showWelcomeTour = true) }
            }
        }
    }

    fun dismissWelcomeTour() {
        welcomeTourHandled = true
        welcomeTourJob?.cancel()
        _uiState.update { it.copy(showWelcomeTour = false) }
        viewModelScope.launch { runCatching { preferencesRepository.setHasSeenWelcomeTour(true) } }
    }

    fun reopenWelcomeTour() {
        welcomeTourHandled = true
        welcomeTourJob?.cancel()
        _uiState.update { it.copy(showWelcomeTour = true, settingsDialogOpen = false) }
    }

    /** 開啟 Shizuku App 本體讓使用者啟動服務；回來時 onAppResumed 會自動重偵測。 */
    fun buildOpenShizukuAppIntent(): Intent? {
        val app = getApplication<Application>()
        return app.packageManager.getLaunchIntentForPackage(PrivilegedShellManager.SHIZUKU_PACKAGE_NAME)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun onShizukuPermissionResult(granted: Boolean) {
        refreshPrivilegedStatuses()
        if (granted) {
            shellManager.bindShizukuService()
            showMessage("Shizuku 已授權！現在可以切換至「根目錄 (Shizuku)」瀏覽")
        } else {
            showMessage("未授予 Shizuku 權限，維持一般瀏覽模式")
        }
    }

    fun toggleRootMode(enabled: Boolean) {
        if (!enabled) {
            viewModelScope.launch {
                runCatching { preferencesRepository.setRootModeEnabled(false) }
                shellManager.setActiveMode(PrivilegeMode.NORMAL)
                _uiState.update {
                    it.copy(
                        rootModeEnabled = false,
                        activePrivilegeMode = if (it.activePrivilegeMode == PrivilegeMode.ROOT) PrivilegeMode.NORMAL else it.activePrivilegeMode,
                        snackbarMessage = "已關閉 Root 模式"
                    )
                }
            }
            return
        }
        if (_uiState.value.rootPermissionDenied) {
            showMessage("先前已拒絕 Root 授權。若需重試，請先在 Magisk／KernelSU／APatch 中授權後再重開此開關。")
        }
        viewModelScope.launch {
            val status = shellManager.detectAndRequestRoot(requestInteractive = true)
            when (status) {
                RootStatus.AUTHORIZED -> {
                    runCatching {
                        preferencesRepository.setRootModeEnabled(true)
                        preferencesRepository.setRootPermissionDenied(false)
                    }
                    _uiState.update {
                        it.copy(
                            rootModeEnabled = true,
                            rootPermissionDenied = false,
                            rootStatus = status,
                            snackbarMessage = "Root 模式已授權，可瀏覽 /data/data 與系統目錄"
                        )
                    }
                }
                RootStatus.NOT_AVAILABLE -> {
                    runCatching { preferencesRepository.setRootModeEnabled(false) }
                    _uiState.update {
                        it.copy(
                            rootModeEnabled = false,
                            rootStatus = status,
                            snackbarMessage = "此裝置未偵測到 Root（su），無法啟用 Root 模式"
                        )
                    }
                }
                else -> {
                    runCatching {
                        preferencesRepository.setRootModeEnabled(false)
                        preferencesRepository.setRootPermissionDenied(true)
                    }
                    _uiState.update {
                        it.copy(
                            rootModeEnabled = false,
                            rootPermissionDenied = true,
                            rootStatus = status,
                            snackbarMessage = "Root 授權遭拒或失敗，已維持一般模式"
                        )
                    }
                }
            }
        }
    }

    fun switchPrivilegeMode(mode: PrivilegeMode) {
        when (mode) {
            PrivilegeMode.NORMAL -> {
                shellManager.setActiveMode(PrivilegeMode.NORMAL)
                _uiState.update { it.copy(activePrivilegeMode = PrivilegeMode.NORMAL) }
                _uiState.value.volumeRoots.firstOrNull()?.let { selectRoot(it) }
            }
            PrivilegeMode.SHIZUKU -> {
                if (shellManager.setActiveMode(PrivilegeMode.SHIZUKU)) {
                    _uiState.update { it.copy(activePrivilegeMode = PrivilegeMode.SHIZUKU) }
                    selectRoot(
                        StorageRoot("shizuku:/", "根目錄 (Shizuku)", "/", StorageSource.SHIZUKU, "Shell 身分（非 Root）")
                    )
                } else {
                    showMessage("Shizuku 尚未啟動或未授權，請先至設定頁完成授權")
                }
            }
            PrivilegeMode.ROOT -> {
                if (_uiState.value.rootModeEnabled && shellManager.setActiveMode(PrivilegeMode.ROOT)) {
                    _uiState.update { it.copy(activePrivilegeMode = PrivilegeMode.ROOT) }
                    selectRoot(
                        StorageRoot("root:/", "根目錄 (Root)", "/", StorageSource.ROOT, "超級使用者 (uid 0)")
                    )
                } else {
                    showMessage("請先至設定頁啟用並授權 Root 模式")
                }
            }
        }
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

    fun onNotificationPermissionResult() {
        // Handled gracefully by LAN service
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
                id = "saf:$treeUri",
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
        val privMode = when (root.source) {
            StorageSource.SHIZUKU -> PrivilegeMode.SHIZUKU
            StorageSource.ROOT -> PrivilegeMode.ROOT
            else -> PrivilegeMode.NORMAL
        }
        _uiState.update {
            it.copy(
                activeTab = AppTab.BROWSE,
                activeRoot = root,
                activePrivilegeMode = privMode,
                breadcrumbs = listOf(segment),
                searchQuery = "",
                searchFilter = SearchFilterState(),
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
                searchFilter = SearchFilterState(),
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
                    searchFilter = SearchFilterState(),
                    selectedIds = emptySet(),
                    isSelectionMode = false
                )
            }
            loadDirectory(item.uri, item.source, displayPath, resetTo = newTrail)
            return
        }
        openFile(item)
    }

    // Opening files with rich built-in viewers
    fun openFile(item: FileItem) {
        recordRecent(item)
        when {
            FileClassifier.isApkOrSplitContainer(item.name) -> openApkInspector(item)
            FileClassifier.isPreviewableImage(item.name, item.mimeType) -> openImagePreview(item)
            FileClassifier.isVideo(item.name, item.mimeType) -> openMediaPlayer(item, isVideo = true)
            FileClassifier.isAudio(item.name, item.mimeType) -> openMediaPlayer(item, isVideo = false)
            FileClassifier.isPdf(item.name, item.mimeType) -> openPdfViewer(item)
            FileClassifier.isRarArchive(item.name, item.mimeType) -> openArchiveBrowser(item)
            FileClassifier.isSupportedArchive(item.name, item.mimeType) -> openArchiveBrowser(item)
            FileClassifier.isPreviewableText(item.name, item.mimeType) -> openTextPreview(item)
            else -> _uiState.update { it.copy(openAsTarget = item) }
        }
    }

    fun openAsType(item: FileItem, type: String) {
        _uiState.update { it.copy(openAsTarget = null) }
        when (type) {
            "text" -> openTextPreview(item)
            "image" -> openImagePreview(item)
            "video" -> openMediaPlayer(item, isVideo = true)
            "audio" -> openMediaPlayer(item, isVideo = false)
            "archive" -> openArchiveBrowser(item)
            "pdf" -> openPdfViewer(item)
            "apk" -> openApkInspector(item)
            else -> openWithSystemApp(item)
        }
    }

    fun dismissOpenAsDialog() {
        _uiState.update { it.copy(openAsTarget = null) }
    }

    fun openWithSystemApp(item: FileItem, mimeOverride: String? = null) {
        val ok = fileRepository.openWithSystemApp(item, mimeOverride)
        if (!ok) {
            showMessage("找不到可開啟此檔案類型的系統應用程式")
        }
    }

    fun shareItems(items: List<FileItem>) {
        if (!fileRepository.shareItems(items)) {
            showMessage("無法分享所選項目（資料夾或無讀取權限）")
        }
    }

    // Image Preview with sibling swipe
    private fun openImagePreview(item: FileItem) {
        val pool = when (_uiState.value.activeTab) {
            AppTab.CATEGORY -> _uiState.value.displayedCategoryItems
            else -> _uiState.value.displayedItems
        }
        val siblings = pool.filter { !it.isDirectory && FileClassifier.isPreviewableImage(it.name, it.mimeType) }
            .ifEmpty { listOf(item) }
        _uiState.update {
            it.copy(imagePreviewItem = item, imagePreviewSiblings = siblings)
        }
    }

    fun dismissImagePreview() {
        _uiState.update { it.copy(imagePreviewItem = null, imagePreviewSiblings = emptyList()) }
    }

    // Media3 Player (Video / Audio)
    private fun openMediaPlayer(item: FileItem, isVideo: Boolean) {
        viewModelScope.launch {
            val localFile = fileRepository.materializeToLocalFile(item, "media_tmp").getOrNull()
            // Pass the plain absolute path; File.toURI() yields an encoded
            // "file:/..." string that was misread as a path downstream.
            val uriStr = localFile?.absolutePath ?: item.uri
            val pool = when (_uiState.value.activeTab) {
                AppTab.CATEGORY -> _uiState.value.displayedCategoryItems
                else -> _uiState.value.displayedItems
            }.filter {
                !it.isDirectory && if (isVideo) FileClassifier.isVideo(it.name, it.mimeType)
                else FileClassifier.isAudio(it.name, it.mimeType)
            }.ifEmpty { listOf(item) }
            val idx = pool.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
            _uiState.update {
                it.copy(mediaPlayerState = MediaPlayerUiState(item, uriStr, isVideo, pool, idx))
            }
        }
    }

    fun switchMediaPlaylistItem(index: Int) {
        val current = _uiState.value.mediaPlayerState ?: return
        val target = current.playlist.getOrNull(index) ?: return
        openMediaPlayer(target, current.isVideo)
    }

    fun dismissMediaPlayer() {
        _uiState.update { it.copy(mediaPlayerState = null) }
    }

    // PDF Viewer
    private fun openPdfViewer(item: FileItem) {
        _uiState.update { it.copy(pdfViewerState = PdfViewerUiState(item = item, isLoading = true)) }
        viewModelScope.launch {
            fileRepository.materializeToLocalFile(item, "pdf_tmp")
                .onSuccess { file ->
                    _uiState.update {
                        it.copy(pdfViewerState = PdfViewerUiState(item = item, localFile = file, isLoading = false))
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            pdfViewerState = PdfViewerUiState(
                                item = item,
                                isLoading = false,
                                errorMessage = err.message ?: "無法開啟 PDF 檔案"
                            )
                        )
                    }
                }
        }
    }

    fun dismissPdfViewer() {
        _uiState.update { it.copy(pdfViewerState = null) }
    }

    // Text Editor
    private fun textVersionKey(item: FileItem): String = "${item.source.name}|${item.uri}"

    private fun openTextPreview(item: FileItem) {
        _uiState.update { it.copy(textPreviewState = TextPreviewUiState(item = item, isLoading = true)) }
        viewModelScope.launch {
            val versions = withContext(Dispatchers.IO) {
                runCatching { textVersionStore.listVersions(textVersionKey(item)) }.getOrDefault(emptyList())
            }
            val result = fileRepository.readTextPreview(item)
            result.onSuccess { content ->
                _uiState.update {
                    it.copy(
                        textPreviewState = TextPreviewUiState(
                            item = item,
                            content = content,
                            editedText = content.text,
                            isDirty = false,
                            isLoading = false,
                            versions = versions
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

    fun updateEditedText(newText: String) {
        _uiState.update { state ->
            val current = state.textPreviewState ?: return@update state
            state.copy(
                textPreviewState = current.copy(
                    editedText = newText,
                    isDirty = newText != current.content?.text,
                    saveMessage = null,
                    saveFailed = false
                )
            )
        }
    }

    fun replaceAllInEditor(find: String, replace: String, ignoreCase: Boolean = true): Int {
        val current = _uiState.value.textPreviewState ?: return 0
        val (updated, count) = TextEncodingUtils.replaceAll(current.editedText, find, replace, ignoreCase)
        if (count > 0) updateEditedText(updated)
        return count
    }

    fun saveEditedText() {
        val current = _uiState.value.textPreviewState ?: return
        val content = current.content ?: return
        if (current.isSaving) return
        _uiState.update {
            it.copy(textPreviewState = current.copy(isSaving = true, saveMessage = null, saveFailed = false))
        }
        viewModelScope.launch {
            // 存檔前先把舊內容存成版本點，編輯器內可預覽還原（.bak 仍依設定保留）
            withContext(Dispatchers.IO) {
                runCatching { textVersionStore.snapshot(textVersionKey(current.item), content.text) }
            }
            fileRepository.writeTextFile(
                item = current.item,
                content = current.editedText,
                charset = content.charset,
                includeBom = content.hasBom,
                autoBackup = _uiState.value.autoBackupOnSave
            ).onSuccess {
                val lines = if (current.editedText.isEmpty()) 0 else current.editedText.count { it == '\n' } + 1
                val message = if (_uiState.value.autoBackupOnSave) {
                    "已儲存檔案（版本紀錄＋.bak 備份）"
                } else {
                    "已儲存檔案（已建立版本紀錄）"
                }
                val versions = withContext(Dispatchers.IO) {
                    runCatching { textVersionStore.listVersions(textVersionKey(current.item)) }.getOrDefault(emptyList())
                }
                _uiState.update { state ->
                    val latest = state.textPreviewState ?: current
                    state.copy(
                        textPreviewState = latest.copy(
                            content = content.copy(text = current.editedText, lineCount = lines),
                            isDirty = latest.editedText != current.editedText,
                            isSaving = false,
                            saveMessage = message,
                            saveFailed = false,
                            versions = versions
                        ),
                        snackbarMessage = message
                    )
                }
                reloadCurrentDirectory()
            }.onFailure { err ->
                // The editor is a full-screen dialog, so the app-level
                // snackbar is hidden behind it; surface the result in-dialog.
                val message = "存檔失敗：${err.message ?: "無寫入權限"}"
                _uiState.update { state ->
                    val latest = state.textPreviewState ?: current
                    state.copy(
                        textPreviewState = latest.copy(
                            isSaving = false,
                            saveMessage = message,
                            saveFailed = true
                        ),
                        snackbarMessage = message
                    )
                }
            }
        }
    }

    fun dismissTextPreview() {
        _uiState.update { it.copy(textPreviewState = null) }
    }

    fun previewTextVersion(entry: TextVersionEntry) {
        val current = _uiState.value.textPreviewState ?: return
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { textVersionStore.readVersion(textVersionKey(current.item), entry) }.getOrNull()
            }
            if (text == null) {
                showMessage("版本紀錄讀取失敗")
                return@launch
            }
            _uiState.update { state ->
                val latest = state.textPreviewState ?: return@update state
                state.copy(textPreviewState = latest.copy(versionPreview = entry to text))
            }
        }
    }

    fun dismissTextVersionPreview() {
        _uiState.update { state ->
            val latest = state.textPreviewState ?: return@update state
            state.copy(textPreviewState = latest.copy(versionPreview = null))
        }
    }

    /** 還原到版本點：載入編輯區並標記未儲存，按儲存才真的寫回檔案。 */
    fun restoreTextVersion(entry: TextVersionEntry) {
        val current = _uiState.value.textPreviewState ?: return
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { textVersionStore.readVersion(textVersionKey(current.item), entry) }.getOrNull()
            }
            if (text == null) {
                showMessage("版本紀錄讀取失敗")
                return@launch
            }
            _uiState.update { state ->
                val latest = state.textPreviewState ?: return@update state
                state.copy(
                    textPreviewState = latest.copy(
                        editedText = text,
                        isDirty = text != latest.content?.text,
                        versionPreview = null,
                        saveMessage = "已還原到版本點，按儲存寫回檔案",
                        saveFailed = false
                    )
                )
            }
        }
    }

    // Archive Browser (ZIP/TAR/GZ/BZ2/XZ/7Z + honest RAR notice)
    fun openArchiveBrowser(item: FileItem, password: String? = null) {
        val format = ArchiveEngine.detectFormat(item.name)
        if (format == ArchiveFormat.RAR) {
            _uiState.update {
                it.copy(
                    archiveBrowserState = ArchiveBrowserUiState(
                        item = item,
                        format = ArchiveFormat.RAR,
                        isLoading = false,
                        isUnsupportedRar = true,
                        errorMessage = "RAR 為專有授權格式（unrar 授權限制），AetherFiles 不內建瀏覽與解壓，請點擊「用其他 App 開啟」。"
                    )
                )
            }
            return
        }
        _uiState.update {
            it.copy(archiveBrowserState = ArchiveBrowserUiState(item = item, format = format, isLoading = true))
        }
        viewModelScope.launch {
            val localFile = fileRepository.materializeToLocalFile(item, "archive_tmp").getOrElse { err ->
                _uiState.update {
                    it.copy(
                        archiveBrowserState = ArchiveBrowserUiState(
                            item = item,
                            format = format,
                            isLoading = false,
                            errorMessage = err.message ?: "無法存取壓縮檔"
                        )
                    )
                }
                return@launch
            }
            try {
                val entries = withContext(Dispatchers.IO) { ArchiveEngine.listEntries(localFile, password) }
                _uiState.update {
                    it.copy(
                        archiveBrowserState = ArchiveBrowserUiState(
                            item = item,
                            localFile = localFile,
                            format = format,
                            entries = entries,
                            isLoading = false
                        )
                    )
                }
            } catch (e: ArchivePasswordRequiredException) {
                _uiState.update {
                    it.copy(
                        archiveBrowserState = ArchiveBrowserUiState(
                            item = item,
                            localFile = localFile,
                            format = format,
                            isLoading = false,
                            needsPassword = true,
                            errorMessage = e.message
                        )
                    )
                }
            } catch (e: UnsupportedProprietaryArchiveException) {
                _uiState.update {
                    it.copy(
                        archiveBrowserState = ArchiveBrowserUiState(
                            item = item,
                            format = format,
                            isLoading = false,
                            isUnsupportedRar = true,
                            errorMessage = e.message
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        archiveBrowserState = ArchiveBrowserUiState(
                            item = item,
                            localFile = localFile,
                            format = format,
                            isLoading = false,
                            errorMessage = e.message ?: "無法解析封存檔內容"
                        )
                    )
                }
            }
        }
    }

    fun dismissArchiveBrowser() {
        _uiState.update { it.copy(archiveBrowserState = null) }
    }

    /** 不解壓預覽封存內圖片/文字（讀取上限 2MB）。 */
    fun previewArchiveEntry(entryName: String, password: String? = null) {
        val current = _uiState.value.archiveBrowserState ?: return
        val localFile = current.localFile
        if (localFile == null) {
            showMessage("壓縮檔尚未載入完成")
            return
        }
        _uiState.update {
            it.copy(archiveBrowserState = current.copy(
                previewEntryName = entryName, previewImageBytes = null,
                previewText = null, previewError = null, isPreviewLoading = true
            ))
        }
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    ArchiveEngine.readEntryPreview(localFile, entryName, password?.ifBlank { null })
                }
            }
            _uiState.update { state ->
                val latest = state.archiveBrowserState ?: return@update state
                val bytes = result.getOrNull()
                when {
                    bytes == null -> state.copy(archiveBrowserState = latest.copy(
                        isPreviewLoading = false,
                        previewError = result.exceptionOrNull()?.message ?: "預覽讀取失敗"
                    ))
                    FileClassifier.isPreviewableImage(entryName, null) ->
                        state.copy(archiveBrowserState = latest.copy(
                            isPreviewLoading = false, previewImageBytes = bytes
                        ))
                    else -> state.copy(archiveBrowserState = latest.copy(
                        isPreviewLoading = false,
                        previewText = runCatching { String(bytes, Charsets.UTF_8) }.getOrDefault("（非文字內容）")
                    ))
                }
            }
        }
    }

    fun dismissArchivePreview() {
        _uiState.update { state ->
            val latest = state.archiveBrowserState ?: return@update state
            state.copy(archiveBrowserState = latest.copy(
                previewEntryName = null, previewImageBytes = null,
                previewText = null, previewError = null, isPreviewLoading = false
            ))
        }
    }

    fun getDefaultExtractDirPath(): String = resolveLocalActionFolder().absolutePath

    private fun resolveExtractTargetFolder(targetDirPath: String?): File {
        val cleaned = targetDirPath?.trim().orEmpty()
        if (cleaned.isNotEmpty()) {
            val candidate = File(cleaned)
            runCatching { if (!candidate.exists()) candidate.mkdirs() }
            if (candidate.exists() && candidate.isDirectory) return candidate
        }
        return resolveLocalActionFolder()
    }

    fun extractArchiveAll(targetFolderName: String, password: String?, targetDirPath: String? = null) {
        val state = _uiState.value.archiveBrowserState ?: return
        val localFile = state.localFile ?: return
        val destParent = resolveExtractTargetFolder(targetDirPath)
        val destDir = File(destParent, targetFolderName.trim().ifBlank { state.item.name.substringBeforeLast('.') })
        dismissArchiveBrowser()
        runCancellableOperation(
            onSuccessMessage = { count -> "已解壓縮 $count 個項目至「${destDir.absolutePath}」" },
            action = { onProgress ->
                withContext(Dispatchers.IO) {
                    ArchiveEngine.extractAll(localFile, destDir, password) { name, done ->
                        onProgress(OperationProgress(OperationType.ARCHIVE_EXTRACT, name, done, state.entries.size))
                    }
                }
            }
        )
    }

    fun extractArchiveSingleEntry(entryName: String, password: String?, targetDirPath: String? = null) {
        val state = _uiState.value.archiveBrowserState ?: return
        val localFile = state.localFile ?: return
        val destParent = resolveExtractTargetFolder(targetDirPath)
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    ArchiveEngine.extractSingleEntry(localFile, entryName, destParent, password)
                }
            }.onSuccess { out ->
                showMessage("已解壓縮「${out.name}」至 ${destParent.absolutePath}")
                reloadCurrentDirectory()
            }.onFailure { err ->
                showMessage("解壓縮失敗：${err.message ?: "密碼錯誤或權限不足"}")
            }
        }
    }

    // Legacy zip dialog compatibility
    fun openZipInspectDialog(item: FileItem) {
        openArchiveBrowser(item)
    }

    fun dismissZipExtractDialog() {
        _uiState.update { it.copy(zipExtractState = null, archiveBrowserState = null) }
    }

    fun requestCompressToZip(items: List<FileItem>) {
        if (items.isEmpty()) return
        _uiState.update { it.copy(zipCompressItems = items) }
    }

    fun dismissZipCompressDialog() {
        _uiState.update { it.copy(zipCompressItems = emptyList()) }
    }

    fun compressItemsToZip(items: List<FileItem>, zipName: String, password: String? = null) {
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
                fileRepository.compressToZipWithPassword(
                    items = items,
                    destParentUri = destParentUri,
                    destSource = destSource,
                    zipName = zipName,
                    password = password?.takeIf { it.isNotEmpty() },
                    onProgress = onProgress
                ).getOrThrow()
                items.size
            }
        )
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

    // APK Inspector & Installer
    fun openApkInspector(item: FileItem) {
        _uiState.update { it.copy(apkInspectorState = ApkInspectorUiState(item = item, isLoading = true)) }
        viewModelScope.launch {
            val localFile = fileRepository.materializeToLocalFile(item, "apk_tmp").getOrElse { err ->
                _uiState.update {
                    it.copy(
                        apkInspectorState = ApkInspectorUiState(
                            item = item,
                            isLoading = false,
                            errorMessage = err.message ?: "無法存取 APK 檔案"
                        )
                    )
                }
                return@launch
            }
            val result = withContext(Dispatchers.IO) { apkInspector.inspect(localFile) }
            result.onSuccess { info ->
                _uiState.update {
                    it.copy(
                        apkInspectorState = ApkInspectorUiState(
                            item = item,
                            inspection = info,
                            isLoading = false
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        apkInspectorState = ApkInspectorUiState(
                            item = item,
                            isLoading = false,
                            errorMessage = err.message ?: "APK 解析失敗，檔案可能已損壞"
                        )
                    )
                }
            }
        }
    }

    fun dismissApkInspector() {
        _uiState.update { it.copy(apkInspectorState = null) }
    }

    fun toggleSplitEntryRecommended(entryName: String) {
        _uiState.update { state ->
            val insp = state.apkInspectorState?.inspection ?: return@update state
            val updatedSplits = insp.splitEntries.map {
                if (it.entryName == entryName && !it.isBase) it.copy(recommended = !it.recommended) else it
            }
            state.copy(apkInspectorState = state.apkInspectorState.copy(inspection = insp.copy(splitEntries = updatedSplits)))
        }
    }

    fun installInspectedApk(
        usePrivilegedMode: PrivilegeMode? = null,
        allowDowngrade: Boolean = false
    ) {
        val state = _uiState.value.apkInspectorState ?: return
        val inspection = state.inspection ?: return
        if (usePrivilegedMode == null || usePrivilegedMode == PrivilegeMode.NORMAL) {
            if (!apkInstaller.canRequestPackageInstalls()) {
                _uiState.update {
                    it.copy(apkInspectorState = state.copy(needsUnknownSourcesPermission = true))
                }
                return
            }
        }
        _uiState.update { it.copy(apkInspectorState = state.copy(isInstalling = true, installOutcome = null)) }
        viewModelScope.launch {
            val outcome = if (usePrivilegedMode != null && usePrivilegedMode != PrivilegeMode.NORMAL) {
                apkInstaller.installViaPrivilegedShell(
                    sourceFile = inspection.sourceFile,
                    mode = usePrivilegedMode,
                    allowDowngrade = allowDowngrade,
                    selectedSplitEntries = inspection.splitEntries.takeIf { inspection.isSplitContainer }
                )
            } else {
                apkInstaller.installViaSystemSession(
                    sourceFile = inspection.sourceFile,
                    selectedSplitEntries = inspection.splitEntries.takeIf { inspection.isSplitContainer }
                )
            }
            _uiState.update {
                it.copy(apkInspectorState = it.apkInspectorState?.copy(isInstalling = false, installOutcome = outcome))
            }
        }
    }

    fun openUnknownSourcesSettingsIntent(): Intent = apkInstaller.buildUnknownSourcesSettingsIntent()

    fun buildLaunchInstalledAppIntent(packageName: String): Intent? = apkInstaller.buildLaunchAppIntent(packageName)

    fun extractApkEntry(entryName: String, targetDirPath: String? = null) {
        val inspection = _uiState.value.apkInspectorState?.inspection ?: return
        val destParent = resolveExtractTargetFolder(targetDirPath)
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    ArchiveEngine.extractSingleEntry(inspection.sourceFile, entryName, destParent)
                }
            }.onSuccess { out ->
                showMessage("已解壓縮「${out.name}」至 ${destParent.absolutePath}")
                reloadCurrentDirectory()
            }.onFailure { err ->
                showMessage("解壓縮失敗：${err.message}")
            }
        }
    }

    fun extractAllApkEntries(targetDirPath: String? = null) {
        val inspection = _uiState.value.apkInspectorState?.inspection ?: return
        val destParent = resolveExtractTargetFolder(targetDirPath)
        val targetDir = File(destParent, inspection.sourceFile.nameWithoutExtension)
        dismissApkInspector()
        runCancellableOperation(
            onSuccessMessage = { count -> "已解壓縮 $count 個項目至「${targetDir.absolutePath}」" },
            action = { onProgress ->
                withContext(Dispatchers.IO) {
                    ArchiveEngine.extractAll(inspection.sourceFile, targetDir) { name, done ->
                        onProgress(OperationProgress(OperationType.ARCHIVE_EXTRACT, name, done, inspection.internalEntries.size))
                    }
                }
            }
        )
    }

    fun enqueueBatchApkInstall(items: List<FileItem>, privilegedMode: PrivilegeMode = PrivilegeMode.NORMAL) {
        val apks = items.filter { !it.isDirectory && FileClassifier.isApkOrSplitContainer(it.name) }
        if (apks.isEmpty()) {
            showMessage("所選項目中沒有 APK／APKS／XAPK／APKM 檔案")
            return
        }
        exitSelectionMode()
        batchInstallJob?.cancel()
        _uiState.update {
            it.copy(
                batchInstallQueue = apks.map { f ->
                    BatchApkInstallItem(File(f.uri), f.name)
                },
                batchInstallDialogOpen = true,
                isBatchInstalling = true
            )
        }
        batchInstallJob = viewModelScope.launch {
            apks.forEachIndexed { idx, fileItem ->
                _uiState.update { state ->
                    val q = state.batchInstallQueue.toMutableList()
                    q[idx] = q[idx].copy(status = BatchInstallStatus.INSTALLING)
                    state.copy(batchInstallQueue = q)
                }
                val localFile = fileRepository.materializeToLocalFile(fileItem, "batch_apk").getOrNull()
                if (localFile == null) {
                    updateBatchStatus(idx, BatchInstallStatus.FAILED, "無法讀取檔案")
                    return@forEachIndexed
                }
                val outcome = if (privilegedMode != PrivilegeMode.NORMAL) {
                    apkInstaller.installViaPrivilegedShell(localFile, privilegedMode)
                } else {
                    apkInstaller.installViaSystemSession(localFile)
                }
                when (outcome) {
                    is ApkInstallOutcome.Success -> updateBatchStatus(idx, BatchInstallStatus.SUCCESS, outcome.message)
                    is ApkInstallOutcome.Cancelled -> updateBatchStatus(idx, BatchInstallStatus.CANCELLED, "使用者已取消")
                    is ApkInstallOutcome.Failure -> updateBatchStatus(idx, BatchInstallStatus.FAILED, outcome.reasonZh)
                    ApkInstallOutcome.PendingUserAction -> updateBatchStatus(idx, BatchInstallStatus.PENDING, "等待系統確認")
                }
            }
            _uiState.update { it.copy(isBatchInstalling = false) }
        }
    }

    private fun updateBatchStatus(index: Int, status: BatchInstallStatus, message: String) {
        _uiState.update { state ->
            val q = state.batchInstallQueue.toMutableList()
            if (index in q.indices) q[index] = q[index].copy(status = status, message = message)
            state.copy(batchInstallQueue = q)
        }
    }

    fun dismissBatchInstallDialog() {
        batchInstallJob?.cancel()
        _uiState.update { it.copy(batchInstallDialogOpen = false, isBatchInstalling = false) }
    }

    // Selection & clipboard & conflict resolution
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
            state.copy(isSelectionMode = true, selectedIds = state.selectedIds + itemId)
        }
    }

    fun toggleSelection(itemId: String) {
        _uiState.update { state ->
            val updated = if (itemId in state.selectedIds) state.selectedIds - itemId else state.selectedIds + itemId
            state.copy(selectedIds = updated, isSelectionMode = updated.isNotEmpty())
        }
    }

    fun selectAllVisible() {
        _uiState.update { state ->
            val visibleIds = when (state.activeTab) {
                AppTab.BROWSE -> (if (state.searchFilter.isRecursive) state.searchFilter.results else state.displayedItems).map { it.id }
                AppTab.CATEGORY -> state.displayedCategoryItems.map { it.id }
                AppTab.TRASH -> state.trashEntries.map { it.id }
                AppTab.OVERVIEW, AppTab.TOOLS -> emptyList()
            }
            state.copy(isSelectionMode = visibleIds.isNotEmpty(), selectedIds = visibleIds.toSet())
        }
    }

    fun exitSelectionMode() {
        _uiState.update { it.copy(isSelectionMode = false, selectedIds = emptySet()) }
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
        val state = _uiState.value
        val clipboard = state.clipboard ?: return
        val destSeg = state.currentSegment ?: return
        if (destSeg.source == StorageSource.MEDIA_STORE) {
            showMessage("請切換至「瀏覽」中的資料夾後貼上")
            return
        }
        enqueueFileTransfer(
            clipboard.items,
            destSeg.copy(label = state.breadcrumbs.joinToString(" / ") { it.label }),
            clipboard.isCut,
            clipboard
        )
    }

    internal fun enqueueFileTransfer(
        items: List<FileItem>,
        destination: PathSegment,
        isMove: Boolean,
        clipboard: ClipboardState? = null
    ) {
        if (items.isEmpty()) return
        val transfer = FileTransfer(nextTransferId++, items.toList(), destination, isMove)
        _uiState.update { state ->
            state.copy(
                fileTransfers = state.fileTransfers + transfer,
                clipboard = if (state.clipboard === clipboard) null else state.clipboard,
                snackbarMessage = "已加入檔案操作佇列"
            )
        }
        startNextFileTransfer()
    }

    fun cancelFileTransfer(id: Long) {
        val transfer = _uiState.value.fileTransfers.firstOrNull { it.id == id } ?: return
        when (transfer.status) {
            FileTransferStatus.QUEUED -> updateFileTransfer(id) { it.copy(status = FileTransferStatus.CANCELLED) }
            FileTransferStatus.RUNNING -> {
                updateFileTransfer(id) { it.copy(status = FileTransferStatus.CANCELLING) }
                transferWorker?.cancel()
            }
            else -> Unit
        }
    }

    fun retryFileTransfer(id: Long) {
        val transfer = _uiState.value.fileTransfers.firstOrNull { it.id == id && it.canRetry } ?: return
        val retry = FileTransfer(
            id = nextTransferId++,
            items = transfer.items.drop(transfer.handledItems),
            destination = transfer.destination,
            isMove = transfer.isMove
        )
        _uiState.update { state ->
            state.copy(fileTransfers = state.fileTransfers.filterNot { it.id == id } + retry)
        }
        startNextFileTransfer()
    }

    fun clearFileTransferHistory() {
        _uiState.update { state ->
            state.copy(fileTransfers = state.fileTransfers.filter {
                it.status == FileTransferStatus.QUEUED || it.status == FileTransferStatus.RUNNING ||
                    it.status == FileTransferStatus.CANCELLING
            })
        }
    }

    private fun updateFileTransfer(id: Long, update: (FileTransfer) -> FileTransfer) {
        _uiState.update { state ->
            state.copy(fileTransfers = state.fileTransfers.map { if (it.id == id) update(it) else it })
        }
    }

    private fun startNextFileTransfer() {
        if (!viewModelScope.isActive || transferWorker != null || activeOperationJob != null) return
        val transfer = _uiState.value.fileTransfers.firstOrNull { it.status == FileTransferStatus.QUEUED } ?: return
        val destination = transfer.destination
        val id = transfer.id
        transferWorker = viewModelScope.launch(start = CoroutineStart.LAZY) {
            updateFileTransfer(id) { it.copy(status = FileTransferStatus.RUNNING) }
            try {
                val count = fileRepository.copyOrMoveItemsWithConflictPolicy(
                    items = transfer.items,
                    destParentUri = destination.uri,
                    destSource = destination.source,
                    isMove = transfer.isMove,
                    onProgress = { progress -> updateFileTransfer(id) { it.copy(progress = progress) } },
                    onItemHandled = {
                        updateFileTransfer(id) { it.copy(handledItems = it.handledItems + 1) }
                    },
                    onConflict = { itemName ->
                        val deferred = CompletableDeferred<ConflictDecision>()
                        conflictDeferred = deferred
                        _uiState.update {
                            it.copy(conflictPrompt = ConflictPromptState(
                                itemName, fileRepository.canOverwriteOnPaste(transfer.items, destination.source)
                            ))
                        }
                        try {
                            deferred.await()
                        } finally {
                            conflictDeferred = null
                            _uiState.update { it.copy(conflictPrompt = null) }
                        }
                    }
                ).getOrThrow()
                updateFileTransfer(id) {
                    it.copy(status = FileTransferStatus.COMPLETED, successfulItems = count, progress = null)
                }
            } catch (_: CancellationException) {
                updateFileTransfer(id) { it.copy(status = FileTransferStatus.CANCELLED, progress = null) }
            } catch (error: Exception) {
                updateFileTransfer(id) {
                    it.copy(status = FileTransferStatus.FAILED, error = error.message ?: "檔案操作失敗", progress = null)
                }
            } finally {
                transferWorker = null
                reloadCurrentDirectory()
                val trail = _uiState.value.secondaryPane.breadcrumbs
                trail.lastOrNull()?.let {
                    loadSecondaryDirectory(it.uri, it.source, trail.joinToString("/") { segment -> segment.label }, trail)
                }
                if (_uiState.value.fileTransfers.none { it.status == FileTransferStatus.QUEUED }) {
                    refreshCategoriesAndStorage()
                }
                startNextFileTransfer()
            }
        }
        transferWorker?.start()
    }

    fun resolveConflict(action: ConflictAction, applyToAll: Boolean) {
        conflictDeferred?.complete(ConflictDecision(action, applyToAll))
    }

    // Create folder / file, rename, batch rename, details, hashes, chmod/chown
    fun openNewFolderDialog() {
        _uiState.update { it.copy(newFolderDialogOpen = true, createItemMode = CreateItemMode.FOLDER) }
    }

    fun openNewFileDialog() {
        _uiState.update { it.copy(newFolderDialogOpen = true, createItemMode = CreateItemMode.FILE) }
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
                .onFailure { err -> showMessage(err.message ?: "建立資料夾失敗") }
        }
    }

    fun createFile(name: String) {
        val seg = _uiState.value.currentSegment ?: return
        dismissNewFolderDialog()
        viewModelScope.launch {
            fileRepository.createFile(seg.uri, seg.source, name)
                .onSuccess {
                    showMessage("已建立檔案「${name.trim()}」")
                    reloadCurrentDirectory()
                }
                .onFailure { err -> showMessage(err.message ?: "建立檔案失敗") }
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
                .onFailure { err -> showMessage(err.message ?: "重新命名失敗") }
        }
    }

    fun requestBatchRename(items: List<FileItem>) {
        if (items.size < 2) {
            items.firstOrNull()?.let { requestRename(it) }
            return
        }
        _uiState.update { it.copy(batchRenameTargets = items) }
    }

    fun dismissBatchRenameDialog() {
        _uiState.update { it.copy(batchRenameTargets = emptyList()) }
    }

    fun executeBatchRename(items: List<FileItem>, rule: BatchRenameRule) {
        dismissBatchRenameDialog()
        exitSelectionMode()
        val previews = BatchRenamer.preview(items.map { it.name }, rule)
        if (previews.any { it.isInvalid || it.isDuplicate }) {
            showMessage("批次重新命名包含無效或重複名稱，已取消")
            return
        }
        runCancellableOperation(
            onSuccessMessage = { count -> "已批次重新命名 $count 個項目" },
            action = { onProgress ->
                var done = 0
                items.forEachIndexed { idx, item ->
                    val newName = previews[idx].newName
                    if (newName != item.name) {
                        onProgress(OperationProgress(OperationType.BATCH_RENAME, item.name, done, items.size))
                        fileRepository.renameItem(item, newName).getOrThrow()
                        done++
                    }
                }
                done
            }
        )
    }

    fun openDetailsDialog(item: FileItem) {
        hashJob?.cancel()
        _uiState.update { it.copy(detailsTarget = item, detailsHashes = null, isComputingHashes = false) }
    }

    fun computeDetailsHashes(item: FileItem) {
        hashJob?.cancel()
        _uiState.update { it.copy(isComputingHashes = true) }
        hashJob = viewModelScope.launch {
            val hashes = runCatching {
                val local = fileRepository.materializeToLocalFile(item, "hash_tmp").getOrThrow()
                withContext(Dispatchers.IO) { HashUtils.computeFileHashes(local) }
            }.getOrNull()
            _uiState.update {
                it.copy(
                    isComputingHashes = false,
                    detailsHashes = hashes,
                    snackbarMessage = if (hashes == null) "無法計算檔案雜湊值" else null
                )
            }
        }
    }

    fun chmodItem(item: FileItem, perms: String) {
        val mode = if (item.source == StorageSource.ROOT) PrivilegeMode.ROOT else PrivilegeMode.SHIZUKU
        viewModelScope.launch {
            privilegedFileSystem.chmod(item.uri, perms, mode)
                .onSuccess {
                    showMessage("已修改權限為 $perms")
                    reloadCurrentDirectory()
                }
                .onFailure { showMessage("chmod 失敗：${it.message}") }
        }
    }

    fun chownItem(item: FileItem, ownerSpec: String) {
        val mode = if (item.source == StorageSource.ROOT) PrivilegeMode.ROOT else PrivilegeMode.SHIZUKU
        viewModelScope.launch {
            privilegedFileSystem.chown(item.uri, ownerSpec, mode)
                .onSuccess {
                    showMessage("已修改擁有者為 $ownerSpec")
                    reloadCurrentDirectory()
                }
                .onFailure { showMessage("chown 失敗：${it.message}") }
        }
    }

    fun dismissDetailsDialog() {
        hashJob?.cancel()
        _uiState.update { it.copy(detailsTarget = null, detailsHashes = null, isComputingHashes = false) }
    }

    fun openSettingsDialog() {
        refreshPrivilegedStatuses()
        _uiState.update { it.copy(settingsDialogOpen = true) }
    }

    fun dismissSettingsDialog() {
        _uiState.update { it.copy(settingsDialogOpen = false) }
    }

    // Installed Apps Manager
    fun loadInstalledApps(includeSystem: Boolean) {
        _uiState.update {
            it.copy(
                installedAppsState = it.installedAppsState.copy(
                    includeSystem = includeSystem,
                    isLoading = true,
                    errorMessage = null,
                    hasUsageAccess = runCatching { installedAppManager.hasUsageStatsAccess() }.getOrDefault(false)
                )
            )
        }
        viewModelScope.launch {
            runCatching { installedAppManager.loadInstalledApps(includeSystem) }
                .onSuccess { list ->
                    _uiState.update {
                        it.copy(
                            installedAppsState = it.installedAppsState.copy(
                                apps = list,
                                isLoading = false,
                                hasUsageAccess = runCatching { installedAppManager.hasUsageStatsAccess() }.getOrDefault(false)
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            installedAppsState = it.installedAppsState.copy(
                                isLoading = false,
                                errorMessage = err.message ?: "讀取已安裝 App 失敗"
                            )
                        )
                    }
                }
        }
    }

    fun updateAppSearchQuery(query: String) {
        _uiState.update { it.copy(installedAppsState = it.installedAppsState.copy(searchQuery = query)) }
    }

    fun setAppSortField(field: AppSortField) {
        _uiState.update { it.copy(installedAppsState = it.installedAppsState.copy(sortField = field)) }
    }

    fun selectInstalledApp(app: InstalledAppInfo?) {
        _uiState.update { it.copy(installedAppsState = it.installedAppsState.copy(selectedApp = app)) }
    }

    fun buildUsageAccessIntent(): Intent = installedAppManager.buildUsageAccessIntent()

    fun extractInstalledAppApk(app: InstalledAppInfo) {
        val destDir = fileRepository.resolveFallbackOutputDir("APK備份")
        runCancellableOperation(
            onSuccessMessage = { "已備份 ${app.label} 至 ${destDir.absolutePath}" },
            action = { onProgress ->
                onProgress(OperationProgress(OperationType.APK_EXTRACT, app.label, 0, 1))
                installedAppManager.extractApk(app, destDir).getOrThrow()
                onProgress(OperationProgress(OperationType.APK_EXTRACT, app.label, 1, 1))
                1
            }
        )
    }

    fun buildUninstallIntent(packageName: String): Intent = installedAppManager.buildUninstallIntent(packageName)

    fun buildAppInfoIntent(packageName: String): Intent = installedAppManager.buildAppInfoIntent(packageName)

    fun setInstalledAppEnabled(app: InstalledAppInfo, enabled: Boolean) {
        val mode = _uiState.value.activePrivilegeMode
        viewModelScope.launch {
            installedAppManager.setAppEnabled(app.packageName, enabled, mode)
                .onSuccess {
                    showMessage(it)
                    loadInstalledApps(_uiState.value.installedAppsState.includeSystem)
                }
                .onFailure { showMessage(it.message ?: "操作失敗") }
        }
    }

    fun forceStopApp(app: InstalledAppInfo) {
        val mode = _uiState.value.activePrivilegeMode
        viewModelScope.launch {
            installedAppManager.forceStop(app.packageName, mode)
                .onSuccess { showMessage(it) }
                .onFailure { showMessage(it.message ?: "強制停止失敗") }
        }
    }

    fun clearAppCache(app: InstalledAppInfo) {
        val mode = _uiState.value.activePrivilegeMode
        viewModelScope.launch {
            installedAppManager.clearCache(app.packageName, mode)
                .onSuccess { showMessage(it) }
                .onFailure { showMessage(it.message ?: "清除快取失敗") }
        }
    }

    fun clearAppData(app: InstalledAppInfo) {
        val mode = _uiState.value.activePrivilegeMode
        viewModelScope.launch {
            installedAppManager.clearData(app.packageName, mode)
                .onSuccess { showMessage(it) }
                .onFailure { showMessage(it.message ?: "清除資料失敗") }
        }
    }

    // Storage Analyzer
    fun setLargeFileThresholdMb(mb: Int) {
        _uiState.update { it.copy(analyzerState = it.analyzerState.copy(largeFileThresholdMb = mb.coerceIn(1, 2048))) }
    }

    fun startStorageAnalysis() {
        val rootPath = _uiState.value.volumeRoots.firstOrNull()?.uri ?: "/storage/emulated/0"
        val thresholdBytes = _uiState.value.analyzerState.largeFileThresholdMb * 1024L * 1024L
        analyzerJob?.cancel()
        _uiState.update {
            it.copy(analyzerState = it.analyzerState.copy(isScanning = true, scannedFiles = 0, currentPath = rootPath, errorMessage = null))
        }
        analyzerJob = viewModelScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    StorageAnalyzer.analyze(
                        rootDir = File(rootPath),
                        largeFileThresholdBytes = thresholdBytes,
                        onProgress = { count, path ->
                            _uiState.update {
                                it.copy(analyzerState = it.analyzerState.copy(scannedFiles = count, currentPath = path))
                            }
                        }
                    )
                }
                _uiState.update {
                    it.copy(analyzerState = it.analyzerState.copy(isScanning = false, report = report))
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(analyzerState = it.analyzerState.copy(isScanning = false)) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(analyzerState = it.analyzerState.copy(isScanning = false, errorMessage = e.message ?: "分析失敗"))
                }
            }
        }
    }

    fun cancelStorageAnalysis() {
        analyzerJob?.cancel()
        _uiState.update { it.copy(analyzerState = it.analyzerState.copy(isScanning = false)) }
    }

    fun deleteDuplicateFiles(files: List<File>) {
        if (files.isEmpty()) return
        val items = files.map { f ->
            val mime = FileClassifier.mimeTypeFor(f.name)
            FileItem(
                id = "local:${f.absolutePath}",
                name = f.name,
                uri = f.absolutePath,
                parentUri = f.parent.orEmpty(),
                displayPath = f.absolutePath,
                isDirectory = false,
                sizeBytes = f.length(),
                lastModifiedMillis = f.lastModified(),
                mimeType = mime,
                category = FileClassifier.classify(f.name, mime, false),
                source = StorageSource.LOCAL_FILE
            )
        }
        requestMoveToTrash(items)
    }

    // LAN File Server
    fun startLanServer(config: LanServerConfig) {
        LanServerService.start(getApplication(), config)
    }

    fun stopLanServer() {
        LanServerService.stop(getApplication())
    }

    // Encrypted Vault
    private fun biometricAvailability(): Pair<Boolean, String?> {
        val result = runCatching {
            BiometricManager.from(getApplication()).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
        }.getOrDefault(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE)
        return when (result) {
            BiometricManager.BIOMETRIC_SUCCESS -> true to null
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                false to "此裝置沒有生物辨識硬體，僅能使用 PIN 碼解鎖。"
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                false to "此裝置尚未註冊指紋／臉部，僅能使用 PIN 碼解鎖。"
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                false to "生物辨識硬體目前無法使用，請改用 PIN 碼解鎖。"
            else -> false to "此裝置目前無法使用生物辨識，請改用 PIN 碼解鎖。"
        }
    }

    fun refreshVaultMeta() {
        val init = runCatching { vaultRepository.isInitialized() }.getOrDefault(false)
        val (bioAvailable, bioReason) = biometricAvailability()
        val bio = if (init && bioAvailable) {
            runCatching { vaultRepository.isBiometricEnabled() }.getOrDefault(false)
        } else {
            false
        }
        val entries = if (_uiState.value.vaultState.isUnlocked) {
            runCatching { vaultRepository.listEntries() }.getOrDefault(emptyList())
        } else emptyList()
        _uiState.update {
            it.copy(
                vaultState = it.vaultState.copy(
                    isInitialized = init,
                    biometricEnabled = bio,
                    biometricAvailable = bioAvailable,
                    biometricUnavailableReason = bioReason,
                    entries = entries
                )
            )
        }
    }

    fun setupVaultPin(pin: String, enableBiometric: Boolean) {
        val (bioAvailable, bioReason) = biometricAvailability()
        val effectiveBiometric = enableBiometric && bioAvailable
        viewModelScope.launch {
            withContext(Dispatchers.IO) { vaultRepository.setupPin(pin, effectiveBiometric) }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            vaultState = VaultUiState(
                                isInitialized = true,
                                isUnlocked = true,
                                biometricEnabled = effectiveBiometric,
                                biometricAvailable = bioAvailable,
                                biometricUnavailableReason = bioReason,
                                entries = emptyList()
                            ),
                            snackbarMessage = "加密保險箱已建立（請牢記 PIN，遺失無法復原）"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(vaultState = it.vaultState.copy(errorMessage = err.message)) }
                }
        }
    }

    fun unlockVaultWithPin(pin: String) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { vaultRepository.verifyPin(pin) }
            if (ok) {
                unlockVaultInternal()
            } else {
                _uiState.update { it.copy(vaultState = it.vaultState.copy(errorMessage = "PIN 碼錯誤，請重試")) }
            }
        }
    }

    fun unlockVaultWithBiometricSuccess() {
        unlockVaultInternal()
    }

    private fun unlockVaultInternal() {
        val entries = runCatching { vaultRepository.listEntries() }.getOrDefault(emptyList())
        val (bioAvailable, bioReason) = biometricAvailability()
        val bio = bioAvailable && runCatching { vaultRepository.isBiometricEnabled() }.getOrDefault(false)
        _uiState.update {
            it.copy(
                vaultState = it.vaultState.copy(
                    isInitialized = true,
                    isUnlocked = true,
                    biometricEnabled = bio,
                    biometricAvailable = bioAvailable,
                    biometricUnavailableReason = bioReason,
                    entries = entries,
                    errorMessage = null
                )
            )
        }
    }

    fun lockVault() {
        vaultRepository.purgeTempPreviewFiles()
        _uiState.update {
            it.copy(
                vaultState = it.vaultState.copy(isUnlocked = false, entries = emptyList(), errorMessage = null)
            )
        }
    }

    fun setVaultBiometricEnabled(enabled: Boolean) {
        val (bioAvailable, bioReason) = biometricAvailability()
        val effective = enabled && bioAvailable
        viewModelScope.launch {
            withContext(Dispatchers.IO) { vaultRepository.setBiometricEnabled(effective) }
            _uiState.update {
                it.copy(
                    vaultState = it.vaultState.copy(
                        biometricEnabled = effective,
                        biometricAvailable = bioAvailable,
                        biometricUnavailableReason = bioReason
                    )
                )
            }
        }
    }

    fun importFilesToVault(items: List<FileItem>, deleteOriginal: Boolean) {
        if (items.isEmpty()) return
        if (!_uiState.value.vaultState.isInitialized) {
            showMessage("請先前往「工具 → 加密保險箱」建立 PIN 碼後再移入檔案")
            return
        }
        exitSelectionMode()
        runCancellableOperation(
            onSuccessMessage = { count -> "已加密移入 $count 個檔案至保險箱" },
            action = { onProgress ->
                var done = 0
                for (item in items.filter { !it.isDirectory }) {
                    onProgress(OperationProgress(OperationType.VAULT_IMPORT, item.name, done, items.size))
                    val local = fileRepository.materializeToLocalFile(item, "vault_import_tmp").getOrThrow()
                    withContext(Dispatchers.IO) {
                        vaultRepository.importFile(local, deleteOriginal && item.source == StorageSource.LOCAL_FILE).getOrThrow()
                    }
                    done++
                }
                refreshVaultMeta()
                done
            }
        )
    }

    fun exportVaultEntry(entry: VaultEntry, removeFromVault: Boolean) {
        val destDir = fileRepository.resolveFallbackOutputDir("保險箱匯出")
        viewModelScope.launch {
            withContext(Dispatchers.IO) { vaultRepository.exportEntry(entry, destDir, removeFromVault) }
                .onSuccess { out ->
                    refreshVaultMeta()
                    showMessage("已解密匯出至「${out.absolutePath}」")
                }
                .onFailure { err -> showMessage("匯出失敗：${err.message}") }
        }
    }

    fun previewVaultEntry(entry: VaultEntry) {
        viewModelScope.launch {
            val tempFile = withContext(Dispatchers.IO) { vaultRepository.decryptForPreview(entry) }
                .getOrElse { err ->
                    showMessage("解密預覽失敗：${err.message}")
                    return@launch
                }
            val item = FileItem(
                id = "vault:${entry.id}",
                name = entry.originalName,
                uri = tempFile.absolutePath,
                parentUri = tempFile.parent.orEmpty(),
                displayPath = "保險箱/${entry.originalName}",
                isDirectory = false,
                sizeBytes = tempFile.length(),
                lastModifiedMillis = entry.addedAtMillis,
                mimeType = entry.mimeType,
                category = FileClassifier.classify(entry.originalName, entry.mimeType, false),
                source = StorageSource.LOCAL_FILE
            )
            openFile(item)
        }
    }

    fun deleteVaultEntry(entry: VaultEntry) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { vaultRepository.deleteEntry(entry) }
            refreshVaultMeta()
            showMessage("已從保險箱移除「${entry.originalName}」")
        }
    }

    // Built-in Terminal
    fun initTerminalInCurrentFolder() {
        val cwd = _uiState.value.currentSegment?.takeIf {
            it.source == StorageSource.LOCAL_FILE || it.source == StorageSource.SHIZUKU || it.source == StorageSource.ROOT
        }?.uri ?: "/storage/emulated/0"
        val mode = _uiState.value.activePrivilegeMode
        _uiState.update { state ->
            val lines = when {
                state.terminalState.lines.isEmpty() ->
                    listOf(TerminalLine("AetherFiles 內建終端機（身分：${mode.badgeZh}，目錄：$cwd）"))
                state.terminalState.cwd != cwd ->
                    (state.terminalState.lines + TerminalLine("目前目錄：$cwd（身分：${mode.badgeZh}）")).takeLast(400)
                else -> state.terminalState.lines
            }
            state.copy(terminalState = state.terminalState.copy(cwd = cwd, mode = mode, lines = lines))
        }
    }

    fun setTerminalMode(mode: PrivilegeMode) {
        if (mode == PrivilegeMode.SHIZUKU && _uiState.value.shizukuStatus != ShizukuStatus.AUTHORIZED) {
            showMessage("Shizuku 尚未授權")
            return
        }
        if (mode == PrivilegeMode.ROOT && _uiState.value.rootStatus != RootStatus.AUTHORIZED) {
            showMessage("Root 尚未授權")
            return
        }
        _uiState.update {
            it.copy(
                terminalState = it.terminalState.copy(
                    mode = mode,
                    lines = it.terminalState.lines + TerminalLine("已切換終端機身分為：${mode.badgeZh}")
                )
            )
        }
    }

    fun submitTerminalCommand(rawCommand: String, confirmedDangerous: Boolean = false) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return
        if (!confirmedDangerous) {
            val match = DangerousCommandDetector.analyze(cmd)
            if (match.isDangerous) {
                _uiState.update {
                    it.copy(
                        terminalState = it.terminalState.copy(
                            pendingDangerousCommand = cmd,
                            pendingDangerousReason = match.reason
                        )
                    )
                }
                return
            }
        }
        _uiState.update {
            it.copy(
                terminalState = it.terminalState.copy(
                    pendingDangerousCommand = null,
                    pendingDangerousReason = null,
                    isRunning = true,
                    history = (listOf(cmd) + it.terminalState.history.filterNot { h -> h == cmd }).take(50),
                    lines = (it.terminalState.lines + TerminalLine("${it.terminalState.cwd} $ $cmd", isCommand = true)).takeLast(400)
                )
            )
        }

        val currentCwd = _uiState.value.terminalState.cwd
        val currentMode = _uiState.value.terminalState.mode

        if (cmd == "cd" || cmd.startsWith("cd ")) {
            val target = cmd.removePrefix("cd").trim().removeSurrounding("\"").removeSurrounding("'")
            val rawNext = when {
                target.isEmpty() || target == "~" -> "/storage/emulated/0"
                target.startsWith("/") -> target
                else -> "$currentCwd/$target"
            }
            // 正規化 . 與 ..，標題與提示符才會跟實際目錄一致
            val segments = mutableListOf<String>()
            for (part in rawNext.split("/")) {
                when (part) {
                    "", "." -> Unit
                    ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                    else -> segments.add(part)
                }
            }
            val nextDir = "/" + segments.joinToString("/")
            _uiState.update {
                it.copy(
                    terminalState = it.terminalState.copy(
                        cwd = nextDir,
                        isRunning = false
                    )
                )
            }
            return
        }

        terminalJob?.cancel()
        terminalJob = viewModelScope.launch {
            val res = shellManager.exec(cmd, currentCwd, currentMode)
            val newLines = mutableListOf<TerminalLine>()
            if (res.stdout.isNotBlank()) newLines.add(TerminalLine(res.stdout.trimEnd()))
            if (res.stderr.isNotBlank()) newLines.add(TerminalLine(res.stderr.trimEnd(), isError = true))
            if (res.stdout.isBlank() && res.stderr.isBlank() && !res.isSuccess) {
                newLines.add(TerminalLine("Exit code: ${res.exitCode}", isError = true))
            }
            _uiState.update {
                it.copy(
                    terminalState = it.terminalState.copy(
                        isRunning = false,
                        lines = (it.terminalState.lines + newLines).takeLast(400)
                    )
                )
            }
        }
    }

    fun dismissDangerousCommandDialog() {
        _uiState.update {
            it.copy(terminalState = it.terminalState.copy(pendingDangerousCommand = null, pendingDangerousReason = null))
        }
    }

    fun interruptTerminalCommand() {
        shellManager.interruptCurrentCommand()
        terminalJob?.cancel()
        _uiState.update {
            it.copy(
                terminalState = it.terminalState.copy(
                    isRunning = false,
                    lines = it.terminalState.lines + TerminalLine("^C（已中斷執行）", isError = true)
                )
            )
        }
    }

    fun clearTerminalOutput() {
        _uiState.update { it.copy(terminalState = it.terminalState.copy(lines = emptyList())) }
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
                    _uiState.update { it.copy(updateState = it.updateState.copy(isChecking = false)) }
                }
            }
        }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        _uiState.update { it.copy(autoCheckUpdates = enabled) }
        viewModelScope.launch { runCatching { preferencesRepository.setAutoCheckUpdates(enabled) } }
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
                it.copy(updateState = it.updateState.copy(showUpdateDialog = true, installErrorMessage = null))
            }
        }
    }

    fun dismissUpdateDialog() {
        val progress = _uiState.value.updateState.downloadProgress
        if (progress is UpdateDownloadProgress.Downloading || progress is UpdateDownloadProgress.Verifying) return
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
        _uiState.update { it.copy(updateState = it.updateState.copy(bannerDismissed = true)) }
    }

    fun startUpdateDownloadAndInstall() {
        val release = _uiState.value.updateState.availableRelease ?: return
        val progress = _uiState.value.updateState.downloadProgress
        if (progress is UpdateDownloadProgress.Downloading || progress is UpdateDownloadProgress.Verifying) return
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
                        _uiState.update { it.copy(updateState = it.updateState.copy(downloadProgress = p)) }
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
                    it.copy(updateState = it.updateState.copy(downloadProgress = null, installErrorMessage = null))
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
            it.copy(updateState = it.updateState.copy(downloadProgress = null, installErrorMessage = null))
        }
    }

    fun installVerifiedApk() {
        val apkPath = _uiState.value.updateState.verifiedApkPath ?: return
        if (!appUpdater.canRequestPackageInstalls()) {
            _uiState.update {
                it.copy(updateState = it.updateState.copy(needsInstallPermission = true, installErrorMessage = null))
            }
            return
        }
        val launchRes = appUpdater.launchInstaller(apkPath)
        if (launchRes.success) {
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
                it.copy(updateState = it.updateState.copy(needsInstallPermission = false, installErrorMessage = launchRes.errorMessage))
            }
        }
    }

    fun openInstallPermissionSettings() {
        _uiState.update { it.copy(updateState = it.updateState.copy(awaitingInstallPermission = true)) }
        val res = appUpdater.openUnknownSourcesSettings()
        if (!res.success) {
            _uiState.update {
                it.copy(updateState = it.updateState.copy(awaitingInstallPermission = false, installErrorMessage = res.errorMessage))
            }
        }
    }

    // Delete (Recycle Bin for normal/SAF; extra double-confirm for Shizuku/Root)
    fun requestMoveToTrash(items: List<FileItem>) {
        if (items.isEmpty()) return
        val hasPrivileged = items.any { it.source == StorageSource.SHIZUKU || it.source == StorageSource.ROOT }
        if (hasPrivileged) {
            _uiState.update { it.copy(systemDeleteConfirmItems = items) }
        } else {
            _uiState.update { it.copy(deleteConfirmItems = items) }
        }
    }

    fun dismissDeleteConfirmDialog() {
        _uiState.update { it.copy(deleteConfirmItems = emptyList()) }
    }

    fun dismissSystemDeleteConfirmDialog() {
        _uiState.update { it.copy(systemDeleteConfirmItems = emptyList()) }
    }

    fun confirmSystemDelete() {
        val targets = _uiState.value.systemDeleteConfirmItems
        if (targets.isEmpty()) return
        dismissSystemDeleteConfirmDialog()
        exitSelectionMode()
        runCancellableOperation(
            onSuccessMessage = { count -> "已刪除 $count 個特權目錄項目" },
            action = { onProgress ->
                fileRepository.deletePrivilegedItems(targets, onProgress).getOrThrow()
            }
        )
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
        runCancellableOperation(
            onSuccessMessage = { count -> "已永久刪除 $count 個項目" },
            action = {
                withContext(Dispatchers.IO) {
                    entries.count { fileRepository.trashRepository.removeEntry(it.id) }
                }
            }
        )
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
        runCancellableOperation(
            onSuccessMessage = { count -> "已從回收區永久刪除 $count 個項目" },
            action = { withContext(Dispatchers.IO) { fileRepository.trashRepository.emptyTrash() } }
        )
    }

    fun cancelCurrentOperation() {
        activeOperationJob?.cancel()
    }

    fun refreshAll() {
        refreshPrivilegedStatuses()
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

    private fun resolveActionDestination(): Pair<String, StorageSource>? {
        val state = _uiState.value
        val currentSeg = state.currentSegment
        if (state.activeTab == AppTab.BROWSE && currentSeg != null) {
            return currentSeg.uri to currentSeg.source
        }
        val fallbackRoot = state.activeRoot ?: state.allAvailableRoots.firstOrNull()
        return fallbackRoot?.let { it.uri to it.source }
    }

    private fun resolveLocalActionFolder(): File {
        val seg = _uiState.value.currentSegment
        if (seg != null && seg.source == StorageSource.LOCAL_FILE) {
            val dir = File(seg.uri)
            if (dir.exists() && dir.canWrite()) return dir
        }
        return fileRepository.resolveFallbackOutputDir("已解壓縮")
    }

    private fun appendStartupWarning(message: String) {
        _uiState.update { state ->
            val current = state.startupWarningMessage
            val updated = when {
                current.isNullOrBlank() -> message
                current.contains(message) -> current
                else -> "$current；$message"
            }
            state.copy(startupWarningMessage = updated, snackbarMessage = state.snackbarMessage ?: message)
        }
    }

    private fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    private fun runCancellableOperation(
        onSuccessMessage: (Int) -> String,
        action: suspend (onProgress: (OperationProgress) -> Unit) -> Int
    ) {
        if (activeOperationJob != null || transferWorker != null) {
            showMessage("請等待目前的檔案操作完成")
            return
        }
        activeOperationJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val resultCount = action { progress ->
                    _uiState.update { it.copy(operationProgress = progress) }
                }
                _uiState.update {
                    it.copy(operationProgress = null, snackbarMessage = onSuccessMessage(resultCount))
                }
                reloadCurrentDirectory()
                refreshTrash()
                refreshCategoriesAndStorage()
            } catch (_: CancellationException) {
                _uiState.update { it.copy(operationProgress = null, snackbarMessage = "操作已取消") }
                reloadCurrentDirectory()
                refreshTrash()
            } catch (err: Throwable) {
                _uiState.update { it.copy(operationProgress = null, snackbarMessage = err.message ?: "操作發生錯誤") }
                reloadCurrentDirectory()
                refreshTrash()
            } finally {
                activeOperationJob = null
                startNextFileTransfer()
            }
        }
        activeOperationJob?.start()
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
                    isCurrentDirectoryUnreadable = false,
                    currentDirectoryError = null
                )
            }
            val result = runCatching {
                fileRepository.listDirectoryDetailed(uri, source, displayPath, _uiState.value.showHiddenFiles)
            }
            val err = result.exceptionOrNull()
            if (err is CancellationException) throw err
            val detailed = result.getOrElse {
                appendStartupWarning("無法載入資料夾「$displayPath」，已顯示空白清單")
                DirectoryListResult(items = emptyList(), isUnreadable = true, errorMessage = it.message)
            }
            _uiState.update { state ->
                state.copy(
                    isLoadingBrowse = false,
                    currentItems = detailed.items,
                    currentDirectoryRestriction = detailed.restriction,
                    isCurrentDirectoryUnreadable = detailed.isUnreadable,
                    currentDirectoryError = detailed.errorMessage,
                    displayedItems = computeDisplayedItems(
                        detailed.items,
                        state.searchQuery,
                        state.sortConfig,
                        state.showHiddenFiles
                    )
                )
            }
            computeFolderSizesAsync(detailed.items)
        }
    }

    /** 資料夾大小：背景非同步計算＋快取，不卡 UI；超大資料夾設走訪上限。 */
    private fun computeFolderSizesAsync(items: List<FileItem>) {
        val dirs = items.filter { it.isDirectory && it.source == StorageSource.LOCAL_FILE }
        if (dirs.isEmpty()) return
        folderSizeJob?.cancel()
        folderSizeJob = viewModelScope.launch {
            val sizes = withContext(Dispatchers.IO) {
                val result = mutableMapOf<String, Long>()
                for (dir in dirs) {
                    var total = 0L
                    var visited = 0
                    val stack = ArrayDeque<File>()
                    stack.addLast(File(dir.uri))
                    while (stack.isNotEmpty() && visited < 20_000) {
                        val current = stack.removeLast()
                        val children = current.listFiles() ?: continue
                        for (child in children) {
                            visited++
                            if (child.isDirectory) stack.addLast(child)
                            else if (child.isFile) total += child.length().coerceAtLeast(0L)
                        }
                    }
                    result[dir.id] = total
                }
                result
            }
            _uiState.update { it.copy(folderSizes = it.folderSizes + sizes) }
        }
    }

    private fun reloadCurrentDirectory() {
        val state = _uiState.value
        val seg = state.currentSegment ?: return
        val displayPath = state.breadcrumbs.joinToString("/") { it.label }
        loadDirectory(seg.uri, seg.source, displayPath, resetTo = state.breadcrumbs)
        if (state.dualPaneEnabled) {
            val sec = state.secondaryPane.currentSegment
            if (sec != null) {
                loadSecondaryDirectory(
                    sec.uri,
                    sec.source,
                    state.secondaryPane.breadcrumbs.joinToString("/") { it.label },
                    state.secondaryPane.breadcrumbs
                )
            }
        }
    }

    private fun refreshTrash() {
        viewModelScope.launch {
            val purgeResult = withContext(Dispatchers.IO) {
                runCatching { fileRepository.trashRepository.purgeExpired() }
            }
            val purgeErr = purgeResult.exceptionOrNull()
            if (purgeErr is CancellationException) throw purgeErr
            if (purgeResult.isFailure) appendStartupWarning("無法自動清理逾期回收區項目")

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
                it.copy(isScanningCategories = false, categoryFiles = scanned, storageSummary = summary)
            }
        }
    }

    fun selectedFileItems(): List<FileItem> {
        val state = _uiState.value
        val pool = when (state.activeTab) {
            AppTab.BROWSE -> if (state.searchFilter.isRecursive) state.searchFilter.results else state.currentItems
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
            state.imagePreviewItem != null -> { dismissImagePreview(); true }
            state.mediaPlayerState != null -> { dismissMediaPlayer(); true }
            state.pdfViewerState != null -> { dismissPdfViewer(); true }
            state.textPreviewState != null -> { dismissTextPreview(); true }
            state.apkInspectorState != null -> { dismissApkInspector(); true }
            state.archiveBrowserState != null -> { dismissArchiveBrowser(); true }
            state.activeToolScreen != null -> { closeToolScreen(); true }
            state.isSelectionMode -> { exitSelectionMode(); true }
            state.activeTab == AppTab.BROWSE && navigateUpDirectory() -> true
            state.activeTab != AppTab.OVERVIEW -> { selectTab(AppTab.OVERVIEW); true }
            else -> false
        }
    }
}
