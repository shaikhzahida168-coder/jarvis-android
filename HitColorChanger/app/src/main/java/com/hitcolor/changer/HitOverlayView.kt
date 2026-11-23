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

    fun show(frame: HitProcessor.Frame, screenW: Int, screenH: Int) {
        val sx = screenW.toFloat() / frame.capW
        val sy = screenH.toFloat() / frame.capH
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
        if (HitSettings.showArea && !dst.isEmpty) canvas.drawRect(dst, areaPaint)
        canvas.restore()
    }
}
