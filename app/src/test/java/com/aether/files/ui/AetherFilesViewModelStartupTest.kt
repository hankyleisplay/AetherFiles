package com.aether.files.ui

import android.app.Application
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.aether.files.MainActivity
import com.aether.files.data.DirectoryListResult
import com.aether.files.data.FileRepository
import com.aether.files.data.StorageStatsProvider
import com.aether.files.data.TrashRepository
import com.aether.files.data.UserPreferences
import com.aether.files.data.UserPreferencesRepository
import com.aether.files.model.DirectoryRestriction
import com.aether.files.model.DirectoryRestrictionType
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.OperationProgress
import com.aether.files.model.OperationType
import com.aether.files.model.PathSegment
import com.aether.files.model.StorageRoot
import com.aether.files.model.StorageSource
import com.aether.files.model.StorageSummary
import com.aether.files.model.TrashEntry
import com.aether.files.util.ConflictDecision
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AetherFilesViewModelStartupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakePreferencesRepository(
        private val initial: UserPreferences = UserPreferences(autoCheckUpdates = false),
        private val failOnRead: Boolean = false
    ) : UserPreferencesRepository(null) {
        var legacyDemoCleanedMarked = false
        var lastShowHidden: Boolean? = null

        override val preferencesFlow: Flow<UserPreferences>
            get() = if (failOnRead) {
                flow { throw IllegalStateException("DataStore corrupted") }
            } else {
                flowOf(initial.copy(autoCheckUpdates = false))
            }

        override suspend fun markLegacyDemoCleaned() {
            legacyDemoCleanedMarked = true
        }

        override suspend fun setShowHiddenFiles(show: Boolean) {
            lastShowHidden = show
        }
    }

    private fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25L)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun fileTransfers_queueSeriallyAndRetryOnlyUnfinishedItems() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val calls = mutableListOf<List<String>>()
        val failFirstBatch = CompletableDeferred<Unit>()
        val repo = object : FileRepository(app, TrashRepository(tempFolder.newFolder("transfer_trash"))) {
            override suspend fun copyOrMoveItemsWithConflictPolicy(
                items: List<FileItem>,
                destParentUri: String,
                destSource: StorageSource,
                isMove: Boolean,
                onProgress: (OperationProgress) -> Unit,
                onItemHandled: (FileItem) -> Unit,
                onConflict: suspend (String) -> ConflictDecision
            ): Result<Int> {
                val names = items.map { it.name }
                calls.add(names)
                if (names == listOf("block")) awaitCancellation()
                items.forEach { item ->
                    if (names.size > 1 && item.name == "retry") {
                        failFirstBatch.await()
                        return Result.failure(IllegalStateException("測試寫入失敗"))
                    }
                    onItemHandled(item)
                    onProgress(OperationProgress(OperationType.COPY, item.name, 1, items.size))
                }
                return Result.success(items.size)
            }
        }
        val vm = AetherFilesViewModel(
            application = app,
            fileRepository = repo,
            preferencesRepository = FakePreferencesRepository(),
            statsProvider = StorageStatsProvider(),
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { false },
            volumeRootsProvider = { _, _ -> emptyList() }
        )
        fun item(name: String) = FileItem(
            id = name, name = name, uri = "/test/$name", parentUri = "/test",
            displayPath = "/test/$name", isDirectory = false, sizeBytes = 10,
            lastModifiedMillis = 0, mimeType = "application/octet-stream",
            category = FileCategory.OTHER, source = StorageSource.LOCAL_FILE
        )
        val destination = PathSegment("目的地", "/target", StorageSource.LOCAL_FILE)
        vm.enqueueFileTransfer(listOf(item("done"), item("retry")), destination, isMove = false)
        vm.enqueueFileTransfer(listOf(item("block")), destination, isMove = false)
        awaitCondition { calls.size == 1 }
        assertEquals(1, vm.uiState.value.fileTransfers.first().handledItems)
        assertEquals(FileTransferStatus.QUEUED, vm.uiState.value.fileTransfers.last().status)

        failFirstBatch.complete(Unit)
        awaitCondition { calls.size == 2 }
        val (failed, running) = vm.uiState.value.fileTransfers
        assertEquals(FileTransferStatus.FAILED, failed.status)
        assertEquals(FileTransferStatus.RUNNING, running.status)

        vm.retryFileTransfer(failed.id)
        assertEquals(FileTransferStatus.QUEUED, vm.uiState.value.fileTransfers.last().status)
        vm.cancelFileTransfer(running.id)

        awaitCondition { vm.uiState.value.fileTransfers.last().status == FileTransferStatus.COMPLETED }
        assertEquals(listOf(listOf("done", "retry"), listOf("block"), listOf("retry")), calls)
        assertEquals(FileTransferStatus.CANCELLED, vm.uiState.value.fileTransfers.first().status)
        assertEquals(1, vm.uiState.value.fileTransfers.last().successfulItems)
    }

    @Test
    fun viewModel_exposesPublicApplicationConstructor_andWorksWithDefaultFactory() {
        val ctor = AetherFilesViewModel::class.java.getConstructor(Application::class.java)
        assertNotNull(ctor)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val factory = ViewModelProvider.AndroidViewModelFactory.getInstance(app)
        val vm = factory.create(AetherFilesViewModel::class.java)

        assertNotNull(vm)
        awaitCondition {
            vm.uiState.value.isBootstrapped &&
                !vm.uiState.value.isLoadingBrowse &&
                !vm.uiState.value.isScanningCategories
        }
        assertTrue(vm.uiState.value.isBootstrapped)
        assertTrue(vm.uiState.value.allAvailableRoots.none { it.label == "Aether 空間" })
    }

    @Test
    fun mainActivity_launchesWithDefaultViewModelsDelegate_withoutCrash() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()

        assertNotNull(activity)
        assertFalse(activity.isFinishing)
        controller.pause().stop().destroy()
    }

    @Test
    fun freshLaunchWithoutAllFilesAccess_showsOverviewWithNoDemoWorkspaceAndRunsCleanupOnce() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val trashDir = tempFolder.newFolder("fresh_trash")
        val repo = FileRepository(app, TrashRepository(trashDir))
        val prefs = FakePreferencesRepository(initial = UserPreferences(hasCleanedLegacyDemo = false))
        var cleanupCalls = 0

        val vm = AetherFilesViewModel(
            application = app,
            fileRepository = repo,
            preferencesRepository = prefs,
            statsProvider = StorageStatsProvider(),
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { false },
            volumeRootsProvider = { _, _ -> emptyList() },
            legacyDemoCleaner = {
                cleanupCalls++
                4
            }
        )

        awaitCondition {
            vm.uiState.value.isBootstrapped &&
                !vm.uiState.value.isLoadingBrowse &&
                !vm.uiState.value.isScanningCategories &&
                prefs.legacyDemoCleanedMarked
        }

        val state = vm.uiState.value
        assertTrue(state.isBootstrapped)
        assertEquals(AppTab.OVERVIEW, state.activeTab)
        assertFalse(state.hasAllFilesAccess)
        assertFalse(state.showHiddenFiles)
        assertTrue(state.allAvailableRoots.isEmpty())
        assertEquals(1, cleanupCalls)
        assertTrue(prefs.legacyDemoCleanedMarked)
        assertNull(state.startupWarningMessage)
    }

    @Test
    fun onAppResumed_autoSwitchesToFullBrowseAndListsRemovableVolumesWhenGranted() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val primaryDir = tempFolder.newFolder("primary_root")
        val sdDir = tempFolder.newFolder("sd_root")
        File(primaryDir, "Download").mkdirs()
        File(primaryDir, ".nomedia").writeText("")
        val trashDir = tempFolder.newFolder("resume_trash")

        var granted = false
        val primaryRoot = StorageRoot(
            id = "volume:primary",
            label = "內部儲存空間",
            uri = primaryDir.absolutePath,
            source = StorageSource.LOCAL_FILE,
            subtitle = primaryDir.absolutePath,
            isRemovable = false
        )
        val sdRoot = StorageRoot(
            id = "volume:sd",
            label = "SD 卡",
            uri = sdDir.absolutePath,
            source = StorageSource.LOCAL_FILE,
            subtitle = "外接儲存裝置 · ${sdDir.absolutePath}",
            isRemovable = true
        )
        val prefs = FakePreferencesRepository(initial = UserPreferences(hasCleanedLegacyDemo = true))

        val vm = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, TrashRepository(trashDir)),
            preferencesRepository = prefs,
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { granted },
            volumeRootsProvider = { _, hasAll -> if (hasAll) listOf(primaryRoot, sdRoot) else emptyList() },
            legacyDemoCleaner = { 0 }
        )

        awaitCondition {
            vm.uiState.value.isBootstrapped &&
                !vm.uiState.value.isLoadingBrowse &&
                !vm.uiState.value.isScanningCategories
        }
        assertTrue(vm.uiState.value.isBootstrapped)
        assertEquals(AppTab.OVERVIEW, vm.uiState.value.activeTab)
        assertTrue(vm.uiState.value.allAvailableRoots.isEmpty())

        // Simulate user returning from system settings after granting All Files Access
        granted = true
        vm.onAppResumed()

        awaitCondition {
            vm.uiState.value.hasAllFilesAccess &&
                vm.uiState.value.activeTab == AppTab.BROWSE &&
                !vm.uiState.value.isLoadingBrowse &&
                vm.uiState.value.displayedItems.isNotEmpty()
        }

        val grantedState = vm.uiState.value
        assertEquals(AppTab.BROWSE, grantedState.activeTab)
        assertEquals(primaryRoot.uri, grantedState.activeRoot?.uri)
        assertEquals(listOf("內部儲存空間", "SD 卡"), grantedState.allAvailableRoots.map { it.label })
        assertTrue(grantedState.allAvailableRoots.any { it.isRemovable })

        // Dotfile hidden by default, revealed and persisted when toggled on
        assertEquals(listOf("Download"), grantedState.displayedItems.map { it.name })
        vm.setShowHiddenFiles(true)
        awaitCondition { prefs.lastShowHidden == true && vm.uiState.value.displayedItems.size == 2 }
        assertEquals(true, prefs.lastShowHidden)
        assertTrue(
            "showHidden=${vm.uiState.value.showHiddenFiles}, current=${vm.uiState.value.currentItems.map { it.name }}, displayed=${vm.uiState.value.displayedItems.map { it.name }}, primaryDir=${primaryDir.list()?.toList()}",
            vm.uiState.value.displayedItems.any { it.name == ".nomedia" }
        )
    }

    @Test
    fun onAppResumed_duringColdStartWhenAlreadyGranted_waitsForBootstrapWithoutSpuriousSnackbar() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val primaryDir = tempFolder.newFolder("cold_resume_root")
        File(primaryDir, "Documents").mkdirs()
        val trashDir = tempFolder.newFolder("cold_resume_trash")
        val primaryRoot = StorageRoot(
            id = "volume:primary",
            label = "內部儲存空間",
            uri = primaryDir.absolutePath,
            source = StorageSource.LOCAL_FILE,
            subtitle = primaryDir.absolutePath
        )

        val vm = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, TrashRepository(trashDir)),
            preferencesRepository = FakePreferencesRepository(
                UserPreferences(hasCleanedLegacyDemo = true, showHiddenFiles = true)
            ),
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { true },
            volumeRootsProvider = { _, _ -> listOf(primaryRoot) },
            legacyDemoCleaner = { 0 }
        )

        // Immediately call onAppResumed() before bootstrap finishes, mimicking MainActivity.onResume()
        vm.onAppResumed()

        awaitCondition {
            vm.uiState.value.isBootstrapped &&
                !vm.uiState.value.isLoadingBrowse &&
                !vm.uiState.value.isScanningCategories
        }

        val state = vm.uiState.value
        assertEquals(AppTab.BROWSE, state.activeTab)
        assertTrue(state.showHiddenFiles)
        assertTrue(state.hasAllFilesAccess)
        assertFalse(
            "Unexpected spurious All Files Access snackbar: ${state.snackbarMessage}",
            state.snackbarMessage?.contains("已開啟所有檔案存取") == true
        )
    }

    @Test
    fun restrictedDirectory_propagatesRestrictionStateToUi() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val rootDir = tempFolder.newFolder("restrict_root")
        val trashDir = tempFolder.newFolder("restrict_trash")
        val restrictedRoot = StorageRoot(
            id = "volume:primary",
            label = "內部儲存空間",
            uri = rootDir.absolutePath,
            source = StorageSource.LOCAL_FILE,
            subtitle = rootDir.absolutePath
        )
        val restriction = DirectoryRestriction(
            type = DirectoryRestrictionType.ANDROID_DATA_OR_OBB,
            path = "/storage/emulated/0/Android/data/com.other.app",
            titleZh = "受 Android 11+ 系統限制",
            messageZh = "Android 11 以上限制直接讀寫",
            canTrySaf = true
        )
        val repo = object : FileRepository(app, TrashRepository(trashDir)) {
            override suspend fun listDirectoryDetailed(
                parentUri: String,
                source: StorageSource,
                parentDisplayPath: String
            ): DirectoryListResult = DirectoryListResult(
                items = emptyList(),
                restriction = restriction,
                isUnreadable = true
            )
        }

        val vm = AetherFilesViewModel(
            application = app,
            fileRepository = repo,
            preferencesRepository = FakePreferencesRepository(UserPreferences(hasCleanedLegacyDemo = true)),
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { true },
            volumeRootsProvider = { _, _ -> listOf(restrictedRoot) },
            legacyDemoCleaner = { 0 }
        )

        awaitCondition {
            vm.uiState.value.isBootstrapped &&
                !vm.uiState.value.isLoadingBrowse &&
                vm.uiState.value.currentDirectoryRestriction != null
        }

        assertEquals(DirectoryRestrictionType.ANDROID_DATA_OR_OBB, vm.uiState.value.currentDirectoryRestriction?.type)
        assertTrue(vm.uiState.value.isCurrentDirectoryUnreadable)
    }

    @Test
    fun mediaPermissionDenied_andPermissionCheckFailure_doNotCrash() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val trashA = tempFolder.newFolder("perm_denied_trash")
        val vmDenied = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, TrashRepository(trashA)),
            preferencesRepository = FakePreferencesRepository(UserPreferences(hasCleanedLegacyDemo = true)),
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { false },
            legacyDemoCleaner = { 0 }
        )
        awaitCondition {
            vmDenied.uiState.value.isBootstrapped &&
                !vmDenied.uiState.value.isLoadingBrowse &&
                !vmDenied.uiState.value.isScanningCategories
        }
        assertFalse(vmDenied.uiState.value.hasMediaPermission)
        assertNull(vmDenied.uiState.value.startupWarningMessage)

        val trashB = tempFolder.newFolder("perm_err_trash")
        val vmError = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, TrashRepository(trashB)),
            preferencesRepository = FakePreferencesRepository(UserPreferences(hasCleanedLegacyDemo = true)),
            hasMediaPermissionProvider = { throw SecurityException("Permission check failed") },
            hasAllFilesAccessProvider = { false },
            legacyDemoCleaner = { 0 }
        )
        awaitCondition {
            vmError.uiState.value.isBootstrapped &&
                !vmError.uiState.value.isLoadingBrowse &&
                !vmError.uiState.value.isScanningCategories &&
                vmError.uiState.value.startupWarningMessage != null
        }
        assertFalse(vmError.uiState.value.hasMediaPermission)
        assertTrue(vmError.uiState.value.startupWarningMessage.orEmpty().contains("媒體權限"))
    }

    @Test
    fun bootstrapStepFailures_areIsolatedAndDegradeGracefully() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val rootDir = tempFolder.newFolder("isolated_root")
        val trashDir = tempFolder.newFolder("isolated_trash")

        val failingTrash = object : TrashRepository(trashDir) {
            override fun purgeExpired(nowMillis: Long): Int {
                throw IllegalStateException("purge boom")
            }

            override fun listEntries(): List<TrashEntry> {
                throw IllegalStateException("list boom")
            }
        }
        val failingStats = object : StorageStatsProvider() {
            override fun buildSummary(categoryFiles: Map<FileCategory, List<FileItem>>): StorageSummary {
                throw IllegalStateException("statfs boom")
            }
        }
        val failingRepo = object : FileRepository(app, failingTrash) {
            override suspend fun listDirectoryDetailed(
                parentUri: String,
                source: StorageSource,
                parentDisplayPath: String
            ): DirectoryListResult {
                throw SecurityException("Storage unmounted")
            }
        }
        val prefs = FakePreferencesRepository(failOnRead = true)
        val primaryRoot = StorageRoot(
            id = "volume:primary",
            label = "內部儲存空間",
            uri = rootDir.absolutePath,
            source = StorageSource.LOCAL_FILE,
            subtitle = rootDir.absolutePath
        )

        val vm = AetherFilesViewModel(
            application = app,
            fileRepository = failingRepo,
            preferencesRepository = prefs,
            statsProvider = failingStats,
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { true },
            volumeRootsProvider = { _, _ -> listOf(primaryRoot) },
            legacyDemoCleaner = { throw SecurityException("cleanup boom") }
        )

        awaitCondition {
            vm.uiState.value.isBootstrapped &&
                !vm.uiState.value.isLoadingBrowse &&
                !vm.uiState.value.isScanningCategories &&
                vm.uiState.value.startupWarningMessage?.contains("儲存空間統計") == true
        }

        val state = vm.uiState.value
        assertTrue(state.trashEntries.isEmpty())
        assertEquals(StorageSummary.EMPTY, state.storageSummary)
        assertFalse(prefs.legacyDemoCleanedMarked)
        val warning = state.startupWarningMessage.orEmpty()
        assertTrue("Missing prefs warning: $warning", warning.contains("偏好設定"))
        assertTrue("Missing cleanup warning: $warning", warning.contains("清理舊版示範項目"))
        assertTrue("Missing trash purge warning: $warning", warning.contains("清理逾期回收區"))
        assertTrue("Missing trash list warning: $warning", warning.contains("讀取回收區清單"))
        assertTrue("Missing directory warning: $warning", warning.contains("無法載入資料夾"))
        assertTrue("Missing stats warning: $warning", warning.contains("儲存空間統計"))

        vm.dismissStartupWarning()
        assertNull(vm.uiState.value.startupWarningMessage)
    }

    @Test
    fun allFilesAccessCheckAndVolumeDiscoveryFailures_degradeGracefully() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val trashA = tempFolder.newFolder("afa_fail_trash")
        val vmAfaFail = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, TrashRepository(trashA)),
            preferencesRepository = FakePreferencesRepository(UserPreferences(hasCleanedLegacyDemo = true)),
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { throw SecurityException("appops denied") },
            legacyDemoCleaner = { 0 }
        )
        awaitCondition {
            vmAfaFail.uiState.value.isBootstrapped &&
                !vmAfaFail.uiState.value.isScanningCategories &&
                vmAfaFail.uiState.value.startupWarningMessage != null
        }
        assertFalse(vmAfaFail.uiState.value.hasAllFilesAccess)
        assertTrue(vmAfaFail.uiState.value.startupWarningMessage.orEmpty().contains("所有檔案存取"))

        val trashB = tempFolder.newFolder("vol_fail_trash")
        val vmVolFail = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, TrashRepository(trashB)),
            preferencesRepository = FakePreferencesRepository(UserPreferences(hasCleanedLegacyDemo = true)),
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { true },
            volumeRootsProvider = { _, _ -> throw IllegalStateException("storage service unavailable") },
            legacyDemoCleaner = { 0 }
        )
        awaitCondition {
            vmVolFail.uiState.value.isBootstrapped &&
                !vmVolFail.uiState.value.isScanningCategories &&
                vmVolFail.uiState.value.startupWarningMessage != null
        }
        assertEquals(AppTab.OVERVIEW, vmVolFail.uiState.value.activeTab)
        assertTrue(vmVolFail.uiState.value.allAvailableRoots.isEmpty())
        assertTrue(vmVolFail.uiState.value.startupWarningMessage.orEmpty().contains("儲存裝置卷冊"))
    }
}
