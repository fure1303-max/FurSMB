package com.fur.fursmb.data.local

import android.content.Context
import android.content.SharedPreferences
import com.fur.fursmb.data.model.BackupCategory
import com.fur.fursmb.data.model.SmbFileItem
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.concurrent.ConcurrentHashMap

import com.fur.fursmb.data.model.BackupItem

data class LocalAlbumMedia(
    val item: BackupItem,
    val isBackedUp: Boolean
)

data class AlbumBackupStats(
    val totalCount: Int = 0,
    val backedUpCount: Int = 0,
    val pendingCount: Int = 0,
    val totalBytes: Long = 0L,
    val lastScanTime: Long = 0L
)

class CacheManager private constructor(context: Context) {

    companion object {
        private const val PREF_NAME = "fursmb_swr_cache"
        private const val KEY_CATEGORY_STATS = "key_category_stats"
        private const val KEY_ALBUM_STATS = "key_album_stats"
        private const val KEY_DIR_PREFIX = "key_dir_"

        @Volatile
        private var instance: CacheManager? = null

        fun getInstance(context: Context): CacheManager {
            return instance ?: synchronized(this) {
                instance ?: CacheManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private val gson = Gson()
    private val prefs: SharedPreferences = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    // Ultra-fast in-memory cache
    private val memoryCategoryStats = ConcurrentHashMap<BackupCategory, Pair<Int, Long>>()
    private var memoryAlbumStats: AlbumBackupStats? = null
    private val memoryDirectoryCache = ConcurrentHashMap<String, List<SmbFileItem>>()

    init {
        loadFromPrefs()
    }

    private fun loadFromPrefs() {
        try {
            // Load Category Stats
            val catJson = prefs.getString(KEY_CATEGORY_STATS, null)
            if (!catJson.isNullOrEmpty()) {
                val type = object : TypeToken<Map<String, Pair<Int, Long>>>() {}.type
                val rawMap: Map<String, Pair<Int, Long>> = gson.fromJson(catJson, type) ?: emptyMap()
                rawMap.forEach { (catName, pair) ->
                    val cat = BackupCategory.fromName(catName)
                    if (cat != null) {
                        memoryCategoryStats[cat] = pair
                    }
                }
            }

            // Load Album Stats
            val albumJson = prefs.getString(KEY_ALBUM_STATS, null)
            if (!albumJson.isNullOrEmpty()) {
                memoryAlbumStats = gson.fromJson(albumJson, AlbumBackupStats::class.java)
            }
        } catch (ignored: Exception) {}
    }

    // Category Stats (for Home Screen 4 categories)
    fun saveCategoryStats(stats: Map<BackupCategory, Pair<Int, Long>>) {
        memoryCategoryStats.putAll(stats)
        val rawMap = stats.mapKeys { it.key.name }
        prefs.edit().putString(KEY_CATEGORY_STATS, gson.toJson(rawMap)).apply()
    }

    fun getCategoryStats(): Map<BackupCategory, Pair<Int, Long>> {
        return memoryCategoryStats.toMap()
    }

    // Album Stats (for Album Backup tab)
    fun saveAlbumStats(stats: AlbumBackupStats) {
        memoryAlbumStats = stats
        prefs.edit().putString(KEY_ALBUM_STATS, gson.toJson(stats)).apply()
    }

    fun getAlbumStats(): AlbumBackupStats {
        return memoryAlbumStats ?: AlbumBackupStats()
    }

    /**
     * Invalidate all SWR stats and snapshots when server configuration or target directory changes
     */
    fun invalidateStats() {
        memoryCategoryStats.clear()
        memoryAlbumStats = null
        memoryAlbumMedia.clear()
        memoryDirectoryCache.clear()
        prefs.edit()
            .remove(KEY_CATEGORY_STATS)
            .remove(KEY_ALBUM_STATS)
            .apply()
    }

    // Memory Album Media Cache (for 0ms SWR tab-switch render)
    private val memoryAlbumMedia = java.util.concurrent.CopyOnWriteArrayList<LocalAlbumMedia>()

    fun saveAlbumMedia(items: List<LocalAlbumMedia>) {
        memoryAlbumMedia.clear()
        memoryAlbumMedia.addAll(items)
    }

    fun getAlbumMedia(): List<LocalAlbumMedia> {
        return memoryAlbumMedia.toList()
    }

    // Directory Listing Cache (for SMB Explorer)
    fun saveDirectoryListing(path: String, items: List<SmbFileItem>) {
        val normalized = path.trim().replace('\\', '/').trim('/')
        memoryDirectoryCache[normalized] = items
        // Limit directory items to 500 max per dir to prevent massive prefs
        val cappedItems = if (items.size > 500) items.take(500) else items
        prefs.edit().putString(KEY_DIR_PREFIX + normalized, gson.toJson(cappedItems)).apply()
    }

    fun getDirectoryListing(path: String): List<SmbFileItem>? {
        val normalized = path.trim().replace('\\', '/').trim('/')
        memoryDirectoryCache[normalized]?.let { return it }

        val json = prefs.getString(KEY_DIR_PREFIX + normalized, null) ?: return null
        return try {
            val type = object : TypeToken<List<SmbFileItem>>() {}.type
            val list: List<SmbFileItem> = gson.fromJson(json, type) ?: emptyList()
            memoryDirectoryCache[normalized] = list
            list
        } catch (e: Exception) {
            null
        }
    }
}
