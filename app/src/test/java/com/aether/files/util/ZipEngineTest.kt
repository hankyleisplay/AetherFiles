package com.aether.files.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipEngineTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun compressListAndExtract_roundTripsFilesNestedAndEmptyDirs() = runBlocking {
        val srcRoot = tempFolder.newFolder("src")
        val note = File(srcRoot, "hello.txt").apply { writeText("你好 AetherFiles!", Charsets.UTF_8) }
        val nested = File(srcRoot, "docs/sub").apply { mkdirs() }
        File(nested, "data.json").writeText("{\"ok\":true}", Charsets.UTF_8)
        File(srcRoot, "empty_dir").mkdirs()

        val zipFile = File(tempFolder.root, "bundle.zip")
        FileOutputStream(zipFile).use { fos ->
            val count = ZipEngine.compressFiles(
                listOf(note, File(srcRoot, "docs"), File(srcRoot, "empty_dir")),
                fos
            )
            assertEquals(3, count)
        }

        val listed = FileInputStream(zipFile).use { ZipEngine.listEntries(it) }
        assertEquals(3, listed.size)
        assertTrue(listed.any { it.name == "hello.txt" })
        assertTrue(listed.any { it.name == "docs/sub/data.json" })
        assertTrue(listed.any { it.name == "empty_dir/" && it.isDirectory })

        val outDir = tempFolder.newFolder("out")
        val extracted = FileInputStream(zipFile).use { ZipEngine.extractToDirectory(it, outDir) }
        assertEquals(3, extracted)
        assertEquals("你好 AetherFiles!", File(outDir, "hello.txt").readText(Charsets.UTF_8))
        assertEquals("{\"ok\":true}", File(outDir, "docs/sub/data.json").readText(Charsets.UTF_8))
        assertTrue(File(outDir, "empty_dir").isDirectory)
    }

    @Test
    fun extractToDirectory_rejectsMaliciousZipSlipArchive() = runBlocking {
        val maliciousBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("../../escaped.txt"))
                zos.write("pwn".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()

        val outDir = tempFolder.newFolder("safe_out")
        var blocked = false
        try {
            ZipEngine.extractToDirectory(ByteArrayInputStream(maliciousBytes), outDir)
        } catch (_: SecurityException) {
            blocked = true
        }
        assertTrue("Expected ZipSlip entry to throw SecurityException", blocked)
    }

    @Test
    fun compressEntries_respectsCoroutineCancellation() {
        val entries = (1..20).map { idx ->
            ZipInputEntry(
                relativePath = "file_$idx.txt",
                isDirectory = false,
                sizeBytes = 10L,
                openStream = { ByteArrayInputStream("0123456789".toByteArray()) }
            )
        }
        var cancelled = false
        try {
            runBlocking {
                ZipEngine.compressEntries(entries, ByteArrayOutputStream()) { _, done, _ ->
                    if (done >= 2) {
                        cancel("User cancelled")
                    }
                }
            }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue("Expected CancellationException when cancelled mid-compression", cancelled)
    }
}
