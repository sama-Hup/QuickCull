package com.quickcull.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class EditParams(
    var autoLight: Boolean = false,
    var spotLight: Boolean = false,
    var spotX: Float = 0.5f,
    var spotY: Float = 0.46f,
    var spotRadius: Float = 0.42f,
    var autoWhiteBalance: Boolean = false,
    var cropRectNorm: RectF? = null // 0f..1f normalized crop box (aspect ratio locked)
) {
    fun hasAny(): Boolean = autoLight || spotLight || autoWhiteBalance || cropRectNorm != null
    fun reset() {
        autoLight = false
        spotLight = false
        spotX = 0.5f
        spotY = 0.46f
        spotRadius = 0.42f
        autoWhiteBalance = false
        cropRectNorm = null
    }
}

object ImageEditor {

    suspend fun applyEdits(source: Bitmap, params: EditParams): Bitmap = withContext(Dispatchers.Default) {
        // 1. Aspect-locked crop first (if active)
        var working = if (params.cropRectNorm != null) {
            val r = params.cropRectNorm!!
            val sx = (r.left * source.width).roundToInt().coerceIn(0, source.width - 16)
            val sy = (r.top * source.height).roundToInt().coerceIn(0, source.height - 16)
            val sw = (r.width() * source.width).roundToInt().coerceIn(16, source.width - sx)
            val sh = (r.height() * source.height).roundToInt().coerceIn(16, source.height - sy)
            Bitmap.createBitmap(source, sx, sy, sw, sh).copy(Bitmap.Config.ARGB_8888, true)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }

        val w = working.width
        val h = working.height
        val total = w * h

        // 2. Pixel pass for Auto Light & Auto White Balance
        if (params.autoLight || params.autoWhiteBalance) {
            val pixels = IntArray(total)
            working.getPixels(pixels, 0, w, 0, 0, w, h)

            var low = 0
            var high = 255
            var gamma = 1.0
            var rGain = 1.0
            var gGain = 1.0
            var bGain = 1.0

            val step = max(1, total / 30000)
            val hist = IntArray(256)
            var samples = 0
            var lumSum = 0L
            var rSum = 0L
            var gSum = 0L
            var bSum = 0L

            var idx = 0
            while (idx < total) {
                val c = pixels[idx]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val lum = ((299 * r + 587 * g + 114 * b) / 1000).coerceIn(0, 255)
                hist[lum]++
                lumSum += lum
                rSum += r
                gSum += g
                bSum += b
                samples++
                idx += step
            }

            if (params.autoLight && samples > 0) {
                val cutLow = (samples * 0.015).toInt()
                val cutHigh = (samples * 0.985).toInt()
                var acc = 0
                for (i in 0..255) {
                    acc += hist[i]
                    if (acc >= cutLow) { low = i; break }
                }
                acc = 0
                for (i in 0..255) {
                    acc += hist[i]
                    if (acc >= cutHigh) { high = i; break }
                }
                if (high - low < 25) { low = 0; high = 255 }
                val avgLum = lumSum.toDouble() / samples
                gamma = when {
                    avgLum < 115.0 -> 0.86
                    avgLum > 165.0 -> 1.08
                    else -> 0.94
                }
            }

            if (params.autoWhiteBalance && samples > 0) {
                val rAvg = max(1.0, rSum.toDouble() / samples)
                val gAvg = max(1.0, gSum.toDouble() / samples)
                val bAvg = max(1.0, bSum.toDouble() / samples)
                val gray = (rAvg + gAvg + bAvg) / 3.0
                rGain = (gray / rAvg).coerceIn(0.82, 1.22)
                gGain = (gray / gAvg).coerceIn(0.88, 1.12)
                bGain = (gray / bAvg).coerceIn(0.82, 1.22)
            }

            val span = max(1, high - low).toDouble()
            val lut = IntArray(256)
            for (i in 0..255) {
                var v = i.toDouble()
                if (params.autoLight) {
                    v = ((i - low) / span * 255.0).coerceIn(0.0, 255.0)
                    v = (v / 255.0).pow(gamma) * 255.0
                }
                lut[i] = v.roundToInt().coerceIn(0, 255)
            }

            for (i in 0 until total) {
                val c = pixels[i]
                val a = (c ushr 24) and 0xFF
                val r = (lut[(c shr 16) and 0xFF] * rGain).roundToInt().coerceIn(0, 255)
                val g = (lut[(c shr 8) and 0xFF] * gGain).roundToInt().coerceIn(0, 255)
                val b = (lut[c and 0xFF] * bGain).roundToInt().coerceIn(0, 255)
                pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            working.setPixels(pixels, 0, w, 0, 0, w, h)
        }

        // 3. Movable & Resizable Spotlight effect at (spotX, spotY) with spotRadius
        if (params.spotLight) {
            val canvas = Canvas(working)
            val crop = params.cropRectNorm ?: RectF(0f, 0f, 1f, 1f)
            val normX = (params.spotX - crop.left) / max(0.01f, crop.width())
            val normY = (params.spotY - crop.top) / max(0.01f, crop.height())
            val cx = w * normX
            val cy = h * normY
            val baseDim = max(w, h).toFloat()
            val rOuter = max(48f, baseDim * params.spotRadius * 1.15f)

            val liftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, rOuter * 0.82f,
                    intArrayOf(0x48FFF8E7.toInt(), 0x14FFFFFF, 0x00000000),
                    floatArrayOf(0f, 0.6f, 1f),
                    Shader.TileMode.CLAMP
                )
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), liftPaint)

            val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, rOuter,
                    intArrayOf(0x00000000, 0x30000000, 0x99000000.toInt()),
                    floatArrayOf(0.25f, 0.62f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vigPaint)
        }

        working
    }

    // Overwrite original file directly at maximum JPEG quality (98%)
    suspend fun overwriteOriginalFile(context: Context, uri: Uri, editedFullRes: Bitmap): Boolean =
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    editedFullRes.compress(Bitmap.CompressFormat.JPEG, 98, out)
                    out.flush()
                } ?: return@withContext false
                true
            } catch (_: Throwable) {
                false
            }
        }
}
