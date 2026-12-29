package com.quickcull.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

object BitmapLoader {
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val cacheSizeKb = max(16 * 1024, maxMemoryKb / 5)

    private val thumbCache = object : LruCache<String, Bitmap>(cacheSizeKb / 3) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount / 1024
    }

    private val previewCache = object : LruCache<String, Bitmap>(cacheSizeKb * 2 / 3) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount / 1024
    }

    fun clearAll() {
        thumbCache.evictAll()
        previewCache.evictAll()
    }

    fun invalidateUri(uri: Uri) {
        val key = uri.toString()
        thumbCache.remove(key)
        previewCache.remove(key)
    }

    fun getCachedThumb(uri: Uri): Bitmap? = thumbCache.get(uri.toString())
    fun getCachedPreview(uri: Uri): Bitmap? = previewCache.get(uri.toString())

    suspend fun loadThumb(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        val key = uri.toString()
        thumbCache.get(key)?.let { return@withContext it }
        val bmp = decodeSampled(context, uri, 200)
        if (bmp != null) thumbCache.put(key, bmp)
        bmp
    }

    suspend fun loadFastPreview(context: Context, uri: Uri, maxEdge: Int = 720): Bitmap? =
        withContext(Dispatchers.IO) {
            val key = uri.toString()
            previewCache.get(key)?.let { return@withContext it }
            val bmp = decodeSampled(context, uri, maxEdge)
            if (bmp != null) previewCache.put(key, bmp)
            bmp
        }

    // Loaded ONLY when user double-taps the main image!
    suspend fun loadFullRes1to1(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = 1
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return@withContext null
            applyExifRotation(context, uri, raw)
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeSampled(context: Context, uri: Uri, maxEdge: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) return null

            var sample = 1
            while (max(w / sample, h / sample) > maxEdge * 1.5) {
                sample *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null

            applyExifRotation(context, uri, decoded)
        } catch (_: Throwable) {
            null
        }
    }

    private fun applyExifRotation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val degrees = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Throwable) {
            0f
        }
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated != bitmap) bitmap.recycle()
        return rotated
    }
}
