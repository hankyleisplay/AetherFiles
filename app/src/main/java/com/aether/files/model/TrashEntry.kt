package com.aether.files.model

import kotlinx.serialization.Serializable
import kotlin.math.ceil

const val TRASH_RETENTION_DAYS: Int = 30
const val TRASH_RETENTION_MILLIS: Long = TRASH_RETENTION_DAYS.toLong() * 24L * 60L * 60L * 1000L

@Serializable
data class TrashEntry(
    val id: String,
    val originalName: String,
    val originalUri: String,
    val originalParentUri: String,
    val originalDisplayPath: String,
    val sourceName: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val mimeType: String,
    val trashedAtMillis: Long,
    val expiresAtMillis: Long
) {
    fun isExpired(nowMillis: Long): Boolean = nowMillis >= expiresAtMillis

    fun remainingDays(nowMillis: Long): Int {
        val remainingMillis = expiresAtMillis - nowMillis
        if (remainingMillis <= 0L) return 0
        val dayMillis = 24.0 * 60.0 * 60.0 * 1000.0
        return ceil(remainingMillis / dayMillis).toInt().coerceAtMost(TRASH_RETENTION_DAYS)
    }
}
