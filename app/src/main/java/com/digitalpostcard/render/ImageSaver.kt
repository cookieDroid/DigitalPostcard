package com.digitalpostcard.render

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.digitalpostcard.log.AppLogger

/**
 * Saves any 240x320 preview bitmap locally to Pictures/DigitalPostcard/ using MediaStore.
 */
object ImageSaver {

    fun saveBitmapToGallery(context: Context, bitmap: Bitmap, fileBaseName: String): Boolean {
        val resolver = context.contentResolver
        val displayName = "${fileBaseName}_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/DigitalPostcard"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: run {
                AppLogger.e("APP", "Failed to create MediaStore entry for $displayName")
                return false
            }

        return try {
            resolver.openOutputStream(uri)?.use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            } ?: return false

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            AppLogger.i("APP", "Saved image locally: Pictures/DigitalPostcard/$displayName")
            true
        } catch (e: Exception) {
            AppLogger.e("APP", "Save failed: ${e.localizedMessage ?: "unknown"}")
            runCatching { resolver.delete(uri, null, null) }
            false
        }
    }
}
