package com.fur.fursmb.core.smb

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Log
import com.fur.fursmb.core.thumbnail.MicroThumbnailCache
import com.fur.fursmb.core.thumbnail.MicroThumbnailGenerator
import com.fur.fursmb.data.model.SmbServerConfig
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.EnumSet
import java.util.concurrent.Semaphore

class SmbStreamProxy private constructor() : NanoHTTPD(HOST, PORT) {

    companion object {
        private const val TAG = "SmbStreamProxy"
        const val HOST = "127.0.0.1"
        const val PORT = 8998

        @Volatile
        private var instance: SmbStreamProxy? = null

        fun getInstance(): SmbStreamProxy {
            return instance ?: synchronized(this) {
                instance ?: SmbStreamProxy().also { instance = it }
            }
        }
    }

    private var currentConfig: SmbServerConfig? = null
    // Concurrency throttle for background thumbnail extractions to prevent SMB socket thrashing and OOM spikes
    private val thumbGenerationSemaphore = Semaphore(3)

    fun initCache(context: Context) {
        MicroThumbnailCache.getInstance().init(context)
    }

    fun setServerConfig(config: SmbServerConfig) {
        this.currentConfig = config
    }

    fun ensureStarted() {
        if (!isAlive) {
            try {
                start(SOCKET_READ_TIMEOUT, false)
                Log.i(TAG, "SmbStreamProxy started on $HOST:$PORT")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start SmbStreamProxy", e)
            }
        }
    }

    fun getStreamUrl(remotePath: String): String {
        ensureStarted()
        val encodedPath = java.net.URLEncoder.encode(remotePath, "UTF-8")
        return "http://$HOST:$PORT/stream?path=$encodedPath"
    }

    fun getStreamUrl(config: SmbServerConfig, remotePath: String): String {
        setServerConfig(config)
        return getStreamUrl(remotePath)
    }

    fun getThumbnailUrl(remotePath: String): String {
        ensureStarted()
        val encodedPath = java.net.URLEncoder.encode(remotePath, "UTF-8")
        return "http://$HOST:$PORT/thumb?path=$encodedPath"
    }

