package com.aether.files.archive

import com.aether.files.analysis.StorageAnalyzer
import com.aether.files.util.HashUtils
import kotlinx.coroutines.test.runTest
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream

class ArchiveAndHashTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun zipPasswordRoundTripAndWrongPasswordRejection() = runTest {
        val src = tempFolder.newFile("secret.txt").apply { writeText("AetherFiles AES-256 test") }
        val zipFile = File(tempFolder.root, "protected.zip")

        ArchiveEngine.compressToZip(listOf(src), zipFile, password = "MyPassword123")
        val entries = ArchiveEngine.listEntries(zipFile, password = "MyPassword123")
        assertEquals(1, entries.size)
        assertTrue(entries.first().isEncrypted)

        val outDir = tempFolder.newFolder("extracted_ok")
        ArchiveEngine.extractAll(zipFile, outDir, password = "MyPassword123")
        assertEquals("AetherFiles AES-256 test", File(outDir, "secret.txt").readText())

        val badDir = tempFolder.newFolder("extracted_bad")
        try {
            ArchiveEngine.extractAll(zipFile, badDir, password = "WrongPassword")
            fail("Expected ArchivePasswordRequiredException for wrong password")
        } catch (_: ArchivePasswordRequiredException) {
            // expected
        }
    }

    @Test
    fun tarGzListSingleAndAllExtract() = runTest {
        val tarGz = File(tempFolder.root, "bundle.tar.gz")
        TarArchiveOutputStream(GzipCompressorOutputStream(FileOutputStream(tarGz))).use { tos ->
            val data = "hello tar.gz".toByteArray(Charsets.UTF_8)
            val entry = TarArchiveEntry("docs/readme.txt").apply { size = data.size.toLong() }
            tos.putArchiveEntry(entry)
            tos.write(data)
            tos.closeArchiveEntry()
        }

        val listed = ArchiveEngine.listEntries(tarGz)
        assertEquals(1, listed.size)
        assertEquals("docs/readme.txt", listed.first().name)

        val singleDir = tempFolder.newFolder("single_tar")
        val extracted = ArchiveEngine.extractSingleEntry(tarGz, "docs/readme.txt", singleDir)
        assertEquals("hello tar.gz", extracted.readText())
    }

    @Test
    fun rarFormatThrowsHonestUnsupportedException() = runTest {
        val rar = tempFolder.newFile("sample.rar")
        try {
            ArchiveEngine.listEntries(rar)
            fail("Expected UnsupportedProprietaryArchiveException")
        } catch (e: UnsupportedProprietaryArchiveException) {
            assertTrue(e.message.orEmpty().contains("RAR"))
        }
    }

    @Test
    fun hashUtilsAndStorageAnalyzerDetectDuplicatesAndLargeFiles() = runTest {
        val root = tempFolder.newFolder("scan_root")
        val subA = File(root, "subA").apply { mkdirs() }
        val subB = File(root, "subB").apply { mkdirs() }
        val content = "Duplicate payload 1234567890".repeat(20)
        val f1 = File(subA, "dup1.txt").apply { writeText(content) }
        val f2 = File(subB, "dup2.txt").apply { writeText(content) }
        File(subA, "unique.txt").writeText("unique content")

        val h1 = HashUtils.computeFileHashes(f1)
        val h2 = HashUtils.computeFileHashes(f2)
        assertEquals(h1.sha256, h2.sha256)
        assertEquals(32, h1.md5.length)
        assertEquals(40, h1.sha1.length)
        assertEquals(64, h1.sha256.length)

        val report = StorageAnalyzer.analyze(root, largeFileThresholdBytes = 100L)
        assertEquals(1, report.duplicateGroups.size)
        assertEquals(2, report.duplicateGroups.first().files.size)
        assertTrue(report.largeFiles.size >= 2)
    }
}
