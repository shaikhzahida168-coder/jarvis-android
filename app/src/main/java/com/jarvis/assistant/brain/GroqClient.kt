package com.jarvis.assistant.brain

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/** Thrown when the AI brain can't be reached or returns an error. */
class BrainException(
    message: String,
    /** HTTP status (429 = too many requests, 503 = busy...), 0 = network, -1 = no key. */
    val code: Int = -2,
    val timedOut: Boolean = false,
) : Exception(message) {
    /** Busy / rate-limited / timed out: worth trying a backup model. */
    val tryAnotherModel: Boolean get() = code in setOf(429, 498, 500, 502, 503, 504) || timedOut
}

/**
 * Talks to Groq (https://groq.com), which runs AI models extremely fast
 * (hundreds of words per second), so Jarvis can answer in well under a second.
 * It uses the standard "OpenAI-style" chat API.
 *
 * Blocking calls: always run on a background thread (Dispatchers.IO).
 */
object GroqClient {
    private const val TAG = "JarvisGroq"
    private const val URL_CHAT = "https://api.groq.com/openai/v1/chat/completions"

    /** One chat message: role = "system", "user" or "assistant". */
    fun message(role: String, content: String): JSONObject = JSONObject().put("role", role).put("content", content)

    // --------------------------------------------------------------- busy-model memory
    // If a model is overloaded we skip it for a few minutes, so the next command
    // goes straight to a backup instead of waiting again.
    private const val BUSY_MEMORY_MS = 5 * 60_000L
    private val busyUntil = ConcurrentHashMap<String, Long>()

    fun markBusy(model: String) { busyUntil[model] = System.currentTimeMillis() + BUSY_MEMORY_MS }
    fun markHealthy(model: String) { busyUntil.remove(model) }

    /** [models] in order, but recently-busy ones moved to the end. */
    fun orderByHealth(models: List<String>): List<String> {
        val now = System.currentTimeMillis()
        val clean = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val (resting, ok) = clean.partition { (busyUntil[it] ?: 0L) > now }
        return ok + resting
    }

    /**
     * Asks the AI and returns its text reply plus the model that answered.
     * Tries the models in order; a busy model is skipped after a short wait.
     * @param json true = ask for a JSON object reply
     */
    fun chat(
        apiKey: String,
        models: List<String>,
        messages: JSONArray,
        json: Boolean,
        maxTokens: Int = 400,
        temperature: Double = 0.3,
    ): Pair<String, String> {
        if (apiKey.isBlank()) throw BrainException("No Groq API key. Open Settings and paste your key (free at console.groq.com).", -1)
        val ordered = orderByHealth(models)
        var last: BrainException? = null
        for ((i, model) in ordered.withIndex()) {
            val timeout = if (i < ordered.size - 1) 6_000 else 15_000
            try {
                val text = try {
                    request(apiKey, body(model, messages, json, maxTokens, temperature), timeout)
                } catch (e: BrainException) {
                    // Some models don't support JSON mode / reasoning settings: retry plainly once.
                    if (e.code == 400 && (json || model.startsWith("openai/gpt-oss"))) {
                        request(apiKey, body(model, messages, json = false, maxTokens, temperature, plain = true), timeout)
                    } else throw e
                }
                markHealthy(model)
                return text to model
            } catch (e: BrainException) {
                last = e
                if (!e.tryAnotherModel) throw e
                markBusy(model)
                Log.w(TAG, "$model busy (${e.message}), trying next model")
            }
        }
        throw last ?: BrainException("No AI model available.")
    }

