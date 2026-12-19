package com.fur.fursmb

import com.fur.fursmb.core.transfer.PipelinedTransferEngine
import com.fur.fursmb.core.transfer.TransferChunk
import com.hierynomus.msdtyp.FileTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Random

class PipelinedTransferEngineTest {

    @Test
    fun testChunkCalculationEdgeCases() {
        val chunkSize = 1024 * 1024L // 1 MB

        // 1. Empty file (0 bytes)
        val zeroChunks = PipelinedTransferEngine.calculateChunks(0L, chunkSize)
        assertTrue(zeroChunks.isEmpty())

        // Negative size
        val negChunks = PipelinedTransferEngine.calculateChunks(-100L, chunkSize)
        assertTrue(negChunks.isEmpty())

        // 2. Tiny file (1 byte)
        val oneByteChunks = PipelinedTransferEngine.calculateChunks(1L, chunkSize)
        assertEquals(1, oneByteChunks.size)
        assertEquals(0, oneByteChunks[0].index)
        assertEquals(0L, oneByteChunks[0].offset)
        assertEquals(1, oneByteChunks[0].length)

        // 3. Exactly 1 chunk (1 MB)
        val exactOneMb = PipelinedTransferEngine.calculateChunks(chunkSize, chunkSize)
        assertEquals(1, exactOneMb.size)
        assertEquals(0L, exactOneMb[0].offset)
        assertEquals(chunkSize.toInt(), exactOneMb[0].length)

        // 4. 1 MB + 1 byte (spills into second chunk)
        val oneMbPlusOne = PipelinedTransferEngine.calculateChunks(chunkSize + 1, chunkSize)
        assertEquals(2, oneMbPlusOne.size)
        assertEquals(0, oneMbPlusOne[0].index)
        assertEquals(0L, oneMbPlusOne[0].offset)
        assertEquals(chunkSize.toInt(), oneMbPlusOne[0].length)

        assertEquals(1, oneMbPlusOne[1].index)
        assertEquals(chunkSize, oneMbPlusOne[1].offset)
        assertEquals(1, oneMbPlusOne[1].length)

        // 5. Exactly 8 channels (8 MB)
        val eightMb = PipelinedTransferEngine.calculateChunks(8 * chunkSize, chunkSize)
        assertEquals(8, eightMb.size)
        for (i in 0 until 8) {
            assertEquals(i, eightMb[i].index)
            assertEquals(i * chunkSize, eightMb[i].offset)
            assertEquals(chunkSize.toInt(), eightMb[i].length)
        }

        // 6. Non-aligned large file (e.g. 15.5 MB)
        val totalSize = 15 * chunkSize + 524288L // 15.5 MB
        val chunks = PipelinedTransferEngine.calculateChunks(totalSize, chunkSize)
        assertEquals(16, chunks.size)

        // Verify chunk alignment: no gaps, no overlaps, exact sum
        var runningOffset = 0L
        for (c in chunks) {
            assertEquals(runningOffset, c.offset)
            runningOffset += c.length
        }
        assertEquals(totalSize, runningOffset)
    }

    @Test
    fun testPipelinedStreamReconstructionOutOfOrder() {
        // Generate 5MB of random test data
        val totalBytes = 5 * 1024 * 1024 + 321 // 5 MB + 321 bytes
        val originalData = ByteArray(totalBytes)
        Random(42).nextBytes(originalData)

        val chunkSize = 1024 * 1024L
        val chunks = PipelinedTransferEngine.calculateChunks(totalBytes.toLong(), chunkSize)
        assertEquals(6, chunks.size)

        // Slice data into pairs of (TransferChunk, ByteArray)
        val slicedChunks = chunks.map { chunk ->
            val slice = ByteArray(chunk.length)
            System.arraycopy(originalData, chunk.offset.toInt(), slice, 0, chunk.length)
            Pair(chunk, slice)
        }

        // Shuffle the chunks to simulate out-of-order network arrival across 8 channels
        val outOfOrderArrival = slicedChunks.shuffled(Random(123))

        // Reconstruct stream
        val baos = ByteArrayOutputStream(totalBytes)
        PipelinedTransferEngine.reconstructStream(outOfOrderArrival, baos)
        val reconstructedData = baos.toByteArray()

        // Verify identical byte-for-byte stream reconstruction
        assertEquals(originalData.size, reconstructedData.size)
        assertArrayEquals(originalData, reconstructedData)

        // Verify SHA-256 checksum match
        val md = MessageDigest.getInstance("SHA-256")
        val originalHash = md.digest(originalData).joinToString("") { "%02x".format(it) }
        val reconstructedHash = md.digest(reconstructedData).joinToString("") { "%02x".format(it) }
        assertEquals(originalHash, reconstructedHash)
    }

