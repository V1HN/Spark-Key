package com.vihan.commandwrite

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * API keys encrypted with an Android Keystore AES-GCM key and stored as
 * ciphertext in Spark's private on-device database ([SparkDb]). Never
 * plain text, never shared with any server. Writes are synchronous and
 * verified by decrypting back, so a saved key survives the app being
 * killed, the phone rebooting, or aggressive OEM battery managers —
 * the old async SharedPreferences apply() could lose it.
 */
object SecurePrefs {
    private const val PREFS = "commandwrite"
    private const val KEY_ALIAS = "commandwrite_api_key"
    private const val KEY_CIPHER = "api_key_cipher"
    private const val KEY_IV = "api_key_iv"
    const val KEY_MODEL = "model"
    const val KEY_CUSTOM = "custom_commands"
    // Optional OpenAI-compatible provider (any free-tier endpoint the user configures)
    const val KEY_OAI_ENABLED = "oai_enabled"
    const val KEY_OAI_BASE = "oai_base_url"
    const val KEY_OAI_MODEL = "oai_model"
    const val KEY_GEMINI_ENABLED = "gemini_enabled"
    const val KEY_LAST_PROVIDER = "last_provider"

    /**
     * Fallback order verified against the user's free key. The Gemini 2.5
     * models returned 404 for that key, so they are no longer defaults and
     * are removed from saved lists during migration below.
     */
    val DEFAULT_MODELS = listOf(
        "gemini-3.5-flash-lite",
        "gemini-flash-lite-latest",
        "gemini-3.5-flash",
        "gemini-3.1-flash-lite",
        "gemini-3.8-flash"
    )
    const val DEFAULT_MODEL = "gemini-3.5-flash-lite"

    /** Models known to 404 on the user's key; never keep them in a chain. */
    val REMOVED_MODELS = setOf(
        "gemini-2.5-flash-lite",
        "gemini-2.5-flash"
    )

    private fun isRemovedModel(model: String): Boolean =
        model in REMOVED_MODELS || model.startsWith("gemini-2.5-")
    private const val KEY_LAST_MODEL = "last_model"

    /**
     * Normalize a model id for the Gemini endpoint. Strips repeated
     * "models/" / provider prefixes, quotes and whitespace — the cause of
     * "GenerateContentRequest.model: unexpected model name format".
     */
    fun normalizeModel(raw: String?): String =
        ModelNames.normalize(raw) ?: DEFAULT_MODEL

    /** Parse a comma-separated model list, invalid entries dropped. */
    fun parseModels(raw: String?): List<String> = ModelNames.parseList(raw)

    fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                // Not tied to biometrics/lock-screen changes: changing
                // fingerprint or PIN must not invalidate the key and
                // orphan the stored API key.
                .setInvalidatedByBiometricEnrollment(false)
                .build()
        )
        return gen.generateKey()
    }

    // In-memory cache so the service does not hit Keystore/DB per command.
    @Volatile private var cachedApiKey: String? = null
    @Volatile private var cachedOaiKey: String? = null

    /**
     * Encrypt and store synchronously in the private DB, then decrypt
     * back to verify. Returns false (and keeps any previous key) if the
     * write or verification fails — never silently loses a key.
     */
    private fun saveSecret(context: Context, slot: String, value: String): Boolean {
        val clean = value.trim()
        if (clean.isEmpty()) return false
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val encrypted = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
            val stored = SparkDb.get(context).putSecret(
                slot,
                Base64.encodeToString(encrypted, Base64.NO_WRAP),
                Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            )
            if (!stored) return false
            // Verify round-trip before reporting success / dropping legacy.
            if (decryptFromDb(context, slot) != clean) return false
            // Legacy prefs copy is now redundant; remove it.
            prefs(context).edit()
                .remove(slot + "_cipher").remove(slot + "_iv")
                .apply {
                    if (slot == "api_key") { remove(KEY_CIPHER); remove(KEY_IV) }
                }
                .commit()
            cache(slot, clean)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun cache(slot: String, value: String?) {
        if (slot == "api_key") cachedApiKey = value
        if (slot == "oai_key") cachedOaiKey = value
    }

    private fun decrypt(cipherText: String, iv: String): String? = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, secretKey(),
            GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
        )
        String(cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP)), Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }

    private fun decryptFromDb(context: Context, slot: String): String? {
        val (cipherText, iv) = SparkDb.get(context).getSecret(slot) ?: return null
        return decrypt(cipherText, iv)
    }

    /**
     * Read a secret: memory cache, then private DB, then one-time
     * migration from legacy SharedPreferences (copied into the DB and
     * verified before the prefs copy is removed). A decrypt failure
     * never deletes the stored ciphertext.
     */
    private fun secret(context: Context, slot: String): String? {
        val cached = if (slot == "api_key") cachedApiKey else cachedOaiKey
        if (!cached.isNullOrBlank()) return cached
        decryptFromDb(context, slot)?.takeIf { it.isNotBlank() }?.let {
            cache(slot, it); return it
        }
        // Legacy migration path (pre-DB installs).
        val p = prefs(context)
        val cipherText = (p.getString(slot + "_cipher", null)
            ?: if (slot == "api_key") p.getString(KEY_CIPHER, null) else null)
            ?: return null
        val iv = (p.getString(slot + "_iv", null)
            ?: if (slot == "api_key") p.getString(KEY_IV, null) else null)
            ?: return null
        val plain = decrypt(cipherText, iv)?.takeIf { it.isNotBlank() }
            ?: return null // keep ciphertext; user can re-paste if unreadable
        // Move into DB (verified inside saveSecret) for durable storage.
        saveSecret(context, slot, plain)
        cache(slot, plain)
        return plain
    }

    private fun removeSecret(context: Context, slot: String) {
        cache(slot, null)
        SparkDb.get(context).removeSecret(slot)
        prefs(context).edit()
            .remove(slot + "_cipher").remove(slot + "_iv")
            .apply { if (slot == "api_key") { remove(KEY_CIPHER); remove(KEY_IV) } }
            .commit()
    }

    /** True if ciphertext exists (even if currently unreadable). */
    private fun hasStoredSecret(context: Context, slot: String): Boolean =
        SparkDb.get(context).hasSecret(slot) ||
            prefs(context).contains(slot + "_cipher") ||
            (slot == "api_key" && prefs(context).contains(KEY_CIPHER))

    /** Returns true only if the key was stored and verified. */
    fun saveApiKey(context: Context, apiKey: String): Boolean =
        saveSecret(context, "api_key", apiKey)
    fun apiKey(context: Context): String? = secret(context, "api_key")
    /** Usable key present (decrypts) — what the engine/UI status use. */
    fun hasApiKey(context: Context): Boolean = !apiKey(context).isNullOrBlank()
    /** Ciphertext present but unreadable: ask user to paste once more. */
    fun apiKeyUnreadable(context: Context): Boolean =
        hasStoredSecret(context, "api_key") && apiKey(context).isNullOrBlank()
    fun removeApiKey(context: Context) = removeSecret(context, "api_key")

    fun saveOaiKey(context: Context, key: String): Boolean =
        saveSecret(context, "oai_key", key)
    fun oaiKey(context: Context): String? = secret(context, "oai_key")
    fun hasOaiKey(context: Context): Boolean = !oaiKey(context).isNullOrBlank()
    fun removeOaiKey(context: Context) = removeSecret(context, "oai_key")

    fun geminiEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_GEMINI_ENABLED, true)
    fun setGeminiEnabled(context: Context, v: Boolean) =
        prefs(context).edit().putBoolean(KEY_GEMINI_ENABLED, v).apply()
    fun oaiEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_OAI_ENABLED, false)
    fun setOaiEnabled(context: Context, v: Boolean) =
        prefs(context).edit().putBoolean(KEY_OAI_ENABLED, v).apply()
    fun oaiBaseUrl(context: Context): String =
        prefs(context).getString(KEY_OAI_BASE, "https://openrouter.ai/api/v1")
            ?: "https://openrouter.ai/api/v1"
    fun oaiModel(context: Context): String =
        prefs(context).getString(KEY_OAI_MODEL, "") ?: ""
    fun saveOaiConfig(context: Context, baseUrl: String, model: String) {
        prefs(context).edit()
            .putString(KEY_OAI_BASE, baseUrl.trim().trimEnd('/'))
            .putString(KEY_OAI_MODEL, model.trim())
            .apply()
    }
    fun saveLastProvider(context: Context, provider: String) =
        prefs(context).edit().putString(KEY_LAST_PROVIDER, provider).apply()
    fun lastProvider(context: Context): String? =
        prefs(context).getString(KEY_LAST_PROVIDER, null)

    /**
     * Model fallback list. Migrates old installs: Gemini 2.5 entries (404
     * on the user's key) are removed and replaced by the verified default
     * chain; a saved single custom model stays first with defaults appended
     * as fallbacks. The migrated list is written back to prefs.
     */
    fun models(context: Context): List<String> {
        val savedRaw = prefs(context).getString(KEY_MODEL, null)
        // Auto-repair: drop entries that cannot be Gemini model ids
        // (e.g. saved "gemini flash 3.5" before normalization existed).
        val saved = parseModels(savedRaw)
            .filter { it.startsWith("gemini-") || it.startsWith("gemma-") }
        val cleaned = saved.filterNot { isRemovedModel(it) }
        val resolved = when {
            cleaned.isEmpty() -> DEFAULT_MODELS
            // Old default list (or any list that contained a removed 2.5
            // model): keep surviving entries first, then the verified chain.
            cleaned.size != saved.size -> (cleaned + DEFAULT_MODELS).distinct()
            cleaned.size == 1 -> (cleaned + DEFAULT_MODELS).distinct()
            else -> cleaned
        }
        val joined = resolved.joinToString(", ")
        if (savedRaw != joined) {
            prefs(context).edit().putString(KEY_MODEL, joined).commit()
        }
        return resolved
    }

    /** Save an editable comma-separated list; returns what was stored. */
    fun saveModels(context: Context, raw: String): List<String> {
        val parsed = parseModels(raw)
            .filter { it.startsWith("gemini-") || it.startsWith("gemma-") }
        val cleaned = parsed.filterNot { isRemovedModel(it) }
        val resolved = when {
            cleaned.isEmpty() -> DEFAULT_MODELS
            cleaned.size != parsed.size -> (cleaned + DEFAULT_MODELS).distinct()
            else -> cleaned
        }
        prefs(context).edit()
            .putString(KEY_MODEL, resolved.joinToString(", ")).commit()
        return resolved
    }

    fun model(context: Context): String = models(context).first()

    fun saveModel(context: Context, raw: String): String =
        saveModels(context, raw).joinToString(", ")

    fun lastModel(context: Context): String? =
        prefs(context).getString(KEY_LAST_MODEL, null)

    fun saveLastModel(context: Context, model: String) {
        prefs(context).edit().putString(KEY_LAST_MODEL, model).apply()
    }

    private const val KEY_DIAGNOSTIC = "last_trigger_diagnostic"
    private const val KEY_DIAGNOSTIC_AT = "last_trigger_diagnostic_at"

    /**
     * Last system-wide trigger status for the app UI. Callers must pass
     * only package/event/reason/command name — never message content.
     */
    fun saveDiagnostic(context: Context, message: String) {
        prefs(context).edit()
            .putString(KEY_DIAGNOSTIC, message)
            .putLong(KEY_DIAGNOSTIC_AT, System.currentTimeMillis())
            .apply()
    }

    fun diagnostic(context: Context): String? {
        val message = prefs(context).getString(KEY_DIAGNOSTIC, null) ?: return null
        val at = prefs(context).getLong(KEY_DIAGNOSTIC_AT, 0L)
        if (at <= 0L) return message
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
            .format(java.util.Date(at))
        return "$message  ·  $time"
    }
}