    fun getThumbnailUrl(config: SmbServerConfig, remotePath: String): String {
        setServerConfig(config)
        return getThumbnailUrl(remotePath)
    }

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        val config = currentConfig
        if (config == null || !config.isConfigured) {
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "SMB not configured")
        }

        val params = session.parameters
        val rawPath = params["path"]?.firstOrNull() ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing path")
        // NanoHTTPD's HTTPSession already performs URL decoding on query parameters.
        // Avoid secondary URL decoding which corrupts '+' characters and throws on '%' in filenames.
        val remotePath = rawPath.trim().replace('\\', '/').trim('/')

        return when (uri) {
            "/thumb" -> {
                try {
                    serveThumb(config, remotePath)
                } catch (e: Exception) {
                    Log.e(TAG, "Error serving thumb for $remotePath", e)
                    newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Error: ${e.message}")
                }
            }
            "/stream" -> {
                try {
                    serveSmbStream(config, remotePath, session.headers)
                } catch (e: Exception) {
                    Log.e(TAG, "Error serving stream for $remotePath", e)
                    newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Error: ${e.message}")
                }
            }
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
        }
    }

    private fun md5(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        return md.digest(input.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun serveThumb(config: SmbServerConfig, remotePath: String): Response {
        val thumbCache = MicroThumbnailCache.getInstance()
        val cachedFile = thumbCache.get(remotePath)
        if (cachedFile != null && cachedFile.length() > 0) {
            return newFixedLengthResponse(Response.Status.OK, "image/webp", FileInputStream(cachedFile), cachedFile.length())
        }

        val smbManager = SmbManager.getInstance()
        val ext = remotePath.substringAfterLast('.', "").lowercase()
        val isImage = ext in listOf("jpg", "jpeg", "png", "webp", "bmp", "heic")
        val isVideo = ext in listOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v")

        thumbGenerationSemaphore.acquire()
        try {
            if (isImage) {
                try {
                    smbManager.withDiskShare(config) { share ->
                        val smbFile = share.openFile(
                            remotePath,
                            EnumSet.of(AccessMask.GENERIC_READ),
                            EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                            EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ),
                            SMB2CreateDisposition.FILE_OPEN,
                            null
                        )
                        try {
                            val fileLength = smbFile.fileInformation.standardInformation.endOfFile
                            // 1. Read first 256KB to attempt embedded EXIF thumbnail extraction
                            val headerSize = minOf(fileLength, 256 * 1024L).toInt()
                            val headerBytes = ByteArray(headerSize)
                            var headerRead = 0
                            smbFile.inputStream.use { input ->
                                while (headerRead < headerSize) {
                                    val r = input.read(headerBytes, headerRead, headerSize - headerRead)
                                    if (r <= 0) break
                                    headerRead += r
                                }

                                // Try EXIF extraction first (avoids full-file SMB download!)
                                var thumbBitmap = MicroThumbnailGenerator.extractExifThumbnail(
                                    if (headerRead == headerSize) headerBytes else headerBytes.copyOf(headerRead)
                                )

                                // 2. If no embedded EXIF thumbnail, read up to 4MB max to decode the downsampled image safely
                                if (thumbBitmap == null) {
                                    val maxImageDecodeBytes = 4 * 1024 * 1024L // Capped at 4MB to prevent JVM OOM spikes
                                    val toRead = minOf(fileLength, maxImageDecodeBytes).toInt()
                                    val fullBytes = if (toRead > headerRead) {
                                        val buf = ByteArray(toRead)
                                        System.arraycopy(headerBytes, 0, buf, 0, headerRead)
                                        var moreRead = headerRead
                                        while (moreRead < toRead) {
                                            val r = input.read(buf, moreRead, toRead - moreRead)
                                            if (r <= 0) break
                                            moreRead += r
                                        }
                                        if (moreRead == toRead) buf else buf.copyOf(moreRead)
                                    } else {
                                        if (headerRead == headerSize) headerBytes else headerBytes.copyOf(headerRead)
                                    }
                                    thumbBitmap = MicroThumbnailGenerator.generateFromImageBytes(fullBytes, MicroThumbnailGenerator.TARGET_DIMENSION)
                                }

                                val finalThumb = thumbBitmap
                                if (finalThumb != null) {
                                    val webpBytes = MicroThumbnailGenerator.compressToWebP(finalThumb, MicroThumbnailGenerator.DEFAULT_QUALITY)
                                    finalThumb.recycle()
                                    thumbCache.putBytes(remotePath, webpBytes)
                                    return newFixedLengthResponse(Response.Status.OK, "image/webp", java.io.ByteArrayInputStream(webpBytes), webpBytes.size.toLong())
                                }
                            }
                        } finally {
                            try { smbFile.close() } catch (ignored: Exception) {}
                        }
                    }

                    val savedFile = thumbCache.get(remotePath)
                    if (savedFile != null && savedFile.length() > 0) {
                        return newFixedLengthResponse(Response.Status.OK, "image/webp", FileInputStream(savedFile), savedFile.length())
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to generate micro-thumb for $remotePath: ${e.message}")
                }
            } else if (isVideo) {
                try {
                    // Directly leverage SmbStreamProxy HTTP Range requests to extract video frame
                    // Works seamlessly for all MP4 files regardless of whether 'moov' atom is at beginning or end,
                    // eliminating temp file creation and disk I/O.
                    val streamUrl = getStreamUrl(config, remotePath)
                    val retriever = MediaMetadataRetriever()
                    var thumbBitmap: Bitmap? = null
                    try {
                        retriever.setDataSource(streamUrl, HashMap<String, String>())
                        thumbBitmap = retriever.getFrameAtTime(1000000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?: retriever.frameAtTime
                    } catch (e: Exception) {
                        Log.w(TAG, "Stream-based video thumbnail failed for $remotePath: ${e.message}")
                    } finally {
                        try { retriever.release() } catch (ignored: Exception) {}
                    }

                    val finalVideoThumb = thumbBitmap
                    if (finalVideoThumb != null) {
                        val scaled = MicroThumbnailGenerator.scaleToTarget(finalVideoThumb, MicroThumbnailGenerator.TARGET_DIMENSION)
                        val webpBytes = MicroThumbnailGenerator.compressToWebP(scaled, MicroThumbnailGenerator.DEFAULT_QUALITY)
                        if (scaled != finalVideoThumb && !scaled.isRecycled) scaled.recycle()
                        if (!finalVideoThumb.isRecycled) finalVideoThumb.recycle()
                        thumbCache.putBytes(remotePath, webpBytes)
                        return newFixedLengthResponse(Response.Status.OK, "image/webp", java.io.ByteArrayInputStream(webpBytes), webpBytes.size.toLong())
                    }

                    val savedFile = thumbCache.get(remotePath)
                    if (savedFile != null && savedFile.length() > 0) {
                        return newFixedLengthResponse(Response.Status.OK, "image/webp", FileInputStream(savedFile), savedFile.length())
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to extract video micro-thumbnail for $remotePath: ${e.message}")
                }
            }
        } finally {
            thumbGenerationSemaphore.release()
        }

        // Fallback: standard stream
        return serveSmbStream(config, remotePath, emptyMap())
    }

    private fun serveSmbStream(config: SmbServerConfig, remotePath: String, headers: Map<String, String>): Response {
        val rangeHeader = headers["range"]
        val smbManager = SmbManager.getInstance()
        val fileSession = smbManager.openFileForRead(config, remotePath)

        try {
            val fileLength = fileSession.file.fileInformation.standardInformation.endOfFile
            val mimeType = getMimeType(remotePath)

            var startFrom = 0L
            var endAt = fileLength - 1

            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val value = rangeHeader.substring(6).trim()
                val minusIndex = value.indexOf('-')
                if (minusIndex != -1) {
                    val startStr = value.substring(0, minusIndex).trim()
                    val endStr = value.substring(minusIndex + 1).trim()

                    if (startStr.isNotEmpty()) {
                        startFrom = startStr.toLongOrNull() ?: 0L
                    }
                    if (endStr.isNotEmpty()) {
                        val parsedEnd = endStr.toLongOrNull()
                        if (parsedEnd != null && parsedEnd < fileLength) {
                            endAt = parsedEnd
                        }
                    }
                }
            }

            if (startFrom > endAt || startFrom >= fileLength) {
                fileSession.close()
                return newFixedLengthResponse(
                    Response.Status.RANGE_NOT_SATISFIABLE,
                    MIME_PLAINTEXT,
                    ""
                ).apply {
                    addHeader("Content-Range", "bytes */$fileLength")
                }
            }

            val contentLength = endAt - startFrom + 1

            // SmbRangeInputStream keeps fileSession alive until NanoHTTPD closes it
            val smbInputStream = SmbRangeInputStream(fileSession, startFrom, contentLength)

            val status = if (rangeHeader != null) Response.Status.PARTIAL_CONTENT else Response.Status.OK
            val response = newChunkedResponse(status, mimeType, smbInputStream)

            response.addHeader("Accept-Ranges", "bytes")
            response.addHeader("Content-Length", contentLength.toString())
            if (rangeHeader != null) {
                response.addHeader("Content-Range", "bytes $startFrom-$endAt/$fileLength")
            }
            return response
        } catch (e: Exception) {
            fileSession.close()
            throw e
        }
    }

    private fun getMimeType(path: String): String {
        val ext = path.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "webm" -> "video/webm"
            "flv" -> "video/x-flv"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "aac" -> "audio/aac"
            "ogg" -> "audio/ogg"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "application/octet-stream"
        }
    }

    private class SmbRangeInputStream(
        private val session: SmbFileSession,
        private var currentOffset: Long,
        private val totalLength: Long
    ) : InputStream() {

        private var bytesReadSoFar = 0L

        override fun read(): Int {
            val single = ByteArray(1)
            val res = read(single, 0, 1)
            return if (res == 1) single[0].toInt() and 0xFF else -1
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (bytesReadSoFar >= totalLength) return -1

            val toRead = minOf(len.toLong(), totalLength - bytesReadSoFar).toInt()
            if (toRead <= 0) return -1

            val read = session.file.read(b, currentOffset, off, toRead)
            if (read > 0) {
                currentOffset += read
                bytesReadSoFar += read
            }
            return read
        }

        override fun close() {
            try {
                session.close()
            } catch (ignored: Exception) {}
            super.close()
        }
    }
}
