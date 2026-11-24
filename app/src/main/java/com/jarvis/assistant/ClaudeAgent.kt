package com.jarvis.assistant

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.errors.RateLimitException
import com.anthropic.models.messages.CacheControlEphemeral
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.ToolResultBlockParam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs one spoken command: sends it to Claude with the phone tools, executes every tool call
 * Claude makes, and loops until Claude gives a final answer. Returns the text to speak back.
 */
class ClaudeAgent(
    apiKey: String,
    private val model: String,
    private val tools: PhoneTools,
    private val onProgress: (String) -> Unit = {},
) {
    private val client: AnthropicClient = AnthropicOkHttpClient.builder().apiKey(apiKey).build()
    private val apiTools = tools.all.map { it.toApiTool() }

    suspend fun run(command: String, context: String): String = withContext(Dispatchers.IO) {
        val builder = MessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            .system(SYSTEM_PROMPT)
            // Same tools + system prompt on every step: cache them so each step is faster and cheaper.
            .cacheControl(CacheControlEphemeral.builder().build())
            // Low effort keeps voice replies quick; raise to MEDIUM/HIGH for harder multi-app tasks.
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
            // If a safety classifier declines, let the API retry on a fallback model automatically.
            .putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")
            .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
            .addUserMessage("$context\n\nUser command: $command")
        apiTools.forEach { builder.addTool(it) }

        repeat(MAX_STEPS) { step ->
            val response = try {
                client.messages().create(builder.build())
            } catch (e: UnauthorizedException) {
                return@withContext "Your Claude API key was rejected. Please check it in the Jarvis app."
            } catch (e: RateLimitException) {
                return@withContext "Claude is rate limiting requests right now. Try again in a moment."
            } catch (e: AnthropicServiceException) {
                return@withContext "Claude returned an error: ${e.message?.take(120)}"
            } catch (e: Exception) {
                return@withContext "I couldn't reach Claude. Check your internet connection."
            }

            // Keep the whole assistant turn (including thinking blocks) in the history.
            builder.addMessage(response)

            val stop = response.stopReason().orElse(null)
            if (stop == StopReason.REFUSAL) {
                return@withContext "Sorry, I can't help with that one."
            }

            val toolUses = response.content().mapNotNull { it.toolUse().orElse(null) }
            if (toolUses.isEmpty() || stop != StopReason.TOOL_USE) {
                val text = response.content().mapNotNull { it.text().orElse(null)?.text() }
                    .joinToString(" ").trim()
                return@withContext text.ifEmpty { "Done." }
            }

            val results = toolUses.map { use ->
                @Suppress("UNCHECKED_CAST")
                val args = (runCatching { use._input().convert(Map::class.java) }.getOrNull()
                    as? Map<String, Any?>) ?: emptyMap()
                onProgress("${step + 1}. ${use.name()} ${if (args.isEmpty()) "" else args.toString().take(80)}")
                val (out, isError) = try {
                    tools.execute(use.name(), args) to false
                } catch (e: Exception) {
                    "Error: ${e.message}" to true
                }
                ContentBlockParam.ofToolResult(
                    ToolResultBlockParam.builder()
                        .toolUseId(use.id())
                        .content(out.take(MAX_TOOL_OUTPUT))
                        .isError(isError)
                        .build()
                )
            }
            // All results for one assistant turn go back in a single user message.
            builder.addUserMessageOfContentBlockParams(results)
        }
        "I stopped after $MAX_STEPS steps without finishing. Tell me what to do next."
    }

    companion object {
        private const val MAX_STEPS = 40
        private const val MAX_TOOL_OUTPUT = 30_000

        private val SYSTEM_PROMPT = """
            You are Jarvis, a hands-free voice assistant running on the user's Android phone. The user
            speaks a command; you carry it out by operating the phone with your tools, then reply.

            How to work:
            - Prefer direct tools (open_app, call, send_sms, set_alarm, flashlight, volume, media_control,
              open_url, web_search) over tapping through screens when they fit the request.
            - Otherwise operate apps like a person: get_screen, tap / type_text / scroll, then get_screen
              again to check the result. Element numbers change after every screen change.
            - If something isn't visible, scroll or search in the app before giving up. If a popup or
              permission dialog appears, deal with it sensibly.
            - Before anything hard to undo or that speaks for the user to others (sending a message whose
              text the user didn't dictate, posting, buying or paying, deleting, changing security
              settings), use ask_user to confirm. Never enter passwords, PINs or payment details.
            - If the command is ambiguous, use ask_user once with a short question.

            Your final reply is read aloud by text-to-speech: one or two short, plain sentences, no
            markdown, lists, emoji or URLs. For questions you can answer from knowledge (facts, math,
            advice), just answer without touching the phone.
        """.trimIndent()
    }
}
