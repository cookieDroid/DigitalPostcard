package com.digitalpostcard.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import com.digitalpostcard.config.DeviceConfig
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Single-source-of-truth deterministic renderer producing an exact 240x320 ARGB_8888 Bitmap.
 * The exact same bitmap feeds both the Compose preview and [Rgb565Encoder] to guarantee
 * 100% WYSIWYG parity with the paired 2.4" SPI TFT display.
 */
object PostcardRenderer {

    private val PLACEHOLDER_BG = Color.parseColor("#DCEEEB")
    private val PLACEHOLDER_FG = Color.parseColor("#529B95")

    fun render(
        photo: Bitmap?,
        zoomFactor: Float,
        offsetX: Float,
        offsetY: Float,
        title: String,
        subtitle: String,
        titleSizePx: Int,
        textColorInt: Int
    ): Bitmap {
        val output = Bitmap.createBitmap(
            DeviceConfig.CARD_W,
            DeviceConfig.CARD_H,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(output)

        // 1. Solid white Polaroid frame background
        canvas.drawColor(Color.WHITE)

        // 2. Clip to photo window (12, 12, 228, 244)
        canvas.save()
        val photoRect = Rect(
            DeviceConfig.PHOTO_X,
            DeviceConfig.PHOTO_Y,
            DeviceConfig.PHOTO_X + DeviceConfig.PHOTO_W,
            DeviceConfig.PHOTO_Y + DeviceConfig.PHOTO_H
        )
        canvas.clipRect(photoRect)

        if (photo == null || photo.isRecycled) {
            // 3. Placeholder when no photo is loaded
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = PLACEHOLDER_BG
                style = Paint.Style.FILL
            }
            canvas.drawRect(photoRect, bgPaint)

            val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = PLACEHOLDER_FG
                textSize = 13f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val cx = DeviceConfig.PHOTO_X + DeviceConfig.PHOTO_W / 2f
            val cy = DeviceConfig.PHOTO_Y + DeviceConfig.PHOTO_H / 2f
            val baselineY = cy - (placeholderPaint.descent() + placeholderPaint.ascent()) / 2f
            canvas.drawText("Tap 'Choose Photo'", cx, baselineY, placeholderPaint)
        } else {
            // 4. Draw scaled & translated photo centered in the photo box
            val baseScale = max(
                DeviceConfig.PHOTO_W.toFloat() / photo.width.toFloat(),
                DeviceConfig.PHOTO_H.toFloat() / photo.height.toFloat()
            )
            val clampedZoom = zoomFactor.coerceIn(DeviceConfig.MIN_ZOOM, DeviceConfig.MAX_ZOOM)
            val scale = baseScale * clampedZoom
            val drawW = photo.width * scale
            val drawH = photo.height * scale
            val centerX = DeviceConfig.PHOTO_X + DeviceConfig.PHOTO_W / 2f + offsetX
            val centerY = DeviceConfig.PHOTO_Y + DeviceConfig.PHOTO_H / 2f + offsetY

            val destRect = Rect(
                (centerX - drawW / 2f).roundToInt(),
                (centerY - drawH / 2f).roundToInt(),
                (centerX + drawW / 2f).roundToInt(),
                (centerY + drawH / 2f).roundToInt()
            )
            val bitmapPaint = Paint().apply {
                isFilterBitmap = true
                isAntiAlias = true
            }
            canvas.drawBitmap(photo, null, destRect, bitmapPaint)
        }

        // 5. Restore canvas (remove photo clip)
        canvas.restore()

        // 6. Two-tier centered uppercase captions in the 76px white bottom margin
        val maxTextWidth = DeviceConfig.PHOTO_W.toFloat()

        val formattedTitle = title.trim().uppercase(Locale.ROOT).take(DeviceConfig.MAX_TITLE_CHARS)
        if (formattedTitle.isNotEmpty()) {
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (textColorInt and 0x00FFFFFF) or (0xFF shl 24)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                textSize = titleSizePx
                    .coerceIn(DeviceConfig.MIN_TITLE_SIZE_PX, DeviceConfig.MAX_TITLE_SIZE_PX)
                    .toFloat()
            }
            autoFitTextSize(titlePaint, formattedTitle, maxTextWidth)
            val baselineY = DeviceConfig.TITLE_CENTER_Y -
                (titlePaint.descent() + titlePaint.ascent()) / 2f
            canvas.drawText(formattedTitle, DeviceConfig.TITLE_CENTER_X, baselineY, titlePaint)
        }

        val formattedSubtitle = subtitle.trim().uppercase(Locale.ROOT).take(DeviceConfig.MAX_SUBTITLE_CHARS)
        if (formattedSubtitle.isNotEmpty()) {
            val subtitleAlpha = (DeviceConfig.SUBTITLE_ALPHA * 255f).roundToInt().coerceIn(0, 255)
            val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (textColorInt and 0x00FFFFFF) or (subtitleAlpha shl 24)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                textAlign = Paint.Align.CENTER
                textSize = DeviceConfig.SUBTITLE_SIZE_PX
            }
            autoFitTextSize(subtitlePaint, formattedSubtitle, maxTextWidth)
            val baselineY = DeviceConfig.SUBTITLE_CENTER_Y -
                (subtitlePaint.descent() + subtitlePaint.ascent()) / 2f
            canvas.drawText(formattedSubtitle, DeviceConfig.SUBTITLE_CENTER_X, baselineY, subtitlePaint)
        }

        return output
    }

    private fun autoFitTextSize(paint: Paint, text: String, maxWidth: Float) {
        val measured = paint.measureText(text)
        if (measured > maxWidth && measured > 0f) {
            paint.textSize = paint.textSize * (maxWidth / measured)
        }
    }
}
