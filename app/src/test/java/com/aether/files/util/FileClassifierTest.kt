package com.aether.files.util

import com.aether.files.model.FileCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileClassifierTest {
    @Test
    fun extensionOf_handlesStandardMultiDotAndDotfiles() {
        assertEquals("jpg", FileClassifier.extensionOf("photo.JPG"))
        assertEquals("gz", FileClassifier.extensionOf("backup.tar.gz"))
        assertEquals("", FileClassifier.extensionOf(".nomedia"))
        assertEquals("", FileClassifier.extensionOf("README"))
        assertEquals("png", FileClassifier.extensionOf("/sdcard/DCIM/shot.png"))
        assertEquals("", FileClassifier.extensionOf("trailing."))
    }

    @Test
    fun classify_coversAllSixCategoriesAndOther() {
        assertEquals(FileCategory.IMAGES, FileClassifier.classify("vacation.heic"))
        assertEquals(FileCategory.IMAGES, FileClassifier.classify("cover.WEBP"))
        assertEquals(FileCategory.VIDEOS, FileClassifier.classify("clip.mp4"))
        assertEquals(FileCategory.VIDEOS, FileClassifier.classify("movie.mkv"))
        assertEquals(FileCategory.AUDIO, FileClassifier.classify("song.flac"))
        assertEquals(FileCategory.AUDIO, FileClassifier.classify("voice.m4a"))
        assertEquals(FileCategory.DOCUMENTS, FileClassifier.classify("report.pdf"))
        assertEquals(FileCategory.DOCUMENTS, FileClassifier.classify("notes.md"))
        assertEquals(FileCategory.DOCUMENTS, FileClassifier.classify("Main.kt"))
        assertEquals(FileCategory.APK, FileClassifier.classify("AetherFiles-v0.1.0.apk"))
        assertEquals(FileCategory.APK, FileClassifier.classify("bundle.xapk"))
        assertEquals(FileCategory.ARCHIVES, FileClassifier.classify("assets.zip"))
        assertEquals(FileCategory.ARCHIVES, FileClassifier.classify("data.7z"))
        assertEquals(FileCategory.OTHER, FileClassifier.classify("unknown.bin"))
    }

    @Test
    fun classify_fallsBackToMimeTypeAndTreatsFoldersAsOther() {
        assertEquals(FileCategory.IMAGES, FileClassifier.classify("blob", mimeType = "image/jpeg"))
        assertEquals(FileCategory.VIDEOS, FileClassifier.classify("blob", mimeType = "video/mp4"))
        assertEquals(FileCategory.AUDIO, FileClassifier.classify("blob", mimeType = "audio/mpeg"))
        assertEquals(FileCategory.DOCUMENTS, FileClassifier.classify("blob", mimeType = "text/plain; charset=utf-8"))
        assertEquals(FileCategory.ARCHIVES, FileClassifier.classify("blob", mimeType = "application/zip"))
        assertEquals(
            FileCategory.APK,
            FileClassifier.classify("installer", mimeType = "application/vnd.android.package-archive")
        )
        assertEquals(FileCategory.OTHER, FileClassifier.classify("photos.jpg", isDirectory = true))
    }

    @Test
    fun previewAndZipHelpers_identifySupportedFormats() {
        assertTrue(FileClassifier.isPreviewableImage("cat.png"))
        assertTrue(FileClassifier.isPreviewableImage("shot.heic"))
        assertFalse(FileClassifier.isPreviewableImage("vector.svg"))
        assertFalse(FileClassifier.isPreviewableImage("notes.txt"))

        assertTrue(FileClassifier.isPreviewableText("readme.md"))
        assertTrue(FileClassifier.isPreviewableText("config.json"))
        assertTrue(FileClassifier.isPreviewableText("LICENSE"))
        assertTrue(FileClassifier.isPreviewableText("data", mimeType = "text/csv"))
        assertFalse(FileClassifier.isPreviewableText("book.pdf"))

        assertTrue(FileClassifier.isZipArchive("archive.zip"))
        assertTrue(FileClassifier.isZipArchive("bundle", mimeType = "application/zip"))
        assertFalse(FileClassifier.isZipArchive("archive.rar"))
    }
}
