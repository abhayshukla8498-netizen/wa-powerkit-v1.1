package com.example.tools

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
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
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PdfBuildResult(
    val file: File,
    val pageCount: Int,
    val sizeBytes: Long,
    val hitTargetLimit: Boolean,
    val targetBytes: Long?
)

object ImageToPdfHelper {

    private const val PAGE_SHORT_PT = 595
    private const val PAGE_LONG_PT = 842
    private const val PAGE_MARGIN_PT = 20f
    private const val OUTPUT_SUBFOLDER = "WAPowerKit"
    private const val MAX_SOURCE_DIM_PX = 1500
    private const val MIN_DIM_PX = 120

    suspend fun createPdfFromImages(
        context: Context,
        imageUris: List<Uri>,
        targetMaxBytes: Long?,
        customFileName: String
    ): PdfBuildResult? = withContext(Dispatchers.IO) {
        if (imageUris.isEmpty()) return@withContext null

        val sourceBitmaps = mutableListOf<Bitmap>()
        try {
            for (uri in imageUris) {
                currentCoroutineContext().ensureActive()
                val bmp = try {
                    Glide.with(context.applicationContext)
                        .asBitmap()
                        .load(uri)
                        .centerInside()
                        .submit(MAX_SOURCE_DIM_PX, MAX_SOURCE_DIM_PX)
                        .get()
                } catch (_: Exception) {
                    null
                }
                if (bmp != null && bmp.width > 0 && bmp.height > 0) {
                    sourceBitmaps.add(bmp)
                }
            }

            if (sourceBitmaps.isEmpty()) return@withContext null

            val safeName = sanitizePdfFileName(customFileName)
            val outDir = File(context.cacheDir, "pdf_output").apply {
                if (exists()) listFiles()?.forEach { it.delete() } else mkdirs()
            }
            val outFile = File(outDir, safeName)

            if (targetMaxBytes == null) {
                val bytes = renderPdfBytes(sourceBitmaps, MAX_SOURCE_DIM_PX, useRgb565 = false)
                    ?: return@withContext null
                FileOutputStream(outFile).use { it.write(bytes) }
                return@withContext PdfBuildResult(
                    file = outFile,
                    pageCount = sourceBitmaps.size,
                    sizeBytes = bytes.size.toLong(),
                    hitTargetLimit = true,
                    targetBytes = null
                )
            }

            // Try crisp initial pass first
            val highBytes = renderPdfBytes(sourceBitmaps, 1360, useRgb565 = false)
                ?: return@withContext null
            if (highBytes.size.toLong() <= targetMaxBytes) {
                FileOutputStream(outFile).use { it.write(highBytes) }
                return@withContext PdfBuildResult(
                    file = outFile,
                    pageCount = sourceBitmaps.size,
                    sizeBytes = highBytes.size.toLong(),
                    hitTargetLimit = true,
                    targetBytes = targetMaxBytes
                )
            }

            // Binary search over image scale dimensions to find the highest clarity <= targetMaxBytes
            var lowDim = MIN_DIM_PX
            var highDim = 1320
            var bestFittingBytes: ByteArray? = null
            var smallestBytes: ByteArray = highBytes

            for (attempt in 0 until 7) {
                currentCoroutineContext().ensureActive()
                if (lowDim > highDim) break
                val midDim = (lowDim + highDim) / 2
                val useRgb565 = midDim < 650
                val candidate = renderPdfBytes(sourceBitmaps, midDim, useRgb565) ?: break

                if (candidate.size < smallestBytes.size) {
                    smallestBytes = candidate
                }

                if (candidate.size.toLong() <= targetMaxBytes) {
                    if (bestFittingBytes == null || candidate.size > bestFittingBytes.size) {
                        bestFittingBytes = candidate
                    }
                    lowDim = midDim + 45
                } else {
                    highDim = midDim - 45
                }
            }

            // Final ultra-compact pass with RGB_565 at minimum dimension if still above target
            if (bestFittingBytes == null && smallestBytes.size.toLong() > targetMaxBytes) {
                val minCandidate = renderPdfBytes(sourceBitmaps, MIN_DIM_PX, useRgb565 = true)
                if (minCandidate != null && minCandidate.size < smallestBytes.size) {
                    smallestBytes = minCandidate
                }
                if (smallestBytes.size.toLong() <= targetMaxBytes) {
                    bestFittingBytes = smallestBytes
                }
            }

            val finalBytes = bestFittingBytes ?: smallestBytes
            val hitLimit = finalBytes.size.toLong() <= targetMaxBytes
            FileOutputStream(outFile).use { it.write(finalBytes) }

            PdfBuildResult(
                file = outFile,
                pageCount = sourceBitmaps.size,
                sizeBytes = finalBytes.size.toLong(),
                hitTargetLimit = hitLimit,
                targetBytes = targetMaxBytes
            )
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun renderPdfBytes(
        sourceBitmaps: List<Bitmap>,
        maxDimPx: Int,
        useRgb565: Boolean
    ): ByteArray? {
        val document = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val tempBitmaps = mutableListOf<Bitmap>()

        return try {
            sourceBitmaps.forEachIndexed { index, original ->
                val isLandscape = original.width > original.height
                val pageW = if (isLandscape) PAGE_LONG_PT else PAGE_SHORT_PT
                val pageH = if (isLandscape) PAGE_SHORT_PT else PAGE_LONG_PT

                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create()
                val page = document.startPage(pageInfo)
                val canvas: Canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                val prepared = prepareScaledBitmap(original, maxDimPx, useRgb565)
                if (prepared !== original) {
                    tempBitmaps.add(prepared)
                }

                val availW = pageW - (PAGE_MARGIN_PT * 2f)
                val availH = pageH - (PAGE_MARGIN_PT * 2f)
                val scale = min(availW / prepared.width.toFloat(), availH / prepared.height.toFloat())
                val drawW = prepared.width * scale
                val drawH = prepared.height * scale
                val left = (pageW - drawW) / 2f
                val top = (pageH - drawH) / 2f
                val destRect = RectF(left, top, left + drawW, top + drawH)

                canvas.drawBitmap(prepared, null, destRect, paint)
                document.finishPage(page)
            }

            val baos = ByteArrayOutputStream()
            document.writeTo(baos)
            baos.toByteArray()
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        } finally {
            document.close()
            tempBitmaps.forEach { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    private fun prepareScaledBitmap(
        source: Bitmap,
        maxDimPx: Int,
        useRgb565: Boolean
    ): Bitmap {
        val maxSide = max(source.width, source.height)
        val scale = if (maxSide > maxDimPx) maxDimPx.toFloat() / maxSide.toFloat() else 1f
        val targetW = max(1, (source.width * scale).roundToInt())
        val targetH = max(1, (source.height * scale).roundToInt())

        val scaled = if (targetW != source.width || targetH != source.height) {
            Bitmap.createScaledBitmap(source, targetW, targetH, true)
        } else {
            source
        }

        if (!useRgb565 || scaled.config == Bitmap.Config.RGB_565) {
            return scaled
        }

        val converted = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.RGB_565)
        val c = Canvas(converted)
        c.drawColor(Color.WHITE)
        c.drawBitmap(scaled, 0f, 0f, null)
        if (scaled !== source && !scaled.isRecycled) {
            scaled.recycle()
        }
        return converted
    }

    suspend fun savePdfToDownloads(
        context: Context,
        sourceFile: File,
        displayName: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists()) return@withContext false
        val safeName = sanitizePdfFileName(displayName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            savePdfViaMediaStoreQ(context, sourceFile, safeName)
        } else {
            savePdfLegacyPreQ(context, sourceFile, safeName)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun savePdfViaMediaStoreQ(
        context: Context,
        sourceFile: File,
        fileName: String
    ): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$OUTPUT_SUBFOLDER")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return false

        return try {
            FileInputStream(sourceFile).use { input ->
                resolver.openOutputStream(destUri)?.use { output ->
                    input.copyTo(output)
                } ?: return false
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(destUri, values, null, null)
            true
        } catch (_: Exception) {
            resolver.delete(destUri, null, null)
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun savePdfLegacyPreQ(
        context: Context,
        sourceFile: File,
        fileName: String
    ): Boolean {
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val outDir = File(downloadsDir, OUTPUT_SUBFOLDER).apply {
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
                arrayOf("application/pdf"),
                null
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun formatFileSize(bytes: Long): String {
        return if (bytes >= 1024L * 1024L) {
            String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        } else {
            val kb = max(1L, (bytes + 512L) / 1024L)
            String.format(Locale.US, "%d KB", kb)
        }
    }

    fun sanitizePdfFileName(rawName: String): String {
        val cleaned = rawName.trim()
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trim('_')
        val base = if (cleaned.isEmpty()) {
            "WAPowerKit_PDF_${System.currentTimeMillis()}"
        } else {
            cleaned
        }
        return if (base.lowercase(Locale.US).endsWith(".pdf")) base else "$base.pdf"
    }
}
