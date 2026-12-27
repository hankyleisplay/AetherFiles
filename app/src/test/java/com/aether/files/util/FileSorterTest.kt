package com.aether.files.util

import com.aether.files.model.FileCategory
import com.aether.files.model.FileItem
import com.aether.files.model.SortConfig
import com.aether.files.model.SortField
import com.aether.files.model.SortOrder
import com.aether.files.model.StorageSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileSorterTest {
    private fun item(
        name: String,
        isDir: Boolean = false,
        size: Long = 0L,
        modified: Long = 0L
    ): FileItem = FileItem(
        id = name,
        name = name,
        uri = "/root/$name",
        parentUri = "/root",
        displayPath = "root/$name",
        isDirectory = isDir,
        sizeBytes = size,
        lastModifiedMillis = modified,
        mimeType = if (isDir) "vnd.android.document/directory" else FileClassifier.mimeTypeFor(name),
        category = FileClassifier.classify(name, isDirectory = isDir),
        source = StorageSource.LOCAL_FILE
    )

    @Test
    fun sort_placesDirectoriesFirstInBothDirections() {
        val items = listOf(
            item("a_file.txt", size = 100),
            item("z_folder", isDir = true),
            item("b_folder", isDir = true),
            item("c_file.txt", size = 500)
        )

        val asc = FileSorter.sort(items, SortConfig(SortField.NAME, SortOrder.ASCENDING))
        assertEquals(listOf("b_folder", "z_folder", "a_file.txt", "c_file.txt"), asc.map { it.name })

        val desc = FileSorter.sort(items, SortConfig(SortField.NAME, SortOrder.DESCENDING))
        assertEquals(listOf("z_folder", "b_folder", "c_file.txt", "a_file.txt"), desc.map { it.name })
    }

    @Test
    fun sort_usesNaturalNumericOrder() {
        val items = listOf(
            item("img10.png"),
            item("img2.png"),
            item("IMG1.png"),
            item("img02.png"),
            item("img20.png")
        )
        val sorted = FileSorter.sort(items, SortConfig(SortField.NAME, SortOrder.ASCENDING))
        assertEquals(
            listOf("IMG1.png", "img2.png", "img02.png", "img10.png", "img20.png"),
            sorted.map { it.name }
        )
    }

    @Test
    fun sort_bySizeAndDateWithTiebreaker() {
        val items = listOf(
            item("b.bin", size = 200, modified = 1000L),
            item("a.bin", size = 200, modified = 3000L),
            item("small.bin", size = 50, modified = 2000L),
            item("huge.bin", size = 900, modified = 500L)
        )

        val bySizeAsc = FileSorter.sort(items, SortConfig(SortField.SIZE, SortOrder.ASCENDING))
        assertEquals(listOf("small.bin", "a.bin", "b.bin", "huge.bin"), bySizeAsc.map { it.name })

        val bySizeDesc = FileSorter.sort(items, SortConfig(SortField.SIZE, SortOrder.DESCENDING))
        assertEquals(listOf("huge.bin", "a.bin", "b.bin", "small.bin"), bySizeDesc.map { it.name })

        val byDateDesc = FileSorter.sort(items, SortConfig(SortField.DATE, SortOrder.DESCENDING))
        assertEquals(listOf("a.bin", "small.bin", "b.bin", "huge.bin"), byDateDesc.map { it.name })
    }

    @Test
    fun filterByName_isTrimmedAndCaseInsensitive() {
        val items = listOf(
            item("Aether_Notes.md"),
            item("Holiday_Photo.jpg"),
            item("aether_logo.png")
        )
        assertEquals(3, FileSorter.filterByName(items, "   ").size)
        assertEquals(
            listOf("Aether_Notes.md", "aether_logo.png"),
            FileSorter.filterByName(items, "  AETHER ").map { it.name }
        )
        assertTrue(FileSorter.filterByName(items, "missing").isEmpty())
    }

    @Test
    fun naturalCompare_handlesLargeNumbersWithoutOverflow() {
        assertTrue(FileSorter.naturalCompare("f999999999999999999999.txt", "f1000000000000000000000.txt") < 0)
    }

    @Test
    fun filterHidden_hidesDotfilesByDefaultAndShowsWhenEnabled() {
        val items = listOf(
            item(".nomedia"),
            item(".hidden_dir", isDir = true),
            item("Documents", isDir = true),
            item("report.pdf")
        )
        assertEquals(
            listOf("Documents", "report.pdf"),
            FileSorter.filterHidden(items, showHidden = false).map { it.name }
        )
        assertEquals(
            listOf(".nomedia", ".hidden_dir", "Documents", "report.pdf"),
            FileSorter.filterHidden(items, showHidden = true).map { it.name }
        )
    }
}
