package com.jarvis.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.jarvis.assistant.Assistant
import com.jarvis.assistant.wake.WakeWordService
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Jarvis's "eyes and hands" (Phase 4). Android gives an Accessibility Service the
 * list of everything on screen and lets it tap, type, scroll and swipe.
 *
 * Turn it on: Settings > Accessibility > Downloaded apps (Installed services) > Jarvis.
 * SAFETY: password fields are never read or typed into.
 * Press VOLUME DOWN while Jarvis is working to stop it instantly.
 */
class JarvisAccessibilityService : AccessibilityService() {

    companion object {
        /** The running service, or null if it's turned off. */
        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

        fun isRunning() = instance != null

        private const val MAX_NODES = 150
        private const val MAX_TEXT = 80
    }

    // id -> real node from the last snapshot (so "tap 7" knows what 7 is)
    private val lastNodes = HashMap<Int, AccessibilityNodeInfo>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        // After a reboot Android starts this service automatically; use that
        // moment to also restart "Hey Jarvis" if you turned it on.
        WakeWordService.startIfEnabled(this, fromBoot = true)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* we read the screen on demand instead */ }

    override fun onInterrupt() {}

    /** Volume Down while Jarvis is busy = stop. Otherwise keys work normally. */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && Assistant.isBusy) {
            if (event.action == KeyEvent.ACTION_DOWN) Assistant.stop()
            return true
        }
        return false
    }

    // ------------------------------------------------------------ reading the screen

    /** Package name of the app on screen, e.g. "com.whatsapp". */
    fun currentPackage(): String = rootInActiveWindow?.packageName?.toString().orEmpty()

    /** Reads the visible screen into a compact list of nodes with ids. */
    fun snapshot(): ScreenSnapshot {
        lastNodes.clear()
        val root = rootInActiveWindow ?: return ScreenSnapshot("", emptyList())
        val nodes = ArrayList<ScreenNode>()
        val screen = Rect(0, 0, resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        walk(root, nodes, screen, 0)
        return ScreenSnapshot(root.packageName?.toString().orEmpty(), nodes)
    }

    private fun walk(node: AccessibilityNodeInfo, out: MutableList<ScreenNode>, screen: Rect, depth: Int) {
        if (out.size >= MAX_NODES || depth > 40) return
        if (!node.isVisibleToUser) return
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        if (!Rect.intersects(bounds, screen) || bounds.width() <= 1 || bounds.height() <= 1) return

        val password = node.isPassword
        // SAFETY: never read what's inside a password field.
        val text = if (password) "" else node.text?.toString().orEmpty().trim().take(MAX_TEXT)
        val desc = node.contentDescription?.toString().orEmpty().trim().take(MAX_TEXT)
        val viewId = node.viewIdResourceName.orEmpty()
        val useful = text.isNotEmpty() || desc.isNotEmpty() || node.isClickable || node.isEditable ||
            node.isScrollable || node.isLongClickable || password
        if (useful) {
            val id = out.size + 1
            lastNodes[id] = node
            out.add(
                ScreenNode(
                    id, text, desc, viewId.take(60), node.isClickable || node.isLongClickable,
                    node.isEditable, node.isScrollable, password,
                    bounds.left, bounds.top, bounds.right, bounds.bottom,
                ),
            )
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            walk(child, out, screen, depth + 1)
        }
    }

    // ------------------------------------------------------------ doing things

    /** Taps node [id]. Uses the node's click action, or a real finger tap as backup. */
    suspend fun tap(id: Int): Boolean {
        val node = lastNodes[id] ?: return false
        var n: AccessibilityNodeInfo? = node
        while (n != null) { // the text itself may not be clickable, but its parent row is
            if (n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            n = n.parent
        }
        val r = Rect().also { node.getBoundsInScreen(it) }
        return gesture(r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY(), 60)
    }

    suspend fun longPress(id: Int): Boolean {
        val node = lastNodes[id] ?: return false
        var n: AccessibilityNodeInfo? = node
        while (n != null) {
            if (n.isLongClickable && n.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true
            n = n.parent
        }
        val r = Rect().also { node.getBoundsInScreen(it) }
        return gesture(r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY(), 800)
    }

    /** Types [text] into node [id]. Refuses password fields. Returns an error message or null. */
    fun type(id: Int, text: String): String? {
        val node = lastNodes[id] ?: return "No such element"
        if (node.isPassword) return "Refused: password field"
        if (!node.isEditable) {
            // Maybe the box itself isn't editable but a child is
            val editable = findEditable(node) ?: return "Element is not a text box"
            return setText(editable, text)
        }
        return setText(node, text)
    }

    private fun setText(node: AccessibilityNodeInfo, text: String): String? {
        if (node.isPassword) return "Refused: password field"
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) null else "Typing failed"
    }

    private fun findEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            findEditable(node.getChild(i) ?: continue)?.let { return it }
        }
        return null
    }

    /** Scrolls the main list. direction: up/down/left/right. */
    suspend fun scroll(direction: String): Boolean {
        val forward = direction == "down" || direction == "right"
        // Prefer the biggest scrollable area on screen
        val scrollables = lastNodes.values.filter { it.isScrollable }
            .sortedByDescending { n -> Rect().also { n.getBoundsInScreen(it) }.let { it.width() * it.height() } }
        for (n in scrollables) {
            val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            if (n.performAction(action)) return true
        }
        return swipe(direction) // no scrollable list found: swipe with a "finger"
    }

    /** Swipes across the screen. "up" means the finger moves up (content scrolls down). */
    suspend fun swipe(direction: String): Boolean {
        val w = resources.displayMetrics.widthPixels.toFloat()
        val h = resources.displayMetrics.heightPixels.toFloat()
        return when (direction) {
            "down" -> gesture(w / 2, h * 0.7f, w / 2, h * 0.3f, 350)   // scroll content down
            "up" -> gesture(w / 2, h * 0.3f, w / 2, h * 0.7f, 350)
            "left" -> gesture(w * 0.8f, h / 2, w * 0.2f, h / 2, 300)
            "right" -> gesture(w * 0.2f, h / 2, w * 0.8f, h / 2, 300)
            else -> false
        }
    }

    fun back() = performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    fun home() = performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
    fun recents() = performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
    fun notifications() = performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)

    /**
     * Finds a button by its description (e.g. WhatsApp's "Send") in the current
     * app and taps it. Used after you already confirmed sending.
     */
    fun tapByDescription(descriptions: List<String>, packagePrefix: String): Boolean {
        val root = rootInActiveWindow ?: return false
        if (!root.packageName.toString().startsWith(packagePrefix)) return false
        fun search(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            val d = n.contentDescription?.toString().orEmpty()
            if (descriptions.any { it.equals(d, ignoreCase = true) } && n.isVisibleToUser) return n
            for (i in 0 until n.childCount) search(n.getChild(i) ?: continue)?.let { return it }
            return null
        }
        var target = search(root) ?: return false
        while (!target.isClickable) target = target.parent ?: return false
        return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /** Performs a finger gesture from (x1,y1) to (x2,y2). Waits until done. */
    private suspend fun gesture(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean =
        suspendCancellableCoroutine { cont ->
            val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
            val g = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
                .build()
            val ok = dispatchGesture(g, object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(true) }
                override fun onCancelled(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(false) }
            }, null)
            if (!ok && cont.isActive) cont.resume(false)
        }
}
