package com.fur.fursmb.core.thumbnail

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import android.util.Log
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Generates ultra-compact WebP micro-thumbnails (~160px dimension, quality 70-75)
 * with single-file footprint around 5-8KB (average <= 10KB).
 *
 * Implements embedded EXIF thumbnail extraction to eliminate full-file downloads
 * during gallery indexing.
 */
object MicroThumbnailGenerator {

    private const val TAG = "MicroThumbGenerator"

    const val TARGET_DIMENSION = 160 // ~160px target dimension
    const val DEFAULT_QUALITY = 75   // 70-75 quality range

    /**
     * Attempts to extract embedded EXIF thumbnail from JPEG/HEIC/RAW header bytes.
     * If available, eliminates reading the rest of the multi-megabyte image file from SMB.
     */
    fun extractExifThumbnail(headerBytes: ByteArray): Bitmap? {
        if (headerBytes.isEmpty()) return null
        return try {
            val bais = ByteArrayInputStream(headerBytes)
            val exif = ExifInterface(bais)

            if (exif.hasThumbnail()) {
                val thumbBytes = exif.thumbnailBytes
                if (thumbBytes != null && thumbBytes.isNotEmpty()) {
                    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(thumbBytes, 0, thumbBytes.size, boundsOpts)

                    val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                    val sampleSize = if (maxDim > TARGET_DIMENSION) maxOf(1, maxDim / TARGET_DIMENSION) else 1

                    val decodeOpts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    val rawBitmap = BitmapFactory.decodeByteArray(thumbBytes, 0, thumbBytes.size, decodeOpts)
                        ?: return null

                    // Handle EXIF orientation
                    val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                    val rotatedBitmap = applyExifOrientation(rawBitmap, orientation)

                    val finalScaled = scaleToTarget(rotatedBitmap, TARGET_DIMENSION)
                    Log.d(TAG, "Successfully extracted EXIF thumbnail (${finalScaled.width}x${finalScaled.height})")
                    return finalScaled
                }
            }
            null
        } catch (e: Exception) {
            Log.d(TAG, "No embedded EXIF thumbnail found: ${e.message}")
            null
        }
    }

    /**
     * Decodes an image from byte array into an ultra-compact micro-thumbnail.
     * Uses inSampleSize and RGB_565 to minimize memory usage and avoid OOM.
     */
    fun generateFromImageBytes(bytes: ByteArray, maxDimension: Int = TARGET_DIMENSION): Bitmap? {
        if (bytes.isEmpty()) return null
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)

            val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            val sampleSize = if (maxDim > maxDimension) maxOf(1, maxDim / maxDimension) else 1

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val rawBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: return null

            val orientation = try {
                ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } catch (ignored: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }
            val rotatedBitmap = applyExifOrientation(rawBitmap, orientation)

            scaleToTarget(rotatedBitmap, maxDimension)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to decode image micro-thumbnail: ${e.message}")
            null
        }
    }

    /**
     * Scales bitmap so its maximum dimension is at most targetDimension.
     */
    fun scaleToTarget(bitmap: Bitmap, targetDimension: Int = TARGET_DIMENSION): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val maxDim = maxOf(width, height)
        if (maxDim <= targetDimension) return bitmap

        val scale = targetDimension.toFloat() / maxDim.toFloat()
        val targetW = maxOf(1, (width * scale).toInt())
        val targetH = maxOf(1, (height * scale).toInt())

        val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        if (scaled != bitmap) {
            bitmap.recycle()
        }
        return scaled
    }

    /**
     * Compresses bitmap into WebP bytes.
     * Uses WEBP_LOSSY on API 30+ and WEBP on API 28-29.
     */
    fun compressToWebP(bitmap: Bitmap, quality: Int = DEFAULT_QUALITY): ByteArray {
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        val baos = ByteArrayOutputStream()
        bitmap.compress(format, quality.coerceIn(0, 100), baos)
        return baos.toByteArray()
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1.0f, 1.0f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1.0f, -1.0f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1.0f, 1.0f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1.0f, 1.0f)
            }
            else -> return bitmap
        }
        return try {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated != bitmap) {
                bitmap.recycle()
            }
            rotated
        } catch (e: Exception) {
            bitmap
        }
    }
}