    /**
     * LIVE answer from the internet (weather, scores, news, prices...).
     * Uses Groq's built-in web search, then returns 1-2 short spoken sentences.
     * Takes ~2-3 s. Blocking: call on Dispatchers.IO.
     */
    fun liveAnswer(apiKey: String, question: String, hinglish: Boolean): String {
        if (apiKey.isBlank()) throw BrainException("No Groq API key.", -1)
        val style = if (hinglish) "natural Hinglish written in Roman script (never Devanagari)" else "English"
        val messages = JSONArray()
            .put(message("system", "You are Jarvis, a voice assistant. Search the web for the CURRENT answer, then reply in $style " +
                "in 1-2 short spoken sentences with the key facts (numbers, names). Call the user sir. No markdown, links, lists or citations."))
            .put(message("user", question))
        var last: BrainException? = null
        for (model in orderByHealth(listOf("openai/gpt-oss-120b", "openai/gpt-oss-20b"))) {
            try {
                val body = JSONObject()
                    .put("model", model)
                    .put("messages", messages)
                    .put("temperature", 0.3)
                    .put("max_tokens", 600)
                    .put("reasoning_effort", "low")
                    .put("tools", JSONArray().put(JSONObject().put("type", "browser_search")))
                return cleanSpoken(request(apiKey, body, 15_000))
            } catch (e: BrainException) {
                last = e
                if (!e.tryAnotherModel) throw e
                markBusy(model)
            }
        }
        throw last ?: BrainException("Live search unavailable.")
    }

    /** Removes citation marks like 【1†L22】, links and markdown so the text sounds natural. */
    fun cleanSpoken(text: String): String = text
        .replace(Regex("【[^】]*】"), "")
        .replace(Regex("\\[(\\d+|[^\\]]*†[^\\]]*)\\]"), "")
        .replace(Regex("https?://\\S+"), "")
        .replace(Regex("[*_#`>]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun body(
        model: String, messages: JSONArray, json: Boolean, maxTokens: Int, temperature: Double, plain: Boolean = false,
    ): JSONObject {
        val b = JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("temperature", temperature)
            .put("max_tokens", maxTokens)
        if (json) b.put("response_format", JSONObject().put("type", "json_object"))
        // gpt-oss models "think" first; "low" keeps that very short = faster replies.
        if (!plain && model.startsWith("openai/gpt-oss")) b.put("reasoning_effort", "low")
        return b
    }

    /** Sends one request; returns the assistant's text. */
    private fun request(apiKey: String, body: JSONObject, readTimeoutMs: Int): String {
        val conn = URL(URL_CHAT).openConnection() as HttpURLConnection
        var stage = "connecting"
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 8_000
            conn.readTimeout = readTimeoutMs
            conn.doOutput = true
            conn.useCaches = false
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            // Groq's firewall rejects some generic client names; send our own.
            conn.setRequestProperty("User-Agent", "Jarvis-Android/2.0")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            stage = "waiting for the answer"
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
                val msg = runCatching { JSONObject(err).getJSONObject("error").getString("message") }.getOrDefault(err.take(200))
                throw BrainException(
                    when (code) {
                        401 -> "Groq key is wrong (401). Copy it again from console.groq.com/keys."
                        429 -> "Groq limit reached for now (429): $msg"
                        else -> "Groq error $code: $msg"
                    },
                    code,
                )
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val content = JSONObject(text).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content").trim()
            if (content.isEmpty()) throw BrainException("The AI sent an empty answer.", 503)
            return content
        } catch (e: BrainException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw BrainException("Timeout while $stage", 0, timedOut = stage.startsWith("waiting"))
        } catch (e: UnknownHostException) {
            throw BrainException("No internet", 0)
        } catch (e: Exception) {
            throw BrainException("Network problem while $stage: ${e.message ?: e.javaClass.simpleName}", 0)
        } finally {
            conn.disconnect()
        }
    }

    /** "Test connection": returns (milliseconds, model). */
    fun ping(apiKey: String, models: List<String>): Pair<Long, String> {
        val start = System.currentTimeMillis()
        val msgs = JSONArray().put(message("user", "Reply with just: OK"))
        val (_, model) = chat(apiKey, models, msgs, json = false, maxTokens = 20)
        return (System.currentTimeMillis() - start) to model
    }

    /** Finds the {...} JSON object inside a reply (tolerates ```json fences or extra text). */
    fun extractJson(text: String): JSONObject? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(text.substring(start, end + 1)) }.getOrNull()
    }
}
