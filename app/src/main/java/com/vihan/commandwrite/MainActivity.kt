package com.vihan.commandwrite

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.CheckBox
import android.widget.Switch
import android.widget.Toast
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Spark home screen — deep charcoal, soft white glass cards, teal accent.
 * Built programmatically so the app needs no UI libraries.
 */
class MainActivity : Activity() {

    companion object {
        // Change here if the GitHub username ever changes.
        const val GITHUB_URL = "https://github.com/V1HN"
    }

    private lateinit var keyChip: TextView
    private lateinit var serviceChip: TextView
    private lateinit var serviceToggle: Switch
    private lateinit var serviceStatusText: TextView
    private lateinit var modelChip: TextView
    private lateinit var apiManageStatus: TextView
    private lateinit var diagnosticText: TextView
    private lateinit var customList: LinearLayout
    private lateinit var playground: EditText
    private lateinit var playgroundStatus: TextView
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var playgroundBusy = false
    private val playgroundCancelled = AtomicBoolean(false)
    private val playgroundHandler = Handler(Looper.getMainLooper())
    private var suppressPlayground = false
    private var editingCustom: String? = null
    private lateinit var customNameInput: EditText
    private lateinit var customPromptInput: EditText
    private lateinit var customSaveButton: Button

    // Approved style: deep charcoal, soft white glass cards, teal accent.
    private val bg = Color.parseColor("#0E1216")
    private val cardBg = Color.argb(242, 248, 250, 251)
    private val cardStroke = Color.parseColor("#D3DEE1")
    private val inputBg = Color.argb(215, 255, 255, 255)
    private val textMain = Color.parseColor("#11181D")
    private val textDim = Color.parseColor("#5C6B73")
    private val accent = Color.parseColor("#0E7C86")
    private val accent2 = Color.parseColor("#0A5E66")
    private val spark = Color.parseColor("#14A3A8")
    private val okBg = Color.parseColor("#D9F0EC")
    private val okText = Color.parseColor("#0B6B62")
    private val warnBg = Color.parseColor("#F7E8C8")
    private val warnText = Color.parseColor("#8A5A00")

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(fill: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun gradient(from: Int, to: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR, intArrayOf(from, to)
        ).apply { cornerRadius = dp(radiusDp).toFloat() }

    private fun text(
        value: String,
        size: Float,
        color: Int = textMain,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = Typeface.create(
            if (bold) "sans-serif-medium" else "sans-serif",
            if (bold) Typeface.BOLD else Typeface.NORMAL
        )
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(cardBg, 24, cardStroke)
        elevation = dp(2).toFloat()
        setPadding(dp(20), dp(20), dp(20), dp(20))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            .apply { topMargin = dp(16) }
    }

    private fun sectionTitle(value: String): TextView =
        text(value.uppercase(), 13f, accent, bold = true).apply {
            letterSpacing = 0.14f
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                .apply { bottomMargin = dp(6) }
        }

    private fun fieldLabel(value: String): TextView =
        text(value, 13f, textDim, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                .apply { topMargin = dp(14); bottomMargin = dp(6) }
        }

    private fun input(hintText: String, password: Boolean = false): EditText =
        EditText(this).apply {
            hint = hintText
            setHintTextColor(Color.parseColor("#8A979E"))
            setTextColor(textMain)
            textSize = 15f
            background = rounded(inputBg, 14, cardStroke)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            if (password) {
                inputType = InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        }

    private fun primaryButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 16f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            background = rounded(accent, 999)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                .apply { topMargin = dp(16) }
            setOnClickListener { onClick() }
        }

    private fun ghostButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            setTextColor(accent2)
            background = rounded(Color.argb(170,255,255,255), 999, Color.parseColor("#C9D8DB"))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                .apply { topMargin = dp(12) }
            setOnClickListener { onClick() }
        }

