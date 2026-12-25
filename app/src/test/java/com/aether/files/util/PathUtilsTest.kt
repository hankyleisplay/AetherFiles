package com.aether.files.util

import com.aether.files.model.StorageSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PathUtilsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun normalizePath_collapsesSlashesAndResolvesDots() {
        assertEquals("/a/c", PathUtils.normalizePath("/a//b/.././c/"))
        assertEquals("/", PathUtils.normalizePath("///./"))
        assertEquals("sub/file.txt", PathUtils.normalizePath("sub\\dir\\..\\file.txt"))
        assertEquals(".", PathUtils.normalizePath("./a/.."))
    }

    @Test
    fun buildBreadcrumbsFromPath_buildsNestedSegments() {
        val crumbs = PathUtils.buildBreadcrumbsFromPath(
            rootLabel = "Aether 空間",
            rootPath = "/data/workspace",
            currentPath = "/data/workspace/Notes/2026",
            source = StorageSource.LOCAL_FILE
        )
        assertEquals(listOf("Aether 空間", "Notes", "2026"), crumbs.map { it.label })
        assertEquals(
            listOf("/data/workspace", "/data/workspace/Notes", "/data/workspace/Notes/2026"),
            crumbs.map { it.uri }
        )
    }

    @Test
    fun validateFileName_rejectsInvalidNames() {
        assertNotNull(PathUtils.validateFileName(""))
        assertNotNull(PathUtils.validateFileName("   "))
        assertNotNull(PathUtils.validateFileName("."))
        assertNotNull(PathUtils.validateFileName(".."))
        assertNotNull(PathUtils.validateFileName("a/b"))
        assertNotNull(PathUtils.validateFileName("a\\b"))
        assertNotNull(PathUtils.validateFileName("bad\u0000name"))
        assertNotNull(PathUtils.validateFileName("a".repeat(256)))

        assertNull(PathUtils.validateFileName("我的文件 2026.pdf"))
        assertNull(PathUtils.validateFileName(".nomedia"))
    }

    @Test
    fun resolveConflictName_handlesFilesFoldersDotfilesAndCaseCollisions() {
        val existing = setOf("report.pdf", "Report (1).pdf", "Photos", ".env")

        assertEquals("report (2).pdf", PathUtils.resolveConflictName("report.pdf", existing, isDirectory = false))
        assertEquals("photos (1)", PathUtils.resolveConflictName("photos", existing, isDirectory = true))
        assertEquals(".env (1)", PathUtils.resolveConflictName(".env", existing, isDirectory = false))
        assertEquals("fresh.txt", PathUtils.resolveConflictName("fresh.txt", existing, isDirectory = false))
    }

    @Test
    fun isSameOrDescendantPath_detectsSelfAndNestedSubdirs() {
        assertTrue(PathUtils.isSameOrDescendantPath("/root/dir", "/root/dir"))
        assertTrue(PathUtils.isSameOrDescendantPath("/root/dir", "/root/dir/sub/deep"))
        assertFalse(PathUtils.isSameOrDescendantPath("/root/dir", "/root/dir2"))
        assertFalse(PathUtils.isSameOrDescendantPath("/root/dir/sub", "/root/dir"))
    }

    @Test
    fun resolveSafeZipEntryFile_allowsNestedAndBlocksZipSlip() {
        val destDir = tempFolder.newFolder("extract")
        val ok = PathUtils.resolveSafeZipEntryFile(destDir, "folder/sub/hello.txt")
        assertTrue(ok.canonicalPath.startsWith(destDir.canonicalPath + File.separator))

        val attacks = listOf(
            "../evil.txt",
            "folder/../../evil.txt",
            "/etc/passwd",
            "C:\\Windows\\system32\\cmd.exe",
            "sub/..\\../escape.txt"
        )
        for (attack in attacks) {
            var threw = false
            try {
                PathUtils.resolveSafeZipEntryFile(destDir, attack)
            } catch (_: SecurityException) {
                threw = true
            }
            assertTrue("Expected SecurityException for $attack", threw)
        }
    }
}
