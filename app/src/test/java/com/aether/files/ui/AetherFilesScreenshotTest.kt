package com.aether.files.ui

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.aether.files.model.CategoryStorageStat
import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.PathSegment
import com.aether.files.model.StorageRoot
import com.aether.files.model.StorageSource
import com.aether.files.model.StorageSummary
import com.aether.files.model.TRASH_RETENTION_MILLIS
import com.aether.files.model.TrashEntry
import com.aether.files.ui.theme.ThemeMode
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [35])
class AetherFilesScreenshotTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleState(
        activeTab: AppTab,
        themeMode: ThemeMode = ThemeMode.DARK,
        hasAllFilesAccess: Boolean = true
    ): AetherFilesUiState {
        val now = System.currentTimeMillis()
        val internalRoot = StorageRoot(
            id = "volume:primary",
            label = "內部儲存空間",
            uri = "/storage/emulated/0",
            source = StorageSource.LOCAL_FILE,
            subtitle = "/storage/emulated/0",
            isRemovable = false
        )
        val sdCardRoot = StorageRoot(
            id = "volume:sdcard",
            label = "SD 卡",
            uri = "/storage/1234-ABCD",
            source = StorageSource.LOCAL_FILE,
            subtitle = "外接儲存裝置 · /storage/1234-ABCD",
            isRemovable = true
        )
        val gb = 1024L * 1024L * 1024L
        val mb = 1024L * 1024L

        val summary = StorageSummary(
            totalBytes = 128L * gb,
            usedBytes = (68.4 * gb).toLong(),
            availableBytes = (59.6 * gb).toLong(),
            categoryStats = listOf(
                CategoryStorageStat(FileCategory.IMAGES, 428, (12.6 * gb).toLong()),
                CategoryStorageStat(FileCategory.VIDEOS, 36, (24.2 * gb).toLong()),
                CategoryStorageStat(FileCategory.AUDIO, 118, (4.8 * gb).toLong()),
                CategoryStorageStat(FileCategory.DOCUMENTS, 94, (2.1 * gb).toLong()),
                CategoryStorageStat(FileCategory.APK, 7, (680L * mb)),
                CategoryStorageStat(FileCategory.ARCHIVES, 15, (3.4 * gb).toLong())
            ),
            otherBytes = (20.6 * gb).toLong()
        )

        val browseItems = listOf(
            FileItem("d1", "Download", "/storage/emulated/0/Download", "/storage/emulated/0", "內部儲存空間/Download", true, 0L, now - 3600_000L, "vnd.android.document/directory", FileCategory.OTHER, StorageSource.LOCAL_FILE, childCount = 12),
            FileItem("d2", "Documents", "/storage/emulated/0/Documents", "/storage/emulated/0", "內部儲存空間/Documents", true, 0L, now - 86400_000L, "vnd.android.document/directory", FileCategory.OTHER, StorageSource.LOCAL_FILE, childCount = 6),
            FileItem("d3", "Pictures", "/storage/emulated/0/Pictures", "/storage/emulated/0", "內部儲存空間/Pictures", true, 0L, now - 172800_000L, "vnd.android.document/directory", FileCategory.OTHER, StorageSource.LOCAL_FILE, childCount = 28),
            FileItem("d4", "DCIM", "/storage/emulated/0/DCIM", "/storage/emulated/0", "內部儲存空間/DCIM", true, 0L, now - 259200_000L, "vnd.android.document/directory", FileCategory.OTHER, StorageSource.LOCAL_FILE, childCount = 4),
            FileItem("d5", "Android", "/storage/emulated/0/Android", "/storage/emulated/0", "內部儲存空間/Android", true, 0L, now - 345600_000L, "vnd.android.document/directory", FileCategory.OTHER, StorageSource.LOCAL_FILE, childCount = 3),
            FileItem("f1", "AetherFiles-v0.1.2.apk", "/storage/emulated/0/Download/AetherFiles-v0.1.2.apk", "/storage/emulated/0", "內部儲存空間/AetherFiles-v0.1.2.apk", false, 3_520_000L, now - 7200_000L, "application/vnd.android.package-archive", FileCategory.APK, StorageSource.LOCAL_FILE),
            FileItem("f2", "專案備份_202612.zip", "/storage/emulated/0/Download/專案備份_202612.zip", "/storage/emulated/0", "內部儲存空間/專案備份_202612.zip", false, 42_600_000L, now - 14400_000L, "application/zip", FileCategory.ARCHIVES, StorageSource.LOCAL_FILE)
        )

        val imageCategoryFiles = listOf(
            FileItem("img1", "IMG_20261224_台北夜景.jpg", "", "", "DCIM/Camera/IMG_20261224_台北夜景.jpg", false, 4_200_000L, now - 3600_000L, "image/jpeg", FileCategory.IMAGES, StorageSource.MEDIA_STORE),
            FileItem("img2", "IMG_20261220_淡水夕陽.heic", "", "", "DCIM/Camera/IMG_20261220_淡水夕陽.heic", false, 2_950_000L, now - 345600_000L, "image/heic", FileCategory.IMAGES, StorageSource.MEDIA_STORE),
            FileItem("img3", "Aether_UI_草圖.png", "", "", "Pictures/Aether/Aether_UI_草圖.png", false, 1_120_000L, now - 518400_000L, "image/png", FileCategory.IMAGES, StorageSource.MEDIA_STORE),
            FileItem("img4", "螢幕截圖_20261218.webp", "", "", "Pictures/Screenshots/螢幕截圖_20261218.webp", false, 640_000L, now - 691200_000L, "image/webp", FileCategory.IMAGES, StorageSource.MEDIA_STORE)
        )

        val trashEntries = listOf(
            TrashEntry(
                id = "t1",
                originalName = "舊版會議紀錄.pdf",
                originalUri = "/storage/emulated/0/Documents/old.pdf",
                originalParentUri = "/storage/emulated/0/Documents",
                originalDisplayPath = "內部儲存空間/Documents/舊版會議紀錄.pdf",
                sourceName = StorageSource.LOCAL_FILE.name,
                isDirectory = false,
                sizeBytes = 3_420_000L,
                mimeType = "application/pdf",
                trashedAtMillis = now - 2L * 86400_000L,
                expiresAtMillis = now - 2L * 86400_000L + TRASH_RETENTION_MILLIS
            ),
            TrashEntry(
                id = "t2",
                originalName = "暫存影片素材",
                originalUri = "/storage/emulated/0/Movies/tmp",
                originalParentUri = "/storage/emulated/0/Movies",
                originalDisplayPath = "內部儲存空間/Movies/暫存影片素材",
                sourceName = StorageSource.LOCAL_FILE.name,
                isDirectory = true,
                sizeBytes = 128_500_000L,
                mimeType = "vnd.android.document/directory",
                trashedAtMillis = now - 28L * 86400_000L,
                expiresAtMillis = now - 28L * 86400_000L + TRASH_RETENTION_MILLIS
            )
        )

        val volumeRoots = if (hasAllFilesAccess) listOf(internalRoot, sdCardRoot) else emptyList()

        return AetherFilesUiState(
            activeTab = activeTab,
            themeMode = themeMode,
            storageSummary = summary,
            hasAllFilesAccess = hasAllFilesAccess,
            hasMediaPermission = hasAllFilesAccess,
            volumeRoots = volumeRoots,
            authorizedRoots = emptyList(),
            activeRoot = if (hasAllFilesAccess) internalRoot else null,
            breadcrumbs = if (hasAllFilesAccess) {
                listOf(PathSegment("內部儲存空間", internalRoot.uri, StorageSource.LOCAL_FILE))
            } else {
                emptyList()
            },
            currentItems = browseItems,
            displayedItems = browseItems,
            selectedCategory = FileCategory.IMAGES,
            categoryFiles = mapOf(
                FileCategory.IMAGES to imageCategoryFiles,
                FileCategory.VIDEOS to emptyList(),
                FileCategory.AUDIO to emptyList(),
                FileCategory.DOCUMENTS to emptyList(),
                FileCategory.APK to listOf(browseItems[5]),
                FileCategory.ARCHIVES to listOf(browseItems[6])
            ),
            trashEntries = trashEntries
        )
    }

    private fun renderAndCapture(state: AetherFilesUiState, filePath: String) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AetherFilesViewModel(application = app, initialStateOverride = state)
        composeTestRule.setContent {
            AetherFilesApp(
                viewModel = vm,
                onRequestAllFilesAccess = {},
                onRequestAuthorizeFolder = {},
                onRequestMediaPermissions = {}
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = filePath)
    }

    @Test
    fun capture_overview_dark() {
        renderAndCapture(sampleState(AppTab.OVERVIEW, ThemeMode.DARK, hasAllFilesAccess = true), "src/test/screenshots/overview_dark.png")
    }

    @Test
    fun capture_overview_light() {
        renderAndCapture(sampleState(AppTab.OVERVIEW, ThemeMode.LIGHT, hasAllFilesAccess = true), "src/test/screenshots/overview_light.png")
    }

    @Test
    fun capture_overview_onboarding_dark() {
        renderAndCapture(sampleState(AppTab.OVERVIEW, ThemeMode.DARK, hasAllFilesAccess = false), "src/test/screenshots/overview_onboarding_dark.png")
    }

    @Test
    fun capture_browse_dark() {
        renderAndCapture(sampleState(AppTab.BROWSE, ThemeMode.DARK, hasAllFilesAccess = true), "src/test/screenshots/browse_dark.png")
    }

    @Test
    fun capture_category_dark() {
        renderAndCapture(sampleState(AppTab.CATEGORY, ThemeMode.DARK, hasAllFilesAccess = true), "src/test/screenshots/category_dark.png")
    }

    @Test
    fun capture_trash_dark() {
        renderAndCapture(sampleState(AppTab.TRASH, ThemeMode.DARK, hasAllFilesAccess = true), "src/test/screenshots/trash_dark.png")
    }

    @Test
    fun capture_tools_dark() {
        renderAndCapture(sampleState(AppTab.TOOLS, ThemeMode.DARK, hasAllFilesAccess = true), "src/test/screenshots/tools_dark.png")
    }
}
