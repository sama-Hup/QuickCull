package com.quickcull.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.max

class SpotOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onSpotChanged: ((spotX: Float, spotY: Float, spotRadius: Float) -> Unit)? = null

    private var imgBounds = RectF()
    private var spotX = 0.5f
    private var spotY = 0.46f
    private var spotRadius = 0.42f
    private var dragMode = 0 // 0=none, 1=move, 2=resize
    private var lastX = 0f
    private var lastY = 0f

    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FDE047")
        style = Paint.Style.STROKE
        strokeWidth = 4f
        pathEffect = DashPathEffect(floatArrayOf(16f, 10f), 0f)
    }
    private val centerDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FDE047")
        style = Paint.Style.FILL
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FACC15")
        style = Paint.Style.FILL
    }

    fun initForImage(imgW: Int, imgH: Int, initX: Float = 0.5f, initY: Float = 0.46f, initR: Float = 0.42f) {
        if (imgW <= 0 || imgH <= 0 || width <= 0 || height <= 0) return
        val imgAspect = imgW.toFloat() / imgH.toFloat()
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
        spotX = initX
        spotY = initY
        spotRadius = initR
        invalidate()
    }

    private fun currentCenterX(): Float = imgBounds.left + spotX * imgBounds.width()
    private fun currentCenterY(): Float = imgBounds.top + spotY * imgBounds.height()
    private fun currentRadiusPx(): Float = max(42f, max(imgBounds.width(), imgBounds.height()) * spotRadius * 0.55f)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (imgBounds.isEmpty) return
        val cx = currentCenterX()
        val cy = currentCenterY()
        val r = currentRadiusPx()
        canvas.drawCircle(cx, cy, r, circlePaint)
        canvas.drawCircle(cx, cy, 8f, centerDotPaint)
        canvas.drawCircle(cx + r, cy, 20f, handlePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (imgBounds.isEmpty) return false
        val cx = currentCenterX()
        val cy = currentCenterY()
        val r = currentRadiusPx()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                val distHandle = hypot((event.x - (cx + r)).toDouble(), (event.y - cy).toDouble())
                val distCenter = hypot((event.x - cx).toDouble(), (event.y - cy).toDouble())
                dragMode = when {
                    distHandle < 56.0 -> 2
                    distCenter <= r + 24.0 -> 1
                    else -> 0
                }
                return dragMode != 0
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragMode == 1) {
                    val dx = (event.x - lastX) / max(1f, imgBounds.width())
                    val dy = (event.y - lastY) / max(1f, imgBounds.height())
                    lastX = event.x
                    lastY = event.y
                    spotX = (spotX + dx).coerceIn(0.05f, 0.95f)
                    spotY = (spotY + dy).coerceIn(0.05f, 0.95f)
                    invalidate()
                    onSpotChanged?.invoke(spotX, spotY, spotRadius)
                    return true
                } else if (dragMode == 2) {
                    val newDist = hypot((event.x - cx).toDouble(), (event.y - cy).toDouble()).toFloat()
                    val base = max(1f, max(imgBounds.width(), imgBounds.height())) * 0.55f
                    spotRadius = (newDist / base).coerceIn(0.15f, 0.85f)
                    invalidate()
                    onSpotChanged?.invoke(spotX, spotY, spotRadius)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragMode = 0
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
