package com.aether.files.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileOperationsV013Test {
    @Test
    fun textEncodingUtilsDetectsUtf8BomAndReplacesAll() {
        val text = "你好 AetherFiles\n第二行 Aether"
        val utf8BomBytes = TextEncodingUtils.encode(text, Charsets.UTF_8, includeBom = true)
        val decoded = TextEncodingUtils.decode(utf8BomBytes)
        assertEquals("UTF-8 (BOM)", decoded.charsetName)
        assertTrue(decoded.hasBom)
        assertEquals(text, decoded.content)

        val (replaced, count) = TextEncodingUtils.replaceAll("foo Bar FOO", "foo", "baz", ignoreCase = true)
        assertEquals("baz Bar baz", replaced)
        assertEquals(2, count)
    }

    @Test
    fun batchRenamerAppliesPrefixSequenceAndFlagsDuplicates() {
        val rule = BatchRenameRule(
            prefix = "trip_",
            useSequence = true,
            startNumber = 1,
            paddingDigits = 3,
            baseNameOverride = "photo"
        )
        val previews = BatchRenamer.preview(listOf("a.jpg", "b.jpg"), rule)
        assertEquals("trip_photo_001.jpg", previews[0].newName)
        assertEquals("trip_photo_002.jpg", previews[1].newName)
        assertFalse(previews.any { it.isDuplicate || it.isInvalid })

        val dupRule = BatchRenameRule(baseNameOverride = "same", useSequence = false)
        val dupPreviews = BatchRenamer.preview(listOf("1.txt", "2.txt"), dupRule)
        assertTrue(dupPreviews.all { it.isDuplicate })
    }

    @Test
    fun conflictResolverHandlesOverwriteSkipAndKeepBoth() {
        val existing = setOf("report.pdf", "report (1).pdf")
        assertEquals("report.pdf", ConflictResolver.resolveTargetName("report.pdf", existing, ConflictAction.OVERWRITE))
        assertNull(ConflictResolver.resolveTargetName("report.pdf", existing, ConflictAction.SKIP))
        assertEquals("report (2).pdf", ConflictResolver.resolveTargetName("report.pdf", existing, ConflictAction.KEEP_BOTH))
    }

    @Test
    fun fileClassifierRecognizesNewV013Extensions() {
        assertTrue(FileClassifier.isApkOrSplitContainer("app.apkm"))
        assertTrue(FileClassifier.isSplitApkContainer("bundle.xapk"))
        assertFalse(FileClassifier.isSplitApkContainer("single.apk"))
        assertTrue(FileClassifier.isPdf("manual.pdf"))
        assertTrue(FileClassifier.isVideo("clip.mkv"))
        assertTrue(FileClassifier.isAudio("track.flac"))
        assertTrue(FileClassifier.isSupportedArchive("data.tar.gz"))
        assertTrue(FileClassifier.isSupportedArchive("data.7z"))
        assertTrue(FileClassifier.isRarArchive("old.rar"))
    }
}
