package com.aether.files.model

enum class StorageSource {
    LOCAL_FILE,
    SAF_DOCUMENT,
    MEDIA_STORE,
    SHIZUKU,
    ROOT
}

data class FileItem(
    val id: String,
    val name: String,
    val uri: String,
    val parentUri: String,
    val displayPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val mimeType: String,
    val category: FileCategory,
    val source: StorageSource,
    val childCount: Int? = null,
    val permissions: String? = null,
    val owner: String? = null,
    val symlinkTarget: String? = null
)
