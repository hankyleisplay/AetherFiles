package com.aether.files.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

interface VaultKeyProvider {
    fun getOrCreateSecretKey(): SecretKey
}

class AndroidKeyStoreKeyProvider(
    private val keyAlias: String = "aether_files_vault_aes256_v1"
) : VaultKeyProvider {
    override fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}

class InMemoryVaultKeyProvider(rawKey: ByteArray? = null) : VaultKeyProvider {
    private val key: SecretKey = run {
        val bytes = rawKey ?: ByteArray(32).also { SecureRandom().nextBytes(it) }
        SecretKeySpec(bytes, "AES")
    }

    override fun getOrCreateSecretKey(): SecretKey = key
}

object VaultCrypto {
    private const val MAGIC = 0x41455456 // "AETV"
    private const val VERSION = 1
    private const val CHUNK_SIZE = 64 * 1024
    private const val GCM_TAG_BITS = 128
    private const val DEFAULT_PBKDF2_ITERATIONS = 100_000
    private val secureRandom = SecureRandom()

    fun generateSaltBase64(): String {
        val salt = ByteArray(16)
        secureRandom.nextBytes(salt)
        return Base64.getEncoder().encodeToString(salt)
    }

    fun hashPinBase64(pin: String, saltBase64: String, iterations: Int = DEFAULT_PBKDF2_ITERATIONS): String {
        val salt = Base64.getDecoder().decode(saltBase64)
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return Base64.getEncoder().encodeToString(factory.generateSecret(spec).encoded)
    }

    fun verifyPin(pin: String, saltBase64: String, expectedHashBase64: String, iterations: Int): Boolean {
        val actual = Base64.getDecoder().decode(hashPinBase64(pin, saltBase64, iterations))
        val expected = Base64.getDecoder().decode(expectedHashBase64)
        return MessageDigest.isEqual(actual, expected)
    }

    /**
     * Encrypts [input] into chunked AES-256-GCM frames on [output].
     * Format: MAGIC(4) | VERSION(1) | CHUNK_SIZE(4) | repeated [PLAIN_LEN(4) | IV_LEN(1) | IV | CIPHERTEXT+TAG] | EOF_MARKER(0)
     */
    fun encryptStream(
        input: InputStream,
        output: OutputStream,
        key: SecretKey
    ) {
        val dos = DataOutputStream(output)
        dos.writeInt(MAGIC)
        dos.writeByte(VERSION)
        dos.writeInt(CHUNK_SIZE)

        val buffer = ByteArray(CHUNK_SIZE)
        var chunkIndex = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            val plainChunk = if (read == buffer.size) buffer else buffer.copyOf(read)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val aad = chunkAad(chunkIndex, read)
            cipher.updateAAD(aad)
            val encrypted = cipher.doFinal(plainChunk)

            dos.writeInt(read)
            dos.writeByte(iv.size)
            dos.write(iv)
            dos.writeInt(encrypted.size)
            dos.write(encrypted)
            chunkIndex++
        }
        dos.writeInt(0)
        dos.flush()
    }

    fun decryptStream(
        input: InputStream,
        output: OutputStream,
        key: SecretKey
    ) {
        val dis = DataInputStream(input)
        val magic = dis.readInt()
        require(magic == MAGIC) { "無效的保險箱加密檔案格式" }
        val version = dis.readUnsignedByte()
        require(version == VERSION) { "不支援的保險箱檔案版本：$version" }
        dis.readInt() // chunkSize hint

        var chunkIndex = 0L
        while (true) {
            val plainLen = dis.readInt()
            if (plainLen == 0) break
            require(plainLen in 1..(16 * 1024 * 1024)) { "保險箱資料區塊長度異常" }
            val ivLen = dis.readUnsignedByte()
            val iv = ByteArray(ivLen)
            dis.readFully(iv)
            val cipherLen = dis.readInt()
            val encrypted = ByteArray(cipherLen)
            dis.readFully(encrypted)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(chunkAad(chunkIndex, plainLen))
            val plain = cipher.doFinal(encrypted)
            output.write(plain)
            chunkIndex++
        }
        output.flush()
    }

    private fun chunkAad(chunkIndex: Long, plainLen: Int): ByteArray {
        val out = ByteArray(12)
        for (i in 0..7) out[i] = ((chunkIndex ushr (56 - i * 8)) and 0xFF).toByte()
        for (i in 0..3) out[8 + i] = ((plainLen ushr (24 - i * 8)) and 0xFF).toByte()
        return out
    }
}
