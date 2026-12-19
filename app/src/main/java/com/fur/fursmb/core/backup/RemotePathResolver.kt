package com.fur.fursmb.core.backup

import com.fur.fursmb.core.smb.SmbManager
import com.fur.fursmb.data.model.BackupItem
import com.fur.fursmb.data.model.SmbServerConfig

import com.fur.fursmb.data.model.BackupCategory

object RemotePathResolver {

    /**
     * Resolves the remote backup path based on user specifications:
     * - Photos & Videos: [RemoteBackupRoot]/[ImmediateParentFolder]/[FileName] (e.g. Camera/IMG_001.jpg)
     * - Documents, Audio, Archives, APKs: [RemoteBackupRoot]/[Category]/[RelativeSubDir]/[FileName]
     *   Preserving the full multi-level directory hierarchy under phone storage root (/storage/emulated/0/).
     *
     * Example:
     * - Local: /storage/emulated/0/DCIM/Camera/IMG_001.jpg -> FurSMB_Backup/Camera/IMG_001.jpg
     * - Local: /storage/emulated/0/Download/工作/合同/2026.docx -> FurSMB_Backup/文档/Download/工作/合同/2026.docx
     * - Local: /storage/emulated/0/我的文件/xxx.doc -> FurSMB_Backup/文档/我的文件/xxx.doc
     * - Local: /storage/emulated/0/test.apk -> FurSMB_Backup/安装包/test.apk
     */
    fun getInitialTargetRemotePath(remoteBackupFolder: String, item: BackupItem): String {
        val root = remoteBackupFolder.trim().replace('\\', '/').trim('/')
        val categoryPrefix = when (item.category) {
            BackupCategory.DOCUMENTS -> "文档"
            BackupCategory.AUDIO -> "音频"
            BackupCategory.ARCHIVES -> "压缩包"
            BackupCategory.APKS -> "安装包"
            BackupCategory.IMAGES,
            BackupCategory.VIDEOS -> null
        }

        val subPath = if (categoryPrefix != null) {
            val relativeDir = item.relativeSubDir.trim().trim('/', '\\').replace('\\', '/')
            if (relativeDir.isNotEmpty()) {
                "$categoryPrefix/$relativeDir/${item.fileName}"
            } else {
                "$categoryPrefix/${item.fileName}"
            }
        } else {
            val parent = item.immediateParentName.ifBlank { "Root" }
            "$parent/${item.fileName}"
        }

        return if (root.isEmpty()) {
            subPath
        } else {
            "$root/$subPath"
        }
    }

    /**
     * In-memory fast conflict resolution using pre-indexed remote files.
     * Checks if file exists and matches size + lastModified within 2 seconds.
     */
    fun resolveConflictPathWithCache(
        initialRemotePath: String,
        localSize: Long,
        localLastModified: Long,
        remoteFileMap: Map<String, Pair<Long, Long>>
    ): Pair<String, Boolean> {
        val meta = remoteFileMap[initialRemotePath]
        if (meta == null) {
            return Pair(initialRemotePath, false)
        }

        val isSameContent = meta.first == localSize && Math.abs(meta.second - localLastModified) < 2000L
        if (isSameContent) {
            return Pair(initialRemotePath, true)
        }

        val folder = initialRemotePath.substringBeforeLast('/', "")
        val fullName = initialRemotePath.substringAfterLast('/')
        val nameWithoutExt = fullName.substringBeforeLast('.')
        val ext = if (fullName.contains('.')) ".${fullName.substringAfterLast('.')}" else ""

        var index = 1
        while (index < 100) {
            val candidateName = "${nameWithoutExt}_$index$ext"
            val candidatePath = if (folder.isEmpty()) candidateName else "$folder/$candidateName"
            val candidateMeta = remoteFileMap[candidatePath]
            if (candidateMeta == null) {
                return Pair(candidatePath, false)
            }
            if (candidateMeta.first == localSize && Math.abs(candidateMeta.second - localLastModified) < 2000L) {
                return Pair(candidatePath, true)
            }
            index++
        }

        val timestamp = System.currentTimeMillis()
        val fallbackName = "${nameWithoutExt}_$timestamp$ext"
        val fallbackPath = if (folder.isEmpty()) fallbackName else "$folder/$fallbackName"
        return Pair(fallbackPath, false)
    }

    /**
     * Handles conflict resolution:
     * If remote file already exists:
     * - If size and mtime match: It's the same file (caller skips upload).
     * - If size or mtime differs: Appends "_1", "_2", etc. before extension to avoid overwriting existing data.
     */
    suspend fun resolveConflictPath(
        smbManager: SmbManager,
        config: SmbServerConfig,
        initialRemotePath: String,
        localSize: Long,
        localLastModified: Long
    ): Pair<String, Boolean> {
        val metadata = smbManager.getFileMetadata(config, initialRemotePath)
        if (metadata == null) {
            // No existing file, can safely use initial path
            return Pair(initialRemotePath, false)
        }

        // Check if size matches and modified time is within 2 seconds (FAT/SMB tolerance)
        val isSameContent = metadata.size == localSize && Math.abs(metadata.lastModified - localLastModified) < 2000L
        if (isSameContent) {
            // Identical file exists
            return Pair(initialRemotePath, true)
        }

        // Different file exists: create numbered suffix
        val folder = initialRemotePath.substringBeforeLast('/', "")
        val fullName = initialRemotePath.substringAfterLast('/')
        val nameWithoutExt = fullName.substringBeforeLast('.')
        val ext = if (fullName.contains('.')) ".${fullName.substringAfterLast('.')}" else ""

        var index = 1
        while (index < 100) {
            val candidateName = "${nameWithoutExt}_$index$ext"
            val candidatePath = if (folder.isEmpty()) candidateName else "$folder/$candidateName"
            val candidateMeta = smbManager.getFileMetadata(config, candidatePath)
            if (candidateMeta == null) {
                return Pair(candidatePath, false)
            }
            if (candidateMeta.size == localSize && Math.abs(candidateMeta.lastModified - localLastModified) < 2000L) {
                return Pair(candidatePath, true)
            }
            index++
        }

        // Fallback with timestamp
        val timestamp = System.currentTimeMillis()
        val fallbackName = "${nameWithoutExt}_$timestamp$ext"
        val fallbackPath = if (folder.isEmpty()) fallbackName else "$folder/$fallbackName"
        return Pair(fallbackPath, false)
    }
}
