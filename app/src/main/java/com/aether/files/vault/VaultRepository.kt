package com.aether.files.vault

import com.aether.files.util.FileClassifier
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

class VaultRepository(
    val vaultDir: File,
    private val tempPreviewDir: File,
    private val keyProvider: VaultKeyProvider = AndroidKeyStoreKeyProvider()
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val manifestFile = File(vaultDir, "manifest.json")
    private val blobsDir = File(vaultDir, "blobs")

    fun isInitialized(): Boolean = manifestFile.exists()

    fun isBiometricEnabled(): Boolean = readManifest()?.biometricEnabled ?: false

    fun setupPin(pin: String, biometricEnabled: Boolean): Result<VaultManifest> = runCatching {
        require(pin.length >= 4) { "PIN 碼至少需要 4 位數" }
        vaultDir.mkdirs()
        blobsDir.mkdirs()
        val salt = VaultCrypto.generateSaltBase64()
        val hash = VaultCrypto.hashPinBase64(pin, salt)
        val manifest = VaultManifest(
            pinSaltBase64 = salt,
            pinHashBase64 = hash,
            biometricEnabled = biometricEnabled,
            entries = emptyList()
        )
        writeManifest(manifest)
        manifest
    }

    fun verifyPin(pin: String): Boolean {
        val manifest = readManifest() ?: return false
        return runCatching {
            VaultCrypto.verifyPin(pin, manifest.pinSaltBase64, manifest.pinHashBase64, manifest.pinIterations)
        }.getOrDefault(false)
    }

    fun setBiometricEnabled(enabled: Boolean): Result<Unit> = runCatching {
        val manifest = readManifest() ?: throw IllegalStateException("保險箱尚未初始化")
        writeManifest(manifest.copy(biometricEnabled = enabled))
    }

    fun listEntries(): List<VaultEntry> = readManifest()?.entries.orEmpty().sortedByDescending { it.addedAtMillis }

    fun importFile(sourceFile: File, deleteOriginal: Boolean): Result<VaultEntry> = runCatching {
        val manifest = readManifest() ?: throw IllegalStateException("保險箱尚未初始化")
        if (!sourceFile.exists() || !sourceFile.isFile) {
            throw IllegalArgumentException("來源檔案不存在或為資料夾")
        }
        blobsDir.mkdirs()
        val id = UUID.randomUUID().toString()
        val blobName = "$id.aetv"
        val blobFile = File(blobsDir, blobName)
        val key = keyProvider.getOrCreateSecretKey()

        FileInputStream(sourceFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                FileOutputStream(blobFile).use { fos ->
                    BufferedOutputStream(fos).use { bos ->
                        VaultCrypto.encryptStream(bis, bos, key)
                    }
                }
            }
        }

        val entry = VaultEntry(
            id = id,
            originalName = sourceFile.name,
            mimeType = FileClassifier.mimeTypeFor(sourceFile.name),
            originalSizeBytes = sourceFile.length(),
            encryptedFileName = blobName,
            addedAtMillis = System.currentTimeMillis()
        )
        writeManifest(manifest.copy(entries = listOf(entry) + manifest.entries))
        if (deleteOriginal) {
            runCatching { sourceFile.delete() }
        }
        entry
    }

    fun exportEntry(entry: VaultEntry, destDir: File, removeFromVault: Boolean): Result<File> = runCatching {
        if (!destDir.exists()) destDir.mkdirs()
        val targetFile = resolveUniqueTarget(destDir, entry.originalName)
        decryptEntryToFile(entry, targetFile)
        if (removeFromVault) {
            deleteEntry(entry)
        }
        targetFile
    }

    fun decryptForPreview(entry: VaultEntry): Result<File> = runCatching {
        tempPreviewDir.mkdirs()
        val safeName = entry.originalName.replace(Regex("[/\\\\:*?\"<>|]"), "_")
        val tempFile = File(tempPreviewDir, "${entry.id}_$safeName")
        decryptEntryToFile(entry, tempFile)
        tempFile
    }

    fun deleteEntry(entry: VaultEntry): Result<Unit> = runCatching {
        val manifest = readManifest() ?: return@runCatching
        val blobFile = File(blobsDir, entry.encryptedFileName)
        if (blobFile.exists()) blobFile.delete()
        writeManifest(manifest.copy(entries = manifest.entries.filterNot { it.id == entry.id }))
    }

    fun purgeTempPreviewFiles() {
        runCatching {
            if (tempPreviewDir.exists()) {
                tempPreviewDir.deleteRecursively()
            }
        }
    }

    private fun decryptEntryToFile(entry: VaultEntry, destFile: File) {
        val blobFile = File(blobsDir, entry.encryptedFileName)
        if (!blobFile.exists()) throw IllegalStateException("找不到加密檔案：${entry.originalName}")
        val key = keyProvider.getOrCreateSecretKey()
        FileInputStream(blobFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                FileOutputStream(destFile).use { fos ->
                    BufferedOutputStream(fos).use { bos ->
                        VaultCrypto.decryptStream(bis, bos, key)
                    }
                }
            }
        }
    }

    private fun resolveUniqueTarget(destDir: File, desired: String): File {
        val candidate = File(destDir, desired)
        if (!candidate.exists()) return candidate
        val dot = desired.lastIndexOf('.')
        val stem = if (dot > 0) desired.substring(0, dot) else desired
        val ext = if (dot > 0) desired.substring(dot) else ""
        var i = 1
        while (i < 10_000) {
            val next = File(destDir, "$stem ($i)$ext")
            if (!next.exists()) return next
            i++
        }
        return File(destDir, "${stem}_${System.currentTimeMillis()}$ext")
    }

    private fun readManifest(): VaultManifest? {
        if (!manifestFile.exists()) return null
        return runCatching {
            json.decodeFromString<VaultManifest>(manifestFile.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeManifest(manifest: VaultManifest) {
        vaultDir.mkdirs()
        val tmp = File(vaultDir, "manifest.json.tmp")
        tmp.writeText(json.encodeToString(manifest), Charsets.UTF_8)
        if (!tmp.renameTo(manifestFile)) {
            manifestFile.writeText(json.encodeToString(manifest), Charsets.UTF_8)
            tmp.delete()
        }
    }
}
