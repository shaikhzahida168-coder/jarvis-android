package com.hitcolor.changer

import android.graphics.Bitmap
import android.graphics.Color
import android.media.Image

/**
 * Finds yellow/orange "hit effect" pixels in a captured screen frame and builds a mask
 * bitmap where those pixels are painted in the chosen colour (everything else transparent).
 *
 * The overlay we draw is itself part of the next captured frame (at OVERLAY_ALPHA opacity).
 * For pixels we painted last frame, we mathematically remove our own colour to recover what
 * the game drew underneath, so the effect does not flicker on and off.
 */
class HitProcessor {

    class Frame(
        val bitmap: Bitmap?,   // null = nothing to paint
        val capW: Int, val capH: Int,
        val left: Int, val top: Int, val width: Int, val height: Int,
    )

    private var row = ByteArray(0)
    private var out = IntArray(0)
    private var painted = IntArray(0) // colour we drew at each pixel last frame
    private var hold = ByteArray(0)
    private val bitmaps = arrayOfNulls<Bitmap>(2)
    private var cur = 0
    private var lastHadHits = false
    private var lastGeometry = 0L

    // thresholds, refreshed every frame from HitSettings
    private var vMin = 0
    private var satMinPct = 0
    private var hueLo = 0
    private var hueHi = 0

    /** Returns null when nothing changed since the previous frame. */
    fun process(image: Image): Frame? {
        val capW = image.width
        val capH = image.height
        val plane = image.planes[0]
        val buf = plane.buffer
        val rs = plane.rowStride
        val ps = plane.pixelStride

        val area = HitSettings.areaPercent.coerceIn(10, 100) / 100f
        val w = (capW * area).toInt().coerceIn(1, capW)
        val h = (capH * area).toInt().coerceIn(1, capH)
        val left = (capW - w) / 2
        val top = (capH - h) / 2
        val n = w * h

        if (out.size != n) {
            out = IntArray(n)
            painted = IntArray(n)
            hold = ByteArray(n)
            bitmaps[0] = null
            bitmaps[1] = null
        }
        if (row.size < w * ps) row = ByteArray(w * ps)

        val s = HitSettings.sensitivity.coerceIn(0, 100)
        // The hit smoke is a pale cream-yellow (only ~20-40% saturated), tuned on real clips.
        vMin = 170 - s * 6 / 10        // brightness needed: 170 .. 110
        satMinPct = 30 - s * 2 / 10    // colour strength needed: 30% .. 10%
        hueLo = 38 - s * 12 / 100      // 38° .. 26° (orange side)
        hueHi = 62 + s * 8 / 100       // 62° .. 70° (yellow-green side)

        val target = HitSettings.targetColor
        val tr = Color.red(target)
        val tg = Color.green(target)
        val tb = Color.blue(target)
        val targetLooksYellow = isYellow(tr, tg, tb)

        var hits = 0
        for (y in 0 until h) {
            buf.position((top + y) * rs + left * ps)
            buf.get(row, 0, w * ps)
            val base = y * w
            var i = 0
            for (x in 0 until w) {
                val r = row[i].toInt() and 0xFF
                val g = row[i + 1].toInt() and 0xFF
                val b = row[i + 2].toInt() and 0xFF
                i += ps
                val idx = base + x
                val prev = hold[idx].toInt()

                var hit = if (prev > 0 && targetLooksYellow) false else isYellow(r, g, b)
                var gr = r
                var gg = g
                var gb = b
                if (!hit && prev > 0) {
                    // undo our own overlay: shown = 0.8*ours + 0.2*game  ->  game = 5*shown - 4*ours
                    val pc = painted[idx]
                    gr = clamp(5 * r - 4 * Color.red(pc))
                    gg = clamp(5 * g - 4 * Color.green(pc))
                    gb = clamp(5 * b - 4 * Color.blue(pc))
                    hit = isYellow(gr, gg, gb)
                }

                if (hit) {
                    // keep the smoke's light and dark parts: shade the new colour by brightness
                    val shade = 128 + maxOf(gr, gg, gb) / 2
                    val c = Color.rgb(tr * shade / 255, tg * shade / 255, tb * shade / 255)
                    hold[idx] = 2
                    painted[idx] = c
                    out[idx] = c
                    hits++
                } else if (prev > 0) {
                    val nh = prev - 1
                    hold[idx] = nh.toByte()
                    out[idx] = if (nh > 0) painted[idx] else 0
                    if (nh > 0) hits++
                } else {
                    out[idx] = 0
                }
            }
        }

        val geometry = (capW.toLong() shl 48) or (capH.toLong() shl 32) or (w.toLong() shl 16) or h.toLong()
        val geometryChanged = geometry != lastGeometry
        lastGeometry = geometry

        if (hits == 0) {
            val changed = lastHadHits || geometryChanged
            lastHadHits = false
            return if (changed) Frame(null, capW, capH, left, top, w, h) else null
        }
        lastHadHits = true

        cur = cur xor 1
        var bmp = bitmaps[cur]
        if (bmp == null || bmp.width != w || bmp.height != h) {
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bitmaps[cur] = bmp
        }
        bmp!!.setPixels(out, 0, w, 0, 0, w, h)
        return Frame(bmp, capW, capH, left, top, w, h)
    }

    private fun isYellow(r: Int, g: Int, b: Int): Boolean {
        val max = maxOf(r, g, b)
        if (max < vMin || b == max) return false
        val min = minOf(r, g, b)
        val d = max - min
        if (d == 0 || d * 100 < satMinPct * max) return false
        val hue = if (r == max) 60 * (g - b) / d else 120 + 60 * (b - r) / d
        return hue in hueLo..hueHi
    }

    private fun clamp(v: Int) = if (v < 0) 0 else if (v > 255) 255 else v
}
