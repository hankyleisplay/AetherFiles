package com.aether.files.util

import com.aether.files.data.TextVersionStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class V015FeaturesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun markdownParserParsesHeadingsBulletsAndCode() {
        val blocks = MarkdownParser.parse(
            """
            # AetherFiles v0.1.5

            ## ✨ 新功能

            - **版本紀錄**：預覽還原
            - 第二點

            1. 第一步
            2. 第二步

            ```bash
            sha256sum -c SHA256SUMS.txt
            ```
            """.trimIndent()
        )
        val headings = blocks.filterIsInstance<MarkdownBlock.Heading>()
        assertEquals(2, headings.size)
        assertEquals("AetherFiles v0.1.5", headings[0].text)
        val bullets = blocks.filterIsInstance<MarkdownBlock.Bullet>()
        assertTrue(bullets.any { it.text.contains("版本紀錄") && !it.ordered })
        assertTrue(bullets.any { it.ordered && it.number == 1 })
        val code = blocks.filterIsInstance<MarkdownBlock.CodeBlock>()
        assertEquals(1, code.size)
        assertTrue(code[0].text.contains("sha256sum"))
    }

    @Test
    fun textVersionStoreSnapshotsAndRestores() {
        val store = TextVersionStore(File(tempFolder.root, "versions"))
        val key = "LOCAL_FILE|/storage/emulated/0/筆記.txt"
        store.snapshot(key, "第一版內容")
        Thread.sleep(5)
        store.snapshot(key, "第二版內容，比較長一點")
        // 與最新版本相同不重複建立
        store.snapshot(key, "第二版內容，比較長一點")

        val versions = store.listVersions(key)
        assertEquals(2, versions.size)
        assertTrue(versions[0].savedAtMillis >= versions[1].savedAtMillis)
        assertEquals("第二版內容，比較長一點", store.readVersion(key, versions[0]))
        assertEquals("第一版內容", store.readVersion(key, versions[1]))
        assertTrue(versions[0].sizeBytes > 0L)
    }

    @Test
    fun emulatorDetectorMatchesCiAvdButNotRealDevice() {
        // CI AVD: pixel_6, system-images;android-35;google_apis;x86_64
        assertTrue(
            EmulatorDetector.isEmulator(
                fingerprint = "google/sdk_gphone64_x86_64/emu64xa:15/AE3A.240806.005/12228598:user/release-keys",
                model = "sdk_gphone64_x86_64",
                manufacturer = "Google",
                brand = "google",
                device = "emu64xa",
                product = "sdk_gphone64_x86_64"
            )
        )
        // Real Samsung tablet
        assertFalse(
            EmulatorDetector.isEmulator(
                fingerprint = "samsung/gta9pwifixx/gta9p:14/UP1A.231005.007/X210XXU2BXE4:user/release-keys",
                model = "SM-X210",
                manufacturer = "samsung",
                brand = "samsung",
                device = "gta9p",
                product = "gta9pwifixx"
            )
        )
    }
}
