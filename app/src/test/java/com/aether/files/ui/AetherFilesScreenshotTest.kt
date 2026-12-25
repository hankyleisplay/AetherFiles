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
        themeMode: ThemeMode = ThemeMode.DARK
    ): AetherFilesUiState {
        val now = System.currentTimeMillis()
        val localRoot = StorageRoot(
            id = "local-workspace",
            label = "Aether 空間",
            uri = "/storage/aether",
            source = StorageSource.LOCAL_FILE,
            subtitle = "應用程式專屬本機儲存空間"
        )
        val safDownloads = StorageRoot(
            id = "saf-downloads",
            label = "下載 (Downloads)",
            uri = "content://com.android.externalstorage.documents/tree/primary%3ADownload",
            source = StorageSource.SAF_DOCUMENT,
            subtitle = "SAF 授權資料夾"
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
            FileItem("d1", "Aether 筆記", "/d1", "/root", "Aether 空間/Aether 筆記", true, 0L, now - 3600_000L, "vnd.android.document/directory", FileCategory.OTHER, StorageSource.LOCAL_FILE, childCount = 4),
            FileItem("d2", "旅遊相片 2026", "/d2", "/root", "Aether 空間/旅遊相片 2026", true, 0L, now - 86400_000L, "vnd.android.document/directory", FileCategory.OTHER, StorageSource.LOCAL_FILE, childCount = 28),
            FileItem("f1", "歡迎使用 AetherFiles.txt", "/f1", "/root", "Aether 空間/歡迎使用 AetherFiles.txt", false, 4_280L, now - 7200_000L, "text/plain", FileCategory.DOCUMENTS, StorageSource.LOCAL_FILE),
            FileItem("f2", "AetherBanner.png", "", "/root", "Aether 空間/AetherBanner.png", false, 1_850_000L, now - 14400_000L, "image/png", FileCategory.IMAGES, StorageSource.LOCAL_FILE),
            FileItem("f3", "AetherFiles-v0.1.0.apk", "/f3", "/root", "Aether 空間/AetherFiles-v0.1.0.apk", false, 8_420_000L, now - 21600_000L, "application/vnd.android.package-archive", FileCategory.APK, StorageSource.LOCAL_FILE),
            FileItem("f4", "專案備份_202612.zip", "/f4", "/root", "Aether 空間/專案備份_202612.zip", false, 42_600_000L, now - 172800_000L, "application/zip", FileCategory.ARCHIVES, StorageSource.LOCAL_FILE)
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
                originalUri = "/doc/old.pdf",
                originalParentUri = "/doc",
                originalDisplayPath = "Aether 空間/文件/舊版會議紀錄.pdf",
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
                originalUri = "/vid/tmp",
                originalParentUri = "/vid",
                originalDisplayPath = "下載/暫存影片素材",
                sourceName = StorageSource.SAF_DOCUMENT.name,
                isDirectory = true,
                sizeBytes = 128_500_000L,
                mimeType = "vnd.android.document/directory",
                trashedAtMillis = now - 28L * 86400_000L,
                expiresAtMillis = now - 28L * 86400_000L + TRASH_RETENTION_MILLIS
            )
        )

        return AetherFilesUiState(
            activeTab = activeTab,
            themeMode = themeMode,
            storageSummary = summary,
            hasMediaPermission = true,
            localRoot = localRoot,
            authorizedRoots = listOf(safDownloads),
            activeRoot = localRoot,
            breadcrumbs = listOf(
                PathSegment("Aether 空間", localRoot.uri, StorageSource.LOCAL_FILE),
                PathSegment("文件", "/docs", StorageSource.LOCAL_FILE)
            ),
            currentItems = browseItems,
            displayedItems = browseItems,
            selectedCategory = FileCategory.IMAGES,
            categoryFiles = mapOf(
                FileCategory.IMAGES to imageCategoryFiles,
                FileCategory.VIDEOS to emptyList(),
                FileCategory.AUDIO to emptyList(),
                FileCategory.DOCUMENTS to listOf(browseItems[2]),
                FileCategory.APK to listOf(browseItems[4]),
                FileCategory.ARCHIVES to listOf(browseItems[5])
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
                onRequestAuthorizeFolder = {},
                onRequestMediaPermissions = {}
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = filePath)
    }

    @Test
    fun capture_overview_dark() {
        renderAndCapture(sampleState(AppTab.OVERVIEW, ThemeMode.DARK), "src/test/screenshots/overview_dark.png")
    }

    @Test
    fun capture_overview_light() {
        renderAndCapture(sampleState(AppTab.OVERVIEW, ThemeMode.LIGHT), "src/test/screenshots/overview_light.png")
    }

    @Test
    fun capture_browse_dark() {
        renderAndCapture(sampleState(AppTab.BROWSE, ThemeMode.DARK), "src/test/screenshots/browse_dark.png")
    }

    @Test
    fun capture_category_dark() {
        renderAndCapture(sampleState(AppTab.CATEGORY, ThemeMode.DARK), "src/test/screenshots/category_dark.png")
    }

    @Test
    fun capture_trash_dark() {
        renderAndCapture(sampleState(AppTab.TRASH, ThemeMode.DARK), "src/test/screenshots/trash_dark.png")
    }
}
