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
        if (apiKey.isBlank()) {
            throw GeminiException("No Gemini API key. Open Settings and paste your key.")
        }
        val conn = URL(BASE_URL + model.trim() + ":generateContent").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = readTimeoutMs
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            // The key goes in a header, never in the URL.
            conn.setRequestProperty("x-goog-api-key", apiKey.trim())
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""

            if (code !in 200..299) {
                // Gemini errors look like {"error":{"message":"..."}}
                val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
                    .getOrDefault(text.take(200))
                throw GeminiException("Gemini error $code: $msg")
            }
            return JSONObject(text)
        } catch (e: GeminiException) {
            throw e
        } catch (e: Exception) {
            throw GeminiException("Network problem: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            conn.disconnect()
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
