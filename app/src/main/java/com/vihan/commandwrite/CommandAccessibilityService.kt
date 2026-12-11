package com.vihan.commandwrite

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * System-wide direct @command trigger — no Run button, any app, any keyboard.
 *
 * Battery design (v2.6): listens ONLY to TYPE_VIEW_TEXT_CHANGED.
 * Window-content/focused events fire constantly in every app and caused
 * excessive drain, as did resolving/traversing the view tree and parsing
 * the command registry on every event. Now: if the changed text has no
 * '@', return immediately (the overwhelmingly common case); commands are
 * cached; the focused field is resolved only when a command is present;
 * tree traversal happens at most once per executed command. No polling,
 * no wake locks, overlay only while a request is in flight.
 */
class CommandAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile private var busy = false
    @Volatile private var lastAppliedText: String? = null
    @Volatile private var lastAppliedAt = 0L
    private var pending: Runnable? = null
    private var pendingOriginal: String? = null
    private var workingToast: Toast? = null
    private var overlay: LinearLayout? = null
    private val cancelled = AtomicBoolean(false)
    @Volatile private var cachedCommands: Map<String, String>? = null
    @Volatile private var cachedCommandsAt = 0L
    private var lastDiagAt = 0L
    private var lastDiagMsg: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        diag("service connected — ready", force = true)
        toast("✨ Spark ready — end any text with @fix")
    }

    /** Command registry cached 30s; custom edits apply within that window
     *  (and immediately after service restart). Avoids JSON+prefs parsing
     *  on every keystroke. */
    private fun commands(): Map<String, String> {
        val now = System.currentTimeMillis()
        val cached = cachedCommands
        if (cached != null && now - cachedCommandsAt < COMMANDS_CACHE_MS) return cached
        val fresh = Commands.all(this)
        cachedCommands = fresh
        cachedCommandsAt = now
        return fresh
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) return
        val pkg = event.packageName?.toString()
        // Spark's own playground runs commands directly; skipping our own
        // package prevents double-processing there. Every other app works.
        if (pkg == packageName) return
        if (busy) return

        // Fast path: a command must contain '@'. If the changed text is
        // known and has none, do nothing — no tree walk, no prefs, no I/O.
        val changed = eventText(event)
        if (changed != null && '@' !in changed) {
            if (pendingOriginal != null) cancelPending()
            return
        }

        val commands = commands()
        val candidate = resolveCandidate(event, commands.keys)
        if (candidate == null) return
        val text = candidate.text
        if (text == lastAppliedText &&
            System.currentTimeMillis() - lastAppliedAt < LOOP_GUARD_MS
        ) return

        val parsed = CommandParser.parse(text, commands.keys)
        if (parsed == null) {
            // Command deleted/edited away: drop any pending trigger.
            if (pendingOriginal != null && pendingOriginal != text) cancelPending()
            return
        }
        var instruction = commands[parsed.command] ?: return
        if (parsed.command == "translate" && parsed.argument != null) {
            instruction =
                "Translate the text, including Hinglish if present, to ${parsed.argument}. If Hindi is requested use Devanagari unless Hinglish or Roman Hindi is explicitly requested. Output only the translation."
        }

        // Same text already waiting: keep the original timer so repeated
        // content-changed events cannot starve the debounce forever.
        if (pendingOriginal == text && pending != null) return
        cancelPending()
        diag("command @${parsed.command} detected in ${pkg ?: "?"} via " +
            candidate.via, force = true)
        val runnable = Runnable {
            pending = null
            pendingOriginal = null
            runCommand(parsed.body, parsed.command, instruction, text)
        }
        pending = runnable
        pendingOriginal = text
        handler.postDelayed(runnable, DEBOUNCE_MS)
    }

    private fun cancelPending() {
        pending?.let { handler.removeCallbacks(it) }
        pending = null
        pendingOriginal = null
    }

    private data class Candidate(
        val node: AccessibilityNodeInfo?,
        val text: String,
        val via: String
    )

    /**
     * Find the editable field and its real text, trying in order:
     * event source, focused node in active window, focused node in any
     * window, bounded traversal. Falls back to the event's own text when
     * the node reports none. Prefers a candidate whose text actually
     * parses as a command.
     */
    private fun resolveCandidate(
        event: AccessibilityEvent,
        knownCommands: Set<String>
    ): Candidate? {
        // Cheap sources only: the event source, then the focused input in
        // the active window. No window enumeration, no tree traversal on
        // the keystroke path (traversal is reserved for replace-time).
        val nodes = mutableListOf<Pair<AccessibilityNodeInfo, String>>()
        try {
            event.source?.let { nodes.add(it to "event source") }
        } catch (e: Exception) { /* source may be stale */ }
        try {
            rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                ?.let { nodes.add(it to "focused node") }
        } catch (e: Exception) { }

        var firstUsable: Candidate? = null
        for ((node, via) in nodes) {
            if (!looksEditable(node) || isSensitive(node)) continue
            val text = nodeText(node) ?: eventText(event) ?: continue
            if ('@' !in text) continue
            val candidate = Candidate(node, text, via)
            if (CommandParser.parse(text, knownCommands) != null) return candidate
            if (firstUsable == null) firstUsable = candidate
        }
        if (firstUsable != null) return firstUsable
        // Node-less fallback: the event itself carried parseable text.
        eventText(event)?.let { text ->
            if (CommandParser.parse(text, knownCommands) != null) {
                return Candidate(null, text, "event text")
            }
        }
        return null
    }

    private fun traverse(
        node: AccessibilityNodeInfo,
        knownCommands: Set<String>,
        budget: IntArray
    ): Candidate? {
        if (++budget[0] > MAX_TRAVERSAL_NODES) return null
        if (looksEditable(node) && !isSensitive(node)) {
            val text = nodeText(node)
            if (text != null &&
                (node.isFocused || CommandParser.parse(text, knownCommands) != null)
            ) {
                return Candidate(node, text, "traversal")
            }
        }
        for (i in 0 until node.childCount) {
            val child = try { node.getChild(i) } catch (e: Exception) { null }
                ?: continue
            traverse(child, knownCommands, budget)?.let { return it }
            if (budget[0] > MAX_TRAVERSAL_NODES) return null
        }
        return null
    }

    /** Editable flag, or an editor class / SET_TEXT-capable node. */
    private fun looksEditable(node: AccessibilityNodeInfo): Boolean {
        if (node.isEditable) return true
        val cls = node.className?.toString() ?: ""
        if (cls.contains("EditText") || cls.contains("TextField")) return true
        return try {
            node.actionList.any {
                it.id == AccessibilityNodeInfo.ACTION_SET_TEXT ||
                    it.id == AccessibilityNodeInfo.ACTION_PASTE
            } && node.isFocusable
        } catch (e: Exception) {
            false
        }
    }

    /** Real field text; hint/placeholder is not text. */
    private fun nodeText(node: AccessibilityNodeInfo): String? {
        try {
            if (node.isShowingHintText) return null
        } catch (e: Exception) { }
        val text = try { node.text?.toString() } catch (e: Exception) { null }
            ?: return null
        val hint = try { node.hintText?.toString() } catch (e: Exception) { null }
        if (hint != null && text == hint) return null
        return text
    }

    private fun eventText(event: AccessibilityEvent): String? {
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) return null
        return try {
            event.text?.firstOrNull()?.toString()?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }

    private fun runCommand(
        bodyIn: String,
        commandIn: String,
        instructionIn: String,
        originalIn: String
    ) {
        if (busy) return
        var body = bodyIn
        var command = commandIn
        var instruction = instructionIn
        var original = originalIn

        // Re-read the field at fire time: autocorrect may have changed the
        // text since detection, or the user may have deleted the command.
        val commands = commands()
        findFocusedEditable()?.let { node ->
            nodeText(node)?.let { current ->
                val reparsed = CommandParser.parse(current, commands.keys)
                when {
                    reparsed != null -> {
                        body = reparsed.body
                        command = reparsed.command
                        original = current
                        instruction = commands[command] ?: instruction
                        if (command == "translate" && reparsed.argument != null) {
                            instruction = "Translate the text, including Hinglish if present, to " +
                                "${reparsed.argument}. If Hindi is requested use Devanagari unless Hinglish or Roman Hindi is explicitly requested. Output only the translation."
                        }
                    }
                    current != original && '@' !in current -> {
                        diag("command removed before firing — cancelled", force = true)
                        return
                    }
                    else -> Unit // keep detected text; replace check is loose
                }
            }
        }

        if (!AiEngine.hasAnyProvider(this)) {
            diag("command @$command seen but no API provider configured", force = true)
            toast("Spark: paste your Gemini API key in the app first")
            return
        }
        busy = true
        cancelled.set(false)
        diag("processing @$command…", force = true)
        showWorking()
        executor.execute {
            try {
                val outcome = AiEngine.transform(this, instruction, body, cancelled)
                handler.post {
                    hideWorking()
                    busy = false
                    replaceResult(original, command, outcome.text, outcome.model)
                }
            } catch (e: AiCancelled) {
                handler.post {
                    hideWorking()
                    busy = false
                    diag("cancelled @$command — original kept", force = true)
                    toast("Spark cancelled — original text kept")
                }
            } catch (e: Exception) {
                handler.post {
                    hideWorking()
                    busy = false
                    // Original text (with command) is preserved; edit/retype
                    // the command to retry.
                    diag("failed @$command: ${e.message}", force = true)
                    toast("Spark @$command: ${e.message ?: "something went wrong, try again"}")
                }
            }
        }
    }

    /**
     * Put the result back. Loose matching: exact, trimmed-equal, or the
     * original followed by extra typed text (suffix is preserved). Never
     * fails silently — the user always sees why.
     */
    private fun replaceResult(
        original: String,
        command: String,
        result: String,
        model: String
    ) {
        val node = findFocusedEditable()
        if (node == null) {
            diag("done @$command but no editable field found to replace", force = true)
            toast("Spark done, but couldn't find the text field to replace")
            return
        }
        val current = nodeText(node)
        val suffix = when {
            current == null -> null
            current == original -> ""
            current.trim() == original.trim() -> ""
            current.startsWith(original) -> current.substring(original.length)
            current.trimStart().startsWith(original.trim()) ->
                current.trimStart().substring(original.trim().length)
            else -> null
        }
        if (suffix == null) {
            diag("done @$command but field text changed — not replacing", force = true)
            toast("Spark: text changed while working — original kept")
            return
        }
        val finalText = result + suffix
        if (applyText(node, current ?: original, finalText)) {
            diag("replaced @$command in place · $model", force = true)
            toast("✨ Spark done · $model")
        } else {
            diag("app blocked text replacement for @$command", force = true)
            toast("Spark: this app blocked text replacement")
        }
    }

    /**
     * Replace the field text. Most apps accept ACTION_SET_TEXT; some custom
     * editors ignore it, so verify the result and fall back to
     * select-all + paste (clipboard marked sensitive, then restored/cleared)
     * so commands still land in as many apps as possible.
     */
    private fun applyText(
        node: AccessibilityNodeInfo,
        original: String,
        result: String
    ): Boolean {
        lastAppliedText = result
        lastAppliedAt = System.currentTimeMillis()
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, result
            )
        }
        val setOk = try {
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } catch (e: Exception) {
            false
        }
        if (setOk) {
            val refreshed = try { node.refresh() } catch (e: Exception) { false }
            val now = if (refreshed) nodeText(node) else null
            if (now == result || (now != null && now.trim() == result.trim())) {
                moveCursorToEnd(node, result.length)
                return true
            }
            if (now == null && refreshed.not()) {
                // Can't verify; SET_TEXT reported success, trust it rather
                // than risk a duplicate via paste.
                moveCursorToEnd(node, result.length)
                return true
            }
        }
        // Paste fallback: select the whole original text, then paste result.
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val previous = try {
            clipboard.primaryClip
        } catch (e: Exception) {
            null
        }
        val clip = ClipData.newPlainText("Spark", result).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                description.extras = PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
            }
        }
        clipboard.setPrimaryClip(clip)
        val selectAll = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
            putInt(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT,
                original.length
            )
        }
        try {
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selectAll)
        } catch (e: Exception) { }
        val pasted = try {
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        } catch (e: Exception) {
            false
        }
        handler.postDelayed({
            try {
                if (previous != null) {
                    clipboard.setPrimaryClip(previous)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    clipboard.clearPrimaryClip()
                } else {
                    clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
                }
            } catch (e: Exception) {
                // Clipboard restore is best-effort.
            }
        }, CLIPBOARD_CLEAR_MS)
        if (pasted) moveCursorToEnd(node, result.length)
        return pasted
    }

    private fun moveCursorToEnd(node: AccessibilityNodeInfo, length: Int) {
        val selection = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, length)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, length)
        }
        try {
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selection)
        } catch (e: Exception) { }
    }

    private fun findFocusedEditable(): AccessibilityNodeInfo? {
        val root = try { rootInActiveWindow } catch (e: Exception) { null }
            ?: return null
        try {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && looksEditable(focused) &&
                !isSensitive(focused)
            ) return focused
        } catch (e: Exception) { }
        // Once per executed command only: bounded traversal fallback for
        // custom editors with unreliable focus flags.
        return traverse(root, commands().keys, intArrayOf(0))?.node
    }

    /** Password, OTP and payment fields are never processed. */
    private fun isSensitive(node: AccessibilityNodeInfo): Boolean {
        if (node.isPassword) return true
        val inputType = try { node.inputType } catch (e: Exception) { 0 }
        val variation = inputType and android.text.InputType.TYPE_MASK_VARIATION
        if (variation == android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        ) return true
        val id = (node.viewIdResourceName ?: "").lowercase()
        val hint = (node.hintText?.toString() ?: "").lowercase()
        val markers = listOf("password", "passwd", "otp", "one_time", "onetime",
            "cvv", "cvc", "card_number", "cardnumber", "credit_card", "pin_code")
        return markers.any { it in id || it in hint }
    }

    /**
     * Last-trigger diagnostic for the app UI. Stores only package, event,
     * reason and command name — never message content. Throttled so noisy
     * content-changed events don't hammer prefs.
     */
    private fun diag(message: String, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && (message == lastDiagMsg || now - lastDiagAt < DIAG_THROTTLE_MS)) {
            return
        }
        lastDiagAt = now
        lastDiagMsg = message
        if (force) {
            try {
                SecurePrefs.saveDiagnostic(this, message)
            } catch (e: Exception) { }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    /** Floating "✨ Spark Working..." pill with Cancel (accessibility overlay). */
    private fun showWorking() {
        hideWorking()
        try {
            val density = resources.displayMetrics.density
            fun dp(v: Int) = (v * density).toInt()
            val pill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(999).toFloat()
                    setColor(Color.parseColor("#11181D"))
                    setStroke(dp(1), Color.parseColor("#14A3A8"))
                }
                setPadding(dp(18), dp(10), dp(10), dp(10))
                addView(TextView(this@CommandAccessibilityService).apply {
                    text = "✨ Spark Working..."
                    setTextColor(Color.WHITE)
                    textSize = 15f
                })
                addView(TextView(this@CommandAccessibilityService).apply {
                    text = "Cancel"
                    setTextColor(Color.parseColor("#5EEAD4"))
                    textSize = 15f
                    setPadding(dp(16), dp(6), dp(10), dp(6))
                    isClickable = true
                    setOnClickListener {
                        cancelled.set(true)
                        hideWorking()
                    }
                })
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = dp(96)
            }
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                .addView(pill, params)
            overlay = pill
        } catch (e: Exception) {
            workingToast = Toast.makeText(this, "✨ Spark Working...", Toast.LENGTH_LONG)
            workingToast?.show()
        }
    }

    private fun hideWorking() {
        workingToast?.cancel()
        workingToast = null
        overlay?.let {
            try {
                (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(it)
            } catch (e: Exception) { /* already gone */ }
        }
        overlay = null
    }

    override fun onInterrupt() {
        cancelPending()
    }

    override fun onDestroy() {
        hideWorking()
        cancelPending()
        executor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "SparkService"
        private const val DEBOUNCE_MS = 400L
        private const val LOOP_GUARD_MS = 5_000L
        private const val CLIPBOARD_CLEAR_MS = 1_500L
        private const val DIAG_THROTTLE_MS = 1_000L
        private const val MAX_TRAVERSAL_NODES = 200
        private const val COMMANDS_CACHE_MS = 30_000L
    }
}
