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
    val subtitle: String
)
