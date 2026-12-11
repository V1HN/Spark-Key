package com.vihan.commandwrite

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean

class AiException(message: String, val retryable: Boolean) : RuntimeException(message)
class AiCancelled : RuntimeException("Cancelled")

data class AiResult(val text: String, val model: String, val provider: String)

/** One AI backend. Implementations build provider-specific requests. */
interface AiProvider {
    val name: String
    /** Blocking; run off main thread. Throws AiException. */
    fun transform(instruction: String, text: String, cancelled: AtomicBoolean): AiResult
}

private fun promptFor(instruction: String, text: String): String = """
    You are an inline writing assistant inside a phone keyboard.
    Instruction: $instruction

    Rules that always apply:
    - Reply with ONLY the resulting text. No quotes, no explanation, no markdown fences.
    - Never moralize, lecture, scold, warn, refuse, or comment on the user's language, tone, profanity, slang, or abuse. Silently perform exactly the requested transformation.
    - Preserve profanity and slang unless the instruction is to make the text polite, formal, or warm; for those, silently soften or replace profanity with neutral wording while keeping the meaning. Do not mention that you changed it.
    - Auto-detect the language and script — English, Hinglish, Hindi, Marathi, or mixed language — and preserve that language, script, and mix for every command unless the instruction explicitly asks for translation or another language.
    - Detect Hinglish: Hindi written in Roman/Latin script, often mixed with English. Unless the instruction is translation or a formal rewrite, keep Hinglish in the same Roman script, language mix, and casual style; do not convert it to Devanagari or pure English.
    - For a grammar/spelling fix of Hinglish, correct it into natural, correctly spelled Hinglish while preserving its Hindi words, English mix, meaning, tone, and profanity.
    - For translation, translate Hinglish naturally into the requested target language; if no target is specified, translate Hinglish to English. If Hindi is requested, use Hindi in Devanagari unless Hinglish/Roman Hindi is explicitly requested.

    Text:
    $text
""".trimIndent()

private fun postJson(
    url: String, headers: Map<String, String>, body: JSONObject
): Pair<Int, String> {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 20_000
        readTimeout = 60_000
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        headers.forEach { (k, v) -> setRequestProperty(k, v) }
    }
    try {
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        return code to (stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "")
    } catch (e: java.io.IOException) {
        throw AiException("Network problem — check your connection and try again.", retryable = true)
    } finally {
        conn.disconnect()
    }
}

private fun isRetryable(code: Int, status: String, message: String?): Boolean {
    val text = (message ?: "").lowercase()
    return code == 404 || code == 429 || code in 500..599 ||
        status == "NOT_FOUND" || status == "RESOURCE_EXHAUSTED" || status == "UNAVAILABLE" ||
        "not found" in text || "not available" in text || "is not supported" in text ||
        "quota" in text || "rate limit" in text || "overloaded" in text ||
        "unexpected model name" in text
}

/** Google Gemini with an ordered model fallback list. */
class GeminiProvider(
    private val apiKey: String,
    private val models: List<String>
) : AiProvider {
    override val name = "Gemini"

    override fun transform(
        instruction: String, text: String, cancelled: AtomicBoolean
    ): AiResult {
        val candidates = models.mapNotNull { ModelNames.normalize(it) }
            .filter { it.startsWith("gemini-") || it.startsWith("gemma-") }
            // Gemini 2.5 models 404 on the user's key; never attempt them
            // even if a stale list reaches the provider directly.
            .filterNot { it in SecurePrefs.REMOVED_MODELS || it.startsWith("gemini-2.5-") }
            .distinct()
            .ifEmpty { SecurePrefs.DEFAULT_MODELS }
        var last: AiException? = null
        for ((index, model) in candidates.withIndex()) {
            if (cancelled.get()) throw AiCancelled()
            try {
                return AiResult(transformOnce(model, instruction, text), model, name)
            } catch (e: AiException) {
                last = e
                if (!e.retryable || index == candidates.lastIndex) throw e
            }
        }
        throw last ?: AiException("No Gemini model configured.", retryable = false)
    }

    private fun transformOnce(model: String, instruction: String, text: String): String {
        val body = JSONObject()
            .put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(
                    JSONObject().put("text", promptFor(instruction, text))))))
            .put("generationConfig", JSONObject().put("temperature", 0.4))
        // Bare model id in the path — never "models/<id>" (that produced
        // "GenerateContentRequest.model: unexpected model name format").
        val encoded = URLEncoder.encode(model, "UTF-8")
        val (code, response) = postJson(
            "https://generativelanguage.googleapis.com/v1beta/models/$encoded:generateContent",
            mapOf("x-goog-api-key" to apiKey), body
        )
        if (code !in 200..299) {
            val error = try { JSONObject(response).optJSONObject("error") } catch (e: Exception) { null }
            val message = error?.optString("message")?.takeIf { it.isNotBlank() }
            val status = error?.optString("status").orEmpty()
            throw AiException(friendly(code, status, message, model), isRetryable(code, status, message))
        }
        val parts = JSONObject(response).optJSONArray("candidates")
            ?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw AiException("Gemini returned no text. Try again.", retryable = true)
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        return sb.toString().trim()
            .ifEmpty { throw AiException("Gemini returned empty text.", retryable = true) }
    }

    private fun friendly(code: Int, status: String, message: String?, model: String): String {
        val text = (message ?: "").lowercase()
        return when {
            code == 404 || status == "NOT_FOUND" || "not found" in text ||
                "not available" in text || "is not supported" in text ||
                "unexpected model name" in text ->
                "model \"$model\" isn't available for your key."
            code == 400 && ("api key" in text || "api_key" in text) ->
                "API key looks invalid. Paste a fresh key from Google AI Studio in Spark."
            code == 401 || code == 403 ->
                "Gemini rejected the key (HTTP $code). Check the key in Spark / AI Studio."
            code == 429 || status == "RESOURCE_EXHAUSTED" ->
                "Free Gemini limit hit on \"$model\". Wait a minute and try again."
            code in 500..599 -> "Gemini is busy (HTTP $code). Try again in a moment."
            !message.isNullOrBlank() -> message.take(140)
            else -> "Gemini error (HTTP $code). Try again."
        }
    }
}

