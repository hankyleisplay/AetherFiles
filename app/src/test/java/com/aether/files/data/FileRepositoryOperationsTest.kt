package com.aether.files.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.aether.files.model.DirectoryRestrictionType
import com.aether.files.model.OperationProgress
import com.aether.files.model.StorageSource
import com.aether.files.util.ConflictAction
import com.aether.files.util.ConflictDecision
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
        val copyProgress = mutableListOf<OperationProgress>()
        val copiedCount = repo.copyOrMoveItems(
            items = listOf(renamedItem),
            destParentUri = dstFolder.uri,
            destSource = StorageSource.LOCAL_FILE,
            isMove = false,
            onProgress = { copyProgress.add(it) }
        ).getOrThrow()
        assertEquals(1, copiedCount)
        assertTrue(copyProgress.any {
            it.bytesProcessed == renamedFile.length() && it.totalBytes == renamedFile.length()
        })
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
    fun overwriteInSameDirectoryPreservesSource() = runTest {
        val root = tempFolder.newFolder("source")
        val file = File(root, "notes.txt").apply { writeText("original") }
        val repo = FileRepository(ApplicationProvider.getApplicationContext<Application>())
        val item = repo.listDirectory(root.path, StorageSource.LOCAL_FILE, "").single()

        val result = repo.copyOrMoveItemsWithConflictPolicy(
            listOf(item), root.path, StorageSource.LOCAL_FILE, true, {}
        ) { ConflictDecision(ConflictAction.OVERWRITE) }

        assertTrue(result.isFailure)
        assertEquals("original", file.readText())
    }

    @Test
    fun failedOverwriteKeepsOldDestinationAndRemovesTemporaryCopy() = runTest {
        val source = tempFolder.newFolder("source")
        val destination = tempFolder.newFolder("destination")
        val file = File(source, "notes.txt").apply { writeText("incoming") }
        val old = File(destination, "notes.txt").apply { writeText("previous") }
        val repo = FileRepository(ApplicationProvider.getApplicationContext<Application>())
        val item = repo.listDirectory(source.path, StorageSource.LOCAL_FILE, "").single()

        val result = repo.copyOrMoveItemsWithConflictPolicy(
            listOf(item), destination.path, StorageSource.LOCAL_FILE, false, {}
        ) {
            assertTrue(file.delete())
            ConflictDecision(ConflictAction.OVERWRITE)
        }

        assertTrue(result.isFailure)
        assertEquals("previous", old.readText())
        assertEquals(listOf("notes.txt"), destination.list()?.toList())
    }

    @Test
    fun overwriteUsesExistingNameAndSkipDoesNotCountAsSuccess() = runTest {
        val source = tempFolder.newFolder("source")
        val destination = tempFolder.newFolder("destination")
        File(source, "Notes.txt").writeText("incoming")
        File(source, "skip.txt").writeText("skip me")
        val old = File(destination, "notes.txt").apply { writeText("previous") }
        val skipped = File(destination, "skip.txt").apply { writeText("keep me") }
        val repo = FileRepository(ApplicationProvider.getApplicationContext<Application>())
        val items = repo.listDirectory(source.path, StorageSource.LOCAL_FILE, "")
        val handled = mutableListOf<String>()

        val count = repo.copyOrMoveItemsWithConflictPolicy(
            items, destination.path, StorageSource.LOCAL_FILE,
            false, {}, { handled.add(it.name) }
        ) { name ->
            ConflictDecision(if (name == "skip.txt") ConflictAction.SKIP else ConflictAction.OVERWRITE)
        }.getOrThrow()

        assertEquals(1, count)
        assertEquals(setOf("Notes.txt", "skip.txt"), handled.toSet())
        assertEquals("incoming", old.readText())
        assertEquals("keep me", skipped.readText())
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
