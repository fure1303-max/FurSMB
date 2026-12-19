package com.fur.fursmb.data.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SmbFileItem(
    val name: String,
    val path: String, // Relative path inside the share, e.g. "FurSMB_Backup/Camera/pic.jpg"
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long
) {
    val extension: String
        get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()

    val isImage: Boolean
        get() = extension in listOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "dng")

    val isVideo: Boolean
        get() = extension in listOf("mp4", "mkv", "mov", "avi", "flv", "webm", "ts", "3gp", "m4v")

    val isAudio: Boolean
        get() = extension in listOf("mp3", "flac", "wav", "aac", "m4a", "ogg", "wma", "ape")

    val isDocument: Boolean
        get() = extension in listOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "epub")

    val isArchive: Boolean
        get() = extension in listOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")

    val isApk: Boolean
        get() = extension in listOf("apk", "xapk", "apkm")

    val isMedia: Boolean
        get() = isImage || isVideo

    val formattedSize: String
        get() {
            if (isDirectory) return "--"
            val kb = size / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
                mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
                kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
                else -> "$size B"
            }
        }

    val formattedDate: String
        get() {
            if (lastModified <= 0) return "--"
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            return sdf.format(Date(lastModified))
        }
}
