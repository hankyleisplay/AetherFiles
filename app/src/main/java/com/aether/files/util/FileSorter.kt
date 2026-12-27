package com.aether.files.util

import com.aether.files.model.FileItem
import com.aether.files.model.SortConfig
import com.aether.files.model.SortField
import com.aether.files.model.SortOrder

object FileSorter {
    fun sort(items: List<FileItem>, config: SortConfig): List<FileItem> {
        val comparator = Comparator<FileItem> { left, right ->
            // Folders always appear before files regardless of sort field or order
            if (left.isDirectory != right.isDirectory) {
                return@Comparator if (left.isDirectory) -1 else 1
            }

            val primary = when (config.field) {
                SortField.NAME -> naturalCompare(left.name, right.name)
                SortField.SIZE -> left.sizeBytes.compareTo(right.sizeBytes)
                SortField.DATE -> left.lastModifiedMillis.compareTo(right.lastModifiedMillis)
            }

            val ordered = if (config.order == SortOrder.ASCENDING) primary else -primary
            if (ordered != 0) ordered else naturalCompare(left.name, right.name)
        }
        return items.sortedWith(comparator)
    }

    fun filterByName(items: List<FileItem>, query: String): List<FileItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return items
        return items.filter { it.name.contains(trimmed, ignoreCase = true) }
    }

    fun filterHidden(items: List<FileItem>, showHidden: Boolean): List<FileItem> {
        if (showHidden) return items
        return items.filterNot { it.name.startsWith(".") }
    }

    /**
     * Case-insensitive natural alphanumeric comparison so "img2.png" sorts before "img10.png".
     * Handles arbitrarily long digit sequences without integer overflow.
     */
    fun naturalCompare(a: String, b: String): Int {
        var i = 0
        var j = 0
        val lenA = a.length
        val lenB = b.length

        while (i < lenA && j < lenB) {
            val chA = a[i]
            val chB = b[j]

            if (chA.isDigit() && chB.isDigit()) {
                val startA = i
                while (i < lenA && a[i].isDigit()) i++
                val startB = j
                while (j < lenB && b[j].isDigit()) j++

                val numA = a.substring(startA, i)
                val numB = b.substring(startB, j)

                val trimmedA = numA.trimStart('0')
                val trimmedB = numB.trimStart('0')

                val lengthDiff = trimmedA.length.compareTo(trimmedB.length)
                if (lengthDiff != 0) return lengthDiff

                val digitDiff = trimmedA.compareTo(trimmedB)
                if (digitDiff != 0) return digitDiff

                // Same numeric value: shorter leading-zero run comes first (e.g. "1" before "01")
                val rawLenDiff = numA.length.compareTo(numB.length)
                if (rawLenDiff != 0) return rawLenDiff
            } else {
                val cmp = chA.lowercaseChar().compareTo(chB.lowercaseChar())
                if (cmp != 0) return cmp
                i++
                j++
            }
        }
        return (lenA - i).compareTo(lenB - j)
    }
}
