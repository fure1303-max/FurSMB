package com.fur.fursmb.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.fur.fursmb.data.model.BackupCategory
import com.fur.fursmb.data.model.SmbServerConfig

data class BackupRecord(
    val id: Long = 0,
    val serverKey: String = "",
    val localPath: String,
    val remotePath: String,
    val fileSize: Long,
    val lastModified: Long,
    val backupTime: Long,
    val category: BackupCategory
)

data class BackedMeta(
    val size: Long,
    val lastModified: Long
)

data class BatchBackupItem(
    val localPath: String,
    val remotePath: String,
    val fileSize: Long,
    val lastModified: Long,
    val category: BackupCategory
)

class BackupDatabaseHelper(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "fursmb_backup.db"
        private const val DATABASE_VERSION = 2

        private const val TABLE_NAME = "backup_records"
        private const val COL_ID = "id"
        private const val COL_SERVER_KEY = "server_key"
        private const val COL_LOCAL_PATH = "local_path"
        private const val COL_REMOTE_PATH = "remote_path"
        private const val COL_FILE_SIZE = "file_size"
        private const val COL_LAST_MODIFIED = "last_modified"
        private const val COL_BACKUP_TIME = "backup_time"
        private const val COL_CATEGORY = "category"

        @Volatile
        private var instance: BackupDatabaseHelper? = null

        fun getInstance(context: Context): BackupDatabaseHelper {
            return instance ?: synchronized(this) {
                instance ?: BackupDatabaseHelper(context.applicationContext).also { instance = it }
            }
        }

        fun buildServerKey(config: SmbServerConfig): String {
            val normFolder = config.remoteBackupFolder.trim().replace('\\', '/').trim('/')
            return "${config.host.trim()}:${config.port}/${config.shareName.trim()}/$normFolder"
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        val createSql = """
            CREATE TABLE $TABLE_NAME (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_SERVER_KEY TEXT NOT NULL DEFAULT '',
                $COL_LOCAL_PATH TEXT NOT NULL,
                $COL_REMOTE_PATH TEXT NOT NULL,
                $COL_FILE_SIZE INTEGER NOT NULL,
                $COL_LAST_MODIFIED INTEGER NOT NULL,
                $COL_BACKUP_TIME INTEGER NOT NULL,
                $COL_CATEGORY TEXT NOT NULL
            );
        """.trimIndent()
        db.execSQL(createSql)

        db.execSQL("CREATE INDEX idx_backup_lookup ON $TABLE_NAME ($COL_SERVER_KEY, $COL_LOCAL_PATH, $COL_FILE_SIZE, $COL_LAST_MODIFIED);")
        db.execSQL("CREATE INDEX idx_backup_server_local ON $TABLE_NAME ($COL_SERVER_KEY, $COL_LOCAL_PATH);")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            try {
                db.execSQL("ALTER TABLE $TABLE_NAME ADD COLUMN $COL_SERVER_KEY TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_backup_lookup ON $TABLE_NAME ($COL_SERVER_KEY, $COL_LOCAL_PATH, $COL_FILE_SIZE, $COL_LAST_MODIFIED);")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_backup_server_local ON $TABLE_NAME ($COL_SERVER_KEY, $COL_LOCAL_PATH);")
                return
            } catch (ignored: Exception) {}
        }
        db.execSQL("DROP TABLE IF EXISTS $TABLE_NAME")
        onCreate(db)
    }

    /**
     * Fast check if a local file with identical size and lastModified has already been backed up to the target serverKey
     */
    fun isAlreadyBackedUp(serverKey: String, localPath: String, fileSize: Long, lastModified: Long): Boolean {
        val db = readableDatabase
        val cursor = db.query(
            TABLE_NAME,
            arrayOf(COL_ID),
            "$COL_SERVER_KEY = ? AND $COL_LOCAL_PATH = ? AND $COL_FILE_SIZE = ? AND $COL_LAST_MODIFIED = ?",
            arrayOf(serverKey, localPath, fileSize.toString(), lastModified.toString()),
            null, null, null, "1"
        )
        return cursor.use { it.moveToFirst() }
    }

    /**
     * Legacy overload checking regardless of serverKey (or empty serverKey)
     */
    fun isAlreadyBackedUp(localPath: String, fileSize: Long, lastModified: Long): Boolean {
        val db = readableDatabase
        val cursor = db.query(
            TABLE_NAME,
            arrayOf(COL_ID),
            "$COL_LOCAL_PATH = ? AND $COL_FILE_SIZE = ? AND $COL_LAST_MODIFIED = ?",
            arrayOf(localPath, fileSize.toString(), lastModified.toString()),
            null, null, null, "1"
        )
        return cursor.use { it.moveToFirst() }
    }

    /**
     * Bulk fetch all backed up file metadata for a specific serverKey.
     * Maps localPath -> BackedMeta(size, lastModified) in memory for O(1) matching of 16,000+ files.
     */
    fun getBackedMetaMap(serverKey: String): Map<String, BackedMeta> {
        val db = readableDatabase
        val map = HashMap<String, BackedMeta>()
        val cursor = db.query(
            TABLE_NAME,
            arrayOf(COL_LOCAL_PATH, COL_FILE_SIZE, COL_LAST_MODIFIED),
            "$COL_SERVER_KEY = ?",
            arrayOf(serverKey),
            null, null, null
        )
        cursor.use {
            val pathCol = it.getColumnIndexOrThrow(COL_LOCAL_PATH)
            val sizeCol = it.getColumnIndexOrThrow(COL_FILE_SIZE)
            val dateCol = it.getColumnIndexOrThrow(COL_LAST_MODIFIED)
            while (it.moveToNext()) {
                map[it.getString(pathCol)] = BackedMeta(it.getLong(sizeCol), it.getLong(dateCol))
            }
        }
        return map
    }

    /**
     * Record a successful backup with target serverKey
     */
    fun recordBackup(
        serverKey: String,
        localPath: String,
        remotePath: String,
        fileSize: Long,
        lastModified: Long,
        category: BackupCategory
    ) {
        val db = writableDatabase
        // Delete older record if exists for this serverKey and local path
        db.delete(TABLE_NAME, "$COL_SERVER_KEY = ? AND $COL_LOCAL_PATH = ?", arrayOf(serverKey, localPath))

        val values = ContentValues().apply {
            put(COL_SERVER_KEY, serverKey)
            put(COL_LOCAL_PATH, localPath)
            put(COL_REMOTE_PATH, remotePath)
            put(COL_FILE_SIZE, fileSize)
            put(COL_LAST_MODIFIED, lastModified)
            put(COL_BACKUP_TIME, System.currentTimeMillis())
            put(COL_CATEGORY, category.name)
        }
        db.insert(TABLE_NAME, null, values)
    }

    /**
     * Record a batch of successful backups within a single SQLite transaction.
     * Dramatically accelerates thousands of insertions from ~10s to ~50ms.
     */
    fun recordBackupsBatch(serverKey: String, items: List<BatchBackupItem>) {
        if (items.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val now = System.currentTimeMillis()
            val values = ContentValues()
            for (item in items) {
                db.delete(TABLE_NAME, "$COL_SERVER_KEY = ? AND $COL_LOCAL_PATH = ?", arrayOf(serverKey, item.localPath))
                values.clear()
                values.put(COL_SERVER_KEY, serverKey)
                values.put(COL_LOCAL_PATH, item.localPath)
                values.put(COL_REMOTE_PATH, item.remotePath)
                values.put(COL_FILE_SIZE, item.fileSize)
                values.put(COL_LAST_MODIFIED, item.lastModified)
                values.put(COL_BACKUP_TIME, now)
                values.put(COL_CATEGORY, item.category.name)
                db.insert(TABLE_NAME, null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Legacy recordBackup overload
     */
    fun recordBackup(
        localPath: String,
        remotePath: String,
        fileSize: Long,
        lastModified: Long,
        category: BackupCategory
    ) {
        recordBackup("", localPath, remotePath, fileSize, lastModified, category)
    }

    /**
     * Get count of backed up records for a specific serverKey
     */
    fun getRecordCount(serverKey: String? = null, category: BackupCategory? = null): Int {
        val db = readableDatabase
        val whereClauses = mutableListOf<String>()
        val args = mutableListOf<String>()

        if (!serverKey.isNullOrBlank()) {
            whereClauses.add("$COL_SERVER_KEY = ?")
            args.add(serverKey)
        }
        if (category != null) {
            whereClauses.add("$COL_CATEGORY = ?")
            args.add(category.name)
        }

        val selection = if (whereClauses.isNotEmpty()) whereClauses.joinToString(" AND ") else null
        val selectionArgs = if (args.isNotEmpty()) args.toTypedArray() else null

        val cursor = db.query(TABLE_NAME, arrayOf("COUNT(*)"), selection, selectionArgs, null, null, null)
        return cursor.use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
    }

    /**
     * Get remote backup path for local file path
     */
    fun getRemotePath(serverKey: String, localPath: String): String? {
        val db = readableDatabase
        val cursor = db.query(
            TABLE_NAME,
            arrayOf(COL_REMOTE_PATH),
            "$COL_SERVER_KEY = ? AND $COL_LOCAL_PATH = ?",
            arrayOf(serverKey, localPath),
            null, null, null, "1"
        )
        return cursor.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }

    /**
     * Clear backup history for a specific serverKey, or all if null
     */
    fun clearHistory(serverKey: String? = null) {
        val db = writableDatabase
        if (serverKey.isNullOrBlank()) {
            db.delete(TABLE_NAME, null, null)
        } else {
            db.delete(TABLE_NAME, "$COL_SERVER_KEY = ?", arrayOf(serverKey))
        }
    }
}
