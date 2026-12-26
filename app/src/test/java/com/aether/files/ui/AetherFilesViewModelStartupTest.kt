package com.aether.files.ui

import android.app.Application
import android.content.ContextWrapper
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.aether.files.MainActivity
import com.aether.files.data.FileRepository
import com.aether.files.data.StorageStatsProvider
import com.aether.files.data.TrashRepository
import com.aether.files.data.UserPreferences
import com.aether.files.data.UserPreferencesRepository
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.StorageRoot
import com.aether.files.model.StorageSource
import com.aether.files.model.StorageSummary
import com.aether.files.model.TrashEntry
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
import android.os.Looper
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AetherFilesViewModelStartupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakePreferencesRepository(
        private val initial: UserPreferences = UserPreferences(),
        private val failOnRead: Boolean = false
    ) : UserPreferencesRepository(null) {
        var welcomeSeededMarked = false

        override val preferencesFlow: Flow<UserPreferences>
            get() = if (failOnRead) {
                flow { throw IllegalStateException("DataStore corrupted") }
            } else {
                flowOf(initial)
            }

        override suspend fun markWelcomeSeeded() {
            welcomeSeededMarked = true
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
    fun viewModel_exposesPublicApplicationConstructor_andWorksWithDefaultFactory() {
        val ctor = AetherFilesViewModel::class.java.getConstructor(Application::class.java)
        assertNotNull(ctor)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val factory = ViewModelProvider.AndroidViewModelFactory.getInstance(app)
        val vm = factory.create(AetherFilesViewModel::class.java)

        assertNotNull(vm)
        awaitCondition { vm.uiState.value.breadcrumbs.isNotEmpty() && !vm.uiState.value.isLoadingBrowse }
        assertTrue(vm.uiState.value.breadcrumbs.isNotEmpty())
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
    fun firstLaunch_seedsWorkspaceAndCompletesWithoutWarning() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val workspace = tempFolder.newFolder("fresh_workspace")
        val trashDir = tempFolder.newFolder("fresh_trash")
        val repo = FileRepository(app, localWorkspaceRoot = workspace, trashRepository = TrashRepository(trashDir))
        val prefs = FakePreferencesRepository(initial = UserPreferences(hasSeededWelcome = false))

        val vm = AetherFilesViewModel(
            application = app,
            fileRepository = repo,
            preferencesRepository = prefs,
            statsProvider = StorageStatsProvider(),
            hasMediaPermissionProvider = { false }
        )

        awaitCondition {
            !vm.uiState.value.isLoadingBrowse &&
                !vm.uiState.value.isScanningCategories &&
                vm.uiState.value.displayedItems.isNotEmpty()
        }

        assertTrue("Expected welcome file to be seeded", File(workspace, "歡迎使用 AetherFiles.txt").exists())
        assertTrue("Expected markWelcomeSeeded to be called", prefs.welcomeSeededMarked)
        assertTrue(vm.uiState.value.displayedItems.isNotEmpty())
        assertNull(vm.uiState.value.startupWarningMessage)
    }

    @Test
    fun externalStorageUnavailable_fallsBackAndSurfacesReadableWarning() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val nullExternalCtx = object : ContextWrapper(app) {
            override fun getExternalFilesDir(type: String?): File? = null
        }
        val throwingExternalCtx = object : ContextWrapper(app) {
            override fun getExternalFilesDir(type: String?): File? {
                throw SecurityException("External storage unavailable")
            }
        }

        val expectedFallback = File(app.filesDir, "workspace")
        assertEquals(expectedFallback.absolutePath, FileRepository.resolveDefaultWorkspaceRoot(nullExternalCtx).absolutePath)
        assertEquals(expectedFallback.absolutePath, FileRepository.resolveDefaultWorkspaceRoot(throwingExternalCtx).absolutePath)

        val trashDir = tempFolder.newFolder("ext_fail_trash")
        val workspace = tempFolder.newFolder("ext_fail_ws")
        val failingRepo = object : FileRepository(app, workspace, TrashRepository(trashDir)) {
            override suspend fun listDirectory(
                parentUri: String,
                source: StorageSource,
                parentDisplayPath: String
            ): List<FileItem> {
                throw SecurityException("Storage unmounted")
            }
        }
        val prefs = FakePreferencesRepository(initial = UserPreferences(hasSeededWelcome = false))

        val vm = AetherFilesViewModel(
            application = app,
            fileRepository = failingRepo,
            preferencesRepository = prefs,
            statsProvider = StorageStatsProvider(),
            hasMediaPermissionProvider = { false },
            workspaceSeeder = { Result.failure(SecurityException("Cannot write workspace")) }
        )

        awaitCondition {
            !vm.uiState.value.isLoadingBrowse &&
                !vm.uiState.value.isScanningCategories &&
                vm.uiState.value.startupWarningMessage != null
        }

        assertTrue(vm.uiState.value.displayedItems.isEmpty())
        assertFalse(prefs.welcomeSeededMarked)
        val warning = vm.uiState.value.startupWarningMessage.orEmpty()
        assertTrue("Expected seeding warning, got: $warning", warning.contains("初始化範例工作區"))
        assertTrue("Expected directory warning, got: $warning", warning.contains("無法載入資料夾"))
    }

    @Test
    fun mediaPermissionDenied_andPermissionCheckFailure_doNotCrash() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val wsA = tempFolder.newFolder("perm_denied_ws")
        val trashA = tempFolder.newFolder("perm_denied_trash")
        val vmDenied = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, wsA, TrashRepository(trashA)),
            preferencesRepository = FakePreferencesRepository(UserPreferences(hasSeededWelcome = true)),
            hasMediaPermissionProvider = { false }
        )
        awaitCondition { !vmDenied.uiState.value.isLoadingBrowse && !vmDenied.uiState.value.isScanningCategories }
        assertFalse(vmDenied.uiState.value.hasMediaPermission)
        assertNull(vmDenied.uiState.value.startupWarningMessage)

        val wsB = tempFolder.newFolder("perm_err_ws")
        val trashB = tempFolder.newFolder("perm_err_trash")
        val vmError = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, wsB, TrashRepository(trashB)),
            preferencesRepository = FakePreferencesRepository(UserPreferences(hasSeededWelcome = true)),
            hasMediaPermissionProvider = { throw SecurityException("Permission check failed") }
        )
        awaitCondition {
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
        val workspace = tempFolder.newFolder("isolated_ws")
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
        val repo = FileRepository(app, workspace, failingTrash)
        val prefs = FakePreferencesRepository(failOnRead = true)

        val vm = AetherFilesViewModel(
            application = app,
            fileRepository = repo,
            preferencesRepository = prefs,
            statsProvider = failingStats,
            hasMediaPermissionProvider = { false },
            workspaceSeeder = { Result.success(Unit) }
        )

        awaitCondition {
            !vm.uiState.value.isLoadingBrowse &&
                !vm.uiState.value.isScanningCategories &&
                vm.uiState.value.startupWarningMessage?.contains("儲存空間統計") == true
        }

        val state = vm.uiState.value
        assertTrue(state.trashEntries.isEmpty())
        assertEquals(StorageSummary.EMPTY, state.storageSummary)
        val warning = state.startupWarningMessage.orEmpty()
        assertTrue("Missing prefs warning: $warning", warning.contains("偏好設定"))
        assertTrue("Missing trash purge warning: $warning", warning.contains("清理逾期回收區"))
        assertTrue("Missing trash list warning: $warning", warning.contains("讀取回收區清單"))
        assertTrue("Missing stats warning: $warning", warning.contains("儲存空間統計"))

        vm.dismissStartupWarning()
        assertNull(vm.uiState.value.startupWarningMessage)
    }
}
