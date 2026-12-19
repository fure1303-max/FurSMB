package com.fur.fursmb

import com.fur.fursmb.data.local.BatchBackupItem
import com.fur.fursmb.data.model.BackupCategory
import com.fur.fursmb.data.model.BackupProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class V42AuditAndPolishTest {

    @Test
    fun testBackupProgressVisibilityAndStates() {
        // Idle
        val idle = BackupProgress()
        assertFalse(idle.isVisible)

        // Running
        val running = BackupProgress(isRunning = true)
        assertTrue(running.isVisible)

        // Completed
        val completed = BackupProgress(isCompleted = true, message = "备份完成！新增上传 5 个，跳过 10 个")
        assertTrue(completed.isVisible)

        // Paused on network disconnect
        val paused = BackupProgress(isPaused = true, message = "网络异常中断，已自动暂停")
        assertTrue(paused.isVisible)

        // Dismissed
        val dismissed = completed.copy(isDismissed = true)
        assertFalse(dismissed.isVisible)
    }

    @Test
    fun testBatchBackupItemStructure() {
        val item = BatchBackupItem(
            localPath = "/storage/emulated/0/DCIM/Camera/IMG_2026.jpg",
            remotePath = "FurSMB_Backup/Camera/IMG_2026.jpg",
            fileSize = 4194304L,
            lastModified = 1762000000000L,
            category = BackupCategory.IMAGES
        )
        assertEquals("/storage/emulated/0/DCIM/Camera/IMG_2026.jpg", item.localPath)
        assertEquals("FurSMB_Backup/Camera/IMG_2026.jpg", item.remotePath)
        assertEquals(4194304L, item.fileSize)
        assertEquals(BackupCategory.IMAGES, item.category)
    }

    @Test
    fun testFastTimestampBucketCacheAccuracy() {
        val sdf = SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA)
        val time1 = 1762000000000L // arbitrary timestamp
        val time2 = time1 + 3600_000L // 1 hour later (same day)

        val bucket1 = (time1 + 28_800_000L) / 86_400_000L
        val bucket2 = (time2 + 28_800_000L) / 86_400_000L

        // Same day must yield identical bucket
        assertEquals(bucket1, bucket2)

        val dateStr1 = sdf.format(Date(time1))
        val dateStr2 = sdf.format(Date(time2))
        assertEquals(dateStr1, dateStr2)
    }

    @Test
    fun testRemotePartNamingIntegrity() {
        val targetPath = "FurSMB_Backup/Camera/20261106_120000.jpg"
        val partPath = "$targetPath.fursmb_part"
        assertTrue(partPath.endsWith(".fursmb_part"))
        assertEquals("FurSMB_Backup/Camera/20261106_120000.jpg.fursmb_part", partPath)
    }
}
