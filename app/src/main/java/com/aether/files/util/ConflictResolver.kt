package com.aether.files.util

enum class ConflictAction(val labelZh: String) {
    OVERWRITE("覆蓋"),
    SKIP("跳過"),
    KEEP_BOTH("保留兩份")
}

data class ConflictDecision(
    val action: ConflictAction,
    val applyToAll: Boolean = false
)

object ConflictResolver {
    fun generateUniqueName(desiredName: String, existingNames: Set<String>): String {
        val lowerExisting = existingNames.map { it.lowercase() }.toSet()
        if (desiredName.lowercase() !in lowerExisting) return desiredName

        val dotIndex = desiredName.lastIndexOf('.')
        val hasExt = dotIndex > 0 && dotIndex < desiredName.lastIndex
        val stem = if (hasExt) desiredName.substring(0, dotIndex) else desiredName
        val ext = if (hasExt) desiredName.substring(dotIndex) else ""

        var counter = 1
        while (counter < 10_000) {
            val candidate = "$stem ($counter)$ext"
            if (candidate.lowercase() !in lowerExisting) {
                return candidate
            }
            counter++
        }
        return "${stem}_${System.currentTimeMillis()}$ext"
    }

    fun resolveTargetName(
        desiredName: String,
        existingNames: Set<String>,
        action: ConflictAction
    ): String? {
        val hasConflict = existingNames.any { it.equals(desiredName, ignoreCase = true) }
        if (!hasConflict) return desiredName
        return when (action) {
            ConflictAction.OVERWRITE -> desiredName
            ConflictAction.SKIP -> null
            ConflictAction.KEEP_BOTH -> generateUniqueName(desiredName, existingNames)
        }
    }
}