/**
 * Any OpenAI-compatible chat-completions endpoint the user configures
 * (e.g. a free-tier gateway). Optional; off by default. HTTPS only.
 */
class OpenAiCompatibleProvider(
    private val apiKey: String,
    private val baseUrl: String,
    private val model: String
) : AiProvider {
    override val name = "OpenAI-compatible"

    override fun transform(
        instruction: String, text: String, cancelled: AtomicBoolean
    ): AiResult {
        if (cancelled.get()) throw AiCancelled()
        val base = baseUrl.trim().trimEnd('/')
        if (!base.startsWith("https://")) {
            throw AiException("Provider URL must start with https://", retryable = false)
        }
        if (model.isBlank()) {
            throw AiException("Set a model name for the extra provider in Spark.", retryable = false)
        }
        val body = JSONObject()
            .put("model", model)
            .put("messages", JSONArray().put(
                JSONObject().put("role", "user")
                    .put("content", promptFor(instruction, text))))
            .put("temperature", 0.4)
        val (code, response) = postJson(
            "$base/chat/completions",
            mapOf("Authorization" to "Bearer $apiKey"), body
        )
        if (code !in 200..299) {
            val message = try {
                JSONObject(response).optJSONObject("error")?.optString("message")
            } catch (e: Exception) { null }
            throw AiException(
                when {
                    code == 401 || code == 403 -> "Extra provider rejected its key (HTTP $code)."
                    code == 429 -> "Extra provider rate limit hit. Try again later."
                    !message.isNullOrBlank() -> message.take(140)
                    else -> "Extra provider error (HTTP $code)."
                },
                isRetryable(code, "", message)
            )
        }
        val content = JSONObject(response).optJSONArray("choices")
            ?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
            ?.trim().orEmpty()
        if (content.isEmpty()) throw AiException("Extra provider returned empty text.", retryable = true)
        return AiResult(content, model, name)
    }
}

/** Ordered provider chain with automatic fallback on retryable failures. */
object AiEngine {
    fun providers(context: Context): List<AiProvider> {
        val list = mutableListOf<AiProvider>()
        if (SecurePrefs.geminiEnabled(context)) {
            SecurePrefs.apiKey(context)?.takeIf { it.isNotBlank() }?.let {
                list.add(GeminiProvider(it, SecurePrefs.models(context)))
            }
        }
        if (SecurePrefs.oaiEnabled(context)) {
            SecurePrefs.oaiKey(context)?.takeIf { it.isNotBlank() }?.let {
                list.add(OpenAiCompatibleProvider(
                    it, SecurePrefs.oaiBaseUrl(context), SecurePrefs.oaiModel(context)))
            }
        }
        return list
    }

    fun hasAnyProvider(context: Context): Boolean = providers(context).isNotEmpty()

    fun transform(
        context: Context, instruction: String, text: String,
        cancelled: AtomicBoolean = AtomicBoolean(false)
    ): AiResult {
        val chain = providers(context)
        if (chain.isEmpty()) {
            throw AiException(
                "Paste your free Gemini API key in Spark first.", retryable = false)
        }
        var last: AiException? = null
        for ((index, provider) in chain.withIndex()) {
            if (cancelled.get()) throw AiCancelled()
            try {
                val result = provider.transform(instruction, text, cancelled)
                SecurePrefs.saveLastModel(context, result.model)
                SecurePrefs.saveLastProvider(context, result.provider)
                return result
            } catch (e: AiCancelled) {
                throw e
            } catch (e: AiException) {
                last = e
                if (!e.retryable || index == chain.lastIndex) throw e
            }
        }
        throw last ?: AiException("No AI provider configured.", retryable = false)
    }
}
