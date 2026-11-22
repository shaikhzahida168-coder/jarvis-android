package com.jarvis.assistant.accessibility

import org.json.JSONArray
import org.json.JSONObject

/**
 * One visible thing on the screen (button, text, text box...), in a compact form
 * that we send to the AI. Short keys keep the request small and fast.
 */
data class ScreenNode(
    val id: Int,
    val text: String,
    val desc: String,
    val viewId: String,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val password: Boolean,
    val left: Int, val top: Int, val right: Int, val bottom: Int,
) {
    fun toJson(): JSONObject {
        val o = JSONObject().put("id", id)
        if (text.isNotEmpty()) o.put("t", text)
        if (desc.isNotEmpty()) o.put("d", desc)
        if (viewId.isNotEmpty()) o.put("r", viewId)
        if (clickable) o.put("c", 1)
        if (editable) o.put("e", 1)
        if (scrollable) o.put("s", 1)
        if (password) o.put("pw", 1)
        o.put("b", JSONArray().put(left).put(top).put(right).put(bottom))
        return o
    }

    /** All the words a person would see/hear for this node. */
    val label: String get() = listOf(text, desc, viewId.substringAfter(":id/", "")).filter { it.isNotEmpty() }.joinToString(" ")
}

/** Everything Jarvis can see on the screen right now. */
data class ScreenSnapshot(val packageName: String, val nodes: List<ScreenNode>) {
    fun toJson(): JSONObject = JSONObject()
        .put("app", packageName)
        .put("nodes", JSONArray().apply { nodes.forEach { put(it.toJson()) } })

    /** All visible text joined (used for safety checks like "is this a payment screen?"). */
    val allText: String get() = nodes.joinToString(" ") { it.label }
}
