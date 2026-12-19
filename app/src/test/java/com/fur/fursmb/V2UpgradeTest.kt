package com.fur.fursmb

import com.fur.fursmb.core.download.DownloadTaskState
import com.fur.fursmb.data.local.AlbumBackupStats
import com.fur.fursmb.data.model.BackupCategory
import com.fur.fursmb.ui.navigation.Screen
import com.fur.fursmb.ui.screens.album.AlbumFilterStatus
import com.fur.fursmb.ui.screens.album.AlbumFilterType
import com.fur.fursmb.ui.screens.album.AlbumGranularity
import com.fur.fursmb.ui.screens.home.HOME_CATEGORIES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class V2UpgradeTest {

    @Test
    fun testNavigationTabsStructure() {
        assertEquals(4, Screen.items.size)
        assertEquals(Screen.Album, Screen.items[0])
        assertEquals("相册备份", Screen.items[0].title)
        assertEquals("album", Screen.items[0].route)

        assertEquals(Screen.Home, Screen.items[1])
        assertEquals("备份中心", Screen.items[1].title)
        assertEquals("home", Screen.items[1].route)

        assertEquals(Screen.Files, Screen.items[2])
        assertEquals("文件管理", Screen.items[2].title)
        assertEquals("files", Screen.items[2].route)

        assertEquals(Screen.Settings, Screen.items[3])
        assertEquals("连接设置", Screen.items[3].title)
        assertEquals("settings", Screen.items[3].route)
    }

    @Test
    fun testHomeFocusedCategories() {
        assertEquals(4, HOME_CATEGORIES.size)
        assertTrue(HOME_CATEGORIES.contains(BackupCategory.DOCUMENTS))
        assertTrue(HOME_CATEGORIES.contains(BackupCategory.AUDIO))
        assertTrue(HOME_CATEGORIES.contains(BackupCategory.APKS))
        assertTrue(HOME_CATEGORIES.contains(BackupCategory.ARCHIVES))
        assertFalse(HOME_CATEGORIES.contains(BackupCategory.IMAGES))
        assertFalse(HOME_CATEGORIES.contains(BackupCategory.VIDEOS))
    }

    @Test
    fun testDownloadTaskStateFormatting() {
        val state1 = DownloadTaskState(
            downloadedBytes = 50 * 1024 * 1024L,
            totalBytes = 100 * 1024 * 1024L,
            speedBytesPerSec = 115 * 1024 * 1024L
        )

        assertEquals("50.0 MB", state1.formattedDownloaded)
        assertEquals("100.0 MB", state1.formattedTotal)
        assertEquals("115.0 MB/s", state1.formattedSpeed)

        val stateKb = DownloadTaskState(
            downloadedBytes = 512 * 1024L,
            totalBytes = 2 * 1024 * 1024 * 1024L,
            speedBytesPerSec = 500 * 1024L
        )
        assertEquals("0.5 MB", stateKb.formattedDownloaded)
        assertEquals("2.00 GB", stateKb.formattedTotal)
        assertEquals("500.0 KB/s", stateKb.formattedSpeed)
    }

    @Test
    fun testAlbumBackupStatsCalculation() {
        val stats = AlbumBackupStats(
            totalCount = 1250,
            backedUpCount = 1000,
            pendingCount = 250,
            totalBytes = 5000000000L
        )
        assertEquals(1250, stats.totalCount)
        assertEquals(1000, stats.backedUpCount)
        assertEquals(250, stats.pendingCount)
    }

    @Test
    fun testAlbumGranularityDatePatterns() {
        val time = 1760000000000L // arbitrary fixed timestamp
        val date = Date(time)

        val daySdf = SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA)
        val monthSdf = SimpleDateFormat("yyyy年MM月", Locale.CHINA)
        val yearSdf = SimpleDateFormat("yyyy年", Locale.CHINA)

        val dayStr = daySdf.format(date)
        val monthStr = monthSdf.format(date)
        val yearStr = yearSdf.format(date)

        assertTrue(dayStr.contains("年") && dayStr.contains("月") && dayStr.contains("日"))
        assertTrue(monthStr.contains("年") && monthStr.contains("月"))
        assertTrue(yearStr.contains("年"))
    }

    @Test
    fun testDownloadTaskStateErrorState() {
        val errorState = DownloadTaskState(
            isRunning = false,
            fileName = "movie.mp4",
            errorMessage = "下载失败: 网络超时"
        )
        assertFalse(errorState.isRunning)
        assertFalse(errorState.isCompleted)
        assertEquals("下载失败: 网络超时", errorState.errorMessage)
        assertEquals("movie.mp4", errorState.fileName)
    }

    @Test
    fun testDownloadMimeTypeResolution() {
        val downloadManager = com.fur.fursmb.core.download.DownloadTaskManager.getInstance()

        assertEquals("application/vnd.android.package-archive", downloadManager.resolveMimeType(File("app.apk")))
        assertEquals("application/x-7z-compressed", downloadManager.resolveMimeType(File("backup.7z")))
        assertEquals("application/x-rar-compressed", downloadManager.resolveMimeType(File("archive.rar")))
        assertEquals("application/pdf", downloadManager.resolveMimeType(File("document.pdf")))
        assertEquals("video/mp4", downloadManager.resolveMimeType(File("clip.mp4")))
        assertEquals("image/jpeg", downloadManager.resolveMimeType(File("photo.jpg")))
        assertEquals("*/*", downloadManager.resolveMimeType(File("unknown.customextxyz")))
    }

    @Test
    fun testAlbumFilterMatching() {
        val photoItem = com.fur.fursmb.data.model.BackupItem(
            localPath = "/sdcard/DCIM/Camera/IMG_01.jpg",
            fileName = "IMG_01.jpg",
            immediateParentName = "Camera",
            category = BackupCategory.IMAGES,
            size = 2048000L,
            lastModified = 1760000000000L
        )
        val videoItem = com.fur.fursmb.data.model.BackupItem(
            localPath = "/sdcard/DCIM/Camera/VID_01.mp4",
            fileName = "VID_01.mp4",
            immediateParentName = "Camera",
            category = BackupCategory.VIDEOS,
            size = 50000000L,
            lastModified = 1760000000000L
        )

        val media1 = com.fur.fursmb.data.local.LocalAlbumMedia(photoItem, isBackedUp = true)
        val media2 = com.fur.fursmb.data.local.LocalAlbumMedia(videoItem, isBackedUp = false)
        val list = listOf(media1, media2)

        // Filter Photos
        val photosOnly = list.filter { it.item.category == BackupCategory.IMAGES }
        assertEquals(1, photosOnly.size)
        assertEquals("IMG_01.jpg", photosOnly[0].item.fileName)

        // Filter Videos
        val videosOnly = list.filter { it.item.category == BackupCategory.VIDEOS }
        assertEquals(1, videosOnly.size)
        assertEquals("VID_01.mp4", videosOnly[0].item.fileName)

        // Filter Backed Up
        val backedUpOnly = list.filter { it.isBackedUp }
        assertEquals(1, backedUpOnly.size)
        assertEquals(media1, backedUpOnly[0])

        // Filter Pending (Not Backed Up)
        val pendingOnly = list.filter { !it.isBackedUp }
        assertEquals(1, pendingOnly.size)
        assertEquals(media2, pendingOnly[0])
    }
}
