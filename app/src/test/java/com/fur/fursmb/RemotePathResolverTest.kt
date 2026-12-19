package com.fur.fursmb

import com.fur.fursmb.core.backup.RemotePathResolver
import com.fur.fursmb.data.model.BackupCategory
import com.fur.fursmb.data.model.BackupItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemotePathResolverTest {

    @Test
    fun testPhotosAndVideosPreserveImmediateParentFolderOnly() {
        val itemPhoto = BackupItem(
            localPath = "/storage/emulated/0/DCIM/Camera/IMG_20261015_001.jpg",
            fileName = "IMG_20261015_001.jpg",
            immediateParentName = "Camera",
            category = BackupCategory.IMAGES,
            size = 3500000L,
            lastModified = 1760000000000L,
            relativeSubDir = "DCIM/Camera"
        )
        val remotePhoto = RemotePathResolver.getInitialTargetRemotePath("FurSMB_Backup", itemPhoto)
        // Photos keep immediate parent folder only
        assertEquals("FurSMB_Backup/Camera/IMG_20261015_001.jpg", remotePhoto)

        val itemVideo = BackupItem(
            localPath = "/storage/emulated/0/Movies/Screenshots/video_002.mp4",
            fileName = "video_002.mp4",
            immediateParentName = "Screenshots",
            category = BackupCategory.VIDEOS,
            size = 25000000L,
            lastModified = 1760000000000L,
            relativeSubDir = "Movies/Screenshots"
        )
        val remoteVideo = RemotePathResolver.getInitialTargetRemotePath("FurSMB_Backup", itemVideo)
        // Videos keep immediate parent folder only
        assertEquals("FurSMB_Backup/Screenshots/video_002.mp4", remoteVideo)
    }

    @Test
    fun testFourCategoriesPreserveFullMultiLevelDirectoryStructure() {
        // Multi-level subdirectories under /storage/emulated/0/
        val itemDoc = BackupItem(
            localPath = "/storage/emulated/0/Download/工作/合同/2026.docx",
            fileName = "2026.docx",
            immediateParentName = "合同",
            category = BackupCategory.DOCUMENTS,
            size = 450000L,
            lastModified = 1760000000000L,
            relativeSubDir = "Download/工作/合同"
        )
        val remoteDoc = RemotePathResolver.getInitialTargetRemotePath("FurSMB_Backup", itemDoc)
        assertEquals("FurSMB_Backup/文档/Download/工作/合同/2026.docx", remoteDoc)

        val itemAudio = BackupItem(
            localPath = "/storage/emulated/0/Music/Pop/Jay/song.mp3",
            fileName = "song.mp3",
            immediateParentName = "Jay",
            category = BackupCategory.AUDIO,
            size = 5000000L,
            lastModified = 1760000000000L,
            relativeSubDir = "Music/Pop/Jay"
        )
        val remoteAudio = RemotePathResolver.getInitialTargetRemotePath("FurSMB_Backup", itemAudio)
        assertEquals("FurSMB_Backup/音频/Music/Pop/Jay/song.mp3", remoteAudio)

        val itemArchive = BackupItem(
            localPath = "/storage/emulated/0/Download/Project/backup.zip",
            fileName = "backup.zip",
            immediateParentName = "Project",
            category = BackupCategory.ARCHIVES,
            size = 12000000L,
            lastModified = 1760000000000L,
            relativeSubDir = "Download/Project"
        )
        val remoteArchive = RemotePathResolver.getInitialTargetRemotePath("FurSMB_Backup", itemArchive)
        assertEquals("FurSMB_Backup/压缩包/Download/Project/backup.zip", remoteArchive)

        val itemApk = BackupItem(
            localPath = "/storage/emulated/0/Download/Apps/com.linkease.apk",
            fileName = "com.linkease.apk",
            immediateParentName = "Apps",
            category = BackupCategory.APKS,
            size = 35000000L,
            lastModified = 1760000000000L,
            relativeSubDir = "Download/Apps"
        )
        val remoteApk = RemotePathResolver.getInitialTargetRemotePath("FurSMB_Backup", itemApk)
        assertEquals("FurSMB_Backup/安装包/Download/Apps/com.linkease.apk", remoteApk)
    }

    @Test
    fun testRootLevelFilesUnderStorageRoot() {
        val rootDoc = BackupItem(
            localPath = "/storage/emulated/0/readme.txt",
            fileName = "readme.txt",
            immediateParentName = "0",
            category = BackupCategory.DOCUMENTS,
            size = 1000L,
            lastModified = 1760000000000L,
            relativeSubDir = ""
        )
        val remoteRootDoc = RemotePathResolver.getInitialTargetRemotePath("FurSMB_Backup", rootDoc)
        assertEquals("FurSMB_Backup/文档/readme.txt", remoteRootDoc)
    }

    @Test
    fun testResolveConflictPathWithCache() {
        val remoteFileMap = mapOf(
            "FurSMB_Backup/Camera/IMG_001.jpg" to Pair(3500000L, 1760000000000L),
            "FurSMB_Backup/Camera/IMG_002.jpg" to Pair(4000000L, 1750000000000L) // different size
        )

        // Same file (size & mtime match) -> should skip
        val (path1, isSame1) = RemotePathResolver.resolveConflictPathWithCache(
            "FurSMB_Backup/Camera/IMG_001.jpg",
            3500000L,
            1760000000000L,
            remoteFileMap
        )
        assertTrue(isSame1)
        assertEquals("FurSMB_Backup/Camera/IMG_001.jpg", path1)

        // Conflict (different size/mtime) -> should create _1 suffix
        val (path2, isSame2) = RemotePathResolver.resolveConflictPathWithCache(
            "FurSMB_Backup/Camera/IMG_002.jpg",
            5000000L,
            1760000000000L,
            remoteFileMap
        )
        assertFalse(isSame2)
        assertEquals("FurSMB_Backup/Camera/IMG_002_1.jpg", path2)

        // Non-existent file in empty remote map -> initial path immediately
        val (path3, isSame3) = RemotePathResolver.resolveConflictPathWithCache(
            "FurSMB_Backup/Camera/IMG_003.jpg",
            1000000L,
            1760000000000L,
            emptyMap()
        )
        assertFalse(isSame3)
        assertEquals("FurSMB_Backup/Camera/IMG_003.jpg", path3)
    }

    @Test
    fun testCategoryDetection() {
        val imageItem = BackupCategory.fromName("IMAGES")
        assertEquals(BackupCategory.IMAGES, imageItem)
        assertEquals("图片", imageItem?.title)

        val videoItem = BackupCategory.fromName("VIDEOS")
        assertEquals(BackupCategory.VIDEOS, videoItem)
        assertEquals("视频", videoItem?.title)
    }
}
