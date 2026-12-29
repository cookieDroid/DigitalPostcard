package com.digitalpostcard.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.digitalpostcard.log.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import kotlin.math.max

/**
 * Safely loads gallery or camera images on [Dispatchers.IO] without OOM or EXIF rotation bugs.
 * Uses [ImageDecoder] (API 28+) with ALLOCATOR_SOFTWARE for single-pass HEIC/JPEG/PNG decoding
 * and automatic EXIF orientation handling, with a single-read ByteArray fallback for API 26-27.
 */
object ImageLoader {

    private const val MAX_EDGE_PX = 1280

    suspend fun loadOrientedBitmap(context: Context, uri: Uri): Bitmap? =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val mimeType = runCatching { resolver.getType(uri) }.getOrNull() ?: "unknown"
            AppLogger.v("APP", "Loading image uri=$uri mime=$mimeType")

            try {
                val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    decodeWithImageDecoder(resolver, uri)
                } else {
                    decodeWithBitmapFactory(resolver, uri)
                }
                if (bitmap != null) {
                    AppLogger.i("APP", "Loaded photo ${bitmap.width}x${bitmap.height} (${bitmap.config})")
                } else {
                    AppLogger.e("APP", "Image decoder returned null for uri=$uri")
                }
                bitmap
            } catch (e: Exception) {
                AppLogger.e("APP", "Failed to load photo ($mimeType): ${e::class.java.simpleName}: ${e.localizedMessage}")
                null
            }
        }

    private fun decodeWithImageDecoder(
        resolver: android.content.ContentResolver,
        uri: Uri
    ): Bitmap {
        val source = ImageDecoder.createSource(resolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // Software allocator is required so PostcardRenderer / Rgb565Encoder can read pixels
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val longest = max(w, h)
            if (longest > MAX_EDGE_PX) {
                val scale = MAX_EDGE_PX.toFloat() / longest.toFloat()
                val targetW = (w * scale).toInt().coerceAtLeast(1)
                val targetH = (h * scale).toInt().coerceAtLeast(1)
                decoder.setTargetSize(targetW, targetH)
            }
        }
    }

    private fun decodeWithBitmapFactory(
        resolver: android.content.ContentResolver,
        uri: Uri
    ): Bitmap? {
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null

        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeStream(ByteArrayInputStream(bytes), null, boundsOptions)
        val rawW = boundsOptions.outWidth
        val rawH = boundsOptions.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        val sampleSize = calculateInSampleSize(rawW, rawH, MAX_EDGE_PX)
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeStream(ByteArrayInputStream(bytes), null, decodeOptions)
            ?: return null

        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        return applyExifOrientation(decoded, orientation)
    }

    internal fun calculateInSampleSize(rawWidth: Int, rawHeight: Int, maxEdge: Int): Int {
        var inSampleSize = 1
        val longest = max(rawWidth, rawHeight)
        while ((longest / inSampleSize) > maxEdge) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun applyExifOrientation(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return source
        }

        val transformed = Bitmap.createBitmap(
            source,
            0,
            0,
            source.width,
            source.height,
            matrix,
            true
        )
        if (transformed !== source) {
            source.recycle()
        }
        return transformed
    }
}
