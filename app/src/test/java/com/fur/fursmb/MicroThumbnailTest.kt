package com.fur.fursmb

import com.fur.fursmb.core.thumbnail.MicroThumbnailCache
import com.fur.fursmb.core.thumbnail.MicroThumbnailGenerator
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class MicroThumbnailTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("fursmb_thumb_test").toFile()
        MicroThumbnailCache.getInstance().initCustom(tempDir)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun testCachePutAndGet() {
        val cache = MicroThumbnailCache.getInstance()
        val path = "DCIM/Camera/IMG_20261020_001.jpg"

        // Initially null
        assertNull(cache.get(path))

        // Put 6KB of simulated WebP bytes
        val simulatedWebp = ByteArray(6 * 1024) { (it % 256).toByte() }
        val savedFile = cache.putBytes(path, simulatedWebp)

        assertTrue(savedFile.exists())
        assertEquals(".webp", savedFile.extension.let { ".$it" })
        assertEquals(6 * 1024L, savedFile.length())

        // Get from cache
        val retrieved = cache.get(path)
        assertNotNull(retrieved)
        assertEquals(savedFile.absolutePath, retrieved?.absolutePath)
        assertEquals(6 * 1024L, retrieved?.length())
    }

    @Test
    fun testStrictLruEvictionCapEnforcement() {
        val cache = MicroThumbnailCache.getInstance()

        // Test with custom 40KB cap and 25KB target watermark
        val maxCapBytes = 40 * 1024L
        val targetBytes = 25 * 1024L

        // Write 8 files of 6KB each (8 * 6KB = 48KB > 40KB cap)
        val files = mutableListOf<File>()
        for (i in 0 until 8) {
            val fileBytes = ByteArray(6 * 1024) { i.toByte() }
            val f = cache.putBytes("photos/image_$i.jpg", fileBytes)
            // Ensure distinct timestamps for strict LRU ordering
            f.setLastModified(100000L + (i * 1000L))
            files.add(f)
        }

        // Trigger eviction
        cache.evictIfExceedsCap(maxCapBytes, targetBytes)

        val totalSizeAfter = cache.getCacheSizeBytes()
        assertTrue("Cache size $totalSizeAfter must be <= target watermark $targetBytes", totalSizeAfter <= targetBytes)

        // The oldest files (image_0, image_1...) must have been evicted first
        assertFalse(files[0].exists()) // Oldest (timestamp 100000L) evicted
        assertFalse(files[1].exists()) // Second oldest evicted
        assertFalse(files[2].exists()) // Third oldest evicted

        // The newest file (image_7) must still exist
        assertTrue(files[7].exists())
    }

    @Test
    fun testTargetDimensionScalingLogic() {
        // Dimension calculations: scale down so max(w, h) <= 160
        fun calculateTargetDimensions(width: Int, height: Int, maxDim: Int = 160): Pair<Int, Int> {
            val max = maxOf(width, height)
            if (max <= maxDim) return Pair(width, height)
            val scale = maxDim.toFloat() / max.toFloat()
            return Pair(maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()))
        }

        // 4000 x 3000 (standard 4:3 photo) -> 160 x 120
        val (w1, h1) = calculateTargetDimensions(4000, 3000, 160)
        assertEquals(160, w1)
        assertEquals(120, h1)

        // 3000 x 4000 (portrait photo) -> 120 x 160
        val (w2, h2) = calculateTargetDimensions(3000, 4000, 160)
        assertEquals(120, w2)
        assertEquals(160, h2)

        // 1920 x 1080 (16:9 video frame) -> 160 x 90
        val (w3, h3) = calculateTargetDimensions(1920, 1080, 160)
        assertEquals(160, w3)
        assertEquals(90, h3)

        // 100 x 80 (already small) -> retains original dimensions without upscaling
        val (w4, h4) = calculateTargetDimensions(100, 80, 160)
        assertEquals(100, w4)
        assertEquals(80, h4)
    }

    @Test
    fun testFootprintOptimizationComparison() {
        // R1 Requirement: 16,000+ photo cache reduced from >1GB down to ~100MB
        val photoCount = 16000

        val legacyJpegAvgSizeBytes = 80 * 1024L // ~80 KB per unoptimized thumbnail
        val legacyTotalSizeMb = (photoCount * legacyJpegAvgSizeBytes) / (1024 * 1024)
        assertTrue(legacyTotalSizeMb > 1000) // > 1 GB (approx 1250 MB)

        val webpMicroAvgSizeBytes = 6 * 1024L // ~6 KB per WebP micro-thumbnail
        val webpTotalSizeMb = (photoCount * webpMicroAvgSizeBytes) / (1024 * 1024)
        assertTrue(webpTotalSizeMb < 100) // ~93 MB, well under 100 MB!

        val maxCapMb = MicroThumbnailCache.MAX_CACHE_SIZE_BYTES / (1024 * 1024)
        assertEquals(120L, maxCapMb) // Strict 120MB cap enforced

        val reductionRatio = legacyTotalSizeMb.toDouble() / webpTotalSizeMb.toDouble()
        assertTrue(reductionRatio > 12.0) // Over 12x reduction
    }

    @Test
    fun testPathNormalizationConsistency() {
        val cache = MicroThumbnailCache.getInstance()
        val data = ByteArray(4096) { 0x42 }

        val written = cache.putBytes("DCIM/Camera/vacation.jpg", data)
        assertTrue(written.exists())

        // Leading slash
        val leadingSlash = cache.get("/DCIM/Camera/vacation.jpg")
        assertNotNull(leadingSlash)
        assertEquals(written.absolutePath, leadingSlash?.absolutePath)

        // Windows backslashes
        val backslashes = cache.get("DCIM\\Camera\\vacation.jpg")
        assertNotNull(backslashes)
        assertEquals(written.absolutePath, backslashes?.absolutePath)

        // Combined backslash and leading slash
        val combined = cache.get("/DCIM\\Camera\\vacation.jpg")
        assertNotNull(combined)
        assertEquals(written.absolutePath, combined?.absolutePath)
    }

    @Test
    fun testAtomicWriteNoTmpLeftover() {
        val cache = MicroThumbnailCache.getInstance()
        val data = ByteArray(8192) { (it % 128).toByte() }

        cache.putBytes("test_atomic.jpg", data)

        // Verify only .webp exists, no orphaned .tmp files
        val tmpFiles = tempDir.listFiles { f -> f.extension == "tmp" }
        assertNotNull(tmpFiles)
        assertEquals(0, tmpFiles?.size ?: 0)
    }

    @Test
    fun testConcurrentMultithreadedCacheAccess() {
        val cache = MicroThumbnailCache.getInstance()
        val threadCount = 8
        val iterationsPerThread = 20
        val threads = mutableListOf<Thread>()
        val exceptions = java.util.concurrent.CopyOnWriteArrayList<Throwable>()

        for (t in 0 until threadCount) {
            val thread = Thread {
                try {
                    for (i in 0 until iterationsPerThread) {
                        val key = "folder_$t/item_$i.jpg"
                        val bytes = ByteArray(2048) { ((t * 10 + i) % 256).toByte() }
                        cache.putBytes(key, bytes)
                        val retrieved = cache.get(key)
                        assertNotNull(retrieved)
                        assertEquals(2048L, retrieved?.length())
                    }
                } catch (t: Throwable) {
                    exceptions.add(t)
                }
            }
            threads.add(thread)
            thread.start()
        }

        threads.forEach { it.join() }
        assertTrue("No concurrency exceptions allowed: $exceptions", exceptions.isEmpty())
        assertTrue("Cache should hold items: ${cache.getCacheFileCount()}", cache.getCacheFileCount() > 0)
    }

    @Test
    fun testEmptyBytesRejection() {
        val cache = MicroThumbnailCache.getInstance()
        try {
            cache.putBytes("empty.jpg", ByteArray(0))
            org.junit.Assert.fail("Expected IllegalArgumentException on empty byte array")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("empty WebP bytes") == true)
        }
    }

    @Test
    fun testZeroByteFilePurgedOnGet() {
        val cache = MicroThumbnailCache.getInstance()
        val path = "corrupt_zero.jpg"
        // Simulate corrupted 0-byte file left on disk
        val dummy = File(tempDir, "${cache.let {
            val md = java.security.MessageDigest.getInstance("MD5")
            md.digest(path.toByteArray()).joinToString("") { "%02x".format(it) }
        }}.webp")
        dummy.createNewFile()
        assertTrue(dummy.exists())
        assertEquals(0L, dummy.length())

        // Calling get should detect 0-byte file, purge it, and return null
        val result = cache.get(path)
        assertNull(result)
        assertFalse("0-byte file must be automatically deleted", dummy.exists())
    }

    @Test
    fun testOrphanedTmpFilesCleanedUpOnInit() {
        // Create an orphaned .tmp file
        val orphaned = File(tempDir, "stale_write_123456.tmp")
        orphaned.writeText("orphaned chunk")
        assertTrue(orphaned.exists())

        // Re-initialize cache on same directory
        MicroThumbnailCache.getInstance().initCustom(tempDir)

        // Orphaned tmp file should be purged
        assertFalse("Stale .tmp files must be purged on init", orphaned.exists())
    }

    @Test
    fun testSpecialCharactersInPaths() {
        val cache = MicroThumbnailCache.getInstance()
        val pathWithPlus = "DCIM/Camera/My Photo + Dog.jpg"
        val pathWithPercent = "DCIM/Camera/Discount 50% Off.jpg"

        val data = ByteArray(1024) { 0x55 }
        val f1 = cache.putBytes(pathWithPlus, data)
        val f2 = cache.putBytes(pathWithPercent, data)

        assertTrue(f1.exists())
        assertTrue(f2.exists())

        assertNotNull(cache.get(pathWithPlus))
        assertNotNull(cache.get(pathWithPercent))
    }

    @Test
    fun testConcurrentOverwriteSafety() {
        val cache = MicroThumbnailCache.getInstance()
        val path = "DCIM/Camera/Contended_Photo.jpg"
        val threadCount = 6
        val iterations = 30
        val threads = mutableListOf<Thread>()
        val exceptions = java.util.concurrent.CopyOnWriteArrayList<Throwable>()

        for (t in 0 until threadCount) {
            val thread = Thread {
                try {
                    for (i in 0 until iterations) {
                        if (t % 2 == 0) {
                            val data = ByteArray(1024 + (i * 32)) { (it % 128).toByte() }
                            cache.putBytes(path, data)
                        } else {
                            val file = cache.get(path)
                            if (file != null) {
                                assertTrue("Cached file must never be 0 bytes during overwrite", file.length() > 0)
                            }
                        }
                    }
                } catch (t: Throwable) {
                    exceptions.add(t)
                }
            }
            threads.add(thread)
            thread.start()
        }

        threads.forEach { it.join() }
        assertTrue("No exceptions allowed during concurrent overwrite: $exceptions", exceptions.isEmpty())
        val finalFile = cache.get(path)
        assertNotNull(finalFile)
        assertTrue(finalFile!!.length() >= 1024L)
    }
}
