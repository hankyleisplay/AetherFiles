package com.aether.files.data

import android.content.Context
import java.io.File

object LegacyDemoCleanup {
    val LEGACY_DEMO_ENTRIES: Set<String> = setOf(
        "歡迎使用 AetherFiles.txt",
        "Aether 筆記",
        "Aether 範例",
        "範例壓縮包.zip"
    )

    fun cleanupLegacyWorkspaces(context: Context): Int {
        val candidates = buildList {
            runCatching { context.getExternalFilesDir(null) }.getOrNull()?.let(::add)
            runCatching { File(context.filesDir, "workspace") }.getOrNull()?.let(::add)
        }
        return cleanupInDirectories(candidates)
    }

    /**
     * Deletes only the 4 known legacy demo entries directly inside [dirs],
     * verifying canonical parent containment so user files and recycle bin data are never touched.
     */
    fun cleanupInDirectories(dirs: List<File>): Int {
        var removedCount = 0
        val seenDirs = mutableSetOf<String>()

        for (dir in dirs) {
            val canonicalDir = runCatching { dir.canonicalFile }.getOrNull() ?: continue
            if (!canonicalDir.exists() || !canonicalDir.isDirectory) continue
            if (!seenDirs.add(canonicalDir.path)) continue

            val prefix = if (canonicalDir.path.endsWith(File.separator)) {
                canonicalDir.path
            } else {
                "${canonicalDir.path}${File.separator}"
            }

            for (entryName in LEGACY_DEMO_ENTRIES) {
                val target = File(canonicalDir, entryName)
                if (!target.exists()) continue
                val canonicalTarget = runCatching { target.canonicalFile }.getOrNull() ?: continue
                if (!canonicalTarget.path.startsWith(prefix)) continue
                if (canonicalTarget.parentFile?.path != canonicalDir.path) continue

                val deleted = runCatching {
                    if (canonicalTarget.isDirectory) {
                        canonicalTarget.deleteRecursively()
                    } else {
                        canonicalTarget.delete()
                    }
                }.getOrDefault(false)
                if (deleted) {
                    removedCount++
                }
            }
        }
        return removedCount
    }
}
