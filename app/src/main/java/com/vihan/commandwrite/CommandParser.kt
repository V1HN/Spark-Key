package com.vihan.commandwrite

/**
 * Pure, unit-testable trailing-command parser.
 *
 * Supports spaced ("sorry @fix") and joined ("sorry@fix"), optional
 * trailing punctuation ("sorry @fix."), case-insensitive names, and an
 * optional argument for @translate ("hola @translate hindi").
 *
 * Email/mention guard: a single-token body glued to the command
 * ("john@direct") is treated as an email/mention, not a command, because
 * it is structurally identical to an address. Joined commands therefore
 * need at least one space earlier in the text ("cant come sorry@fix").
 */
object CommandParser {

    data class Parsed(val body: String, val command: String, val argument: String?)

    // body, optional space, @name, optional argument words, optional punctuation
    private val regex = Regex(
        """(?s)^(.*?)([ \t]?)@([A-Za-z][A-Za-z0-9_-]*)((?:[ \t]+[A-Za-z][A-Za-z-]*)?)[.!?…]*[ \t]*$"""
    )

    fun parse(text: String, knownCommands: Set<String>): Parsed? {
        val match = regex.matchEntire(text) ?: return null
        val rawBody = match.groupValues[1]
        val spaced = match.groupValues[2].isNotEmpty()
        val command = match.groupValues[3].lowercase()
        val argument = match.groupValues[4].trim().lowercase().ifBlank { null }
        if (command !in knownCommands) return null
        // Only @translate takes an argument; other trailing words mean the
        // user is still writing, not issuing a command.
        if (argument != null && command != "translate") return null
        val body = rawBody.trim()
        if (body.isEmpty()) return null
        if (!spaced) {
            // Joined form: require a space somewhere in the body so an
            // email address / mention ("john@direct") never triggers.
            if (!body.any { it.isWhitespace() }) return null
            // Body ending in another @token looks like an address chain.
            if (body.substringAfterLast(' ').contains('@')) return null
            // "mail me at john@direct" — address context, not a command.
            // ("to" is excluded: "meeting moved to friday@expand" is a
            // joined command, not an address.)
            val words = body.lowercase().split(Regex("""\s+"""))
            if (words.size >= 2 && words[words.size - 2] in
                setOf("at", "email", "mail", "contact", "cc")
            ) return null
        }
        return Parsed(body, command, argument)
    }
}

/** Pure model-id normalization — fixes "unexpected model name format". */
object ModelNames {
    private val valid = Regex("""[a-z0-9][a-z0-9._-]*""")

    fun normalize(raw: String?): String? {
        var cleaned = raw?.trim()?.trim('"', '\'', '`')?.trim().orEmpty()
        var changed = true
        while (changed) {
            changed = false
            for (prefix in listOf("models/", "model/", "google/", "gemini/", "publishers/google/models/")) {
                if (cleaned.startsWith(prefix, ignoreCase = true)) {
                    cleaned = cleaned.substring(prefix.length).trim()
                    changed = true
                }
            }
        }
        cleaned = cleaned.substringBefore(':').trim().lowercase()
        // Repair human-typed ids: "gemini flash 3.5" / "gemini_flash_3.5"
        // -> tokens, reordered to Google's gemini-<version>-<tier> shape.
        val tokens = cleaned.split(Regex("""[\s_]+""")).filter { it.isNotBlank() }
        if (tokens.size > 1) {
            cleaned = repairTokens(tokens) ?: tokens.joinToString("-")
        } else {
            cleaned = cleaned.replace('_', '-')
        }
        cleaned = cleaned.replace(Regex("-+"), "-").trim('-')
        return cleaned.takeIf { it.matches(valid) }
    }

    private fun repairTokens(tokens: List<String>): String? {
        if ("gemini" !in tokens) return null
        val version = tokens.firstOrNull { it.matches(Regex("""\d+(\.\d+)?""")) }
            ?: return null
        val tier = when {
            "flash" in tokens -> "flash"
            "pro" in tokens -> "pro"
            else -> return null
        }
        val lite = if ("lite" in tokens) "-lite" else ""
        return "gemini-$version-$tier$lite"
    }

    fun parseList(raw: String?): List<String> =
        raw.orEmpty().split(',', '\n', ';')
            .mapNotNull { normalize(it) }
            .distinct()
}
