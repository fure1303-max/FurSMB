package com.fur.fursmb.data.model

import java.util.Locale

data class BackupProgress(
    val isRunning: Boolean = false,
    val isCompleted: Boolean = false,
    val isPaused: Boolean = false,
    val isDismissed: Boolean = false,
    val totalCount: Int = 0,
    val processedCount: Int = 0,
    val skippedCount: Int = 0,
    val uploadedCount: Int = 0,
    val failedCount: Int = 0,
    val totalBytes: Long = 0L,
    val uploadedBytes: Long = 0L,
    val currentFileName: String = "",
    val currentCategory: BackupCategory? = null,
    val speedBytesPerSec: Long = 0L,
    val message: String = ""
) {
    val isVisible: Boolean
        get() = (isRunning || isCompleted || isPaused) && !isDismissed

    val progressPercentage: Float
        get() = if (totalCount > 0) processedCount.toFloat() / totalCount else 0f

    val formattedSpeed: String
        get() {
            val mb = speedBytesPerSec / (1024.0 * 1024.0)
            val kb = speedBytesPerSec / 1024.0
            return when {
                mb >= 1.0 -> String.format(Locale.US, "%.1f MB/s", mb)
                kb >= 1.0 -> String.format(Locale.US, "%.0f KB/s", kb)
                else -> "${speedBytesPerSec} B/s"
            }
        }

    val formattedUploadedSize: String
        get() {
            val mb = uploadedBytes / (1024.0 * 1024.0)
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
                else -> String.format(Locale.US, "%.1f MB", mb)
            }
        }

    val formattedTotalSize: String
        get() {
            val mb = totalBytes / (1024.0 * 1024.0)
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
                else -> String.format(Locale.US, "%.1f MB", mb)
            }
        }
}
