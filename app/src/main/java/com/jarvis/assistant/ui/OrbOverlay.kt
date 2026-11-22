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
 * screen, with a small card BELOW it showing the current question and Jarvis's answer.
 *  - pulses with your voice, spins while thinking, glows while speaking
 *  - tap it to stop Jarvis
 * Needs "Display over other apps" permission (Setup screen).
 */
object OrbOverlay {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var windowManager: WindowManager? = null
    private var root: LinearLayout? = null
    private var orb: OrbView? = null
    private var cardView: LinearLayout? = null
    private var questionView: TextView? = null
    private var answerView: TextView? = null
    private var hideJob: Job? = null

    /** Starts watching Jarvis. Call once from the Application. */
    fun init(context: Context) {
        val app = context.applicationContext
        scope.launch {
            combine(Assistant.status, Assistant.question, Assistant.answer, Assistant.micLevel) { s, q, a, l -> OrbState(s.phase, q, a, l) }
                .collect { st ->
                    val level = st.level
                    val busy = st.phase != Phase.IDLE
                    if (busy && !MainActivity.isVisible && Settings.canDrawOverlays(app)) {
                        hideJob?.cancel()
                        show(app)
                        orb?.phase = st.phase
                        orb?.level = level
                        showCard(st.question, st.answer)
                    } else if (root != null) {
                        // Linger a moment so you can read Jarvis's last reply.
                        if (hideJob?.isActive != true) {
                            orb?.phase = Phase.IDLE
                            hideJob = scope.launch {
                                // Keep the last answer on screen a few seconds so you can read it.
                                delay(if (MainActivity.isVisible) 0 else 3500)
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

        val q = TextView(context).apply {
            setTextColor(Color.argb(230, 255, 255, 255))
            textSize = 14f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        val ans = TextView(context).apply {
            setTextColor(Color.rgb(255, 176, 64))
            textSize = 15f
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.DEFAULT_BOLD
        }
        // Card BELOW the orb: current question + current answer
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.argb(220, 18, 10, 4))
                setStroke(dp(1), Color.argb(160, 255, 140, 30))
            }
            addView(q)
            addView(ans, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
            visibility = View.GONE
        }
        val orbView = OrbView(context)
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(orbView, LinearLayout.LayoutParams(dp(150), dp(150)))
            addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
                marginStart = dp(20); marginEnd = dp(20)
            })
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
            y = dp(40) // slightly above the bottom of the screen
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
        cardView = card
        questionView = q
        answerView = ans
    }

    /** Fills the card under the orb: "You: …" and "Jarvis: …". */
    private fun showCard(question: String, answer: String) {
        val card = cardView ?: return
        questionView?.text = if (question.isBlank()) "" else "You: $question"
        questionView?.visibility = if (question.isBlank()) View.GONE else View.VISIBLE
        answerView?.text = if (answer.isBlank()) "" else "Jarvis: $answer"
        answerView?.visibility = if (answer.isBlank()) View.GONE else View.VISIBLE
        card.visibility = if (question.isBlank() && answer.isBlank()) View.GONE else View.VISIBLE
    }

    private fun hide() {
        val layout = root ?: return
        val wm = windowManager
        root = null; orb = null; cardView = null; questionView = null; answerView = null
        layout.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(180).withEndAction {
            runCatching { wm?.removeView(layout) }
        }.start()
    }
}

/** Everything the orb shows at one moment. */
private data class OrbState(val phase: Phase, val question: String, val answer: String, val level: Float)

/**
 * The animated Jarvis orb, in the style of the HUD pictures:
 * a turning wireframe globe, segmented circuit rings, radial circuit lines with
 * glowing nodes, orbiting sparks and a bright energy core that pulses with your voice.
 * All in orange / gold.
 */
private class OrbView(context: Context) : View(context) {

    var phase: Phase = Phase.LISTENING
    var level: Float = 0f
        set(v) { field = v.coerceIn(0f, 1f) }

    private var time = 0f
    private var shownLevel = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val rnd = Random(42)
    // Spark: angle, distance (0..1 of radius), speed
    private val sparks = List(34) { floatArrayOf(rnd.nextFloat() * 360f, 0.35f + rnd.nextFloat() * 0.6f, 0.4f + rnd.nextFloat()) }
    // Outer ring blocks: start angle, sweep, thickness factor (like the circuit ring picture)
    private val blocks = run {
        val list = ArrayList<FloatArray>()
        var ang = 0f
        while (ang < 360f) {
            val sweep = 4f + rnd.nextFloat() * 14f
            list.add(floatArrayOf(ang, sweep, 0.5f + rnd.nextFloat()))
            ang += sweep + 2f + rnd.nextFloat() * 6f
        }
        list
    }
    // Circuit spokes: angle, inner, outer (fractions of radius)
    private val spokes = List(14) { floatArrayOf(rnd.nextFloat() * 360f, 0.48f + rnd.nextFloat() * 0.1f, 0.86f + rnd.nextFloat() * 0.12f) }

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

    /** (main colour, light colour) for what Jarvis is doing — all warm orange/gold tones. */
    private fun colors(): Pair<Int, Int> = when (phase) {
        Phase.LISTENING -> Color.rgb(255, 140, 20) to Color.rgb(255, 214, 140)   // orange
        Phase.THINKING -> Color.rgb(255, 190, 30) to Color.rgb(255, 240, 180)    // gold
        Phase.SPEAKING -> Color.rgb(255, 100, 30) to Color.rgb(255, 196, 140)    // deep orange
        Phase.ACTING -> Color.rgb(255, 160, 50) to Color.rgb(255, 226, 170)
        Phase.IDLE -> Color.rgb(190, 100, 25) to Color.rgb(235, 180, 120)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f
        if (r < 4f) return // not laid out yet
        val (main, light) = colors()
        shownLevel += (level - shownLevel) * 0.25f // smooth the voice level
        val speakPulse = if (phase == Phase.SPEAKING) (0.5f + 0.5f * sin(time * 9f)) * 0.5f else 0f
        val energy = (shownLevel + speakPulse).coerceIn(0f, 1f)
        val spin = when (phase) { Phase.THINKING -> 3.2f; Phase.ACTING -> 2.4f; else -> 1f }

        // 1. Soft outer glow
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(withAlpha(main, 90 + (110 * energy).toInt()), withAlpha(main, 35), Color.TRANSPARENT),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = null

        // 2. Segmented circuit ring (blocks of different thickness), slowly turning
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.BUTT
        val ringR = r * 0.80f
        rect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        val ringTurn = time * 14f * spin
        for (b in blocks) {
            paint.strokeWidth = r * 0.07f * b[2]
            paint.color = withAlpha(main, (150 + 90 * b[2] / 1.5f).toInt())
            canvas.drawArc(rect, b[0] + ringTurn, b[1], false, paint)
        }
        // thin outer line + tick ring turning the other way
        paint.strokeWidth = r * 0.012f
        paint.color = withAlpha(light, 150)
        canvas.drawCircle(cx, cy, r * 0.92f, paint)
        for (i in 0 until 72) {
            val a = Math.toRadians((i * 5f - time * 22f * spin).toDouble())
            val long = i % 6 == 0
            val r1 = r * 0.92f
            val r2 = r * (if (long) 0.86f else 0.89f)
            paint.strokeWidth = r * (if (long) 0.016f else 0.009f)
            canvas.drawLine(cx + (cos(a) * r1).toFloat(), cy + (sin(a) * r1).toFloat(), cx + (cos(a) * r2).toFloat(), cy + (sin(a) * r2).toFloat(), paint)
        }

        // 3. Radial circuit lines with glowing end nodes
        for ((i, sp) in spokes.withIndex()) {
            val a = Math.toRadians((sp[0] + ringTurn * 0.5f).toDouble())
            val x1 = cx + (cos(a) * r * sp[1]).toFloat(); val y1 = cy + (sin(a) * r * sp[1]).toFloat()
            val x2 = cx + (cos(a) * r * sp[2]).toFloat(); val y2 = cy + (sin(a) * r * sp[2]).toFloat()
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * 0.01f
            paint.color = withAlpha(light, 170)
            canvas.drawLine(x1, y1, x2, y2, paint)
            paint.style = Paint.Style.FILL
            val blink = 0.5f + 0.5f * sin(time * 4f + i)
            paint.color = withAlpha(Color.WHITE, (120 + 135 * blink * (0.4f + energy)).toInt().coerceAtMost(255))
            canvas.drawCircle(x2, y2, r * 0.022f, paint)
        }

        // 4. Wireframe globe turning in 3D (like the network sphere picture)
        val gr = r * (0.46f + 0.05f * energy)
        val turn = time * 40f * spin
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.012f
        for (i in 0 until 9) { // longitude lines
            val ang = Math.toRadians((i * 20f + turn).toDouble())
            val w = (gr * kotlin.math.abs(cos(ang))).toFloat()
            val front = sin(ang) > 0
            paint.color = withAlpha(light, if (front) 210 else 70)
            rect.set(cx - w, cy - gr, cx + w, cy + gr)
            canvas.drawOval(rect, paint)
        }
        for (j in -3..3) { // latitude lines
            val lat = Math.toRadians(j * 22.5)
            val y = (gr * sin(lat)).toFloat()
            val w = (gr * cos(lat)).toFloat()
            paint.color = withAlpha(main, 160)
            rect.set(cx - w, cy + y - w * 0.16f, cx + w, cy + y + w * 0.16f)
            canvas.drawOval(rect, paint)
        }

        // 5. Sparks orbiting through the globe
        paint.style = Paint.Style.FILL
        for (sp in sparks) {
            val a = Math.toRadians((sp[0] + time * 70f * sp[2] * spin).toDouble())
            val dist = r * (sp[1] + 0.05f * energy * sin(time * 7f + sp[0]))
            paint.color = withAlpha(light, (110 + 140 * energy).toInt().coerceAtMost(255))
            canvas.drawCircle(cx + (cos(a) * dist).toFloat(), cy + (sin(a) * dist * 0.85f).toFloat(), r * 0.014f * (1 + energy), paint)
        }

        // 6. Bright energy core (breathes, pulses with your voice)
        val core = r * (0.17f + 0.02f * sin(time * 3f) + 0.10f * energy)
        paint.shader = RadialGradient(
            cx, cy, core * 1.8f,
            intArrayOf(Color.WHITE, light, main, withAlpha(main, 0)),
            floatArrayOf(0f, 0.25f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, core * 1.8f, paint)
        paint.shader = null
    }

    private fun withAlpha(color: Int, alpha: Int) = Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
