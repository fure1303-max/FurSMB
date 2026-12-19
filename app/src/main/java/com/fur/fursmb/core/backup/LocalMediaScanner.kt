package com.fur.fursmb.core.backup

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.fur.fursmb.data.model.BackupCategory
import com.fur.fursmb.data.model.BackupItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class LocalMediaScanner {

    companion object {
        private const val TAG = "LocalMediaScanner"

        private val DOC_EXTENSIONS = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "epub", "csv")
        private val APK_EXTENSIONS = setOf("apk", "xapk", "apkm")
        private val ARCHIVE_EXTENSIONS = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")
    }

    /**
     * Get summary counts and total size for each category
     */
    suspend fun getCategorySummary(context: Context): Map<BackupCategory, Pair<Int, Long>> = withContext(Dispatchers.IO) {
        val summary = mutableMapOf<BackupCategory, Pair<Int, Long>>()
        for (category in BackupCategory.entries) {
            val items = scanCategory(context, category)
            val totalSize = items.sumOf { it.size }
            summary[category] = Pair(items.size, totalSize)
        }
        summary
    }

    /**
     * Scan items for a specific category
     */
    suspend fun scanCategory(context: Context, category: BackupCategory): List<BackupItem> = withContext(Dispatchers.IO) {
        when (category) {
            BackupCategory.IMAGES -> scanMediaStore(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, BackupCategory.IMAGES)
            BackupCategory.VIDEOS -> scanMediaStore(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, BackupCategory.VIDEOS)
            BackupCategory.AUDIO -> scanMediaStore(context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, BackupCategory.AUDIO)
            BackupCategory.DOCUMENTS -> scanByExtensions(context, DOC_EXTENSIONS, BackupCategory.DOCUMENTS)
            BackupCategory.APKS -> scanByExtensions(context, APK_EXTENSIONS, BackupCategory.APKS)
            BackupCategory.ARCHIVES -> scanByExtensions(context, ARCHIVE_EXTENSIONS, BackupCategory.ARCHIVES)
        }
    }

    /**
     * Scan MediaStore for Images, Video, Audio
     */
    private fun scanMediaStore(context: Context, collection: Uri, category: BackupCategory): List<BackupItem> {
        val items = mutableListOf<BackupItem>()
        val rootDir = Environment.getExternalStorageDirectory()
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED
        )

        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"

        try {
            context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
                val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)

                while (cursor.moveToNext()) {
                    val rawPath = if (dataCol != -1) cursor.getString(dataCol) else null
                    val name = if (nameCol != -1) cursor.getString(nameCol) else null
                    val size = if (sizeCol != -1) cursor.getLong(sizeCol) else 0L
                    val dateModifiedSec = if (dateCol != -1) cursor.getLong(dateCol) else 0L

                    if (rawPath != null && name != null && size > 0) {
                        val file = File(rawPath)
                        if (file.exists()) {
                            val parentName = file.parentFile?.name ?: "Unknown"
                            val relativeSubDir = computeRelativeSubDir(file, rootDir)
                            items.add(
                                BackupItem(
                                    localPath = rawPath,
                                    fileName = name,
                                    immediateParentName = parentName,
                                    category = category,
                                    size = size,
                                    lastModified = dateModifiedSec * 1000L,
                                    relativeSubDir = relativeSubDir
                                )
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error scanning MediaStore for $category", e)
        }
        return items
    }

    /**
     * Scan standard user directories for Documents, APKs, Archives
     */
    private fun scanByExtensions(context: Context, extensions: Set<String>, category: BackupCategory): List<BackupItem> {
        val items = mutableListOf<BackupItem>()
        val rootDir = Environment.getExternalStorageDirectory() ?: return items

        // Search primary storage folders: Download, Documents, DCIM, Pictures, Android/data (if accessible), root
        val scanDirs = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            File(rootDir, "Download"),
            File(rootDir, "Documents"),
            File(rootDir, "Tencent"),
            File(rootDir, "Android/media")
        ).filter { it.exists() && it.isDirectory }

        val visited = mutableSetOf<String>()

        fun walkDir(dir: File, depth: Int) {
            if (depth > 5) return
            val files = dir.listFiles() ?: return

            for (file in files) {
                if (file.isDirectory) {
                    if (!file.name.startsWith(".")) {
                        walkDir(file, depth + 1)
                    }
                } else if (file.isFile && file.length() > 0) {
                    val ext = file.extension.lowercase()
                    if (ext in extensions) {
                        val canonical = file.canonicalPath
                        if (visited.add(canonical)) {
                            val parentName = file.parentFile?.name ?: "Root"
                            val relativeSubDir = computeRelativeSubDir(file, rootDir)
                            items.add(
                                BackupItem(
                                    localPath = canonical,
                                    fileName = file.name,
                                    immediateParentName = parentName,
                                    category = category,
                                    size = file.length(),
                                    lastModified = file.lastModified(),
                                    relativeSubDir = relativeSubDir
                                )
                            )
                        }
                    }
                }
            }
        }

        for (dir in scanDirs) {
            walkDir(dir, 0)
        }

        return items.sortedByDescending { it.lastModified }
    }

    private fun computeRelativeSubDir(file: File, rootDir: File?): String {
        val rootPath = try { rootDir?.canonicalPath } catch (e: Exception) { null } ?: return file.parentFile?.name ?: ""
        val parentDir = file.parentFile ?: return ""
        val parentPath = try { parentDir.canonicalPath } catch (e: Exception) { parentDir.absolutePath }
        return if (parentPath.startsWith(rootPath)) {
            parentPath.removePrefix(rootPath).trim('/', '\\').replace('\\', '/')
        } else {
            parentDir.name
        }
    }
}
