package com.aether.files.util

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest

data class FileHashes(
    val md5: String,
    val sha1: String,
    val sha256: String
)

object HashUtils {
    private const val BUFFER_SIZE = 32 * 1024
    private const val HEX_CHARS = "0123456789abcdef"

    fun computeDigestHex(input: InputStream, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm)
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().toHexLower()
    }

    fun computeFileHashes(
        file: File,
        onCancelled: () -> Boolean = { false }
    ): FileHashes {
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        FileInputStream(file).use { stream ->
            while (true) {
                if (onCancelled()) throw InterruptedException("已取消雜湊計算")
                val read = stream.read(buffer)
                if (read <= 0) break
                md5.update(buffer, 0, read)
                sha1.update(buffer, 0, read)
                sha256.update(buffer, 0, read)
            }
        }
        return FileHashes(
            md5 = md5.digest().toHexLower(),
            sha1 = sha1.digest().toHexLower(),
            sha256 = sha256.digest().toHexLower()
        )
    }

    fun computeStreamHashes(input: InputStream): FileHashes {
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            md5.update(buffer, 0, read)
            sha1.update(buffer, 0, read)
            sha256.update(buffer, 0, read)
        }
        return FileHashes(
            md5 = md5.digest().toHexLower(),
            sha1 = sha1.digest().toHexLower(),
            sha256 = sha256.digest().toHexLower()
        )
    }

    fun computeQuickPartialHash(file: File, sampleBytes: Int = 64 * 1024): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val size = file.length()
        java.io.RandomAccessFile(file, "r").use { raf ->
            val headLen = minOf(sampleBytes.toLong(), size).toInt()
            if (headLen > 0) {
                val head = ByteArray(headLen)
                raf.readFully(head)
                digest.update(head)
            }
            if (size > sampleBytes.toLong()) {
                val tailLen = minOf(sampleBytes.toLong(), size - sampleBytes.toLong()).toInt()
                raf.seek(size - tailLen)
                val tail = ByteArray(tailLen)
                raf.readFully(tail)
                digest.update(tail)
            }
        }
        return digest.digest().toHexLower()
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHexLower()

    fun ByteArray.toHexLower(): String {
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = HEX_CHARS[v ushr 4]
            out[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(out)
    }
}
