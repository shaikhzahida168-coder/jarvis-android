package com.hitcolor.changer

import android.content.Context

/** User settings, shared between the screen and the running overlay service. */
object HitSettings {
    private const val PREFS = "hit_settings"

    @Volatile var targetColor: Int = 0xFF00B0FF.toInt() // bright blue
    @Volatile var sensitivity: Int = 50                 // 0..100
    @Volatile var areaPercent: Int = 60                 // part of the screen (centred) that is checked
    @Volatile var showArea: Boolean = false
    @Volatile var recolorOn: Boolean = true

    // bright crosshair drawn in the middle of the screen
    @Volatile var crosshairOn: Boolean = false
    @Volatile var crosshairColor: Int = 0xFF00FF66.toInt() // neon green
    @Volatile var crosshairSize: Int = 14                  // dp
    @Volatile var crosshairStyle: Int = 2                  // 0 dot, 1 cross, 2 cross + dot, 3 circle + dot

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        targetColor = p.getInt("color", targetColor)
        sensitivity = p.getInt("sensitivity", sensitivity)
        areaPercent = p.getInt("area", areaPercent)
        showArea = p.getBoolean("showArea", showArea)
        recolorOn = p.getBoolean("recolorOn", recolorOn)
        crosshairOn = p.getBoolean("xOn", crosshairOn)
        crosshairColor = p.getInt("xColor", crosshairColor)
        crosshairSize = p.getInt("xSize", crosshairSize)
        crosshairStyle = p.getInt("xStyle", crosshairStyle)
    }

    fun save(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("color", targetColor)
            .putInt("sensitivity", sensitivity)
            .putInt("area", areaPercent)
            .putBoolean("showArea", showArea)
            .putBoolean("recolorOn", recolorOn)
            .putBoolean("xOn", crosshairOn)
            .putInt("xColor", crosshairColor)
            .putInt("xSize", crosshairSize)
            .putInt("xStyle", crosshairStyle)
            .apply()
    }
}
