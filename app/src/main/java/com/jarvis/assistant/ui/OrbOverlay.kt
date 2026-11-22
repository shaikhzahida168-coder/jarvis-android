package com.jarvis.assistant.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import com.jarvis.assistant.Assistant
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.Phase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Siri-style floating orb. When Jarvis is working and you're in ANOTHER app
 * (e.g. after "Hey Jarvis"), a glowing energy orb appears near the bottom of the
 * screen with a caption of what you said / what Jarvis replies.
 *  - pulses with your voice, spins while thinking, glows while speaking
 *  - tap it to stop Jarvis
 * Needs "Display over other apps" permission (Setup screen).
 */
object OrbOverlay {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var windowManager: WindowManager? = null
    private var root: LinearLayout? = null
    private var orb: OrbView? = null
    private var caption: TextView? = null
    private var hideJob: Job? = null

    /** Starts watching Jarvis. Call once from the Application. */
    fun init(context: Context) {
        val app = context.applicationContext
        scope.launch {
            combine(Assistant.status, Assistant.caption, Assistant.micLevel) { s, c, l -> Triple(s, c, l) }
                .collect { (status, text, level) ->
                    val busy = status.phase != Phase.IDLE
                    if (busy && !MainActivity.isVisible && Settings.canDrawOverlays(app)) {
                        hideJob?.cancel()
                        show(app)
                        orb?.phase = status.phase
                        orb?.level = level
                        caption?.text = text
                        caption?.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
                    } else if (root != null) {
                        // Linger a moment so you can read Jarvis's last reply.
                        if (hideJob?.isActive != true) {
                            orb?.phase = Phase.IDLE
                            hideJob = scope.launch {
                                delay(if (MainActivity.isVisible) 0 else 1500)
                                hide()
                            }
                        }
                    }
                }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun show(context: Context) {
        if (root != null) return
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val text = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.argb(215, 18, 10, 4))
                setStroke(dp(1), Color.argb(160, 255, 140, 30))
            }
            visibility = View.GONE
        }
        val orbView = OrbView(context)
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(text, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
                marginStart = dp(24); marginEnd = dp(24)
            })
            addView(orbView, LinearLayout.LayoutParams(dp(120), dp(120)))
        }
        orbView.setOnClickListener { Assistant.stop() } // tap = stop instantly

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(70) // slightly above the bottom of the screen
        }
        try {
            wm.addView(layout, params)
        } catch (e: Exception) {
            return // no overlay permission right now
        }
        layout.alpha = 0f
        layout.scaleX = 0.6f; layout.scaleY = 0.6f
        layout.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start()
        windowManager = wm
        root = layout
        orb = orbView
        caption = text
    }

    private fun hide() {
        val layout = root ?: return
        val wm = windowManager
        root = null; orb = null; caption = null
        layout.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(180).withEndAction {
            runCatching { wm?.removeView(layout) }
        }.start()
    }
}

/** The animated energy orb (orange/gold, like the Jarvis HUD pictures). */
private class OrbView(context: Context) : View(context) {

    var phase: Phase = Phase.LISTENING
    var level: Float = 0f
        set(v) { field = v.coerceIn(0f, 1f) }

    private var time = 0f
    private var shownLevel = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arcRect = RectF()
    private val sparks = List(26) { floatArrayOf(Random.nextFloat() * 360f, 0.55f + Random.nextFloat() * 0.4f, 0.5f + Random.nextFloat()) }

    // Drives the animation every frame while the orb is on screen.
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            time += 1f / 60f
            invalidate()
        }
    }

    init {
        isClickable = true
        contentDescription = "Jarvis – tap to stop"
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); animator.start() }
    override fun onDetachedFromWindow() { animator.cancel(); super.onDetachedFromWindow() }

    private fun colors(): Pair<Int, Int> = when (phase) {
        Phase.LISTENING -> Color.rgb(255, 140, 20) to Color.rgb(255, 210, 120)   // orange
        Phase.THINKING -> Color.rgb(255, 193, 7) to Color.rgb(255, 240, 170)     // gold
        Phase.SPEAKING -> Color.rgb(255, 87, 34) to Color.rgb(255, 190, 140)     // deep orange
        Phase.ACTING -> Color.rgb(255, 120, 60) to Color.rgb(255, 220, 180)
        Phase.IDLE -> Color.rgb(180, 90, 20) to Color.rgb(230, 170, 110)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f
        if (r < 4f) return // not laid out yet
        val (main, light) = colors()
        // Smooth the voice level so the pulse isn't jumpy
        shownLevel += (level - shownLevel) * 0.25f
        val speakPulse = if (phase == Phase.SPEAKING) (0.5f + 0.5f * sin(time * 9f)) * 0.5f else 0f
        val energy = (shownLevel + speakPulse).coerceIn(0f, 1f)
        val spinSpeed = when (phase) { Phase.THINKING -> 260f; Phase.ACTING -> 200f; else -> 90f }

        // 1. Soft outer glow
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(cx, cy, r, intArrayOf(withAlpha(main, 120 + (100 * energy).toInt()), withAlpha(main, 40), Color.TRANSPARENT), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = null

        // 2. Sparks orbiting the core
        for (s in sparks) {
            val a = Math.toRadians((s[0] + time * spinSpeed * s[2]).toDouble())
            val dist = r * (s[1] + 0.06f * energy * sin(time * 7f + s[0]))
            paint.color = withAlpha(light, (120 + 120 * energy).toInt().coerceAtMost(255))
            canvas.drawCircle(cx + (cos(a) * dist).toFloat(), cy + (sin(a) * dist).toFloat(), r * 0.018f * (1 + energy), paint)
        }

        // 3. Rotating arc segments (two rings, opposite directions)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        val ring1 = r * 0.72f
        arcRect.set(cx - ring1, cy - ring1, cx + ring1, cy + ring1)
        paint.strokeWidth = r * 0.06f
        paint.color = withAlpha(main, 230)
        for (k in 0 until 3) canvas.drawArc(arcRect, time * spinSpeed + k * 120f, 70f, false, paint)
        val ring2 = r * 0.56f
        arcRect.set(cx - ring2, cy - ring2, cx + ring2, cy + ring2)
        paint.strokeWidth = r * 0.025f
        paint.color = withAlpha(light, 200)
        for (k in 0 until 4) canvas.drawArc(arcRect, -time * spinSpeed * 1.4f + k * 90f, 50f, false, paint)

        // 4. Glowing core that breathes and pulses with your voice
        paint.style = Paint.Style.FILL
        val core = r * (0.30f + 0.03f * sin(time * 3f) + 0.14f * energy)
        paint.shader = RadialGradient(cx, cy, core, intArrayOf(Color.WHITE, light, main, withAlpha(main, 0)), floatArrayOf(0f, 0.35f, 0.75f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, core, paint)
        paint.shader = null
    }

    private fun withAlpha(color: Int, alpha: Int) = Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
