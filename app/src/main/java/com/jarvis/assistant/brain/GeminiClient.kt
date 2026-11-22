package com.jarvis.assistant.brain

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Thrown when Gemini can't be reached or returns an error. */
class GeminiException(
    message: String,
    /** HTTP status (503 = busy...), 0 = network problem, -1 = no API key, -2 = bad answer. */
    val code: Int = -2,
    /** True when the server took too long to answer (often means it's overloaded). */
    val timedOut: Boolean = false,
) : Exception(message) {
    /** Busy/overloaded/rate-limited/timed out: worth trying a backup model. */
    val tryAnotherModel: Boolean get() = code in setOf(429, 500, 502, 503, 504) || timedOut
}

/**
 * A tiny client for the Gemini REST API.
 * Uses only built-in Android classes (HttpURLConnection + org.json),
 * so there are no extra libraries to learn.
 *
 * IMPORTANT: these calls block, so always call them from a background
 * thread (e.g. withContext(Dispatchers.IO) { ... }).
 */
object GeminiClient {

    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/"

    /** A network failure (timeout, no internet...), as opposed to an error reply from Gemini. */
    private class NetworkFailure(message: String, val timedOut: Boolean = false) : Exception(message)

    /**
     * Calls models/{model}:generateContent with [body] and returns the JSON reply.
     * If the network fails, it automatically tries ONE more time on a fresh connection.
     */
    fun generate(apiKey: String, model: String, body: JSONObject, readTimeoutMs: Int = 25_000): JSONObject =
        withRetry { fresh ->
            val conn = open(apiKey, model, ":generateContent", body, readTimeoutMs, fresh)
            val text = try {
                conn.inputStream.bufferedReader().use { it.readText() }
            } catch (e: Exception) {
                throw NetworkFailure(describe(e, "reading the answer"), e is java.net.SocketTimeoutException)
            } finally {
                conn.disconnect()
            }
            JSONObject(text)
        }

