package com.aether.files.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.aether.files.model.DirectoryRestrictionType
import com.aether.files.model.StorageSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FileRepositoryOperationsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun fileApiWorkflow_createRenameCopyMoveTrashRestoreAndZip_allSucceed() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val rootDir = tempFolder.newFolder("storage_root")
        val trashDir = tempFolder.newFolder("trash_dir")
        val repo = FileRepository(app, TrashRepository(trashDir))

        // 1. Create folders
        val srcFolder = repo.createFolder(rootDir.absolutePath, StorageSource.LOCAL_FILE, "來源").getOrThrow()
        val dstFolder = repo.createFolder(rootDir.absolutePath, StorageSource.LOCAL_FILE, "目的").getOrThrow()
        assertTrue(File(srcFolder.uri).isDirectory)
        assertTrue(File(dstFolder.uri).isDirectory)

        // Create a real file inside source folder
        val sampleFile = File(srcFolder.uri, "draft.txt").apply { writeText("Hello AetherFiles v0.1.2") }
        val listedBefore = repo.listDirectory(srcFolder.uri, StorageSource.LOCAL_FILE, "內部儲存空間/來源")
        val draftItem = listedBefore.first { it.name == "draft.txt" }

        // 2. Rename
        repo.renameItem(draftItem, "notes.txt").getOrThrow()
        assertFalse(sampleFile.exists())
        val renamedFile = File(srcFolder.uri, "notes.txt")
        assertTrue(renamedFile.exists())
        val renamedItem = repo.listDirectory(srcFolder.uri, StorageSource.LOCAL_FILE, "內部儲存空間/來源")
            .first { it.name == "notes.txt" }

        // 3. Copy
        val copiedCount = repo.copyOrMoveItems(
            items = listOf(renamedItem),
            destParentUri = dstFolder.uri,
            destSource = StorageSource.LOCAL_FILE,
            isMove = false,
            onProgress = {}
        ).getOrThrow()
        assertEquals(1, copiedCount)
        assertTrue(renamedFile.exists())
        assertTrue(File(dstFolder.uri, "notes.txt").exists())

        // 4. Move
        val movedCount = repo.copyOrMoveItems(
            items = listOf(renamedItem),
            destParentUri = dstFolder.uri,
            destSource = StorageSource.LOCAL_FILE,
            isMove = true,
            onProgress = {}
        ).getOrThrow()
        assertEquals(1, movedCount)
        assertFalse(renamedFile.exists())
        val dstItemsAfterMove = repo.listDirectory(dstFolder.uri, StorageSource.LOCAL_FILE, "內部儲存空間/目的")
        assertTrue(dstItemsAfterMove.any { it.name == "notes.txt" })
        assertTrue(dstItemsAfterMove.any { it.name == "notes (1).txt" })

        // 5. Move to trash & restore
        val targetForTrash = dstItemsAfterMove.first { it.name == "notes.txt" }
        val trashedCount = repo.moveToTrash(listOf(targetForTrash), onProgress = {}).getOrThrow()
        assertEquals(1, trashedCount)
        assertFalse(File(targetForTrash.uri).exists())

        val trashEntries = repo.trashRepository.listEntries()
        assertEquals(1, trashEntries.size)
        val restoredCount = repo.restoreFromTrash(trashEntries, onProgress = {}).getOrThrow()
        assertEquals(1, restoredCount)
        assertTrue(File(targetForTrash.uri).exists())
        assertTrue(repo.trashRepository.listEntries().isEmpty())

        // 6. Compress to ZIP, inspect, extract
        val zipItems = repo.listDirectory(dstFolder.uri, StorageSource.LOCAL_FILE, "內部儲存空間/目的")
        repo.compressToZip(
            items = zipItems,
            destParentUri = rootDir.absolutePath,
            destSource = StorageSource.LOCAL_FILE,
            zipName = "archive_test",
            onProgress = {}
        ).getOrThrow()

        val rootItems = repo.listDirectory(rootDir.absolutePath, StorageSource.LOCAL_FILE, "內部儲存空間")
        val zipItem = rootItems.first { it.name == "archive_test.zip" }
        val zipEntries = repo.inspectZip(zipItem).getOrThrow()
        assertEquals(2, zipEntries.size)

        val extractedCount = repo.extractZip(
            item = zipItem,
            destParentUri = rootDir.absolutePath,
            destSource = StorageSource.LOCAL_FILE,
            folderName = "extracted_out",
            onProgress = {}
        ).getOrThrow()
        assertEquals(2, extractedCount)
        assertEquals(
            "Hello AetherFiles v0.1.2",
            File(rootDir, "extracted_out/notes.txt").readText()
        )
    }

    @Test
    fun listDirectoryDetailed_detectsAndroidDataRestrictionForOtherPackages() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val trashDir = tempFolder.newFolder("restrict_trash")
        val repo = FileRepository(app, TrashRepository(trashDir))

        val simulatedRestricted = File(tempFolder.root, "Android/data/com.other.app").apply { mkdirs() }
        val result = repo.listDirectoryDetailed(
            parentUri = simulatedRestricted.absolutePath,
            source = StorageSource.LOCAL_FILE,
            parentDisplayPath = "內部儲存空間/Android/data/com.other.app"
        )

        assertNotNull(result.restriction)
        assertEquals(DirectoryRestrictionType.ANDROID_DATA_OR_OBB, result.restriction?.type)
        assertTrue(result.restriction?.canTrySaf == true)
    }
}
