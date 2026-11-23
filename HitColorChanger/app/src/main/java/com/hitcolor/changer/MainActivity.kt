package com.hitcolor.changer

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private companion object {
        const val REQ_CAPTURE = 10
        const val REQ_NOTIF = 11

        val PRESETS = listOf(
            "Bright blue" to 0xFF00B0FF.toInt(),
            "Blue" to 0xFF2962FF.toInt(),
            "Cyan" to 0xFF00E5FF.toInt(),
            "Purple" to 0xFFAA00FF.toInt(),
            "Pink" to 0xFFFF2BD6.toInt(),
            "Red" to 0xFFFF1744.toInt(),
            "White" to 0xFFFFFFFF.toInt(),
            "Lime" to 0xFF76FF03.toInt(),
        )
    }

    private lateinit var startButton: Button
    private lateinit var colorLabel: TextView
    private lateinit var colorSwatch: View
    private val swatches = mutableListOf<Pair<View, Int>>()
    private val xSwatches = mutableListOf<Pair<View, Int>>()
    private var askedNotifications = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HitSettings.load(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
            setBackgroundColor(0xFF0B1220.toInt())
        }

        root.addView(text("Hit Color Changer", 26f, bold = true))
        root.addView(text(
            "Turns the yellow hit effect into the colour you pick while you play. " +
                "It only looks at the screen like a screen recorder and draws on top. " +
                "No game files are changed.",
            14f, color = 0xFFB0BCCF.toInt(), top = 8,
        ))

        // ---- colour ----
        root.addView(header("Hit effect colour"))
        root.addView(toggle("Recolour yellow hit effects (needs screen sharing)", HitSettings.recolorOn) {
            HitSettings.recolorOn = it
            save()
            if (OverlayService.running) Toast.makeText(this, "Stop and Start again to apply", Toast.LENGTH_SHORT).show()
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        colorSwatch = View(this)
        colorLabel = text("", 16f, bold = true)
        val current = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(colorSwatch, LinearLayout.LayoutParams(dp(28), dp(28)).apply { rightMargin = dp(12) })
            addView(colorLabel)
        }
        root.addView(current, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        var rowView = row
        PRESETS.forEachIndexed { i, (name, c) ->
            if (i % 4 == 0) {
                rowView = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                root.addView(rowView, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            }
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            val dot = View(this)
            dot.setOnClickListener { setColor(c, name) }
            swatches += dot to c
            cell.addView(dot, LinearLayout.LayoutParams(dp(44), dp(44)))
            cell.addView(text(name, 12f, color = 0xFFB0BCCF.toInt(), top = 4).apply { gravity = Gravity.CENTER })
            rowView.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
        }

        root.addView(text("Custom colour", 14f, color = 0xFFB0BCCF.toInt(), top = 8))
        root.addView(SeekBar(this).apply {
            max = 359
            setOnSeekBarChangeListener(listener { v, fromUser ->
                if (fromUser) setColor(Color.HSVToColor(floatArrayOf(v.toFloat(), 1f, 1f)), "Custom")
            })
        })

        // ---- sensitivity ----
        root.addView(header("Sensitivity"))
        root.addView(text(
            "Higher catches more of the effect. Lower if other yellow things turn blue.",
            13f, color = 0xFFB0BCCF.toInt(),
        ))
        root.addView(SeekBar(this).apply {
            max = 100
            progress = HitSettings.sensitivity
            setOnSeekBarChangeListener(listener { v, _ -> HitSettings.sensitivity = v; save() })
        })

        // ---- area ----
        root.addView(header("Detection area"))
        root.addView(text(
            "How much of the middle of the screen is checked. Smaller avoids yellow buttons and text at the edges.",
            13f, color = 0xFFB0BCCF.toInt(),
        ))
        val areaLabel = text("${HitSettings.areaPercent}% of screen", 14f, top = 4)
        root.addView(areaLabel)
        root.addView(SeekBar(this).apply {
            min = 20
            max = 100
            progress = HitSettings.areaPercent
            setOnSeekBarChangeListener(listener { v, _ ->
                HitSettings.areaPercent = v
                areaLabel.text = "$v% of screen"
                save()
            })
        })
        root.addView(toggle("Show detection area box", HitSettings.showArea) { HitSettings.showArea = it; save() })

        // ---- crosshair ----
        root.addView(header("Bright crosshair"))
        root.addView(text(
            "Draws an extra bright crosshair in the exact middle of the screen, on top of the game.",
            13f, color = 0xFFB0BCCF.toInt(),
        ))
        root.addView(toggle("Show bright crosshair", HitSettings.crosshairOn) { HitSettings.crosshairOn = it; save() })

        val xColors = listOf(
            "Green" to 0xFF00FF66.toInt(), "Red" to 0xFFFF1744.toInt(), "Cyan" to 0xFF00E5FF.toInt(),
            "Pink" to 0xFFFF2BD6.toInt(), "White" to 0xFFFFFFFF.toInt(), "Blue" to 0xFF2979FF.toInt(),
        )
        val xRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        xColors.forEach { (name, c) ->
            val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            val dot = View(this)
            dot.setOnClickListener {
                HitSettings.crosshairColor = c
                save()
                xSwatches.forEach { (v, vc) -> v.background = circle(vc, vc == c) }
            }
            xSwatches += dot to c
            dot.background = circle(c, c == HitSettings.crosshairColor)
            cell.addView(dot, LinearLayout.LayoutParams(dp(36), dp(36)))
            cell.addView(text(name, 12f, color = 0xFFB0BCCF.toInt(), top = 4))
            xRow.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(xRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val styles = listOf("Dot", "Cross", "Cross + dot", "Circle + dot")
        val styleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val styleButtons = mutableListOf<Button>()
        styles.forEachIndexed { i, name ->
            val b = Button(this).apply {
                text = name
                textSize = 11f
                isAllCaps = false
                setOnClickListener {
                    HitSettings.crosshairStyle = i
                    save()
                    styleButtons.forEachIndexed { j, bb -> bb.alpha = if (j == i) 1f else 0.45f }
                }
                alpha = if (i == HitSettings.crosshairStyle) 1f else 0.45f
            }
            styleButtons += b
            styleRow.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(styleRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val sizeLabel = text("Size: ${HitSettings.crosshairSize}", 14f, top = 8)
        root.addView(sizeLabel)
        root.addView(SeekBar(this).apply {
            min = 4
            max = 40
            progress = HitSettings.crosshairSize
            setOnSeekBarChangeListener(listener { v, _ ->
                HitSettings.crosshairSize = v
                sizeLabel.text = "Size: $v"
                save()
            })
        })

        startButton = Button(this).apply {
            textSize = 18f
            setOnClickListener { onStartClicked() }
        }
        root.addView(startButton, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(20) })

        root.addView(text(
            "How to use:\n" +
                "1. Tap Start and allow 'Display over other apps'.\n" +
                "2. When Android asks to share the screen, choose 'Entire screen' (or BGMI only) and tap Start.\n" +
                "3. Open the game. Yellow hits now show in your colour.\n" +
                "Crosshair only? Untick 'Recolour' and screen sharing is skipped.\n" +
                "Tip: open one of your recorded clips in the gallery to test it first.\n" +
                "Stop it from the notification or this screen.",
            13f, color = 0xFFB0BCCF.toInt(), top = 20,
        ))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF0B1220.toInt())
            addView(root)
        })

        val preset = PRESETS.firstOrNull { it.second == HitSettings.targetColor }
        setColor(HitSettings.targetColor, preset?.first ?: "Custom")
    }

    override fun onResume() {
        super.onResume()
        updateButton()
    }

    private fun setColor(c: Int, name: String) {
        HitSettings.targetColor = c
        save()
        colorLabel.text = name
        colorSwatch.background = circle(c, selected = true)
        swatches.forEach { (v, color) -> v.background = circle(color, color == c) }
    }

    private fun onStartClicked() {
        if (OverlayService.running) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))
            startButton.postDelayed({ updateButton() }, 400)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow 'Display over other apps' for Hit Color Changer, then come back", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && !askedNotifications &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askedNotifications = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            return
        }
        requestCapture()
    }

    private fun startCrosshairOnly() {
        startForegroundService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_START))
        Toast.makeText(this, "Crosshair on. Open the game now.", Toast.LENGTH_SHORT).show()
        startButton.postDelayed({ updateButton() }, 600)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF) requestCapture()
    }

    private fun requestCapture() {
        if (!HitSettings.recolorOn) {
            if (HitSettings.crosshairOn) startCrosshairOnly()
            else Toast.makeText(this, "Turn on the recolour or the crosshair first", Toast.LENGTH_SHORT).show()
            return
        }
        val mpm = getSystemService(MediaProjectionManager::class.java)
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_CAPTURE) return
        if (resultCode != RESULT_OK || data == null) {
            Toast.makeText(this, "Screen sharing is needed to find the yellow effect", Toast.LENGTH_LONG).show()
            return
        }
        startForegroundService(
            Intent(this, OverlayService::class.java)
                .setAction(OverlayService.ACTION_START)
                .putExtra(OverlayService.EXTRA_CODE, resultCode)
                .putExtra(OverlayService.EXTRA_DATA, data)
        )
        Toast.makeText(this, "Started. Open the game now.", Toast.LENGTH_SHORT).show()
        startButton.postDelayed({ updateButton() }, 600)
    }

    private fun updateButton() {
        val on = OverlayService.running
        startButton.text = if (on) "Stop" else "Start"
        startButton.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(if (on) 0xFFE53935.toInt() else 0xFF1E88E5.toInt())
        }
        startButton.setTextColor(Color.WHITE)
    }

    private fun save() {
        HitSettings.save(this)
        OverlayService.refresh()
    }

    private fun toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) = CheckBox(this).apply {
        text = label
        setTextColor(Color.WHITE)
        isChecked = checked
        setOnCheckedChangeListener { _, c -> onChange(c) }
    }

    // ---------- small UI helpers ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(s: String, size: Float, bold: Boolean = false, color: Int = Color.WHITE, top: Int = 0) =
        TextView(this).apply {
            text = s
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(top), 0, 0)
        }

    private fun header(s: String) = text(s, 18f, bold = true, top = 24).apply { setPadding(0, dp(24), 0, dp(8)) }

    private fun circle(c: Int, selected: Boolean) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(c)
        setStroke(dp(if (selected) 3 else 1), if (selected) Color.WHITE else 0xFF3A4660.toInt())
    }

    private fun listener(onChange: (Int, Boolean) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) = onChange(progress, fromUser)
        override fun onStartTrackingTouch(seekBar: SeekBar) {}
        override fun onStopTrackingTouch(seekBar: SeekBar) {}
    }
}
