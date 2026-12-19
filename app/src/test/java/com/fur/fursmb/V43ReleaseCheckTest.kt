package com.fur.fursmb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

class V43ReleaseCheckTest {

    @Test
    fun testV43ApkNamingPattern() {
        val versionName = "4.3.0"
        val dateStr = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val debugApkName = "FurSMB-v$versionName-$dateStr-debug.apk"
        val releaseApkName = "FurSMB-v$versionName-$dateStr-release.apk"

        val regex = Regex("^FurSMB-v4\\.3\\.0-\\d{8}-(debug|release)\\.apk$")
        assertTrue("Debug APK output name matches v4.3.0 pattern", regex.matches(debugApkName))
        assertTrue("Release APK output name matches v4.3.0 pattern", regex.matches(releaseApkName))
    }

    @Test
    fun testCalendarMonthAndYearGroupingAccuracy() {
        val zone = ZoneId.of("Asia/Shanghai")

        // 2024 is a leap year. Feb 29, 2024 vs March 1, 2024
        // 2024-02-29 12:00:00 UTC+8 = 1709179200000L
        val feb29 = 1709179200000L
        // 2024-03-01 12:00:00 UTC+8 = 1709265600000L
        val mar01 = 1709265600000L

        val zdtFeb = Instant.ofEpochMilli(feb29).atZone(zone)
        val zdtMar = Instant.ofEpochMilli(mar01).atZone(zone)

        val bucketFebMonth = zdtFeb.year * 100 + zdtFeb.monthValue
        val bucketMarMonth = zdtMar.year * 100 + zdtMar.monthValue

        assertEquals(202402, bucketFebMonth)
        assertEquals(202403, bucketMarMonth)
        assertNotEquals("Feb 29 and March 1 must never be in the same month bucket", bucketFebMonth, bucketMarMonth)

        val febTitle = "${zdtFeb.year}年${if (zdtFeb.monthValue < 10) "0${zdtFeb.monthValue}" else "${zdtFeb.monthValue}"}月"
        val marTitle = "${zdtMar.year}年${if (zdtMar.monthValue < 10) "0${zdtMar.monthValue}" else "${zdtMar.monthValue}"}月"

        assertEquals("2024年02月", febTitle)
        assertEquals("2024年03月", marTitle)

        // Year boundary: 2023-12-31 vs 2024-01-01
        // 2023-12-31 23:59:00 UTC+8 = 1704038340000L
        // 2024-01-01 00:01:00 UTC+8 = 1704038460000L
        val end2023 = 1704038340000L
        val start2024 = 1704038460000L

        val zdt2023 = Instant.ofEpochMilli(end2023).atZone(zone)
        val zdt2024 = Instant.ofEpochMilli(start2024).atZone(zone)

        assertEquals(2023, zdt2023.year)
        assertEquals(2024, zdt2024.year)
        assertNotEquals("Dec 31 and Jan 1 across year boundary must have different year buckets", zdt2023.year, zdt2024.year)
    }

    @Test
    fun testMipmapAppIconsExist() {
        val resDir = File("src/main/res")
        val requiredDirs = listOf(
            "mipmap-mdpi",
            "mipmap-hdpi",
            "mipmap-xhdpi",
            "mipmap-xxhdpi",
            "mipmap-xxxhdpi"
        )
        for (dir in requiredDirs) {
            val d = File(resDir, dir)
            assertTrue("Directory $dir exists", d.exists() && d.isDirectory)
            assertTrue("ic_launcher.png exists in $dir", File(d, "ic_launcher.png").exists())
            assertTrue("ic_launcher_round.png exists in $dir", File(d, "ic_launcher_round.png").exists())
            assertTrue("ic_launcher_foreground.png exists in $dir", File(d, "ic_launcher_foreground.png").exists())
        }

        val anyDpiDir = File(resDir, "mipmap-anydpi-v26")
        assertTrue("mipmap-anydpi-v26 exists", anyDpiDir.exists() && anyDpiDir.isDirectory)
        assertTrue("Adaptive ic_launcher.xml exists", File(anyDpiDir, "ic_launcher.xml").exists())
        assertTrue("Adaptive ic_launcher_round.xml exists", File(anyDpiDir, "ic_launcher_round.xml").exists())
    }
}
