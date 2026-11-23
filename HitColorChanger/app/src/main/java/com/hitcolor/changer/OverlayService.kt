package com.hitcolor.changer

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast

/**
 * Watches the screen (the same way a screen recorder does) and draws the chosen colour
 * over yellow hit-effect pixels in a see-through overlay. Touches pass straight through.
 * It never reads or changes any game file or game memory.
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_START = "com.hitcolor.changer.START"
        const val ACTION_STOP = "com.hitcolor.changer.STOP"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        private const val CHANNEL = "hit_color"
        private const val NOTIF_ID = 1
        private const val TAG = "HitColor"

        /** Capture at half resolution: plenty for colour detection, much faster. */
        private const val CAPTURE_SCALE = 0.5f

        /**
         * Android 12+ only lets touches pass through an overlay of another app when the
         * overlay is at most 80% opaque. HitProcessor relies on this exact value.
         */
        private const val OVERLAY_ALPHA = 0.8f

        @Volatile var running = false
            private set

        @Volatile private var instance: OverlayService? = null

        /** Redraw after a setting changes (crosshair colour, size, ...). */
        fun refresh() {
            instance?.overlay?.let { v -> v.post { v.invalidate() } }
        }
    }

    private lateinit var wm: WindowManager
    private var overlay: HitOverlayView? = null
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private val processor = HitProcessor()
    @Volatile private var screen = Point(1, 1)
    private var dpi = 320
    private var frameCount = 0

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY

        HitSettings.load(this)
        val wantCapture = HitSettings.recolorOn
        startForegroundCompat(wantCapture)

        if (!wantCapture) {
            // crosshair only: no screen sharing needed
            try {
                wm = getSystemService(WINDOW_SERVICE) as WindowManager
                addOverlay()
                overlay?.setScreen(screenSize().x, screenSize().y)
                instance = this
                running = true
            } catch (e: Exception) {
                Log.e(TAG, "start failed", e)
                stopSelf()
            }
            return START_NOT_STICKY
        }

        val code = intent?.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA)
        }
        if (code != Activity.RESULT_OK || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            start(code, data)
        } catch (e: Exception) {
            Log.e(TAG, "start failed", e)
            Toast.makeText(this, "Could not start: ${e.message}", Toast.LENGTH_LONG).show()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun start(code: Int, data: Intent) {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        dpi = resources.displayMetrics.densityDpi
        addOverlay()

        val t = HandlerThread("hit-capture").also { it.start() }
        thread = t
        val h = Handler(t.looper)
        handler = h

        val mpm = getSystemService(MediaProjectionManager::class.java)
        val mp = mpm.getMediaProjection(code, data) ?: throw IllegalStateException("screen capture refused")
        projection = mp
        mp.registerCallback(projectionCallback, h)

        val size = captureSize()
        overlay?.setScreen(screen.x, screen.y)
        val r = newReader(size.x, size.y)
        virtualDisplay = mp.createVirtualDisplay(
            "hit-color", size.x, size.y, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            r.surface, null, h,
        )
        instance = this
        running = true
    }

    private fun addOverlay() {
        val view = HitOverlayView(this)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.alpha = OVERLAY_ALPHA
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= 30) {
            lp.fitInsetsTypes = 0
        }
        wm.addView(view, lp)
        overlay = view
    }

    private fun screenSize(): Point {
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            Point(b.width(), b.height())
        } else {
            val p = Point()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealSize(p)
            p
        }
    }

    private fun captureSize(): Point {
        val s = screenSize()
        screen = s
        val w = ((s.x * CAPTURE_SCALE).toInt() / 2 * 2).coerceAtLeast(2)
        val h = ((s.y * CAPTURE_SCALE).toInt() / 2 * 2).coerceAtLeast(2)
        return Point(w, h)
    }

    private fun newReader(w: Int, h: Int): ImageReader {
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        r.setOnImageAvailableListener({ onImage(it) }, handler)
        reader = r
        return r
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::wm.isInitialized) {
            val s = screenSize()
            if (virtualDisplay == null) screen = s
            overlay?.setScreen(s.x, s.y)
        }
        handler?.post { resizeIfNeeded() }
    }

    /** Follow screen rotation (the game runs in landscape). */
    private fun resizeIfNeeded() {
        val vd = virtualDisplay ?: return
        val old = reader ?: return
        val size = captureSize()
        if (old.width == size.x && old.height == size.y) return
        val r = newReader(size.x, size.y)
        vd.resize(size.x, size.y, dpi)
        vd.surface = r.surface
        old.setOnImageAvailableListener(null, null)
        old.close()
    }

    private fun onImage(r: ImageReader) {
        if (r !== reader) return
        val img = try {
            r.acquireLatestImage()
        } catch (e: Exception) {
            null
        } ?: return

        val frame = try {
            processor.process(img)
        } catch (e: Exception) {
            Log.w(TAG, "frame failed", e)
            null
        } finally {
            img.close()
        }

        if (frame != null) {
            val v = overlay
            val s = screen
            v?.post { v.show(frame, s.x, s.y) }
        }

        if (++frameCount % 30 == 0) resizeIfNeeded()
    }

    private fun startForegroundCompat(capture: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Hit colour overlay", NotificationManager.IMPORTANCE_LOW)
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val openIntent = PendingIntent.getActivity(
            this, 2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Hit Color Changer is on")
            .setContentText(if (capture) "Yellow hit effects are being recoloured" else "Crosshair is on")
            .setContentIntent(openIntent)
            .addAction(Notification.Action.Builder(null, "Stop", stopIntent).build())
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 34 && !capture) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else if (Build.VERSION.SDK_INT >= 29 && capture) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    override fun onDestroy() {
        running = false
        instance = null
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        projection?.let {
            try { it.unregisterCallback(projectionCallback) } catch (_: Exception) {}
            try { it.stop() } catch (_: Exception) {}
        }
        projection = null
        thread?.quitSafely()
        thread = null
        try { reader?.close() } catch (_: Exception) {}
        reader = null
        overlay?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        overlay = null
        super.onDestroy()
    }
}
