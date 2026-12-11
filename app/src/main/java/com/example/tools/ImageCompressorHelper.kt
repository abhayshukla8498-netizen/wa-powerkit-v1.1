package com.example.tools

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import com.bumptech.glide.Glide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class ImageSourceMeta(
    val originalSizeBytes: Long,
    val width: Int,
    val height: Int
)

data class CompressedImageResult(
    val file: File,
    val originalSizeBytes: Long,
    val compressedSizeBytes: Long,
    val width: Int,
    val height: Int,
    val quality: Int,
    val targetBytes: Long,
    val hitTargetLimit: Boolean
)

object ImageCompressorHelper {

    private const val OUTPUT_SUBFOLDER = "WAPowerKit"
    private const val MAX_INITIAL_DIM = 2400
    private const val MIN_DIM = 240

    suspend fun inspectImage(context: Context, uri: Uri): ImageSourceMeta? =
        withContext(Dispatchers.IO) {
            try {
                val sizeBytes = queryFileSizeBytes(context, uri)
                val bmp = Glide.with(context.applicationContext)
                    .asBitmap()
                    .load(uri)
                    .submit()
                    .get()
                val w = bmp.width
                val h = bmp.height
                ImageSourceMeta(
                    originalSizeBytes = if (sizeBytes > 0L) sizeBytes else estimateJpegSize(bmp),
                    width = w,
                    height = h
                )
            } catch (_: Exception) {
                null
            }
        }

