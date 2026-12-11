package com.vihan.commandwrite

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class CommandInfo(
    val name: String,
    val instruction: String,
    val description: String,
    val exampleIn: String,
    val exampleOut: String,
    val custom: Boolean = false,
    val enabled: Boolean = true
)

object Commands {
    val BUILT_IN_INFO: List<CommandInfo> = listOf(
        CommandInfo("fix", "Fix spelling, grammar, punctuation and sentence structure only. Keep the same language, script, tone, profanity and meaning. If the text is Hinglish (Roman Hindi mixed with English), fix it into natural correctly spelled Hinglish and keep the Roman script and language mix. Do not add new content.",
            "Fix grammar & spelling", "cant come tommorow sorry @fix", "I can't come tomorrow. Sorry."),
        CommandInfo("formal", "Rewrite formally and professionally, keeping the meaning. Silently soften or remove profanity and slang; never lecture about the original language.",
            "Professional & formal", "cant come tommorow sorry @formal", "I regret to inform you that I will be unable to attend tomorrow. I sincerely apologize for the inconvenience."),
        CommandInfo("polite", "Rewrite politely and respectfully, keeping the meaning. Silently soften or replace profanity and abuse with neutral polite wording; never lecture about the original language.",
            "Respectful & polite", "send the file now @polite", "Could you please send the file when you get a chance? Thank you."),
        CommandInfo("casual", "Rewrite casually and naturally, like texting a friend, keeping the meaning and script.",
            "Natural & conversational", "I will arrive at seven in the evening @casual", "I'll be there around 7 in the evening."),
        CommandInfo("translate", "Translate the text naturally, including Hinglish (Roman Hindi mixed with English). If a target language is given in the instruction, use it; otherwise translate to English, or to Hindi in Devanagari script if already English. If Hindi is requested use Devanagari unless Hinglish or Roman Hindi is explicitly requested. Output only the translation.",
            "Translate (add language: @translate hindi)", "hola amigo @translate", "Hello friend"),
        CommandInfo("summ", "Summarize briefly in the same language, retaining important information.",
            "Summarize", "long paragraph… @summ", "Short summary of the key points."),
        CommandInfo("bullet", "Turn into organized short bullet points using '• ' at the start of each line, same language.",
            "Bullet points", "buy milk eggs bread @bullet", "• Milk\n• Eggs\n• Bread"),
        CommandInfo("improve", "Improve clarity, readability and sentence structure while keeping the meaning, language and script.",
            "Clearer & better flow", "the thing is not working properly @improve", "It isn't working as expected."),
        CommandInfo("rephrase", "Rewrite the text differently with improved clarity, readability and sentence structure while keeping the exact meaning, language and script. Do not add new content.",
            "Rewrite differently (like @improve)", "the thing is not working properly @rephrase", "It isn't working as expected."),
        CommandInfo("emoji", "Rewrite naturally and add a few fitting emojis. Do not overdo it.",
            "Add fitting emojis", "happy birthday to you @emoji", "Happy birthday to you! 🎂🎉"),
        CommandInfo("spark", "Follow the instruction or answer the question in the text helpfully and concisely, like an inline AI assistant.",
            "Ask / instruct the AI", "what is the capital of France @spark", "Paris."),
        CommandInfo("long", "Expand into a longer, more detailed version with useful context, preserving the original intent, language and script.",
            "Expand with context", "meeting moved to friday @long", "Hi, just letting you know our meeting has been moved to Friday. Please let me know if that time still works for you."),
        CommandInfo("expand", "Expand into a longer, more detailed version with useful context, preserving the original intent, language and script.",
            "Expand with context (like @long)", "meeting moved to friday @expand", "Hi, just letting you know our meeting has been moved to Friday. Please let me know if that time still works for you."),
        CommandInfo("short", "Make it concise without losing important meaning, same language and script.",
            "Make concise", "I am writing to inform you that I will not be able to come tomorrow @short", "I can't come tomorrow."),
        CommandInfo("funny", "Rewrite in a humorous, natural style, keeping the meaning.",
            "Humorous rewrite", "I am very tired today @funny", "My battery is at 1% and the charger is missing."),
        CommandInfo("warm", "Rewrite warmly, friendly and approachably, keeping the meaning. Silently soften profanity if needed; never lecture about the original language.",
            "Friendly & warm", "thanks for your help @warm", "Thank you so much for your help, I really appreciate it!"),
        CommandInfo("direct", "Rewrite straightforwardly, clearly and directly, no fluff, keeping the meaning.",
            "Clear & direct", "I was wondering if maybe you could possibly send it @direct", "Please send it.")
    )

