package com.fur.fursmb

import com.fur.fursmb.core.backup.RemotePathResolver
import com.fur.fursmb.data.local.BackupDatabaseHelper
import com.fur.fursmb.data.model.BackupCategory
import com.fur.fursmb.data.model.BackupItem
import com.fur.fursmb.data.model.SmbServerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class V41IncrementalAndServerKeyTest {

    @Test
    fun testServerKeyGenerationIsolation() {
        val config1 = SmbServerConfig(
            host = "192.168.1.100",
            port = 445,
            shareName = "Data",
            remoteBackupFolder = "FurSMB_Backup"
        )
        val key1 = BackupDatabaseHelper.buildServerKey(config1)
        assertEquals("192.168.1.100:445/Data/FurSMB_Backup", key1)

        val config2 = SmbServerConfig(
            host = "192.168.1.100",
            port = 445,
            shareName = "Data",
            remoteBackupFolder = "EasyCloud/Backup"
        )
        val key2 = BackupDatabaseHelper.buildServerKey(config2)
        assertEquals("192.168.1.100:445/Data/EasyCloud/Backup", key2)

        // Keys must be completely distinct so records do not bleed across folders
        assertNotEquals(key1, key2)
    }

    @Test
    fun testMultiLevelDirectoryPreservationExamples() {
        // Test user's specific example: 备份文件夹/文档/我的文件/xxx.doc
        val itemMyDoc = BackupItem(
            localPath = "/storage/emulated/0/我的文件/xxx.doc",
            fileName = "xxx.doc",
            immediateParentName = "我的文件",
            category = BackupCategory.DOCUMENTS,
            size = 20480L,
            lastModified = 1760000000000L,
            relativeSubDir = "我的文件"
        )
        val remoteMyDoc = RemotePathResolver.getInitialTargetRemotePath("FURSMBBACKUP", itemMyDoc)
        assertEquals("FURSMBBACKUP/文档/我的文件/xxx.doc", remoteMyDoc)

        // Nested subdirectories
        val itemNested = BackupItem(
            localPath = "/storage/emulated/0/Download/公司/财务/2026年报.pdf",
            fileName = "2026年报.pdf",
            immediateParentName = "财务",
            category = BackupCategory.DOCUMENTS,
            size = 1048576L,
            lastModified = 1760000000000L,
            relativeSubDir = "Download/公司/财务"
        )
        val remoteNested = RemotePathResolver.getInitialTargetRemotePath("FURSMBBACKUP", itemNested)
        assertEquals("FURSMBBACKUP/文档/Download/公司/财务/2026年报.pdf", remoteNested)
    }
}