    private fun chip(label: String): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(12), dp(7), dp(12), dp(7))
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            .apply { rightMargin = dp(8); bottomMargin = dp(8) }
    }

    private fun styleChip(view: TextView, ok: Boolean, label: String) {
        view.text = label
        view.setTextColor(if (ok) okText else warnText)
        view.background = rounded(if (ok) okBg else warnBg, 999)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg

        // Migrates saved lists, replacing Gemini 2.5 models with the verified chain.
        SecurePrefs.models(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(32))
        }

        // ---- Simple glass header ----
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(
                Color.argb(30, 255, 255, 255), 24,
                Color.argb(55, 255, 255, 255)
            )
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }
        val menuPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(12), 0, 0)
        }
        menuPanel.addView(text(
            "For updates / feedback", 13f, Color.parseColor("#AEBBC2")
        ))
        menuPanel.addView(text(
            "GitHub · V1HN ↗", 16f, spark, bold = true
        ).apply {
            setPadding(0, dp(8), 0, dp(4))
            isClickable = true
            isFocusable = true
            contentDescription = "GitHub — for updates and feedback"
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL)))
            }
        })
        // Manage saved APIs: masked status only, keys never shown.
        menuPanel.addView(text(
            "Manage APIs", 13f, Color.parseColor("#AEBBC2")
        ).apply { setPadding(0, dp(14), 0, 0) })
        apiManageStatus = text("", 14f, Color.WHITE)
        menuPanel.addView(apiManageStatus)
        menuPanel.addView(text(
            "Remove Gemini key", 15f, spark, bold = true
        ).apply {
            setPadding(0, dp(8), 0, dp(4))
            isClickable = true; isFocusable = true
            setOnClickListener {
                SecurePrefs.removeApiKey(this@MainActivity)
                refreshStatus(); toast("Gemini key removed")
            }
        })
        menuPanel.addView(text(
            "Remove extra provider key", 15f, spark, bold = true
        ).apply {
            setPadding(0, dp(4), 0, dp(4))
            isClickable = true; isFocusable = true
            setOnClickListener {
                SecurePrefs.removeOaiKey(this@MainActivity)
                refreshStatus(); toast("Extra provider key removed")
            }
        })
        menuPanel.addView(text(
            "Not for commercial launch. Do not upload to Play Store.",
            13f, Color.parseColor("#AEBBC2")
        ).apply { setPadding(0, dp(14), 0, 0) })
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(text("✦ Spark Key", 36f, Color.WHITE, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        })
        titleRow.addView(text("☰", 28f, Color.WHITE, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            setPadding(dp(12), dp(6), dp(4), dp(6))
            isClickable = true
            isFocusable = true
            contentDescription = "Menu"
            setOnClickListener {
                menuPanel.visibility =
                    if (menuPanel.visibility == View.VISIBLE) View.GONE
                    else View.VISIBLE
            }
        })
        header.addView(titleRow)
        header.addView(text(
            "Free AI keyboard alternative — works with your existing keyboard. End any text with @fix, rewritten in place, any app.",
            14f, Color.parseColor("#AEBBC2")
        ).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                .apply { topMargin = dp(4) }
        })
        val statusRow = FlowLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                .apply { topMargin = dp(14) }
        }
        keyChip = chip("")
        serviceChip = chip("").apply {
            isClickable = true
            isFocusable = true
            contentDescription = "Accessibility status — opens Accessibility setup"
            setOnClickListener { openAccessibilitySetup() }
        }
        modelChip = chip("").apply {
            setTextColor(Color.parseColor("#D7E3E8"))
            background = rounded(Color.argb(42, 255, 255, 255), 999)
        }
        statusRow.addView(keyChip)
        statusRow.addView(serviceChip)
        statusRow.addView(modelChip)
        header.addView(statusRow)
        header.addView(menuPanel)
        root.addView(header)

        // ---- Setup card ----
        val setup = card()
        setup.addView(sectionTitle("Setup"))
        // Enable Service toggle/status. Android does not let an app turn its
        // own Accessibility service on, so tapping the toggle opens the
        // Accessibility setup; the switch always reflects the real status.
        val serviceRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(inputBg, 14, cardStroke)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                .apply { bottomMargin = dp(16) }
            isClickable = true
            isFocusable = true
            contentDescription = "Enable Service — opens Accessibility setup"
            setOnClickListener { openAccessibilitySetup() }
        }
        val serviceLabels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        }
        serviceLabels.addView(text("Enable Service", 16f, textMain, bold = true))
        serviceStatusText = text("", 13f, textDim)
        serviceLabels.addView(serviceStatusText)
        serviceRow.addView(serviceLabels)
        serviceToggle = Switch(this).apply {
            contentDescription = "Enable Service"
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            trackTintList = android.content.res.ColorStateList.valueOf(accent)
            setOnClickListener { openAccessibilitySetup() }
        }
        serviceRow.addView(serviceToggle)
        setup.addView(serviceRow)
        setup.addView(
            text(
                "No key yet? Tap below, sign in with Google, tap " +
                    "“Create API key”, copy it, come back and paste it here. " +
                    "It stays encrypted on this phone only.",
                14f, textDim
            )
        )
        setup.addView(primaryButton("Get my free API key ↗") {
            startActivity(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://aistudio.google.com/apikey")))
        })
        setup.addView(fieldLabel("GEMINI API KEY"))
        val keyInput = input(
            if (SecurePrefs.hasApiKey(this)) "Key saved — paste to replace"
            else "Paste API key",
            password = true
        )
        setup.addView(keyInput)
        setup.addView(primaryButton("Save key") {
            val key = keyInput.text.toString().trim()
            val keySaved = key.isEmpty() || SecurePrefs.saveApiKey(this, key)
            if (keySaved) {
                keyInput.setText("")
                keyInput.hint = "Key saved — paste to replace"
            }
            refreshStatus()
            toast(
                when {
                    !keySaved -> "Key could not be saved — try again"
                    key.isNotEmpty() -> "Key saved on this phone"
                    else -> "Saved"
                }
            )
        })
        // Model: directly under the Gemini API key. Selected model first,
        // arrow opens a hidable chooser; the rest stay as fallbacks.
        setup.addView(fieldLabel("MODEL"))
        fun prettyModel(id: String) = id.split("-").joinToString(" ") {
            it.replaceFirstChar { c -> c.uppercase() }
        }
        var selectedModel = SecurePrefs.models(this).first()
        val modelOptions =
            (SecurePrefs.models(this) + SecurePrefs.DEFAULT_MODELS).distinct()
        val modelBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = rounded(inputBg, 14, cardStroke)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                .apply { topMargin = dp(8) }
        }
        val modelHeader = ghostButton("${prettyModel(selectedModel)}  \u25B8") {}
        fun refreshModelRows() {
            modelBody.removeAllViews()
            for (option in modelOptions) {
                modelBody.addView(text(
                    prettyModel(option) + if (option == selectedModel) "  \u2713" else "",
                    15f, if (option == selectedModel) accent2 else textMain,
                    bold = option == selectedModel
                ).apply {
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    isClickable = true; isFocusable = true
                    contentDescription = "Choose model ${prettyModel(option)}"
                    setOnClickListener {
                        selectedModel = option
                        // Chosen model first; others kept in order as fallback.
                        SecurePrefs.saveModels(this@MainActivity,
                            (listOf(option) + modelOptions).distinct()
                                .joinToString(", "))
                        modelBody.visibility = View.GONE
                        modelHeader.text = "${prettyModel(option)}  \u25B8"
                        refreshModelRows(); refreshStatus()
                        toast("Model: ${prettyModel(option)}")
                    }
                })
            }
        }
        refreshModelRows()
        modelHeader.setOnClickListener {
            val open = modelBody.visibility != View.VISIBLE
            modelBody.visibility = if (open) View.VISIBLE else View.GONE
            modelHeader.text = "${prettyModel(selectedModel)}  " +
                if (open) "\u25BE" else "\u25B8"
        }
        setup.addView(modelHeader)
        setup.addView(modelBody)
        setup.addView(ghostButton("Remove Gemini key") {
            SecurePrefs.removeApiKey(this)
            keyInput.hint = "Paste API key"
            refreshStatus()
            toast("Gemini key removed")
        })
        val geminiToggle = CheckBox(this).apply {
            text = "Gemini provider enabled"
            setTextColor(textMain)
            isChecked = SecurePrefs.geminiEnabled(this@MainActivity)
            setOnCheckedChangeListener { _, v ->
                SecurePrefs.setGeminiEnabled(this@MainActivity, v); refreshStatus()
            }
        }
        setup.addView(geminiToggle)
        val extraBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val extraHeader = ghostButton("Extra provider (optional)  \u25B8") {}
        extraHeader.setOnClickListener {
            val open = extraBody.visibility != View.VISIBLE
            extraBody.visibility = if (open) View.VISIBLE else View.GONE
            extraHeader.text =
                if (open) "Extra provider (optional)  \u25BE"
                else "Extra provider (optional)  \u25B8"
        }
        setup.addView(extraHeader)
        setup.addView(extraBody)
        extraBody.addView(fieldLabel("EXTRA PROVIDER (OPTIONAL, OPENAI-COMPATIBLE)"))
        extraBody.addView(text(
            "Any free-tier endpoint you configure. HTTPS only, key encrypted " +
                "on-device, used only if Gemini fails. Free tiers can change.",
            13f, textDim))
        val oaiToggle = CheckBox(this).apply {
            text = "Extra provider enabled (fallback)"
            setTextColor(textMain)
            isChecked = SecurePrefs.oaiEnabled(this@MainActivity)
            setOnCheckedChangeListener { _, v ->
                SecurePrefs.setOaiEnabled(this@MainActivity, v); refreshStatus()
            }
        }
        extraBody.addView(oaiToggle)
        val oaiBaseInput = input("https://openrouter.ai/api/v1").apply {
            setText(SecurePrefs.oaiBaseUrl(this@MainActivity))
        }
        extraBody.addView(fieldLabel("EXTRA PROVIDER BASE URL")); extraBody.addView(oaiBaseInput)
        val oaiModelInput = input("model name, e.g. a free model id").apply {
            setText(SecurePrefs.oaiModel(this@MainActivity))
        }
        extraBody.addView(fieldLabel("EXTRA PROVIDER MODEL")); extraBody.addView(oaiModelInput)
        val oaiKeyInput = input(
            if (SecurePrefs.hasOaiKey(this)) "Key saved — paste to replace"
            else "Paste extra provider API key", password = true)
        extraBody.addView(fieldLabel("EXTRA PROVIDER API KEY")); extraBody.addView(oaiKeyInput)
        extraBody.addView(ghostButton("Save extra provider") {
            SecurePrefs.saveOaiConfig(this,
                oaiBaseInput.text.toString(), oaiModelInput.text.toString())
            val k = oaiKeyInput.text.toString().trim()
            if (k.isNotEmpty()) SecurePrefs.saveOaiKey(this, k)
            oaiKeyInput.setText("")
            refreshStatus(); toast("Extra provider saved")
        })
        extraBody.addView(ghostButton("Remove extra provider key") {
            SecurePrefs.removeOaiKey(this); refreshStatus()
            toast("Extra provider key removed")
        })
        setup.addView(
            text(
                "Phone blocking Accessibility? Android blocks sideloaded apps " +
                    "until you allow restricted settings:\n\n" +
                    "1. Tap “Open App info” below\n" +
                    "2. Tap ⋮ (three dots, top-right)\n" +
                    "3. Tap “Allow restricted settings”\n" +
                    "4. Come back and tap “Open Accessibility settings”\n" +
                    "5. Installed apps → Spark Key → turn ON\n\n" +
                    "Password fields are always ignored.",
                14f, textDim
            ).apply {
                background = rounded(inputBg, 14, cardStroke)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                    .apply { topMargin = dp(16) }
            }
        )
        setup.addView(ghostButton("1 · Open App info") {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
            )
        })
        setup.addView(ghostButton("2 · Open Accessibility settings") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        setup.addView(text(
            "Once Accessibility is ON, Spark Key starts itself after reboot/unlock " +
                "— no need to reopen the app. If your phone kills background " +
                "apps, exempt Spark Key from battery optimization:",
            13f, textDim
        ).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                .apply { topMargin = dp(16) }
        })
        setup.addView(ghostButton("Battery settings") {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        })
        setup.addView(fieldLabel("LAST SYSTEM-WIDE TRIGGER"))
        diagnosticText = text(
            "No trigger yet. In any other app, type text ending with @fix " +
                "(no Run button needed), then come back here to see what Spark Key saw.",
            13f, textDim
        ).apply {
            background = rounded(inputBg, 14, cardStroke)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        }
        setup.addView(diagnosticText)
        root.addView(setup)

        // ---- Commands card ----
        val commandsCard = card()
        commandsCard.addView(sectionTitle("Commands"))
        commandsCard.addView(
            text("Tap a command to see what it does.", 14f, textDim).apply {
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                    .apply { bottomMargin = dp(12) }
            }
        )
        for (info in Commands.BUILT_IN_INFO) {
            val detail = text(
                "${info.description}\nExample: ${info.exampleIn}\n\u2192 ${info.exampleOut}",
                13f, textDim
            ).apply {
                visibility = View.GONE
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                    .apply { topMargin = dp(4); bottomMargin = dp(6) }
            }
            commandsCard.addView(chip("@${info.name}  \u25b8").apply {
                setTextColor(textMain)
                background = rounded(Color.argb(190,255,255,255), 999, Color.parseColor("#C9D8DB"))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val open = detail.visibility != View.VISIBLE
                    detail.visibility = if (open) View.VISIBLE else View.GONE
                    text = if (open) "@${info.name}  \u25be" else "@${info.name}  \u25b8"
                    if (open) insertCommand(info.name)
                }
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
                    .apply { topMargin = dp(10) }
            })
            commandsCard.addView(detail)
        }

        // ---- Editable test playground (replaces the old static example) ----
        commandsCard.addView(fieldLabel("TRY IT HERE — JUST TYPE A COMMAND"))
        playground = input("Type your text and end with a command, e.g. sorry@fix").apply {
            setText("cant come tommorow sorry@polite")
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            isFocusable = true
            isFocusableInTouchMode = true
            isCursorVisible = true
            setSelection(text.length)
            contentDescription = "Spark test playground"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (suppressPlayground || playgroundBusy) return
                    playgroundHandler.removeCallbacksAndMessages(null)
                    // Auto-detect: pause after typing a trailing @command.
                    playgroundHandler.postDelayed({
                        if (!playgroundBusy &&
                            CommandParser.parse(
                                playground.text.toString(),
                                Commands.all(this@MainActivity).keys
                            ) != null
                        ) runPlayground()
                    }, 800)
                }
            })
        }
        commandsCard.addView(playground)
        playgroundStatus = text(
            "Just type — end with a command (joined sorry@fix or " +
                "spaced sorry @fix) and Spark detects it automatically. " +
                "This works here even before Accessibility is on.",
            13f, textDim
        ).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                .apply { topMargin = dp(10) }
        }
        commandsCard.addView(playgroundStatus)
        commandsCard.addView(ghostButton("Reset example") {
            if (!playgroundBusy) {
                suppressPlayground = true
                playground.setText("cant come tommorow sorry@polite")
                suppressPlayground = false
                playground.setSelection(playground.text.length)
                playground.requestFocus()
                playgroundStatus.text =
                    "Example reset — edit it, Spark auto-detects the command."
            }
        })
        commandsCard.addView(ghostButton("Copy playground text") {
            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText(
                "Spark", playground.text.toString()))
            toast("Copied")
        })
        root.addView(commandsCard)

        // ---- Custom commands card ----
        val customCard = card()
        customCard.addView(sectionTitle("Your commands"))
        customCard.addView(
            text(
                "Create your own @command with any instruction.",
                14f, textDim
            )
        )
        customCard.addView(fieldLabel("COMMAND NAME"))
        val nameInput = input("e.g. client")
        customNameInput = nameInput
        customCard.addView(nameInput)
        customCard.addView(fieldLabel("INSTRUCTION"))
        val promptInput = input("e.g. Rewrite professionally and add a next step")
        customPromptInput = promptInput
        customCard.addView(promptInput)
        customSaveButton = primaryButton("Add command") {
            val name = nameInput.text.toString().trim()
                .removePrefix("@").lowercase()
            val prompt = promptInput.text.toString().trim()
            when (val result = Commands.saveCustom(this, name, prompt, editingCustom)) {
                is Commands.SaveResult.Error -> toast(result.message)
                Commands.SaveResult.Ok -> {
                    toast(if (editingCustom != null) "Updated @$name" else "Added @$name")
                    editingCustom = null
                    customSaveButton.text = "Add command"
                    nameInput.setText("")
                    promptInput.setText("")
                    refreshCustom()
                }
            }
        }
        customCard.addView(customSaveButton)
        customList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                .apply { topMargin = dp(16) }
        }
        customCard.addView(customList)
        root.addView(customCard)

        // ---- Supported auto-detect languages (bottom) ----
        val languagesCard = card()
        languagesCard.addView(sectionTitle("Supported auto-detect languages"))
        languagesCard.addView(text(
            "✓ Surely works: English  •  Hinglish  •  Hindi  •  Marathi\n\n" +
                "◐ Somewhat works: other Indian and world languages via " +
                "Gemini — results may vary.\n\n" +
                "Spark Key auto-detects your language and keeps it — commands " +
                "like @fix, @polite and @improve work in your language and " +
                "script. Use @translate only when you want another language.",
            14f, textDim
        ).apply {
            background = rounded(Color.argb(42, 20, 163, 168), 16, spark)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        })
        root.addView(languagesCard)

        root.addView(
            text(
                "Private by design — text is sent only when you end it " +
                    "with a command. Password, OTP and payment fields are " +
                    "ignored. No keystrokes logged, nothing stored, no ads " +
                    "or analytics. API keys stay encrypted on this phone; " +
                    "anyone with your unlocked phone could still misuse them.\n\n" +
                    "Not for commercial launch. Do not upload to Play Store.",
                13f, Color.parseColor("#93A5AD")
            ).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                    .apply { topMargin = dp(24) }
            }
        )

        setContentView(
            ScrollView(this).apply {
                setBackgroundColor(bg)
                isFillViewport = true
                addView(root)
            }
        )
        refreshStatus()
        refreshCustom()
    }

    override fun onResume() {
        super.onResume()
        if (::keyChip.isInitialized) refreshStatus()
    }

    /** Put @name at the end of the playground text, replacing any old command. */
    private fun insertCommand(name: String) {
        if (!::playground.isInitialized || playgroundBusy) return
        val current = playground.text.toString()
        val parsed = CommandParser.parse(current, Commands.all(this).keys)
        val body = parsed?.body ?: current.trimEnd()
        val next = if (body.isEmpty()) "your text @$name" else "$body @$name"
        playground.setText(next)
        playground.setSelection(next.length)
        playground.requestFocus()
        playgroundStatus.text = "Detecting @$name…"
    }

    /** Run the trailing command in the playground directly (no Accessibility needed). */
    private fun runPlayground() {
        if (playgroundBusy) {
            playgroundCancelled.set(true)
            playgroundStatus.text = "Cancelling…"
            return
        }
        val original = playground.text.toString()
        val commands = Commands.all(this)
        val parsed = CommandParser.parse(original, commands.keys)
        if (parsed == null) {
            playgroundStatus.text =
                "Add a known command at the end first, e.g. cant come tommorow sorry@fix"
            toast("Add a command at the end, e.g. @fix")
            return
        }
        val body = parsed.body
        val command = parsed.command
        var instruction = commands[command] ?: return
        if (command == "translate" && parsed.argument != null) {
            instruction = "Translate the text, including Hinglish if present, to ${parsed.argument}. If Hindi is requested use Devanagari unless Hinglish or Roman Hindi is explicitly requested. Output only the translation."
        }
        if (!AiEngine.hasAnyProvider(this)) {
            playgroundStatus.text =
                "Paste and save your free Gemini API key in Setup first."
            toast("Spark: paste your Gemini API key first")
            return
        }
        playgroundBusy = true
        playgroundCancelled.set(false)
        playgroundStatus.text = "✨ Spark Working..."
        toast("✨ Spark Working...")
        executor.execute {
            try {
                val outcome = AiEngine.transform(
                    this, instruction, body, playgroundCancelled)
                runOnUiThread {
                    playgroundBusy = false
                    // Only replace if the user did not edit while it ran.
                    if (playground.text.toString() == original) {
                        suppressPlayground = true
                        playground.setText(outcome.text)
                        suppressPlayground = false
                        playground.setSelection(outcome.text.length)
                    }
                    playgroundStatus.text =
                        "✨ Spark done · ${outcome.provider} · ${outcome.model}"
                    refreshStatus()
                    toast("✨ Spark done · ${outcome.model}")
                }
            } catch (e: AiCancelled) {
                runOnUiThread {
                    playgroundBusy = false
                    playgroundStatus.text = "Cancelled — original text kept."
                }
            } catch (e: Exception) {
                runOnUiThread {
                    playgroundBusy = false
                    val message = e.message ?: "something went wrong, try again"
                    playgroundStatus.text = "Spark @$command: $message"
                    toast("Spark @$command: $message")
                }
            }
        }
    }

    override fun onDestroy() {
        playgroundHandler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }

    /** Open Accessibility setup; reset the toggle to the real status. */
    private fun openAccessibilitySetup() {
        toast(
            if (isServiceEnabled()) {
                "Spark Key service is ON — manage it in Accessibility settings"
            } else {
                "Installed apps → Spark Key → turn ON"
            }
        )
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        // The switch must not claim ON before Android actually enables it.
        if (::serviceToggle.isInitialized) {
            serviceToggle.post { refreshStatus() }
        }
    }

    private fun refreshStatus() {
        if (::apiManageStatus.isInitialized) {
            apiManageStatus.text =
                "Gemini API: " +
                    (if (SecurePrefs.hasApiKey(this)) "•••••••• saved" else "not saved") +
                    "\nExtra provider API: " +
                    (if (SecurePrefs.hasOaiKey(this)) "•••••••• saved" else "not saved")
        }
        styleChip(
            keyChip, SecurePrefs.hasApiKey(this),
            when {
                SecurePrefs.hasApiKey(this) -> "● Key saved"
                SecurePrefs.apiKeyUnreadable(this) -> "● Paste key once more"
                else -> "● No API key"
            }
        )
        styleChip(
            serviceChip, isServiceEnabled(),
            if (isServiceEnabled()) "● Accessibility ON" else "● Accessibility OFF"
        )
        if (::serviceToggle.isInitialized) {
            serviceToggle.isChecked = isServiceEnabled()
        }
        if (::serviceStatusText.isInitialized) {
            serviceStatusText.text = if (isServiceEnabled()) {
                "ON — @commands work directly in every app, any keyboard"
            } else {
                "OFF — tap to open Accessibility setup and turn Spark Key on"
            }
            serviceStatusText.setTextColor(
                if (isServiceEnabled()) okText else warnText
            )
        }
        val last = SecurePrefs.lastModel(this)
        modelChip.text = if (last != null) {
            "◆ last used: $last"
        } else {
            "◆ ${SecurePrefs.models(this).first()} +${SecurePrefs.models(this).size - 1} fallback"
        }
        if (::diagnosticText.isInitialized) {
            diagnosticText.text = SecurePrefs.diagnostic(this)
                ?: "No trigger yet. In any other app, type text ending with " +
                    "@fix (no Run button needed), then come back here to see " +
                    "what Spark Key saw."
        }
    }

    private fun refreshCustom() {
        customList.removeAllViews()
        val custom = Commands.customList(this)
        if (custom.isEmpty()) {
            customList.addView(text("No custom commands yet.", 14f, textDim))
            return
        }
        for (info in custom) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(inputBg, 14, cardStroke)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                    .apply { bottomMargin = dp(10) }
            }
            row.addView(text(
                "@${info.name}" + if (info.enabled) "" else "  (disabled)",
                15f, textMain, bold = true))
            row.addView(text(info.instruction, 13f, textDim))
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            actions.addView(CheckBox(this).apply {
                text = "Enabled"
                setTextColor(textMain)
                isChecked = info.enabled
                setOnCheckedChangeListener { _, v ->
                    Commands.setCustomEnabled(this@MainActivity, info.name, v)
                    refreshCustom()
                }
            })
            actions.addView(TextView(this).apply {
                text = "Edit"
                setTextColor(textMain)
                setPadding(dp(18), dp(10), dp(18), dp(10))
                isClickable = true
                setOnClickListener {
                    editingCustom = info.name
                    customNameInput.setText(info.name)
                    customPromptInput.setText(info.instruction)
                    customSaveButton.text = "Save changes to @${info.name}"
                    customNameInput.requestFocus()
                }
            })
            actions.addView(TextView(this).apply {
                text = "✕ Delete"
                setTextColor(warnText)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                isClickable = true
                contentDescription = "Delete @${info.name}"
                setOnClickListener {
                    Commands.removeCustom(this@MainActivity, info.name)
                    if (editingCustom == info.name) editingCustom = null
                    refreshCustom()
                    toast("Deleted @${info.name}")
                }
            })
            row.addView(actions)
            customList.addView(row)
        }
    }

    private fun isServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val expected = "$packageName/${CommandAccessibilityService::class.java.name}"
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    /** Simple wrapping row for chips (no external Flexbox dependency). */
    private class FlowLayout(context: android.content.Context) : ViewGroup(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val maxWidth = MeasureSpec.getSize(widthMeasureSpec) -
                paddingLeft - paddingRight
            var x = 0
            var y = 0
            var rowHeight = 0
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (child.visibility == GONE) continue
                measureChild(child, widthMeasureSpec, heightMeasureSpec)
                val lp = child.layoutParams as? MarginLayoutParams
                val childW = child.measuredWidth + (lp?.leftMargin ?: 0) +
                    (lp?.rightMargin ?: 0)
                val childH = child.measuredHeight + (lp?.topMargin ?: 0) +
                    (lp?.bottomMargin ?: 0)
                if (x > 0 && x + childW > maxWidth) {
                    x = 0
                    y += rowHeight
                    rowHeight = 0
                }
                x += childW
                rowHeight = maxOf(rowHeight, childH)
            }
            setMeasuredDimension(
                MeasureSpec.getSize(widthMeasureSpec),
                y + rowHeight + paddingTop + paddingBottom
            )
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val maxWidth = r - l - paddingLeft - paddingRight
            var x = paddingLeft
            var y = paddingTop
            var rowHeight = 0
            for (i in 0 until childCount) {
                val child: View = getChildAt(i)
                if (child.visibility == GONE) continue
                val lp = child.layoutParams as? MarginLayoutParams
                val leftMargin = lp?.leftMargin ?: 0
                val rightMargin = lp?.rightMargin ?: 0
                val topMargin = lp?.topMargin ?: 0
                val bottomMargin = lp?.bottomMargin ?: 0
                val childW = child.measuredWidth + leftMargin + rightMargin
                val childH = child.measuredHeight + topMargin + bottomMargin
                if (x > paddingLeft && x - paddingLeft + childW > maxWidth) {
                    x = paddingLeft
                    y += rowHeight
                    rowHeight = 0
                }
                child.layout(
                    x + leftMargin, y + topMargin,
                    x + leftMargin + child.measuredWidth,
                    y + topMargin + child.measuredHeight
                )
                x += childW
                rowHeight = maxOf(rowHeight, childH)
            }
        }

        override fun generateLayoutParams(attrs: android.util.AttributeSet?) =
            MarginLayoutParams(context, attrs)

        override fun generateDefaultLayoutParams() =
            MarginLayoutParams(WRAP_CONTENT, WRAP_CONTENT)

        override fun checkLayoutParams(p: LayoutParams?) = p is MarginLayoutParams
    }
}
