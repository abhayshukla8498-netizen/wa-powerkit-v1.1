package com.example.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import com.bumptech.glide.Glide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class StickerShape {
    CIRCLE,
    ROUNDED,
    SQUARE,
    HEART,
    STAR
}

enum class StickerBorderStyle(val colorInt: Int?) {
    WHITE(Color.WHITE),
    GOLD(0xFFFFB300.toInt()),
    TEAL(0xFF00E5FF.toInt()),
    ROSE(0xFFFF4081.toInt()),
    NONE(null)
}

enum class StickerTextColor(val fillColor: Int, val strokeColor: Int) {
    WHITE(Color.WHITE, 0xFF0A1412.toInt()),
    YELLOW(0xFFFFEA00.toInt(), 0xFF1A1200.toInt()),
    EMERALD(0xFF00E676.toInt(), 0xFF062617.toInt()),
    DARK(0xFF10201C.toInt(), Color.WHITE)
}

object StickerMakerHelper {

    private const val STICKER_SIZE = 512

    suspend fun loadSquareSource(context: Context, uri: Uri): Bitmap? =
        withContext(Dispatchers.IO) {
            try {
                Glide.with(context.applicationContext)
                    .asBitmap()
                    .load(uri)
                    .centerCrop()
                    .submit(STICKER_SIZE, STICKER_SIZE)
                    .get()
            } catch (_: Exception) {
                null
            }
        }

    fun renderStickerBitmap(
        sourceBitmap: Bitmap,
        shape: StickerShape,
        border: StickerBorderStyle,
        caption: String,
        textColor: StickerTextColor
    ): Bitmap {
        val output = Bitmap.createBitmap(STICKER_SIZE, STICKER_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val margin = if (border.colorInt != null) 22f else 12f
        val rect = RectF(margin, margin, STICKER_SIZE - margin, STICKER_SIZE - margin)
        val clipPath = buildShapePath(shape, rect)

        // Draw clipped photo inside shape
        val saveCount = canvas.save()
        canvas.clipPath(clipPath)
        val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val srcRect = centerCropRect(sourceBitmap.width, sourceBitmap.height)
        canvas.drawBitmap(sourceBitmap, srcRect, rect, photoPaint)
        canvas.restoreToCount(saveCount)

        // Draw crisp sticker outline border
        border.colorInt?.let { borderColor ->
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 14f
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
                color = borderColor
            }
            canvas.drawPath(clipPath, borderPaint)
        }

        // Draw optional caption overlay at bottom with stroke
        val trimmedCaption = caption.trim()
        if (trimmedCaption.isNotEmpty()) {
            drawStickerCaption(canvas, trimmedCaption, textColor)
        }

        return output
    }

    suspend fun exportStickerPngToCache(context: Context, bitmap: Bitmap): File? =
        withContext(Dispatchers.IO) {
            try {
                val outDir = File(context.cacheDir, "sticker_output").apply {
                    if (exists()) listFiles()?.forEach { it.delete() } else mkdirs()
                }
                val file = File(outDir, "WAPowerKit_Sticker_${System.currentTimeMillis()}.png")
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                file
            } catch (_: Exception) {
                null
            }
        }

    private fun centerCropRect(width: Int, height: Int): android.graphics.Rect {
        val side = min(width, height)
        val left = (width - side) / 2
        val top = (height - side) / 2
        return android.graphics.Rect(left, top, left + side, top + side)
    }

    private fun buildShapePath(shape: StickerShape, rect: RectF): Path {
        val path = Path()
        val cx = rect.centerX()
        val cy = rect.centerY()
        val w = rect.width()
        val h = rect.height()
        when (shape) {
            StickerShape.CIRCLE -> {
                path.addOval(rect, Path.Direction.CW)
            }
            StickerShape.ROUNDED -> {
                val radius = w * 0.22f
                path.addRoundRect(rect, radius, radius, Path.Direction.CW)
            }
            StickerShape.SQUARE -> {
                path.addRect(rect, Path.Direction.CW)
            }
            StickerShape.HEART -> {
                val topY = rect.top + h * 0.28f
                path.moveTo(cx, rect.bottom - h * 0.04f)
                path.cubicTo(
                    rect.left - w * 0.06f, rect.top + h * 0.62f,
                    rect.left + w * 0.02f, rect.top + h * 0.05f,
                    cx, topY
                )
                path.cubicTo(
                    rect.right - w * 0.02f, rect.top + h * 0.05f,
                    rect.right + w * 0.06f, rect.top + h * 0.62f,
                    cx, rect.bottom - h * 0.04f
                )
                path.close()
            }
            StickerShape.STAR -> {
                val outerRadius = min(w, h) * 0.5f
                val innerRadius = outerRadius * 0.48f
                val points = 5
                var angle = -Math.PI / 2.0
                val step = Math.PI / points
                for (i in 0 until points * 2) {
                    val r = if (i % 2 == 0) outerRadius else innerRadius
                    val x = (cx + cos(angle) * r).toFloat()
                    val y = (cy + sin(angle) * r).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    angle += step
                }
                path.close()
            }
        }
        return path
    }

    private fun drawStickerCaption(canvas: Canvas, text: String, style: StickerTextColor) {
        val maxWidth = STICKER_SIZE - 64f
        var textSize = 54f
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.fillColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            this.textSize = textSize
        }
        while (fillPaint.measureText(text) > maxWidth && textSize > 24f) {
            textSize -= 2f
            fillPaint.textSize = textSize
        }

        val strokePaint = Paint(fillPaint).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (textSize * 0.22f).coerceAtLeast(6f)
            strokeJoin = Paint.Join.ROUND
            color = style.strokeColor
        }

        val cx = STICKER_SIZE / 2f
        val baselineY = STICKER_SIZE - 42f
        canvas.drawText(text, cx, baselineY, strokePaint)
        canvas.drawText(text, cx, baselineY, fillPaint)
    }
}
