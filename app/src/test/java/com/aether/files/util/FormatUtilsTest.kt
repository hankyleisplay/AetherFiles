package com.aether.files.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatUtilsTest {
    @Test
    fun formatFileSize_formatsAllUnitsAndClampsNegative() {
        assertEquals("0 B", FormatUtils.formatFileSize(-50L))
        assertEquals("0 B", FormatUtils.formatFileSize(0L))
        assertEquals("512 B", FormatUtils.formatFileSize(512L))
        assertEquals("1.5 KB", FormatUtils.formatFileSize(1536L))
        assertEquals("2.0 MB", FormatUtils.formatFileSize(2L * 1024 * 1024))
        assertEquals("12.5 GB", FormatUtils.formatFileSize((12.5 * 1024 * 1024 * 1024).toLong()))
        assertEquals("1.0 TB", FormatUtils.formatFileSize(1024L * 1024 * 1024 * 1024))
    }

    @Test
    fun formatRemainingDays_formatsExpectedLabels() {
        assertEquals("今天到期", FormatUtils.formatRemainingDays(0))
        assertEquals("今天到期", FormatUtils.formatRemainingDays(-2))
        assertEquals("剩餘 30 天", FormatUtils.formatRemainingDays(30))
        assertEquals("剩餘 7 天", FormatUtils.formatRemainingDays(7))
    }
}