    /**
     * Calls models/{model}:streamGenerateContent. Gemini sends the answer in
     * pieces ("server-sent events"); [onChunk] gets each piece as soon as it
     * arrives. Return false from [onChunk] to stop early (e.g. you pressed stop).
     * Retries once only if nothing has been received yet.
     */
    fun stream(
        apiKey: String,
        model: String,
        body: JSONObject,
        readTimeoutMs: Int = 30_000,
        onChunk: (JSONObject) -> Boolean,
    ) {
        var received = false
        withRetry(canRetry = { !received }) { fresh ->
            val conn = open(apiKey, model, ":streamGenerateContent?alt=sse", body, readTimeoutMs, fresh)
            try {
                conn.inputStream.bufferedReader().use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        // Each event is a line like:  data: {...json...}
                        if (!line.startsWith("data:")) continue
                        val json = line.removePrefix("data:").trim()
                        if (json.isEmpty()) continue
                        received = true
                        if (!onChunk(JSONObject(json))) break
                    }
                }
            } catch (e: Exception) {
                throw NetworkFailure(describe(e, "receiving audio"), e is java.net.SocketTimeoutException)
            } finally {
                conn.disconnect()
            }
        }
    }

    /** Runs [block]; on a network failure runs it once more with fresh = true. */
    private fun <T> withRetry(canRetry: () -> Boolean = { true }, block: (fresh: Boolean) -> T): T {
        return try {
            block(false)
        } catch (first: NetworkFailure) {
            // A timeout usually means the model is overloaded: don't wait again on the
            // same model, let the caller switch to a backup model instead.
            if (!canRetry() || first.timedOut) throw GeminiException(first.message ?: "Network problem", 0, first.timedOut)
            try {
                block(true)
            } catch (second: NetworkFailure) {
                throw GeminiException("${second.message} (tried twice)", 0, second.timedOut)
            }
        }
    }

    /**
     * Opens a NEW connection, sends [body] and checks the HTTP status.
     * We always use a fresh connection and close it afterwards: re-using old
     * connections caused timeouts on Indian mobile networks, which silently
     * drop idle connections. [fresh] is the retry attempt (also asks the server
     * to close the connection afterwards).
     */
    private fun open(
        apiKey: String, model: String, method: String, body: JSONObject, readTimeoutMs: Int, fresh: Boolean,
    ): HttpURLConnection {
        if (apiKey.isBlank()) {
            throw GeminiException("No Gemini API key. Open Settings and paste your key.", -1)
        }
        val conn = URL(BASE_URL + model.trim() + method).openConnection() as HttpURLConnection
        var stage = "connecting to Gemini"
        val code = try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 12_000
            conn.useCaches = false
            conn.readTimeout = readTimeoutMs
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            // The key goes in a header, never in the URL.
            conn.setRequestProperty("x-goog-api-key", apiKey.trim())
            if (fresh) conn.setRequestProperty("Connection", "close")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            stage = "waiting for Gemini's answer"
            conn.responseCode
        } catch (e: Exception) {
            conn.disconnect() // throw away this (possibly broken) connection
            throw NetworkFailure(describe(e, stage), e is java.net.SocketTimeoutException && stage.startsWith("waiting"))
        }
        if (code !in 200..299) {
            val text = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull() ?: ""
            conn.disconnect()
            // Gemini errors look like {"error":{"message":"..."}}
            val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
                .getOrDefault(text.take(200))
            throw GeminiException("Gemini error $code: $msg", code)
        }
        return conn
    }

    /** Human-friendly network error, e.g. "Timeout while waiting for Gemini's answer". */
    private fun describe(e: Exception, stage: String): String = when (e) {
        is java.net.SocketTimeoutException -> "Timeout while $stage"
        is java.net.UnknownHostException -> "No internet (can't find Gemini server)"
        is javax.net.ssl.SSLException -> "Secure connection failed while $stage"
        else -> "Network problem while $stage: ${e.message ?: e.javaClass.simpleName}"
    }

    // ---------------- busy-model memory ----------------
    // When a model is overloaded we remember it for a while and skip it, so the
    // NEXT command goes straight to a model that works (fast) instead of waiting again.
    private const val BUSY_MEMORY_MS = 10 * 60_000L
    private val busyUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun markBusy(model: String) { busyUntil[model] = System.currentTimeMillis() + BUSY_MEMORY_MS }
    fun markHealthy(model: String) { busyUntil.remove(model) }

    /** [models] in order, but models that were busy recently go to the end. */
    fun orderByHealth(models: List<String>): List<String> {
        val now = System.currentTimeMillis()
        val clean = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val (resting, ok) = clean.partition { (busyUntil[it] ?: 0L) > now }
        return ok + resting
    }

    /** Short wait for models that have a backup after them; the last one gets longer. */
    fun timeoutFor(index: Int, count: Int) = if (index < count - 1) 8_000 else 25_000

    /**
     * Tries each model in [models] in order. If one is busy/overloaded (503, 429,
     * no answer within 8 s...), it moves on to the next and remembers that it was busy.
     * [body] builds the request for a model. Returns the reply and the model that answered.
     */
    fun generateWithFallback(
        apiKey: String,
        models: List<String>,
        body: (model: String) -> JSONObject,
    ): Pair<JSONObject, String> {
        var last: GeminiException? = null
        val ordered = orderByHealth(models)
        for ((i, m) in ordered.withIndex()) {
            try {
                val reply = generate(apiKey, m, body(m), timeoutFor(i, ordered.size))
                markHealthy(m)
                return reply to m
            } catch (e: GeminiException) {
                last = e
                if (!e.tryAnotherModel) throw e
                markBusy(m)
                android.util.Log.w("JarvisGemini", "$m busy (${e.message}), trying next model")
            }
        }
        throw last ?: GeminiException("No Gemini model available.")
    }

    /**
     * Quick check used by the "Test connection" button: sends a tiny question.
     * Returns (milliseconds, model that answered). Throws GeminiException on failure.
     */
    fun ping(apiKey: String, models: List<String>): Pair<Long, String> {
        val start = System.currentTimeMillis()
        val (reply, model) = generateWithFallback(apiKey, models) {
            JSONObject().put("contents", JSONArray().put(content("user", "Reply with just: OK")))
        }
        firstText(reply)
        return (System.currentTimeMillis() - start) to model
    }

    /** Builds a {"role":..., "parts":[{"text":...}]} message. */
    fun content(role: String, text: String): JSONObject =
        JSONObject()
            .put("role", role)
            .put("parts", JSONArray().put(JSONObject().put("text", text)))

    /** Joins all normal text parts of the first answer (skips "thought" parts). */
    fun firstText(response: JSONObject): String {
        val parts = firstParts(response)
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val p = parts.getJSONObject(i)
            if (p.optBoolean("thought", false)) continue
            sb.append(p.optString("text", ""))
        }
        if (sb.isBlank()) throw GeminiException("Gemini sent an empty answer.")
        return sb.toString()
    }

    /** The parts array of the first candidate, or a clear error. */
    fun firstParts(response: JSONObject): JSONArray {
        val candidates = response.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val reason = response.optJSONObject("promptFeedback")?.optString("blockReason")
            throw GeminiException("Gemini gave no answer" + (reason?.let { " ($it)" } ?: ""))
        }
        return candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts")
            ?: throw GeminiException("Gemini answer had no content.")
    }
}
