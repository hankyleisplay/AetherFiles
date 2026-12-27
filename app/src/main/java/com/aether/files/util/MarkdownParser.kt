package com.aether.files.util

/** 輕量 Markdown 解析（更新說明用）：標題、粗體、斜體、清單、連結、行內程式碼、程式碼區塊、引用、分隔線、表格列。 */
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class Bullet(val text: String, val ordered: Boolean = false, val number: Int = 0) : MarkdownBlock
    data class CodeBlock(val text: String) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data object Divider : MarkdownBlock
}

object MarkdownParser {
    private val headingRegex = Regex("""^(#{1,6})\s+(.*)$""")
    private val bulletRegex = Regex("""^\s*[-*+]\s+(.*)$""")
    private val orderedRegex = Regex("""^\s*(\d+)[.)]\s+(.*)$""")

    fun parse(markdown: String): List<MarkdownBlock> {
        val blocks = mutableListOf<MarkdownBlock>()
        val lines = markdown.replace("\r\n", "\n").lines()
        var i = 0
        val paragraph = StringBuilder()
        fun flushParagraph() {
            val text = paragraph.toString().trim()
            if (text.isNotEmpty()) blocks.add(MarkdownBlock.Paragraph(text))
            paragraph.clear()
        }
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.startsWith("```") -> {
                    flushParagraph()
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        code.appendLine(lines[i]); i++
                    }
                    blocks.add(MarkdownBlock.CodeBlock(code.toString().trimEnd()))
                }
                trimmed.isEmpty() -> flushParagraph()
                headingRegex.matches(trimmed) -> {
                    flushParagraph()
                    val m = headingRegex.find(trimmed)!!
                    blocks.add(MarkdownBlock.Heading(m.groupValues[1].length, m.groupValues[2].trim()))
                }
                trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                    flushParagraph(); blocks.add(MarkdownBlock.Divider)
                }
                trimmed.startsWith(">") -> {
                    flushParagraph()
                    blocks.add(MarkdownBlock.Quote(trimmed.removePrefix(">").trim()))
                }
                bulletRegex.matches(line) -> {
                    flushParagraph()
                    blocks.add(MarkdownBlock.Bullet(bulletRegex.find(line)!!.groupValues[1].trim()))
                }
                orderedRegex.matches(line) -> {
                    flushParagraph()
                    val m = orderedRegex.find(line)!!
                    blocks.add(MarkdownBlock.Bullet(m.groupValues[2].trim(), ordered = true, number = m.groupValues[1].toIntOrNull() ?: 0))
                }
                trimmed.startsWith("|") && trimmed.endsWith("|") -> {
                    // 表格列：略過分隔列，其餘以「 · 」串接呈現
                    if (!trimmed.replace("|", "").replace("-", "").replace(":", "").isBlank()) {
                        flushParagraph()
                        val cells = trimmed.trim('|').split("|").map { it.trim() }.filter { it.isNotEmpty() }
                        blocks.add(MarkdownBlock.Bullet(cells.joinToString(" · ")))
                    }
                }
                else -> {
                    if (paragraph.isNotEmpty()) paragraph.append("\n")
                    paragraph.append(trimmed)
                }
            }
            i++
        }
        flushParagraph()
        return blocks
    }
}
