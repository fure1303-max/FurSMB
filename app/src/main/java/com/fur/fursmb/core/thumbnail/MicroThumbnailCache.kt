package com.fur.fursmb.core.thumbnail

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Single consolidated disk LRU cache for FurSMB micro-thumbnails.
 * Enforces a strict 120MB maximum size cap with LRU eviction, eliminating
 * proxy/Coil double caching and reducing 16,000+ photo cache from >1GB to ~100MB.
 */
class MicroThumbnailCache private constructor() {

    companion object {
        private const val TAG = "MicroThumbnailCache"

        /** Strict consolidated cache ceiling: 120 MB */
        const val MAX_CACHE_SIZE_BYTES = 120 * 1024 * 1024L // 120 MB

        /** High watermark target for LRU eviction: 100 MB */
        const val TARGET_EVICTION_BYTES = 100 * 1024 * 1024L // 100 MB

        @Volatile
        private var instance: MicroThumbnailCache? = null

        fun getInstance(): MicroThumbnailCache {
            return instance ?: synchronized(this) {
                instance ?: MicroThumbnailCache().also { instance = it }
            }
        }
    }

    private var cacheDir: File? = null
    private val lock = ReentrantLock()

    fun init(context: Context) {
        if (cacheDir == null) {
            lock.withLock {
                if (cacheDir == null) {
                    val dir = File(context.cacheDir, "smb_micro_thumbs")
                    if (!dir.exists()) {
                        dir.mkdirs()
                    }
                    // Clean up orphaned .tmp files from prior unexpected terminations
                    dir.listFiles { f -> f.extension == "tmp" }?.forEach { it.delete() }
                    cacheDir = dir
                }
            }
        }
    }

    fun initCustom(directory: File) {
        lock.withLock {
            if (!directory.exists()) {
                directory.mkdirs()
            }
            // Clean up orphaned .tmp files from prior unexpected terminations
            directory.listFiles { f -> f.extension == "tmp" }?.forEach { it.delete() }
            cacheDir = directory
        }
    }

    fun getDirectory(): File {
        return cacheDir ?: File(System.getProperty("java.io.tmpdir") ?: "/tmp", "smb_micro_thumbs").apply { mkdirs() }
    }

    private fun hashKey(remotePath: String): String {
        val normalized = remotePath.trim().replace('\\', '/').trim('/')
        val md = MessageDigest.getInstance("MD5")
        val digest = md.digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Retrieves cached thumbnail file for a remote path.
     * Updates file lastModified timestamp to maintain accurate LRU ordering.
     * Automatically self-heals by purging 0-byte corrupt files if encountered.
     */
    fun get(remotePath: String): File? {
        val dir = getDirectory()
        val file = File(dir, "${hashKey(remotePath)}.webp")
        lock.withLock {
            if (file.exists()) {
                if (file.length() > 0) {
                    file.setLastModified(System.currentTimeMillis())
                    return file
                } else {
                    // Delete invalid 0-byte cache file
                    file.delete()
                }
            }
            return null
        }
    }

    /**
     * Stores raw WebP bytes directly into the consolidated cache.
     * Uses atomic temporary file writes to avoid partial reads by concurrent requests.
     * Triggers LRU eviction if directory size exceeds 120MB cap.
     */
    fun putBytes(remotePath: String, webpBytes: ByteArray): File {
        require(webpBytes.isNotEmpty()) { "Cannot cache empty WebP bytes for $remotePath" }
        val dir = getDirectory()
        val targetFile = File(dir, "${hashKey(remotePath)}.webp")
        lock.withLock {
            val tmpFile = File(dir, "${hashKey(remotePath)}_${System.nanoTime()}.tmp")
            try {
                FileOutputStream(tmpFile).use { fos ->
                    fos.write(webpBytes)
                    fos.flush()
                }
                try {
                    Files.move(
                        tmpFile.toPath(),
                        targetFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE
                    )
                } catch (e: AtomicMoveNotSupportedException) {
                    Files.move(
                        tmpFile.toPath(),
                        targetFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING
                    )
                }
                targetFile.setLastModified(System.currentTimeMillis())
                evictIfExceedsCap()
            } finally {
                if (tmpFile.exists()) {
                    tmpFile.delete()
                }
            }
        }
        return targetFile
    }

    /**
     * Compresses bitmap to WebP and stores in consolidated cache.
     * Uses atomic temporary file writes to avoid partial reads by concurrent requests.
     */
    fun putBitmap(remotePath: String, bitmap: Bitmap, quality: Int = 75): File {
        require(!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
            "Invalid or recycled bitmap for $remotePath"
        }
        val dir = getDirectory()
        val targetFile = File(dir, "${hashKey(remotePath)}.webp")
        lock.withLock {
            val tmpFile = File(dir, "${hashKey(remotePath)}_${System.nanoTime()}.tmp")
            try {
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                FileOutputStream(tmpFile).use { fos ->
                    bitmap.compress(format, quality.coerceIn(0, 100), fos)
                    fos.flush()
                }
                try {
                    Files.move(
                        tmpFile.toPath(),
                        targetFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE
                    )
                } catch (e: AtomicMoveNotSupportedException) {
                    Files.move(
                        tmpFile.toPath(),
                        targetFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING
                    )
                }
                targetFile.setLastModified(System.currentTimeMillis())
                evictIfExceedsCap()
            } finally {
                if (tmpFile.exists()) {
                    tmpFile.delete()
                }
            }
        }
        return targetFile
    }

    /**
     * Calculates total size of all cached thumbnail files in bytes.
     */
    fun getCacheSizeBytes(): Long {
        val dir = getDirectory()
        val files = dir.listFiles { f -> f.extension == "webp" } ?: return 0L
        return files.sumOf { it.length() }
    }

    /**
     * Returns total number of cached thumbnail files.
     */
    fun getCacheFileCount(): Int {
        val dir = getDirectory()
        return dir.listFiles { f -> f.extension == "webp" }?.size ?: 0
    }

    /**
     * Evicts oldest accessed files (LRU) until cache directory size is <= TARGET_EVICTION_BYTES (100MB).
     * Strictly guarantees cache never exceeds MAX_CACHE_SIZE_BYTES (120MB).
     */
    fun evictIfExceedsCap(
        maxCapBytes: Long = MAX_CACHE_SIZE_BYTES,
        targetBytes: Long = TARGET_EVICTION_BYTES
    ) {
        lock.withLock {
            val dir = getDirectory()
            val files = dir.listFiles { f -> f.extension == "webp" } ?: return
            var currentTotal = files.sumOf { it.length() }

            if (currentTotal > maxCapBytes) {
                Log.i(TAG, "Cache exceeded cap ($currentTotal > $maxCapBytes bytes). Performing LRU eviction...")
                // Sort by last modified time ascending (oldest accessed first)
                val sortedFiles = files.sortedBy { it.lastModified() }
                for (file in sortedFiles) {
                    if (currentTotal <= targetBytes) break
                    val size = file.length()
                    if (file.delete()) {
                        currentTotal -= size
                    }
                }
                Log.i(TAG, "LRU eviction complete. Current cache size: $currentTotal bytes")
            }
        }
    }

    /**
     * Clears all cached thumbnail files.
     */
    fun clear() {
        lock.withLock {
            val dir = getDirectory()
            dir.listFiles()?.forEach { it.delete() }
        }
    }
}