    suspend fun compressImageToTarget(
        context: Context,
        uri: Uri,
        originalSizeBytes: Long,
        targetMaxBytes: Long
    ): CompressedImageResult? = withContext(Dispatchers.IO) {
        try {
            currentCoroutineContext().ensureActive()
            val loaded = Glide.with(context.applicationContext)
                .asBitmap()
                .load(uri)
                .centerInside()
                .submit(MAX_INITIAL_DIM, MAX_INITIAL_DIM)
                .get()

            if (loaded.width <= 0 || loaded.height <= 0) return@withContext null

            val sourceRgb = ensureOpaqueBitmap(loaded)
            val tempCreated = sourceRgb !== loaded

            try {
                var currentBitmap = sourceRgb
                var bestBytes: ByteArray? = null
                var bestWidth = currentBitmap.width
                var bestHeight = currentBitmap.height
                var bestQuality = 90
                var hitTarget = false

                // Try progressive scale steps (100%, 82%, 66%, 50%, 38%, 28%, 20%)
                val scaleSteps = floatArrayOf(1.0f, 0.82f, 0.66f, 0.50f, 0.38f, 0.28f, 0.20f)
                var smallestBytes: ByteArray? = null
                var smallestWidth = currentBitmap.width
                var smallestHeight = currentBitmap.height
                var smallestQuality = 15

                for (scale in scaleSteps) {
                    currentCoroutineContext().ensureActive()
                    val candidateBmp = if (scale >= 0.99f) {
                        sourceRgb
                    } else {
                        val w = max(MIN_DIM, (sourceRgb.width * scale).roundToInt())
                        val h = max(MIN_DIM, (sourceRgb.height * scale).roundToInt())
                        if (w >= sourceRgb.width && h >= sourceRgb.height) {
                            sourceRgb
                        } else {
                            Bitmap.createScaledBitmap(sourceRgb, w, h, true)
                        }
                    }

                    try {
                        // First check max quality at this dimension
                        val qHigh = compressJpegBytes(candidateBmp, 94)
                        if (qHigh.size.toLong() <= targetMaxBytes) {
                            bestBytes = qHigh
                            bestWidth = candidateBmp.width
                            bestHeight = candidateBmp.height
                            bestQuality = 94
                            hitTarget = true
                            break
                        }

                        // Check minimum readable quality at this dimension
                        val qLow = compressJpegBytes(candidateBmp, 18)
                        if (smallestBytes == null || qLow.size < smallestBytes.size) {
                            smallestBytes = qLow
                            smallestWidth = candidateBmp.width
                            smallestHeight = candidateBmp.height
                            smallestQuality = 18
                        }

                        if (qLow.size.toLong() <= targetMaxBytes) {
                            // Binary search between quality 18 and 94 for highest clarity <= target
                            var lo = 18
                            var hi = 94
                            var foundBytes = qLow
                            var foundQ = 18
                            while (lo <= hi) {
                                currentCoroutineContext().ensureActive()
                                val mid = (lo + hi) / 2
                                val bytes = compressJpegBytes(candidateBmp, mid)
                                if (bytes.size.toLong() <= targetMaxBytes) {
                                    foundBytes = bytes
                                    foundQ = mid
                                    lo = mid + 4
                                } else {
                                    hi = mid - 4
                                }
                            }
                            bestBytes = foundBytes
                            bestWidth = candidateBmp.width
                            bestHeight = candidateBmp.height
                            bestQuality = foundQ
                            hitTarget = true
                            break
                        }
                    } finally {
                        if (candidateBmp !== sourceRgb && !candidateBmp.isRecycled) {
                            candidateBmp.recycle()
                        }
                    }
                }

                val finalBytes = bestBytes ?: smallestBytes ?: return@withContext null
                val finalWidth = if (bestBytes != null) bestWidth else smallestWidth
                val finalHeight = if (bestBytes != null) bestHeight else smallestHeight
                val finalQuality = if (bestBytes != null) bestQuality else smallestQuality

                val outDir = File(context.cacheDir, "compressed_images").apply {
                    if (exists()) listFiles()?.forEach { it.delete() } else mkdirs()
                }
                val outFile = File(outDir, "WAPowerKit_Compressed_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { it.write(finalBytes) }

                CompressedImageResult(
                    file = outFile,
                    originalSizeBytes = max(originalSizeBytes, finalBytes.size.toLong()),
                    compressedSizeBytes = finalBytes.size.toLong(),
                    width = finalWidth,
                    height = finalHeight,
                    quality = finalQuality,
                    targetBytes = targetMaxBytes,
                    hitTargetLimit = hitTarget
                )
            } finally {
                if (tempCreated && !sourceRgb.isRecycled) {
                    sourceRgb.recycle()
                }
            }
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveImageToGallery(
        context: Context,
        sourceFile: File,
        mimeType: String = "image/jpeg",
        filePrefix: String = "WAPowerKit_IMG"
    ): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists()) return@withContext false
        val ext = if (mimeType == "image/png") "png" else "jpg"
        val fileName = "${filePrefix}_${System.currentTimeMillis()}.$ext"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveImageMediaStoreQ(context, sourceFile, fileName, mimeType)
        } else {
            saveImageLegacyPreQ(context, sourceFile, fileName, mimeType)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveImageMediaStoreQ(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String
    ): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$OUTPUT_SUBFOLDER")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val destUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return false
        return try {
            FileInputStream(sourceFile).use { input ->
                resolver.openOutputStream(destUri)?.use { output ->
                    input.copyTo(output)
                } ?: return false
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(destUri, values, null, null)
            true
        } catch (_: Exception) {
            resolver.delete(destUri, null, null)
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun saveImageLegacyPreQ(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String
    ): Boolean {
        val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        val outDir = File(picturesDir, OUTPUT_SUBFOLDER).apply {
            if (!exists()) mkdirs()
        }
        val outFile = File(outDir, fileName)
        return try {
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
            MediaScannerConnection.scanFile(
                context,
                arrayOf(outFile.absolutePath),
                arrayOf(mimeType),
                null
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun ensureOpaqueBitmap(src: Bitmap): Bitmap {
        if (!src.hasAlpha()) return src
        val opaque = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(opaque)
        c.drawColor(Color.WHITE)
        c.drawBitmap(src, 0f, 0f, null)
        return opaque
    }

    private fun compressJpegBytes(bitmap: Bitmap, quality: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(10, 100), baos)
        return baos.toByteArray()
    }

    private fun estimateJpegSize(bitmap: Bitmap): Long {
        return compressJpegBytes(bitmap, 95).size.toLong()
    }

    private fun queryFileSizeBytes(context: Context, uri: Uri): Long {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else 0L
                } else 0L
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }
}
