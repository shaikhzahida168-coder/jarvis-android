package com.hitcolor.changer

import android.content.Context

/** User settings, shared between the screen and the running overlay service. */
object HitSettings {
    private const val PREFS = "hit_settings"

    @Volatile var targetColor: Int = 0xFF00B0FF.toInt() // bright blue
    @Volatile var sensitivity: Int = 50                 // 0..100
    @Volatile var areaPercent: Int = 60                 // part of the screen (centred) that is checked
    @Volatile var showArea: Boolean = false

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        targetColor = p.getInt("color", targetColor)
        sensitivity = p.getInt("sensitivity", sensitivity)
        areaPercent = p.getInt("area", areaPercent)
        showArea = p.getBoolean("showArea", showArea)
    }

    fun save(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("color", targetColor)
            .putInt("sensitivity", sensitivity)
            .putInt("area", areaPercent)
            .putBoolean("showArea", showArea)
            .apply()
    }
}