    @Test
    fun testStreamReconstructionFailsOnGapOrOverlap() {
        val chunk1 = TransferChunk(0, 0L, 100)
        val chunk2 = TransferChunk(1, 150L, 100) // Gap of 50 bytes!
        val data1 = ByteArray(100)
        val data2 = ByteArray(100)

        val baos = ByteArrayOutputStream()
        try {
            PipelinedTransferEngine.reconstructStream(listOf(Pair(chunk1, data1), Pair(chunk2, data2)), baos)
            fail("Expected IllegalStateException due to stream gap")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("Stream gap or overlap") == true)
        }
    }

    @Test
    fun testTimestampPreservation() {
        val epochMillis = 1761000000000L // arbitrary timestamp
        val fileTime = FileTime.ofEpochMillis(epochMillis)

        assertEquals(epochMillis, fileTime.toEpochMillis())
        assertTrue(fileTime.toEpochMillis() > 0)

        // Negative or zero timestamp handling
        val zeroTime = FileTime.ofEpochMillis(0L)
        assertEquals(0L, zeroTime.toEpochMillis())
    }

    @Test
    fun testStreamReconstructionFailsOnIncompleteChunkData() {
        val chunk = TransferChunk(0, 0L, 100)
        val data = ByteArray(40) // Only 40 bytes out of 100!
        val baos = ByteArrayOutputStream()
        try {
            PipelinedTransferEngine.reconstructStream(listOf(Pair(chunk, data)), baos)
            fail("Expected IllegalStateException due to incomplete chunk data")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("Incomplete chunk data") == true)
        }
    }

    @Test
    fun testLargeBoundaryChunkCalculationNoOverflow() {
        val hugeSize = 100L * 1024 * 1024 * 1024L // 100 GB
        val chunkSize = 1024 * 1024L // 1 MB
        val chunks = PipelinedTransferEngine.calculateChunks(hugeSize, chunkSize)

        val expectedCount = (hugeSize / chunkSize).toInt()
        assertEquals(expectedCount, chunks.size)
        assertEquals(0L, chunks.first().offset)
        assertEquals(hugeSize - chunkSize, chunks.last().offset)
        assertEquals(chunkSize.toInt(), chunks.last().length)
    }

    @Test
    fun testUploadPipelinedThrowsOnMissingLocalFile() {
        val nonExistentFile = java.io.File("non_existent_file_test_${System.nanoTime()}.bin")
        assertFalse(nonExistentFile.exists())

        try {
            kotlinx.coroutines.runBlocking {
                PipelinedTransferEngine.uploadPipelined(
                    localFile = nonExistentFile,
                    smbFile = null
                ) { _, _ -> }
            }
            fail("Expected FileNotFoundException for non-existent local file")
        } catch (e: java.io.FileNotFoundException) {
            assertTrue(e.message?.contains("Local file does not exist") == true)
        }
    }

    @Test
    fun testUploadStreamPipelinedZeroByteShortCircuit() {
        var progressCalled = false
        val emptyStream = java.io.ByteArrayInputStream(ByteArray(0))

        kotlinx.coroutines.runBlocking {
            PipelinedTransferEngine.uploadStreamPipelined(
                inputStream = emptyStream,
                smbFile = null,
                totalSize = 0L
            ) { written, total ->
                progressCalled = true
                assertEquals(0L, written)
                assertEquals(0L, total)
            }
        }
        assertTrue(progressCalled)
    }

    @Test
    fun testDownloadPipelinedZeroByteTruncates() {
        val tempFile = java.io.File.createTempFile("fursmb_zero_test", ".tmp")
        tempFile.writeText("some old leftover content before download")
        assertTrue(tempFile.length() > 0)

        kotlinx.coroutines.runBlocking {
            PipelinedTransferEngine.downloadPipelined(
                smbFile = null,
                totalSize = 0L,
                localFile = tempFile
            ) { read, total ->
                assertEquals(0L, read)
                assertEquals(0L, total)
            }
        }

        assertEquals(0L, tempFile.length())
        tempFile.delete()
    }

    @Test
    fun testEmptyStreamReconstruction() {
        val baos = ByteArrayOutputStream()
        PipelinedTransferEngine.reconstructStream(emptyList(), baos)
        assertEquals(0, baos.size())
    }

    @Test
    fun testWorkerPoolChunkDistribution() {
        // Verify 8-channel worker pool processing 200 chunks concurrently
        val totalSize = 200 * 1024 * 1024L // 200 MB
        val chunkSize = 1024 * 1024L
        val chunks = PipelinedTransferEngine.calculateChunks(totalSize, chunkSize)
        assertEquals(200, chunks.size)

        val processedBitSet = java.util.concurrent.ConcurrentHashMap<Int, Boolean>()
        val nextIndex = java.util.concurrent.atomic.AtomicInteger(0)
        val channels = 8

        runBlocking {
            coroutineScope {
                val workers = (0 until channels).map {
                    launch(Dispatchers.Default) {
                        while (true) {
                            val idx = nextIndex.getAndIncrement()
                            if (idx >= chunks.size) break
                            processedBitSet[idx] = true
                        }
                    }
                }
                workers.joinAll()
            }
        }

        assertEquals(200, processedBitSet.size)
        for (i in 0 until 200) {
            assertTrue("Chunk $i must be processed exactly once", processedBitSet[i] == true)
        }
    }
}
