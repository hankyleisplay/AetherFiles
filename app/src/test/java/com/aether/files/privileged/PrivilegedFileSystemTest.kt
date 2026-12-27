package com.aether.files.privileged

import com.aether.files.model.StorageSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivilegedFileSystemTest {
    @Test
    fun shellQuoteEscapesSingleQuotesAndSpaces() {
        assertEquals("'/storage/emulated/0/My Folder'", PrivilegedFileSystem.shellQuote("/storage/emulated/0/My Folder"))
        assertEquals("'it'\"'\"'s here'", PrivilegedFileSystem.shellQuote("it's here"))
    }

    @Test
    fun parseLsLongOutputHandlesDirectoriesFilesSymlinksAndHidden() {
        val sample = """
            total 16
            drwxr-xr-x 2 root system 4096 2026-12-27 10:15 app
            -rw-r--r-- 1 shell shell 1234 2026-12-27 09:00 notes.txt
            -rw------- 1 shell shell 55 2026-12-27 08:00 .secret
            lrwxrwxrwx 1 root root 11 2026-12-27 07:00 sdcard -> /storage/self/primary
        """.trimIndent()

        val withoutHidden = PrivilegedFileSystem.parseLsLongOutput(sample, "/", StorageSource.SHIZUKU, includeHidden = false)
        assertEquals(3, withoutHidden.size)
        val appDir = withoutHidden.first { it.name == "app" }
        assertTrue(appDir.isDirectory)
        assertEquals("drwxr-xr-x", appDir.permissions)
        assertEquals("root:system", appDir.owner)

        val note = withoutHidden.first { it.name == "notes.txt" }
        assertFalse(note.isDirectory)
        assertEquals(1234L, note.sizeBytes)

        val link = withoutHidden.first { it.name == "sdcard" }
        assertEquals("/storage/self/primary", link.symlinkTarget)

        val withHidden = PrivilegedFileSystem.parseLsLongOutput(sample, "/", StorageSource.ROOT, includeHidden = true)
        assertEquals(4, withHidden.size)
        assertTrue(withHidden.any { it.name == ".secret" && it.source == StorageSource.ROOT })
    }

    @Test
    fun isSystemCriticalPathFlagsProtectedDirectories() {
        assertTrue(PrivilegedFileSystem.isSystemCriticalPath("/"))
        assertTrue(PrivilegedFileSystem.isSystemCriticalPath("/system/bin"))
        assertTrue(PrivilegedFileSystem.isSystemCriticalPath("/data/data/com.example"))
        assertFalse(PrivilegedFileSystem.isSystemCriticalPath("/storage/emulated/0/Download"))
    }

    @Test
    fun evaluateShizukuStatusMatchesAllStates() {
        assertEquals(ShizukuStatus.NOT_INSTALLED, PrivilegedShellManager.evaluateShizukuStatus(false, false, false))
        assertEquals(ShizukuStatus.NOT_RUNNING, PrivilegedShellManager.evaluateShizukuStatus(true, false, false))
        assertEquals(ShizukuStatus.UNAUTHORIZED, PrivilegedShellManager.evaluateShizukuStatus(true, true, false))
        assertEquals(ShizukuStatus.AUTHORIZED, PrivilegedShellManager.evaluateShizukuStatus(true, true, true))
    }

    @Test
    fun dangerousCommandDetectorCatchesDestructiveCommands() {
        assertTrue(DangerousCommandDetector.analyze("rm -rf /").isDangerous)
        assertTrue(DangerousCommandDetector.analyze("rm -fr /system").isDangerous)
        assertTrue(DangerousCommandDetector.analyze("dd if=/dev/zero of=/dev/block/sda").isDangerous)
        assertTrue(DangerousCommandDetector.analyze("chmod -R 000 /").isDangerous)
        assertFalse(DangerousCommandDetector.analyze("ls -la /storage/emulated/0").isDangerous)
        assertFalse(DangerousCommandDetector.analyze("rm temp_note.txt").isDangerous)
    }
}
