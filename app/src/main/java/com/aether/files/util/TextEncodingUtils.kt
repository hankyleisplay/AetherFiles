package com.aether.files.util

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

data class DecodedText(
    val content: String,
    val charset: Charset,
    val charsetName: String,
    val hasBom: Boolean
)

object TextEncodingUtils {
    private val UTF8 = Charsets.UTF_8
    private val UTF16_LE = Charsets.UTF_16LE
    private val UTF16_BE = Charsets.UTF_16BE
    private val BIG5 = runCatching { Charset.forName("Big5") }.getOrElse { Charsets.ISO_8859_1 }
    private val GBK = runCatching { Charset.forName("GBK") }.getOrElse { Charsets.ISO_8859_1 }

    fun decode(bytes: ByteArray): DecodedText {
        if (bytes.isEmpty()) {
            return DecodedText("", UTF8, "UTF-8", hasBom = false)
        }
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            val text = String(bytes, 3, bytes.size - 3, UTF8)
            return DecodedText(text, UTF8, "UTF-8 (BOM)", hasBom = true)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            val text = String(bytes, 2, bytes.size - 2, UTF16_LE)
            return DecodedText(text, UTF16_LE, "UTF-16LE", hasBom = true)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            val text = String(bytes, 2, bytes.size - 2, UTF16_BE)
            return DecodedText(text, UTF16_BE, "UTF-16BE", hasBom = true)
        }

        decodeStrict(bytes, UTF8)?.let {
            return DecodedText(it, UTF8, "UTF-8", hasBom = false)
        }
        decodeStrict(bytes, BIG5)?.let {
            return DecodedText(it, BIG5, "Big5", hasBom = false)
        }
        decodeStrict(bytes, GBK)?.let {
            return DecodedText(it, GBK, "GBK", hasBom = false)
        }
        return DecodedText(String(bytes, Charsets.ISO_8859_1), Charsets.ISO_8859_1, "ISO-8859-1", hasBom = false)
    }

    fun encode(content: String, charset: Charset = UTF8, includeBom: Boolean = false): ByteArray {
        val body = content.toByteArray(charset)
        if (!includeBom) return body
        val bom = when (charset) {
            UTF8 -> byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
            UTF16_LE -> byteArrayOf(0xFF.toByte(), 0xFE.toByte())
            UTF16_BE -> byteArrayOf(0xFE.toByte(), 0xFF.toByte())
            else -> ByteArray(0)
        }
        return bom + body
    }

    fun replaceAll(
        source: String,
        query: String,
        replacement: String,
        ignoreCase: Boolean = true
    ): Pair<String, Int> {
        if (query.isEmpty()) return source to 0
        val regex = Regex(Regex.escape(query), if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet())
        var count = 0
        val result = regex.replace(source) {
            count++
            Regex.escapeReplacement(replacement)
        }
        return result to count
    }

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? {
        return runCatching {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrNull()
    }
}
