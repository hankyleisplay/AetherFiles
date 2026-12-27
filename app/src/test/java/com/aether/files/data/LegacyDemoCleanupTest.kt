package com.aether.files.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LegacyDemoCleanupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun cleanupInDirectories_removesOnlyKnownLegacyDemoEntriesAndPreservesUserData() {
        val externalDir = tempFolder.newFolder("external_files")
        val filesWorkspace = tempFolder.newFolder("internal_workspace")
        val trashDir = File(filesWorkspace, "aether_trash").apply { mkdirs() }
        val trashPayload = File(trashDir, "keep_trash_item.bin").apply { writeText("trash data") }

        // Legacy demo items in externalDir
        val welcomeTxt = File(externalDir, "歡迎使用 AetherFiles.txt").apply { writeText("welcome") }
        val notesDir = File(externalDir, "Aether 筆記").apply { mkdirs() }
        File(notesDir, "note.md").writeText("demo note")
        val samplesDir = File(externalDir, "Aether 範例").apply { mkdirs() }
        File(samplesDir, "sample.txt").writeText("demo sample")
        val sampleZip = File(externalDir, "範例壓縮包.zip").apply { writeText("zipbytes") }

        // User items in both directories (must NOT be deleted)
        val userFile = File(externalDir, "我的重要文件.txt").apply { writeText("user content") }
        val userDir = File(externalDir, "工作資料").apply { mkdirs() }
        val nestedSameName = File(userDir, "歡迎使用 AetherFiles.txt").apply { writeText("nested user file") }
        val userFileInInternal = File(filesWorkspace, "使用者備份.zip").apply { writeText("backup") }
        val internalWelcome = File(filesWorkspace, "歡迎使用 AetherFiles.txt").apply { writeText("old welcome") }

        // Include duplicate reference to externalDir to verify deduplication
        val removed = LegacyDemoCleanup.cleanupInDirectories(
            listOf(externalDir, externalDir, filesWorkspace)
        )

        assertEquals(5, removed)
        assertFalse(welcomeTxt.exists())
        assertFalse(notesDir.exists())
        assertFalse(samplesDir.exists())
        assertFalse(sampleZip.exists())
        assertFalse(internalWelcome.exists())

        assertTrue(userFile.exists())
        assertTrue(userDir.exists())
        assertTrue(nestedSameName.exists())
        assertTrue(userFileInInternal.exists())
        assertTrue(trashDir.exists())
        assertTrue(trashPayload.exists())
    }

    @Test
    fun cleanupInDirectories_isIdempotentAndSkipsMissingOrFilePaths() {
        val emptyDir = tempFolder.newFolder("empty_dir")
        val missingDir = File(tempFolder.root, "does_not_exist")
        val regularFile = tempFolder.newFile("not_a_dir.txt")

        assertEquals(0, LegacyDemoCleanup.cleanupInDirectories(listOf(emptyDir, missingDir, regularFile)))
        assertEquals(0, LegacyDemoCleanup.cleanupInDirectories(listOf(emptyDir)))
    }
}
