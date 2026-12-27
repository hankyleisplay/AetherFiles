package com.aether.files.vault

import kotlinx.serialization.Serializable

@Serializable
data class VaultEntry(
    val id: String,
    val originalName: String,
    val mimeType: String,
    val originalSizeBytes: Long,
    val encryptedFileName: String,
    val addedAtMillis: Long
)

@Serializable
data class VaultManifest(
    val pinSaltBase64: String,
    val pinHashBase64: String,
    val pinIterations: Int = 100_000,
    val biometricEnabled: Boolean = false,
    val entries: List<VaultEntry> = emptyList()
)
