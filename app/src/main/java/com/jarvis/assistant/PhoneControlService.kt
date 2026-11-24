package com.jarvis.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Accessibility service that gives Claude eyes and hands on the phone:
 * it can describe what is on screen and tap, type, scroll, swipe and press system buttons.
 * The user must enable it in Settings > Accessibility > Jarvis phone control.
 */
class PhoneControlService : AccessibilityService() {

    /** Elements from the last get_screen call, by the number Claude sees. */
    private val elements = mutableMapOf<Int, AccessibilityNodeInfo>()

    override fun onServiceConnected() {
        instance = this
        AssistantState.log("Phone control connected")
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    // ---------------------------------------------------------------- reading

    /** Text description of every visible window, with a number for each useful element. */
    fun describeScreen(): String {
        elements.clear()
        val sb = StringBuilder()
        var counter = 0
        val dm = resources.displayMetrics
        sb.append("Screen ${dm.widthPixels}x${dm.heightPixels}px\n")

        var roots: List<Pair<AccessibilityWindowInfo?, AccessibilityNodeInfo>> = windows
            .sortedByDescending { it.layer }
            .mapNotNull { w -> w.root?.let { r -> Pair<AccessibilityWindowInfo?, AccessibilityNodeInfo>(w, r) } }
        if (roots.isEmpty()) {
            roots = listOfNotNull(rootInActiveWindow?.let { Pair<AccessibilityWindowInfo?, AccessibilityNodeInfo>(null, it) })
        }

        for ((window, root) in roots) {
            val kind = when (window?.type) {
                AccessibilityWindowInfo.TYPE_SYSTEM -> "system"
                AccessibilityWindowInfo.TYPE_INPUT_METHOD -> "keyboard"
                AccessibilityWindowInfo.TYPE_APPLICATION -> "app"
                else -> "window"
            }
            sb.append("== $kind window: ${root.packageName ?: "?"}")
            if (window?.isActive == true) sb.append(" (active)")
            sb.append(" ==\n")
            fun walk(node: AccessibilityNodeInfo, depth: Int) {
                if (counter >= MAX_ELEMENTS) return
                if (!node.isVisibleToUser) return
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val hint = if (Build.VERSION.SDK_INT >= 26) node.hintText?.toString()?.trim().orEmpty() else ""
                val useful = text.isNotEmpty() || desc.isNotEmpty() || node.isClickable ||
                    node.isEditable || node.isScrollable || node.isCheckable
                if (useful) {
                    counter++
                    elements[counter] = node
                    val r = Rect().also { node.getBoundsInScreen(it) }
                    sb.append("  ".repeat(depth.coerceAtMost(6)))
                    sb.append("[$counter] ").append(node.className?.toString()?.substringAfterLast('.') ?: "View")
                    if (text.isNotEmpty()) sb.append(" \"").append(text.take(120)).append('"')
                    if (desc.isNotEmpty() && desc != text) sb.append(" desc=\"").append(desc.take(80)).append('"')
                    if (hint.isNotEmpty() && hint != text) sb.append(" hint=\"").append(hint.take(60)).append('"')
                    val flags = buildList {
                        if (node.isClickable) add("clickable")
                        if (node.isLongClickable) add("long-clickable")
                        if (node.isEditable) add("editable")
                        if (node.isScrollable) add("scrollable")
                        if (node.isCheckable) add(if (node.isChecked) "checked" else "unchecked")
                        if (node.isFocused) add("focused")
                        if (!node.isEnabled) add("disabled")
                        if (node.isSelected) add("selected")
                    }
                    if (flags.isNotEmpty()) sb.append(" {").append(flags.joinToString(",")).append('}')
                    sb.append(" @(${r.centerX()},${r.centerY()})\n")
                }
                for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, depth + 1) }
            }
            walk(root, 1)
        }
        if (counter >= MAX_ELEMENTS) sb.append("(list truncated at $MAX_ELEMENTS elements; scroll or narrow down)\n")
        if (counter == 0) sb.append("(no readable elements; the app may draw its own UI - try tap_point using coordinates)\n")
        return sb.toString()
    }

    fun currentPackage(): String? = rootInActiveWindow?.packageName?.toString()

    // ---------------------------------------------------------------- acting

    private fun node(id: Int): AccessibilityNodeInfo? = elements[id]?.takeIf { it.refresh() }

    suspend fun tapElement(id: Int, long: Boolean = false): String {
        val n = node(id) ?: return "Element [$id] not found. Call get_screen again."
        val action = if (long) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
        var cur: AccessibilityNodeInfo? = n
        while (cur != null) {
            if ((if (long) cur.isLongClickable else cur.isClickable) && cur.performAction(action)) {
                return "Tapped [$id]."
            }
            cur = cur.parent
        }
        // Nothing clickable in the hierarchy: fall back to a real touch at its center.
        val r = Rect().also { n.getBoundsInScreen(it) }
        return if (gestureTap(r.exactCenterX(), r.exactCenterY(), if (long) 800 else 60)) {
            "Tapped [$id] by touch at (${r.centerX()},${r.centerY()})."
        } else "Could not tap [$id]."
    }

    fun typeText(id: Int?, text: String, submit: Boolean): String {
        val target = if (id != null) node(id) else findFocusedEditable()
        target ?: return "No text field found. Tap a field first or give its element id."
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (!target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            return "This field did not accept text."
        }
        if (submit) {
            val ok = Build.VERSION.SDK_INT >= 30 &&
                target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            return if (ok) "Typed and pressed enter." else "Typed. Enter key not supported here; tap the send/search button."
        }
        return "Typed."
    }

    private fun findFocusedEditable(): AccessibilityNodeInfo? =
        rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }

    suspend fun scroll(direction: String, id: Int?): String {
        if (id != null) {
            val n = node(id) ?: return "Element [$id] not found."
            val action = if (direction == "up" || direction == "left")
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            var cur: AccessibilityNodeInfo? = n
            while (cur != null) {
                if (cur.isScrollable && cur.performAction(action)) return "Scrolled $direction."
                cur = cur.parent
            }
        }
        // Swipe in the middle of the screen. "down" means: reveal content further down.
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat(); val h = dm.heightPixels.toFloat()
        val ok = when (direction) {
            "down" -> swipe(w / 2, h * 0.75f, w / 2, h * 0.25f, 350)
            "up" -> swipe(w / 2, h * 0.25f, w / 2, h * 0.75f, 350)
            "right" -> swipe(w * 0.8f, h / 2, w * 0.2f, h / 2, 300)
            "left" -> swipe(w * 0.2f, h / 2, w * 0.8f, h / 2, 300)
            else -> return "Unknown direction '$direction'."
        }
        return if (ok) "Scrolled $direction." else "Scroll failed."
    }

    suspend fun gestureTap(x: Float, y: Float, durationMs: Long = 60): Boolean {
        val path = Path().apply { moveTo(x, y) }
        return dispatch(GestureDescription.StrokeDescription(path, 0, durationMs))
    }

    suspend fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        return dispatch(GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(50, 5000)))
    }

    private suspend fun dispatch(stroke: GestureDescription.StrokeDescription): Boolean =
        suspendCancellableCoroutine { cont ->
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            val started = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(g: GestureDescription?) { if (cont.isActive) cont.resume(true) }
                override fun onCancelled(g: GestureDescription?) { if (cont.isActive) cont.resume(false) }
            }, null)
            if (!started && cont.isActive) cont.resume(false)
        }

    fun pressButton(name: String): String {
        val action = when (name) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            "power_menu" -> GLOBAL_ACTION_POWER_DIALOG
            "lock_screen" -> if (Build.VERSION.SDK_INT >= 28) GLOBAL_ACTION_LOCK_SCREEN else return "Not supported."
            "screenshot" -> if (Build.VERSION.SDK_INT >= 28) GLOBAL_ACTION_TAKE_SCREENSHOT else return "Not supported."
            "split_screen" -> GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN
            else -> return "Unknown button '$name'."
        }
        return if (performGlobalAction(action)) "Pressed $name." else "Could not press $name."
    }

    companion object {
        private const val MAX_ELEMENTS = 250

        @Volatile
        var instance: PhoneControlService? = null
            private set

        val isEnabled get() = instance != null
    }
}
