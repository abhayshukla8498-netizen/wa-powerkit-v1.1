package com.example.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PdfSourceItem(
    val uri: Uri,
    val displayName: String,
    val pageCount: Int
)

data class PdfToolResult(
    val file: File,
    val pageCount: Int,
    val sizeBytes: Long,
    val isMerge: Boolean,
    val splitFrom: Int = 1,
    val splitTo: Int = 1
)

object PdfMergeSplitHelper {

    private const val RENDER_SCALE = 1.6f
    private const val MAX_BITMAP_DIM = 1600

    suspend fun inspectPdf(context: Context, uri: Uri): PdfSourceItem? =
        withContext(Dispatchers.IO) {
            try {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return@withContext null
                pfd.use { descriptor ->
                    val renderer = PdfRenderer(descriptor)
                    renderer.use { r ->
                        val count = r.pageCount
                        if (count <= 0) return@withContext null
                        PdfSourceItem(
                            uri = uri,
                            displayName = queryDisplayName(context, uri),
                            pageCount = count
                        )
                    }
                }
            } catch (_: Exception) {
                null
            }
        }

    suspend fun mergePdfs(
        context: Context,
        sources: List<PdfSourceItem>,
        customFileName: String
    ): PdfToolResult? = withContext(Dispatchers.IO) {
        if (sources.size < 2) return@withContext null
        val outDoc = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        var writtenPages = 0

        try {
            for (source in sources) {
                currentCoroutineContext().ensureActive()
                val pfd = context.contentResolver.openFileDescriptor(source.uri, "r") ?: continue
                pfd.use { descriptor ->
                    val renderer = PdfRenderer(descriptor)
                    renderer.use { r ->
                        for (pageIndex in 0 until r.pageCount) {
                            currentCoroutineContext().ensureActive()
                            renderSinglePageIntoDocument(r, pageIndex, outDoc, writtenPages + 1, paint)
                            writtenPages++
                        }
                    }
                }
            }

            if (writtenPages <= 0) return@withContext null

            val safeName = ImageToPdfHelper.sanitizePdfFileName(
                customFileName.ifBlank { "WAPowerKit_Merged_${System.currentTimeMillis()}" }
            )
            val outDir = File(context.cacheDir, "pdf_output").apply {
                if (exists()) listFiles()?.forEach { it.delete() } else mkdirs()
            }
            val outFile = File(outDir, safeName)
            FileOutputStream(outFile).use { outDoc.writeTo(it) }

            PdfToolResult(
                file = outFile,
                pageCount = writtenPages,
                sizeBytes = outFile.length(),
                isMerge = true
            )
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        } finally {
            outDoc.close()
        }
    }

    suspend fun splitPdfRange(
        context: Context,
        source: PdfSourceItem,
        fromPage: Int,
        toPage: Int,
        customFileName: String
    ): PdfToolResult? = withContext(Dispatchers.IO) {
        if (fromPage < 1 || toPage < fromPage || toPage > source.pageCount) return@withContext null
        val outDoc = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        var writtenPages = 0

        try {
            val pfd = context.contentResolver.openFileDescriptor(source.uri, "r")
                ?: return@withContext null
            pfd.use { descriptor ->
                val renderer = PdfRenderer(descriptor)
                renderer.use { r ->
                    val safeEnd = min(toPage, r.pageCount)
                    for (oneBased in fromPage..safeEnd) {
                        currentCoroutineContext().ensureActive()
                        renderSinglePageIntoDocument(r, oneBased - 1, outDoc, writtenPages + 1, paint)
                        writtenPages++
                    }
                }
            }

            if (writtenPages <= 0) return@withContext null

            val safeName = ImageToPdfHelper.sanitizePdfFileName(
                customFileName.ifBlank { "WAPowerKit_Split_${fromPage}_${toPage}_${System.currentTimeMillis()}" }
            )
            val outDir = File(context.cacheDir, "pdf_output").apply {
                if (exists()) listFiles()?.forEach { it.delete() } else mkdirs()
            }
            val outFile = File(outDir, safeName)
            FileOutputStream(outFile).use { outDoc.writeTo(it) }

            PdfToolResult(
                file = outFile,
                pageCount = writtenPages,
                sizeBytes = outFile.length(),
                isMerge = false,
                splitFrom = fromPage,
                splitTo = toPage
            )
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        } finally {
            outDoc.close()
        }
    }

    private fun renderSinglePageIntoDocument(
        renderer: PdfRenderer,
        sourceIndex: Int,
        outDoc: PdfDocument,
        outPageNumber: Int,
        paint: Paint
    ) {
        val srcPage = renderer.openPage(sourceIndex)
        var bmp: Bitmap? = null
        try {
            val pageW = max(1, srcPage.width)
            val pageH = max(1, srcPage.height)

            val desiredW = (pageW * RENDER_SCALE).roundToInt()
            val desiredH = (pageH * RENDER_SCALE).roundToInt()
            val maxSide = max(desiredW, desiredH)
            val clampScale = if (maxSide > MAX_BITMAP_DIM) {
                MAX_BITMAP_DIM.toFloat() / maxSide.toFloat()
            } else 1f

            val bmpW = max(1, (desiredW * clampScale).roundToInt())
            val bmpH = max(1, (desiredH * clampScale).roundToInt())

            bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val bmpCanvas = Canvas(bmp)
            bmpCanvas.drawColor(Color.WHITE)
            srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, outPageNumber).create()
            val outPage = outDoc.startPage(pageInfo)
            outPage.canvas.drawColor(Color.WHITE)
            outPage.canvas.drawBitmap(
                bmp,
                null,
                RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()),
                paint
            )
            outDoc.finishPage(outPage)
        } finally {
            srcPage.close()
            if (bmp != null && !bmp.isRecycled) {
                bmp.recycle()
            }
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        val fallback = "Document.pdf"
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0 && !cursor.isNull(idx)) {
                            cursor.getString(idx).orEmpty().ifBlank { fallback }
                        } else fallback
                    } else fallback
                } ?: fallback
        } catch (_: Exception) {
            fallback
        }
    }
}
