package com.jarvis.assistant.brain

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Thrown when Gemini can't be reached or returns an error. */
class GeminiException(message: String) : Exception(message)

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

    /**
     * Calls models/{model}:generateContent with [body] and returns the JSON reply.
     */
    fun generate(apiKey: String, model: String, body: JSONObject, readTimeoutMs: Int = 30_000): JSONObject {
        val conn = open(apiKey, model, ":generateContent", body, readTimeoutMs)
        val text = try {
            conn.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            throw GeminiException("Network problem: ${e.message ?: e.javaClass.simpleName}")
        }
        return JSONObject(text)
    }

    /**
     * Calls models/{model}:streamGenerateContent. Gemini sends the answer in
     * pieces ("server-sent events"); [onChunk] gets each piece as soon as it
     * arrives. Return false from [onChunk] to stop early (e.g. you pressed stop).
     */
    fun stream(
        apiKey: String,
        model: String,
        body: JSONObject,
        readTimeoutMs: Int = 30_000,
        onChunk: (JSONObject) -> Boolean,
    ) {
        val conn = open(apiKey, model, ":streamGenerateContent?alt=sse", body, readTimeoutMs)
        try {
            conn.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    // Each event is a line like:  data: {...json...}
                    if (!line.startsWith("data:")) continue
                    val json = line.removePrefix("data:").trim()
                    if (json.isEmpty()) continue
                    if (!onChunk(JSONObject(json))) break
                }
            }
        } catch (e: GeminiException) {
            throw e
        } catch (e: Exception) {
            throw GeminiException("Network problem: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /**
     * Opens the connection, sends [body] and checks the HTTP status.
     * We do NOT call disconnect(): Android then keeps the connection open
     * and re-uses it for the next request, which saves ~0.5 s each time.
     */
    private fun open(apiKey: String, model: String, method: String, body: JSONObject, readTimeoutMs: Int): HttpURLConnection {
        if (apiKey.isBlank()) {
            throw GeminiException("No Gemini API key. Open Settings and paste your key.")
        }
        try {
            val conn = URL(BASE_URL + model.trim() + method).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = readTimeoutMs
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            // The key goes in a header, never in the URL.
            conn.setRequestProperty("x-goog-api-key", apiKey.trim())
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val text = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                // Gemini errors look like {"error":{"message":"..."}}
                val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
                    .getOrDefault(text.take(200))
                throw GeminiException("Gemini error $code: $msg")
            }
            return conn
        } catch (e: GeminiException) {
            throw e
        } catch (e: Exception) {
            throw GeminiException("Network problem: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /**
     * Opens a connection to Gemini's server early (while you're still talking),
     * so the real request later doesn't wait for the secure handshake.
     * Blocking: call on a background thread. Errors are ignored.
     */
    fun warmUp() {
        runCatching {
            val conn = URL("https://generativelanguage.googleapis.com/").openConnection() as HttpURLConnection
            conn.connectTimeout = 5_000
            conn.readTimeout = 5_000
            conn.responseCode
            (if (conn.responseCode < 400) conn.inputStream else conn.errorStream)?.use { it.readBytes() }
        }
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
