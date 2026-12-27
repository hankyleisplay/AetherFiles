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
    fun decodeFileUriToPath_decodesFileToUriOutput() {
        // Regression: File.toURI() yields "file:/..." (single slash) with
        // percent-encoded spaces/CJK; treating it as a literal path made
        // ExoPlayer report ERROR_CODE_IO_FILE_NOT_FOUND.
        val file = File("/storage/emulated/0/Download/AetherFiles 測試影片.mp4")
        assertEquals(file.path, PathUtils.decodeFileUriToPath(file.toURI().toString()))
        assertEquals(
            "/storage/emulated/0/Download/a+b.mp3",
            PathUtils.decodeFileUriToPath("file:///storage/emulated/0/Download/a+b.mp3")
        )
        assertEquals("/plain/path.mp4", PathUtils.decodeFileUriToPath("/plain/path.mp4"))
        assertEquals(
            "content://media/external/video/media/42",
            PathUtils.decodeFileUriToPath("content://media/external/video/media/42")
        )
    }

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
            rootLabel = "內部儲存空間",
            rootPath = "/storage/emulated/0",
            currentPath = "/storage/emulated/0/Download/2026",
            source = StorageSource.LOCAL_FILE
        )
        assertEquals(listOf("內部儲存空間", "Download", "2026"), crumbs.map { it.label })
        assertEquals(
            listOf("/storage/emulated/0", "/storage/emulated/0/Download", "/storage/emulated/0/Download/2026"),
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

    @Test
    fun detectDirectoryRestriction_handlesAndroidDataObbOwnPackageApiLevelAndRootPaths() {
        val ownPkg = "com.aether.files"

        val dataRoot = PathUtils.detectDirectoryRestriction("/storage/emulated/0/Android/data", ownPkg, isAndroid11OrHigher = true)
        assertNotNull(dataRoot)
        assertEquals(com.aether.files.model.DirectoryRestrictionType.ANDROID_DATA_OR_OBB, dataRoot?.type)
        assertTrue(dataRoot?.canTrySaf == true)

        val otherData = PathUtils.detectDirectoryRestriction("/storage/emulated/0/Android/data/com.other.app", ownPkg, isAndroid11OrHigher = true)
        assertNotNull(otherData)
        assertEquals(com.aether.files.model.DirectoryRestrictionType.ANDROID_DATA_OR_OBB, otherData?.type)
        assertTrue(otherData?.canTrySaf == true)

        val otherObb = PathUtils.detectDirectoryRestriction("/storage/emulated/0/Android/obb/com.other.app", ownPkg, isAndroid11OrHigher = true)
        assertNotNull(otherObb)
        assertEquals(com.aether.files.model.DirectoryRestrictionType.ANDROID_DATA_OR_OBB, otherObb?.type)
        assertTrue(otherObb?.canTrySaf == true)

        assertNull(
            PathUtils.detectDirectoryRestriction("/storage/emulated/0/Android/data/$ownPkg", ownPkg, isAndroid11OrHigher = true)
        )
        assertNull(
            PathUtils.detectDirectoryRestriction("/storage/emulated/0/Android/data/com.other.app", ownPkg, isAndroid11OrHigher = false)
        )
        assertNull(
            PathUtils.detectDirectoryRestriction("/storage/emulated/0/Download", ownPkg, isAndroid11OrHigher = true)
        )

        val privateData = PathUtils.detectDirectoryRestriction("/data/data/$ownPkg", ownPkg, isAndroid11OrHigher = true)
        assertNotNull(privateData)
        assertEquals(com.aether.files.model.DirectoryRestrictionType.APP_PRIVATE_ROOT_REQUIRED, privateData?.type)
        assertFalse(privateData?.canTrySaf == true)

        val privateUser = PathUtils.detectDirectoryRestriction("/data/user/0/com.other.app", ownPkg, isAndroid11OrHigher = false)
        assertNotNull(privateUser)
        assertEquals(com.aether.files.model.DirectoryRestrictionType.APP_PRIVATE_ROOT_REQUIRED, privateUser?.type)
        assertFalse(privateUser?.canTrySaf == true)
    }
}