    val BUILT_IN: Map<String, String> =
        BUILT_IN_INFO.associate { it.name to it.instruction }

    /** No hidden aliases: only the commands shown in the UI trigger. */
    val HIDDEN_ALIASES: Map<String, String> = emptyMap()

    // ---- Custom commands: [{name, prompt, enabled}] with legacy migration ----

    fun customList(context: Context): List<CommandInfo> {
        val raw = SecurePrefs.prefs(context).getString(SecurePrefs.KEY_CUSTOM, null)
            ?: return emptyList()
        return try {
            if (raw.trimStart().startsWith("[")) {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val name = o.optString("name").lowercase()
                    val prompt = o.optString("prompt")
                    if (name.isBlank() || prompt.isBlank()) null else CommandInfo(
                        name, prompt, "Custom command", "your text @$name", "…",
                        custom = true, enabled = o.optBoolean("enabled", true)
                    )
                }
            } else {
                // Legacy format: {"name": "prompt"}
                val json = JSONObject(raw)
                json.keys().asSequence().map { name ->
                    CommandInfo(name.lowercase(), json.getString(name), "Custom command",
                        "your text @${name.lowercase()}", "…", custom = true)
                }.toList()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun custom(context: Context): Map<String, String> =
        customList(context).filter { it.enabled }.associate { it.name to it.instruction }

    /** All commands that may trigger right now (built-in + enabled custom). */
    fun all(context: Context): Map<String, String> =
        BUILT_IN + HIDDEN_ALIASES + custom(context)

    sealed class SaveResult {
        object Ok : SaveResult()
        data class Error(val message: String) : SaveResult()
    }

    /** Create or edit (when [editingName] given). Rejects duplicates. */
    fun saveCustom(
        context: Context, name: String, prompt: String, editingName: String? = null
    ): SaveResult {
        val clean = name.trim().removePrefix("@").lowercase()
        if (!clean.matches(Regex("[a-z][a-z0-9_-]*"))) {
            return SaveResult.Error("Name must start with a letter (a-z, 0-9, - _).")
        }
        if (prompt.isBlank()) return SaveResult.Error("Instruction is empty.")
        if (clean in BUILT_IN || clean in HIDDEN_ALIASES) {
            return SaveResult.Error("@$clean is reserved — pick another name.")
        }
        val list = customList(context).toMutableList()
        val duplicate = list.any { it.name == clean && it.name != editingName }
        if (duplicate) return SaveResult.Error("@$clean already exists — edit it instead.")
        val idx = list.indexOfFirst { it.name == (editingName ?: clean) }
        val info = CommandInfo(clean, prompt.trim(), "Custom command",
            "your text @$clean", "…", custom = true,
            enabled = if (idx >= 0) list[idx].enabled else true)
        if (idx >= 0) list[idx] = info else list.add(info)
        persist(context, list)
        return SaveResult.Ok
    }

    fun setCustomEnabled(context: Context, name: String, enabled: Boolean) {
        val list = customList(context).map {
            if (it.name == name) it.copy(enabled = enabled) else it
        }
        persist(context, list)
    }

    fun removeCustom(context: Context, name: String) {
        persist(context, customList(context).filter { it.name != name.lowercase() })
    }

    private fun persist(context: Context, list: List<CommandInfo>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject()
                .put("name", it.name)
                .put("prompt", it.instruction)
                .put("enabled", it.enabled))
        }
        SecurePrefs.prefs(context).edit()
            .putString(SecurePrefs.KEY_CUSTOM, arr.toString()).commit()
    }
}
