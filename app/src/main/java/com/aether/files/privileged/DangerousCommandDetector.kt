package com.aether.files.privileged

data class DangerousCommandMatch(
    val isDangerous: Boolean,
    val reason: String? = null
)

object DangerousCommandDetector {
    private val patterns: List<Pair<Regex, String>> = listOf(
        Regex("""\brm\s+[^\n]*-[^\s]*[rR][^\s]*[fF][^\n]*\s+(/+|/\*|\.\.)(\s|$|;|&|\|)""") to
            "遞迴強制刪除根目錄或系統路徑",
        Regex("""\brm\s+[^\n]*-[^\s]*[fF][^\s]*[rR][^\n]*\s+(/+|/\*|\.\.)(\s|$|;|&|\|)""") to
            "遞迴強制刪除根目錄或系統路徑",
        Regex("""\brm\s+[^\n]*-[^\s]*r[^\n]*\s+/(system|vendor|data|boot|product|odm|apex|sdcard|storage/emulated/0)(\s|/*$|/[^a-zA-Z0-9._-]|$)""") to
            "遞迴刪除重要系統或儲存根目錄",
        Regex("""\b(mkfs|mke2fs|wipefs|fdisk|parted)\b""") to "磁碟分割或格式化指令",
        Regex("""\bdd\s+[^\n]*\bof=/dev/""") to "直接寫入區塊裝置可能導致資料遺失或無法開機",
        Regex("""\b(reboot\s+bootloader|reboot\s+recovery|fastboot|flash_image)\b""") to "重啟至刷機模式或寫入系統映像",
        Regex("""\bchmod\s+(-R\s+)?(000|777)\s+/(\s|$)""") to "修改根目錄權限可能破壞系統安全或無法開機",
        Regex("""\bchown\s+-R\s+[^\n]*\s+/(\s|$)""") to "遞迴修改根目錄擁有者",
        Regex("""\b(format|su\s+-c\s+["']rm\s+-rf)""") to "高風險系統修改或刪除指令"
    )

    fun analyze(command: String): DangerousCommandMatch {
        val normalized = command.trim()
        if (normalized.isEmpty()) return DangerousCommandMatch(false)
        for ((regex, reason) in patterns) {
            if (regex.containsMatchIn(normalized)) {
                return DangerousCommandMatch(isDangerous = true, reason = reason)
            }
        }
        return DangerousCommandMatch(false)
    }
}
