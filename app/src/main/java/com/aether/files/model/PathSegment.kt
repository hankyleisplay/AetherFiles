package com.aether.files.model

import kotlinx.serialization.Serializable

data class PathSegment(
    val label: String,
    val uri: String,
    val source: StorageSource
)

@Serializable
data class StorageRoot(
    val id: String,
    val label: String,
    val uri: String,
    val source: StorageSource,
    val subtitle: String,
    val isRemovable: Boolean = false
)

enum class DirectoryRestrictionType {
    ANDROID_DATA_OR_OBB,
    APP_PRIVATE_ROOT_REQUIRED
}

data class DirectoryRestriction(
    val type: DirectoryRestrictionType,
    val path: String,
    val titleZh: String,
    val messageZh: String,
    val canTrySaf: Boolean
)
