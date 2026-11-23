package com.hitcolor.changer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View

/** Full-screen, touch-through view that draws the recoloured hit pixels. */
class HitOverlayView(context: Context) : View(context) {

    private val bitmapPaint = Paint().apply { isFilterBitmap = false }
    private val areaPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.WHITE
        pathEffect = DashPathEffect(floatArrayOf(20f, 14f), 0f)
    }
    private var bitmap: Bitmap? = null
    private val src = Rect()
    private val dst = RectF()
    private val loc = IntArray(2)
    private var screenW = 0
    private var screenH = 0
    private val density = context.resources.displayMetrics.density
    private val xPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val xOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        color = Color.BLACK
    }

    fun setScreen(w: Int, h: Int) {
        screenW = w
        screenH = h
        invalidate()
    }

    fun show(frame: HitProcessor.Frame, screenW: Int, screenH: Int) {
        val sx = screenW.toFloat() / frame.capW
        val sy = screenH.toFloat() / frame.capH
        this.screenW = screenW
        this.screenH = screenH
        bitmap = frame.bitmap
        src.set(0, 0, frame.width, frame.height)
        dst.set(
            frame.left * sx, frame.top * sy,
            (frame.left + frame.width) * sx, (frame.top + frame.height) * sy,
        )
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(loc)
        canvas.save()
        canvas.translate(-loc[0].toFloat(), -loc[1].toFloat())
        bitmap?.let { canvas.drawBitmap(it, src, dst, bitmapPaint) }
        if (HitSettings.recolorOn && HitSettings.showArea && !dst.isEmpty) canvas.drawRect(dst, areaPaint)
        if (HitSettings.crosshairOn && screenW > 0) drawCrosshair(canvas, screenW / 2f, screenH / 2f)
        canvas.restore()
    }

    /** Bright crosshair with a thin dark outline so it stands out on any background. */
    private fun drawCrosshair(c: Canvas, cx: Float, cy: Float) {
        val size = HitSettings.crosshairSize * density
        val stroke = (size / 7f).coerceIn(2f * density, 4f * density)
        val gap = size * 0.35f
        xPaint.color = HitSettings.crosshairColor or 0xFF000000.toInt()
        val outline = stroke + 2f * density

        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            xOutline.strokeWidth = outline
            c.drawLine(x1, y1, x2, y2, xOutline)
            xPaint.strokeWidth = stroke
            c.drawLine(x1, y1, x2, y2, xPaint)
        }
        fun dot(r: Float) {
            xPaint.style = Paint.Style.FILL
            xOutline.style = Paint.Style.FILL
            c.drawCircle(cx, cy, r + density, xOutline)
            c.drawCircle(cx, cy, r, xPaint)
        }

        val style = HitSettings.crosshairStyle
        if (style == 1 || style == 2) {
            xPaint.style = Paint.Style.STROKE
            xOutline.style = Paint.Style.STROKE
            line(cx - size, cy, cx - gap, cy)
            line(cx + gap, cy, cx + size, cy)
            line(cx, cy - size, cx, cy - gap)
            line(cx, cy + gap, cx, cy + size)
        }
        if (style == 3) {
            xPaint.style = Paint.Style.STROKE
            xOutline.style = Paint.Style.STROKE
            xOutline.strokeWidth = outline
            c.drawCircle(cx, cy, size * 0.8f, xOutline)
            xPaint.strokeWidth = stroke
            c.drawCircle(cx, cy, size * 0.8f, xPaint)
        }
        if (style != 1) dot(stroke * 0.9f + density)
    }
}
