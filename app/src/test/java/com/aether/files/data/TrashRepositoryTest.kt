package com.aether.files.data

import com.aether.files.model.StorageSource
import com.aether.files.model.TRASH_RETENTION_MILLIS
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TrashRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun failedOriginalRemovalKeepsIndexedBackup() = runBlocking {
        val root = tempFolder.newFolder("trash_failed_delete")
        val repo = TrashRepository(root)
        val result = runCatching {
            repo.stageStreamToTrash(
                "child.txt", "content://source/child", "content://source", "child.txt",
                StorageSource.SAF_DOCUMENT, false, 0, "text/plain",
                writePayload = { it.writeText("backup") },
                deleteOriginal = { false }
            )
        }

        assertTrue(result.isFailure)
        val entry = TrashRepository(root).listEntries().single()
        assertEquals("backup", repo.payloadFileFor(entry.id).readText())
    }

    @Test
    fun failedIndexWriteLeavesOriginalIntact() = runBlocking {
        val root = tempFolder.newFolder("trash_failed_index")
        File(root, "trash_index.json.tmp").mkdir()
        val original = File(tempFolder.newFolder("original"), "child.txt").apply { writeText("original") }
        val repo = TrashRepository(root)

        val result = runCatching {
            repo.stageFileToTrash(original, original.parent.orEmpty(), "child.txt")
        }

        assertTrue(result.isFailure)
        assertEquals("original", original.readText())
        assertTrue(repo.listEntries().isEmpty())
    }

    @Test
    fun stageRestoreAndPurgeExpired_enforces30DayRetention() = runBlocking {
        var now = 1_700_000_000_000L
        val trashDir = tempFolder.newFolder("trash_vault")
        val workDir = tempFolder.newFolder("work")
        val repo = TrashRepository(trashDir) { now }

        val file = File(workDir, "memo.txt").apply { writeText("keep me safe", Charsets.UTF_8) }
        val entry = repo.stageFileToTrash(
            sourceFile = file,
            originalParentUri = workDir.absolutePath,
            originalDisplayPath = "workspace/memo.txt"
        )
        assertFalse(file.exists())
        assertEquals(1, repo.listEntries().size)
        assertEquals(30, entry.remainingDays(now))

        // Day 29: still retained
        now += 29L * 24 * 60 * 60 * 1000
        assertEquals(0, repo.purgeExpired(now))
        assertEquals(1, repo.listEntries().size)
        assertEquals(1, repo.listEntries().first().remainingDays(now))

        // Day 30: expired and purged
        now += 1L * 24 * 60 * 60 * 1000
        assertEquals(1, repo.purgeExpired(now))
        assertTrue(repo.listEntries().isEmpty())
        assertFalse(repo.payloadFileFor(entry.id).exists())
    }

    @Test
    fun stageDirectoryAndEmptyTrash_cleansPayloads() = runBlocking {
        val now = 1_700_000_000_000L
        val trashDir = tempFolder.newFolder("trash_dir_vault")
        val workDir = tempFolder.newFolder("work_dir")
        val repo = TrashRepository(trashDir) { now }

        val folder = File(workDir, "my_folder").apply { mkdirs() }
        File(folder, "inside.txt").writeText("nested content", Charsets.UTF_8)

        val entry = repo.stageFileToTrash(
            sourceFile = folder,
            originalParentUri = workDir.absolutePath,
            originalDisplayPath = "workspace/my_folder"
        )
        assertFalse(folder.exists())
        assertTrue(entry.isDirectory)
        assertTrue(File(repo.payloadFileFor(entry.id), "inside.txt").exists())
        assertEquals(now + TRASH_RETENTION_MILLIS, entry.expiresAtMillis)

        assertEquals(1, repo.emptyTrash())
        assertTrue(repo.listEntries().isEmpty())
    }
}
