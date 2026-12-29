package com.quickcull.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatImageView

class DoubleTapZoomImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatImageView(context, attrs) {

    var onDoubleTapAt: ((relX: Float, relY: Float) -> Unit)? = null
    var isOneToOneMode: Boolean = false
        private set

    private val drawMatrix = Matrix()
    private var panX = 0f
    private var panY = 0f
    private var fullBitmapW = 0f
    private var fullBitmapH = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDragging = false

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            val relX = if (width > 0) (e.x / width).coerceIn(0f, 1f) else 0.5f
            val relY = if (height > 0) (e.y / height).coerceIn(0f, 1f) else 0.5f
            onDoubleTapAt?.invoke(relX, relY)
            return true
        }
    })

    fun showFastPreview(bitmap: Bitmap?) {
        isOneToOneMode = false
        scaleType = ScaleType.FIT_CENTER
        setImageBitmap(bitmap)
    }

    fun showOneToOneFullRes(bitmap: Bitmap, focusRelX: Float, focusRelY: Float) {
        isOneToOneMode = true
        fullBitmapW = bitmap.width.toFloat()
        fullBitmapH = bitmap.height.toFloat()
        scaleType = ScaleType.MATRIX
        setImageBitmap(bitmap)

        // True 1:1 pixel mapping centered on the double-tapped spot
        panX = width * 0.5f - fullBitmapW * focusRelX
        panY = height * 0.5f - fullBitmapH * focusRelY
        clampPan()
        applyMatrix()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(event)
        if (!isOneToOneMode) return true

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                lastTouchY = event.y
                isDragging = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging) {
                    panX += event.x - lastTouchX
                    panY += event.y - lastTouchY
                    lastTouchX = event.x
                    lastTouchY = event.y
                    clampPan()
                    applyMatrix()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
            }
        }
        return true
    }

    private fun clampPan() {
        val vw = width.toFloat()
        val vh = height.toFloat()
        panX = if (fullBitmapW <= vw) {
            (vw - fullBitmapW) * 0.5f
        } else {
            panX.coerceIn(vw - fullBitmapW, 0f)
        }
        panY = if (fullBitmapH <= vh) {
            (vh - fullBitmapH) * 0.5f
        } else {
            panY.coerceIn(vh - fullBitmapH, 0f)
        }
    }

    private fun applyMatrix() {
        drawMatrix.reset()
        drawMatrix.postTranslate(panX, panY)
        imageMatrix = drawMatrix
    }
}
