package com.quickcull.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class CropOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var imgBounds = RectF()
    private var cropBox = RectF()
    private var aspectRatio = 1.5f
    private var dragMode = 0 // 0=none, 1=move, 2=NW, 3=NE, 4=SW, 5=SE
    private var lastX = 0f
    private var lastY = 0f

    private val shadePaint = Paint().apply { color = Color.parseColor("#99000000") }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F59E0B")
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#55FFFFFF")
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F59E0B")
        style = Paint.Style.FILL
    }

    fun initForImage(imgW: Int, imgH: Int, portraitMode: Boolean = false) {
        if (imgW <= 0 || imgH <= 0 || width <= 0 || height <= 0) return
        val imgAspect = imgW.toFloat() / imgH.toFloat()
        aspectRatio = if (portraitMode) {
            if (imgAspect > 1f) 1f / imgAspect else imgAspect
        } else {
            if (imgAspect < 1f) 1f / imgAspect else imgAspect
        }

        val viewAspect = width.toFloat() / height.toFloat()
        val drawW: Float
        val drawH: Float
        if (imgAspect > viewAspect) {
            drawW = width.toFloat()
            drawH = drawW / imgAspect
        } else {
            drawH = height.toFloat()
            drawW = drawH * imgAspect
        }
        val left = (width - drawW) * 0.5f
        val top = (height - drawH) * 0.5f
        imgBounds.set(left, top, left + drawW, top + drawH)

        val bw: Float
        val bh: Float
        if (aspectRatio < imgAspect) {
            bh = drawH * 0.86f
            bw = bh * aspectRatio
        } else {
            bw = drawW * 0.82f
            bh = bw / aspectRatio
        }
        val bl = left + (drawW - bw) * 0.5f
        val bt = top + (drawH - bh) * 0.5f
        cropBox.set(bl, bt, bl + bw, bt + bh)
        invalidate()
    }

    fun getNormalizedCropRect(): RectF? {
        if (imgBounds.width() <= 0f || imgBounds.height() <= 0f) return null
        return RectF(
            ((cropBox.left - imgBounds.left) / imgBounds.width()).coerceIn(0f, 1f),
            ((cropBox.top - imgBounds.top) / imgBounds.height()).coerceIn(0f, 1f),
            ((cropBox.right - imgBounds.left) / imgBounds.width()).coerceIn(0f, 1f),
            ((cropBox.bottom - imgBounds.top) / imgBounds.height()).coerceIn(0f, 1f)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (cropBox.isEmpty) return

        // Dim outside crop box
        canvas.drawRect(0f, 0f, width.toFloat(), cropBox.top, shadePaint)
        canvas.drawRect(0f, cropBox.bottom, width.toFloat(), height.toFloat(), shadePaint)
        canvas.drawRect(0f, cropBox.top, cropBox.left, cropBox.bottom, shadePaint)
        canvas.drawRect(cropBox.right, cropBox.top, width.toFloat(), cropBox.bottom, shadePaint)

        // Rule of thirds
        val thirdW = cropBox.width() / 3f
        val thirdH = cropBox.height() / 3f
        canvas.drawLine(cropBox.left + thirdW, cropBox.top, cropBox.left + thirdW, cropBox.bottom, gridPaint)
        canvas.drawLine(cropBox.left + thirdW * 2, cropBox.top, cropBox.left + thirdW * 2, cropBox.bottom, gridPaint)
        canvas.drawLine(cropBox.left, cropBox.top + thirdH, cropBox.right, cropBox.top + thirdH, gridPaint)
        canvas.drawLine(cropBox.left, cropBox.top + thirdH * 2, cropBox.right, cropBox.top + thirdH * 2, gridPaint)

        // Border & 4 corner handles
        canvas.drawRect(cropBox, borderPaint)
        val r = 18f
        canvas.drawCircle(cropBox.left, cropBox.top, r, handlePaint)
        canvas.drawCircle(cropBox.right, cropBox.top, r, handlePaint)
        canvas.drawCircle(cropBox.left, cropBox.bottom, r, handlePaint)
        canvas.drawCircle(cropBox.right, cropBox.bottom, r, handlePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                val hit = 56f
                dragMode = when {
                    hypot((event.x - cropBox.left).toDouble(), (event.y - cropBox.top).toDouble()) < hit -> 2
                    hypot((event.x - cropBox.right).toDouble(), (event.y - cropBox.top).toDouble()) < hit -> 3
                    hypot((event.x - cropBox.left).toDouble(), (event.y - cropBox.bottom).toDouble()) < hit -> 4
                    hypot((event.x - cropBox.right).toDouble(), (event.y - cropBox.bottom).toDouble()) < hit -> 5
                    cropBox.contains(event.x, event.y) -> 1
                    else -> 0
                }
                return dragMode != 0
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastX
                val dy = event.y - lastY
                lastX = event.x
                lastY = event.y
                val minW = max(96f, imgBounds.width() * 0.18f)

                when (dragMode) {
                    1 -> {
                        val nl = (cropBox.left + dx).coerceIn(imgBounds.left, imgBounds.right - cropBox.width())
                        val nt = (cropBox.top + dy).coerceIn(imgBounds.top, imgBounds.bottom - cropBox.height())
                        cropBox.offsetTo(nl, nt)
                    }
                    5 -> { // SE corner locked to aspectRatio
                        var nw = (cropBox.width() + dx).coerceIn(minW, imgBounds.right - cropBox.left)
                        var nh = nw / aspectRatio
                        if (cropBox.top + nh > imgBounds.bottom) {
                            nh = imgBounds.bottom - cropBox.top
                            nw = nh * aspectRatio
                        }
                        cropBox.right = cropBox.left + nw
                        cropBox.bottom = cropBox.top + nh
                    }
                    2 -> { // NW
                        var nw = (cropBox.width() - dx).coerceIn(minW, cropBox.right - imgBounds.left)
                        var nh = nw / aspectRatio
                        if (cropBox.bottom - nh < imgBounds.top) {
                            nh = cropBox.bottom - imgBounds.top
                            nw = nh * aspectRatio
                        }
                        cropBox.left = cropBox.right - nw
                        cropBox.top = cropBox.bottom - nh
                    }
                    3 -> { // NE
                        var nw = (cropBox.width() + dx).coerceIn(minW, imgBounds.right - cropBox.left)
                        var nh = nw / aspectRatio
                        if (cropBox.bottom - nh < imgBounds.top) {
                            nh = cropBox.bottom - imgBounds.top
                            nw = nh * aspectRatio
                        }
                        cropBox.right = cropBox.left + nw
                        cropBox.top = cropBox.bottom - nh
                    }
                    4 -> { // SW
                        var nw = (cropBox.width() - dx).coerceIn(minW, cropBox.right - imgBounds.left)
                        var nh = nw / aspectRatio
                        if (cropBox.top + nh > imgBounds.bottom) {
                            nh = imgBounds.bottom - cropBox.top
                            nw = nh * aspectRatio
                        }
                        cropBox.left = cropBox.right - nw
                        cropBox.bottom = cropBox.top + nh
                    }
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragMode = 0
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
