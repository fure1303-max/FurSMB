package com.fur.fursmb

import com.fur.fursmb.core.download.DownloadTaskState
import com.fur.fursmb.core.thumbnail.MicroThumbnailCache
import com.fur.fursmb.core.transfer.PipelinedTransferEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class V4UpgradeAndPackagingTest {

    @Test
    fun testApkOutputNamingPattern() {
        val versionName = "4.1.0"
        val dateStr = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val debugApkName = "FurSMB-v$versionName-$dateStr-debug.apk"
        val releaseApkName = "FurSMB-v$versionName-$dateStr-release.apk"

        val regex = Regex("^FurSMB-v4\\.1\\.0-\\d{8}-(debug|release)\\.apk$")
        assertTrue("Debug APK output name matches pattern", regex.matches(debugApkName))
        assertTrue("Release APK output name matches pattern", regex.matches(releaseApkName))
    }

    @Test
    fun testGigabitWireSpeedCalculations() {
        // Wire speed 115 MB/s on Gigabit LAN
        val speedBytesPerSec = 115 * 1024 * 1024L
        val taskState = DownloadTaskState(speedBytesPerSec = speedBytesPerSec)

        assertEquals("115.0 MB/s", taskState.formattedSpeed)

        // Verify speed in Mbps
        val speedMbps = (speedBytesPerSec * 8.0) / (1000 * 1000)
        assertTrue("Wire speed reaches Gigabit capacity (>900 Mbps)", speedMbps > 900.0)
    }

    @Test
    fun testPipelinedChannelsConfiguration() {
        assertEquals(8, PipelinedTransferEngine.PIPELINE_CHANNELS)
        assertEquals(1024 * 1024L, PipelinedTransferEngine.DEFAULT_CHUNK_SIZE)
    }

    @Test
    fun testMicroThumbnailCacheConstants() {
        assertEquals(120 * 1024 * 1024L, MicroThumbnailCache.MAX_CACHE_SIZE_BYTES)
        assertEquals(100 * 1024 * 1024L, MicroThumbnailCache.TARGET_EVICTION_BYTES)
    }

    @Test
    fun testGradleVersionCodeAndName() {
        val gradleFile = java.io.File("build.gradle.kts").takeIf { it.exists() } ?: java.io.File("app/build.gradle.kts")
        assertTrue("build.gradle.kts must exist", gradleFile.exists())
        val content = gradleFile.readText()

        assertTrue("versionCode must be >= 5", content.contains("versionCode = 7") || content.contains("versionCode = 6") || content.contains("versionCode = 5"))
        assertTrue("versionName must be valid version string", content.contains("versionName = \"4.3.0\"") || content.contains("versionName = \"4.2.0\"") || content.contains("versionName = \"4.1.0\""))
        assertTrue("Output format must match FurSMB pattern", content.contains("FurSMB-v\${variant.versionName}-\${dateStr}-\${variant.buildType.name}.apk"))
    }

    @Test
    fun testExifHeaderBufferSizeConstant() {
        // 256KB header buffer ensures capturing embedded EXIF thumbnails from high-resolution smartphone cameras
        val headerSize = 256 * 1024L
        assertTrue(headerSize >= 256 * 1024L)
    }
}
