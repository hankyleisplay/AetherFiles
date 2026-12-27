package com.aether.files.util

data class BatchRenameRule(
    val prefix: String = "",
    val suffix: String = "",
    val find: String = "",
    val replace: String = "",
    val useSequence: Boolean = false,
    val baseNameOverride: String = "",
    val startNumber: Int = 1,
    val paddingDigits: Int = 2,
    val keepExtension: Boolean = true
)

data class BatchRenamePreview(
    val originalName: String,
    val newName: String,
    val isInvalid: Boolean = false,
    val isDuplicate: Boolean = false,
    val isUnchanged: Boolean = false
)

object BatchRenamer {
    private val INVALID_CHARS = setOf('/', '\\', '\u0000')

    fun preview(originalNames: List<String>, rule: BatchRenameRule): List<BatchRenamePreview> {
        val rawNames = originalNames.mapIndexed { index, original ->
            computeName(original, index, rule)
        }
        val counts = rawNames.groupingBy { it.lowercase() }.eachCount()
        return originalNames.mapIndexed { index, original ->
            val candidate = rawNames[index]
            val invalid = candidate.isBlank() ||
                candidate == "." ||
                candidate == ".." ||
                candidate.any { it in INVALID_CHARS }
            val duplicate = !invalid && (counts[candidate.lowercase()] ?: 0) > 1
            BatchRenamePreview(
                originalName = original,
                newName = candidate,
                isInvalid = invalid,
                isDuplicate = duplicate,
                isUnchanged = candidate == original
            )
        }
    }

    fun computeName(originalName: String, index: Int, rule: BatchRenameRule): String {
        val dotIndex = if (rule.keepExtension) originalName.lastIndexOf('.') else -1
        val hasExtension = dotIndex > 0 && dotIndex < originalName.lastIndex
        val stem = if (hasExtension) originalName.substring(0, dotIndex) else originalName
        val ext = if (hasExtension) originalName.substring(dotIndex) else ""

        var workingStem = if (rule.baseNameOverride.isNotBlank()) rule.baseNameOverride else stem
        if (rule.find.isNotEmpty()) {
            workingStem = workingStem.replace(rule.find, rule.replace)
        }
        val seqText = if (rule.useSequence) {
            val number = rule.startNumber + index
            number.toString().padStart(rule.paddingDigits.coerceIn(1, 6), '0')
        } else {
            ""
        }

        val combinedStem = buildString {
            append(rule.prefix)
            append(workingStem)
            if (seqText.isNotEmpty()) {
                if (isNotEmpty() && !endsWith("_") && !endsWith("-") && !endsWith(" ")) {
                    append("_")
                }
                append(seqText)
            }
            append(rule.suffix)
        }.trim()

        return if (combinedStem.isEmpty()) originalName else combinedStem + ext
    }
}
