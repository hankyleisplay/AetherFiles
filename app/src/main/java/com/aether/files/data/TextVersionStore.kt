package com.aether.files.data

import java.io.File
import java.security.MessageDigest

data class TextVersionEntry(
    val id: String,
    val savedAtMillis: Long,
    val sizeBytes: Long
)

/**
 * 本機文字版本紀錄：每次存檔前把舊內容快照到 App 私有目錄，
 * 使用者可在編輯器內預覽並還原，不必去找同目錄的 .bak。
 * .bak 仍依設定保留，兩者互不取代。
 */
class TextVersionStore(private val baseDir: File) {

    private fun dirFor(itemKey: String): File {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(itemKey.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(baseDir, hash.take(32))
    }

    fun listVersions(itemKey: String): List<TextVersionEntry> {
        val dir = dirFor(itemKey)
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".txt") } ?: return emptyList()
        return files.mapNotNull { f ->
            val ts = f.name.removeSuffix(".txt").toLongOrNull() ?: return@mapNotNull null
            TextVersionEntry(id = f.name, savedAtMillis = ts, sizeBytes = f.length())
        }.sortedByDescending { it.savedAtMillis }
    }

    /** 存一份快照；內容與最新版本相同時不重複存。回傳是否真的新增。 */
    fun snapshot(itemKey: String, text: String, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val dir = dirFor(itemKey)
        if (!dir.exists()) dir.mkdirs()
        val latest = listVersions(itemKey).firstOrNull()
        if (latest != null) {
            val latestText = runCatching { File(dir, latest.id).readText(Charsets.UTF_8) }.getOrNull()
            if (latestText == text) return false
        }
        var ts = nowMillis
        var target = File(dir, "$ts.txt")
        while (target.exists()) {
            ts += 1
            target = File(dir, "$ts.txt")
        }
        target.writeText(text, Charsets.UTF_8)
        prune(itemKey)
        return true
    }

    fun readVersion(itemKey: String, entry: TextVersionEntry): String? {
        val f = File(dirFor(itemKey), entry.id)
        if (!f.isFile) return null
        return runCatching { f.readText(Charsets.UTF_8) }.getOrNull()
    }

    private fun prune(itemKey: String) {
        val versions = listVersions(itemKey)
        if (versions.size <= MAX_VERSIONS) return
        val dir = dirFor(itemKey)
        versions.drop(MAX_VERSIONS).forEach { runCatching { File(dir, it.id).delete() } }
    }

    companion object {
        const val MAX_VERSIONS = 30
    }
}
