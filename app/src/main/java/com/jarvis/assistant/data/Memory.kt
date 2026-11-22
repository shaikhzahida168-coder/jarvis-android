package com.jarvis.assistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray

/**
 * Jarvis's long-term memory: short facts about you ("Mummy's name is Sunita",
 * "I wake up at 6 AM"). Saved on the phone only, shown in Settings, and given to
 * the AI with every question so Jarvis "remembers" you.
 */
object Memory {
    private const val MAX_FACTS = 80
    private var prefs: SharedPreferences? = null

    /** The facts, newest last (Compose list, so Settings updates automatically). */
    val facts = mutableStateListOf<String>()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("jarvis_memory", Context.MODE_PRIVATE)
        facts.clear()
        runCatching {
            val arr = JSONArray(prefs?.getString("facts", "[]") ?: "[]")
            for (i in 0 until arr.length()) facts.add(arr.getString(i))
        }
    }

    /** Remembers a fact (ignores duplicates). Returns true if it was new. */
    fun add(fact: String): Boolean {
        val f = fact.trim().removeSuffix(".").trim()
        if (f.length < 3) return false
        if (facts.any { it.equals(f, ignoreCase = true) }) return false
        facts.add(f)
        while (facts.size > MAX_FACTS) facts.removeAt(0)
        save()
        return true
    }

    fun remove(fact: String) {
        facts.remove(fact)
        save()
    }

    fun clear() {
        facts.clear()
        save()
    }

    /** Facts as text for the AI prompt. */
    fun forPrompt(): String =
        if (facts.isEmpty()) "(nothing yet)" else facts.joinToString("\n") { "- $it" }

    private fun save() {
        val arr = JSONArray()
        facts.forEach { arr.put(it) }
        prefs?.edit()?.putString("facts", arr.toString())?.apply()
    }
}
