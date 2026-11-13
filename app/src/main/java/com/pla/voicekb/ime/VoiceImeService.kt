package com.pla.voicekb.ime

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.pla.voicekb.PlaApplication
import com.pla.voicekb.R
import com.pla.voicekb.data.EmojiRepository
import com.pla.voicekb.data.Prefs
import com.pla.voicekb.data.VoiceEntry
import com.pla.voicekb.data.VoiceRepository
import com.pla.voicekb.smart.SmartTextProcessor
import com.pla.voicekb.translate.TranslationManager
import com.pla.voicekb.ui.HistoryActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class VoiceImeService : InputMethodService(), RecognitionListener {

    private enum class Panel { QWERTY, EMOJI, VOICE, SETTINGS }

    private lateinit var prefs: Prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val repo by lazy {
        VoiceRepository((application as PlaApplication).database.voiceDao())
    }

    private var rootView: GestureContainer? = null
    private var panelQwerty: View? = null
    private var panelEmoji: View? = null
    private var panelVoice: View? = null
    private var panelSettings: View? = null

    private var tabQwerty: Button? = null
    private var tabEmoji: Button? = null
    private var tabVoice: Button? = null
    private var tabSettings: Button? = null

    private var btnShift: Button? = null
    private var btnSpace: Button? = null
    private var btnBackspace: Button? = null
    private var btnEnter: Button? = null

    private var tvStatus: TextView? = null
    private var btnMic: Button? = null
    private var btnVoiceTranslate: Button? = null

    private var qwertyContainer: LinearLayout? = null
    private var numberRow: LinearLayout? = null
    private val letterButtons = mutableListOf<Button>()

    private var emojiContainer: LinearLayout? = null

    private var recognizer: SpeechRecognizer? = null
    private var isRecording = false
    private var isPasswordField = false
    private var currentPackage: String? = null
    private var currentPanel: Panel = Panel.QWERTY

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
    }

    override fun onCreateInputView(): View {
        val h = (prefs.keyboardHeightDp * resources.displayMetrics.density).toInt()
        val root = layoutInflater.inflate(R.layout.keyboard_view, null) as GestureContainer
        root.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h)
        rootView = root

        val am = getSystemService(AccessibilityManager::class.java)
        val talkbackOn = am?.isTouchExplorationEnabled == true
        root.gestureEnabled = !talkbackOn
        root.onSwipe = { dir -> handleSwipe(dir) }

        bindViews(root)
        setupTabs()
        setupBottomBar()
        buildQwerty()
        buildEmojiPanel()
        setupVoicePanel()
        setupSettingsPanel()
        applyNumberRowVisibility()
        switchPanel(Panel.QWERTY)
        return root
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        currentPackage = attribute?.packageName
        isPasswordField = attribute?.let { a ->
            (a.inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0 ||
                    (a.inputType and InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) != 0 ||
                    (a.inputType and InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) != 0
        } ?: false

        btnMic?.isEnabled = !isPasswordField
        if (isPasswordField) setStatus(getString(R.string.status_password))
        else if (!isRecording) setStatus(getString(R.string.status_idle))
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        releaseRecognizer()
        isRecording = false
        btnMic?.text = getString(R.string.btn_record)
        btnMic?.contentDescription = getString(R.string.cd_record)
    }

    override fun onDestroy() {
        scope.cancel()
        releaseRecognizer()
        TranslationManager.release()
        super.onDestroy()
    }

    private fun bindViews(root: View) {
        panelQwerty = root.findViewById(R.id.panelQwerty)
        panelEmoji = root.findViewById(R.id.panelEmoji)
        panelVoice = root.findViewById(R.id.panelVoice)
        panelSettings = root.findViewById(R.id.panelSettings)

        tabQwerty = root.findViewById(R.id.tabQwerty)
        tabEmoji = root.findViewById(R.id.tabEmoji)
        tabVoice = root.findViewById(R.id.tabVoice)
        tabSettings = root.findViewById(R.id.tabSettings)

        btnSpace = root.findViewById(R.id.btnSpace)
        btnBackspace = root.findViewById(R.id.btnBackspace)
        btnEnter = root.findViewById(R.id.btnEnter)

        tvStatus = root.findViewById(R.id.tvStatus)
        btnMic = root.findViewById(R.id.btnMic)
        btnVoiceTranslate = root.findViewById(R.id.btnVoiceTranslate)

        qwertyContainer = root.findViewById(R.id.qwertyContainer)
        emojiContainer = root.findViewById(R.id.emojiContainer)
    }

    private fun setupTabs() {
        tabQwerty?.setOnClickListener { switchPanel(Panel.QWERTY) }
        tabEmoji?.setOnClickListener { switchPanel(Panel.EMOJI) }
        tabVoice?.setOnClickListener { switchPanel(Panel.VOICE) }
        tabSettings?.setOnClickListener { switchPanel(Panel.SETTINGS) }
    }

    private fun setupBottomBar() {
        btnSpace?.setOnClickListener { commitPlain(" "); vibrateIfEnabled() }
        btnBackspace?.setOnClickListener { sendBackspace(); vibrateIfEnabled() }
        btnEnter?.setOnClickListener { commitPlain("\n"); vibrateIfEnabled() }
    }

    private fun switchPanel(panel: Panel) {
        currentPanel = panel
        panelQwerty?.visibility = if (panel == Panel.QWERTY) View.VISIBLE else View.GONE
        panelEmoji?.visibility = if (panel == Panel.EMOJI) View.VISIBLE else View.GONE
        panelVoice?.visibility = if (panel == Panel.VOICE) View.VISIBLE else View.GONE
        panelSettings?.visibility = if (panel == Panel.SETTINGS) View.VISIBLE else View.GONE

        highlightTab(tabQwerty, panel == Panel.QWERTY)
        highlightTab(tabEmoji, panel == Panel.EMOJI)
        highlightTab(tabVoice, panel == Panel.VOICE)
        highlightTab(tabSettings, panel == Panel.SETTINGS)

        val announcement = when (panel) {
            Panel.QWERTY -> "Panel keyboard huruf"
            Panel.EMOJI -> "Panel emoji"
            Panel.VOICE -> "Panel rekam suara"
            Panel.SETTINGS -> "Panel pengaturan"
        }
        rootView?.announceForAccessibility(announcement)
    }

    private fun highlightTab(btn: Button?, active: Boolean) {
        btn?.setBackgroundColor(
            ContextCompat.getColor(
                this,
                if (active) R.color.bg_tab_active else R.color.bg_tab_inactive
            )
        )
    }

    private fun handleSwipe(dir: GestureContainer.Direction) {
        val next = when (dir) {
            GestureContainer.Direction.LEFT,
            GestureContainer.Direction.RIGHT -> {
                when (currentPanel) {
                    Panel.QWERTY -> Panel.EMOJI
                    Panel.EMOJI -> Panel.QWERTY
                    else -> currentPanel
                }
            }
            GestureContainer.Direction.UP -> Panel.VOICE
            GestureContainer.Direction.DOWN -> Panel.SETTINGS
        }
        if (next != currentPanel) switchPanel(next)
    }

    private fun buildQwerty() {
        val container = qwertyContainer ?: return
        container.removeAllViews()
        letterButtons.clear()

        numberRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
            )
        }
        for (n in listOf("1","2","3","4","5","6","7","8","9","0")) {
            numberRow?.addView(makeKey(n) { commitPlain(n); vibrateIfEnabled() })
        }
        container.addView(numberRow)

        val rows = listOf(
            listOf("q","w","e","r","t","y","u","i","o","p"),
            listOf("a","s","d","f","g","h","j","k","l"),
            listOf("SHIFT","z","x","c","v","b","n","m")
        )
        for (row in rows) {
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
                )
                setPadding(0, dp(2), 0, dp(2))
            }
            for (label in row) {
                if (label == "SHIFT") {
                    val shift = makeKey(getString(R.string.btn_shift)) {
                        toggleShift()
                        vibrateIfEnabled()
                    }
                    shift.contentDescription = getString(R.string.cd_shift)
                    btnShift = shift
                    rowView.addView(shift)
                } else {
                    val b = makeKey(label) {
                        val text = if (prefs.uppercase) label.uppercase() else label
                        commitPlain(text)
                        if (prefs.uppercase) {
                            prefs.uppercase = false
                            refreshLetterLabels()
                        }
                        vibrateIfEnabled()
                    }
                    letterButtons.add(b)
                    rowView.addView(b)
                }
            }
            container.addView(rowView)
        }
        refreshLetterLabels()
    }

    private fun makeKey(label: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.textSize = 18f
        b.isAllCaps = false
        b.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        b.backgroundTintList = ContextCompat.getColorStateList(this, R.color.bg_key)
        b.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            .apply { setMargins(dp(2), 0, dp(2), 0) }
        b.contentDescription = label
        b.setOnClickListener { onClick() }
        return b
    }

    private fun toggleShift() {
        prefs.uppercase = !prefs.uppercase
        refreshLetterLabels()
        rootView?.announceForAccessibility(
            if (prefs.uppercase) "Huruf besar" else "Huruf kecil"
        )
    }

    private fun refreshLetterLabels() {
        letterButtons.forEach { b ->
            val base = b.contentDescription.toString()
            b.text = if (prefs.uppercase) base.uppercase() else base
        }
    }

    private fun applyNumberRowVisibility() {
        numberRow?.visibility = if (prefs.showNumberRow) View.VISIBLE else View.GONE
    }

    private fun buildEmojiPanel() {
        val container = emojiContainer ?: return
        container.removeAllViews()

        addEmojiSection(container, "Wajah", EmojiRepository.faces)
        addEmojiSection(container, "Tangan", EmojiRepository.hands)
        addEmojiSection(container, "Hati", EmojiRepository.hearts)
        addEmojiSection(container, "Simbol", EmojiRepository.symbols)
    }

    private fun addEmojiSection(parent: LinearLayout, title: String, emojis: List<String>) {
        val header = TextView(this).apply {
            text = title
            setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.green_primary))
            textSize = 13f
            setPadding(dp(8), dp(8), dp(8), dp(4))
            contentDescription = "Kategori $title"
        }
        parent.addView(header)

        val cols = 6
        var i = 0
        while (i < emojis.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
                )
            }
            for (j in 0 until cols) {
                if (i + j < emojis.size) {
                    val emoji = emojis[i + j]
                    val b = Button(this).apply {
                        text = emoji
                        textSize = 22f
                        isAllCaps = false
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                            .apply { setMargins(dp(2), 0, dp(2), 0) }
                        backgroundTintList = ContextCompat.getColorStateList(
                            this@VoiceImeService, R.color.bg_key
                        )
                        contentDescription = EmojiRepository.describe(emoji)
                        setOnClickListener {
                            commitPlain(emoji)
                            vibrateIfEnabled()
                            rootView?.announceForAccessibility("$emoji disisipkan")
                        }
                    }
                    row.addView(b)
                } else {
                    val spacer = View(this)
                    spacer.layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                    row.addView(spacer)
                }
            }
            parent.addView(row)
            i += cols
        }
    }

    private fun setupVoicePanel() {
        btnMic?.setOnClickListener {
            if (isPasswordField) {
                setStatus(getString(R.string.status_password))
                return@setOnClickListener
            }
            if (isRecording) stopListeningManually() else startRecording()
        }
        btnVoiceTranslate?.setOnClickListener {
            prefs.translate = !prefs.translate
            refreshVoiceTranslateBtn()
        }
        refreshVoiceTranslateBtn()
    }

    private fun refreshVoiceTranslateBtn() {
        btnVoiceTranslate?.text = getString(R.string.settings_translate) +
                if (prefs.translate) " ✔" else " ✘"
        btnVoiceTranslate?.contentDescription = getString(R.string.settings_translate) +
                if (prefs.translate) " aktif" else " mati"
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

    private fun startRecording() {
        if (!hasMicPermission()) {
            setStatus(getString(R.string.status_permission))
            Toast.makeText(this, getString(R.string.status_permission), Toast.LENGTH_LONG).show()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setStatus(getString(R.string.status_error, "Pengenal suara tidak tersedia"))
            return
        }

        releaseRecognizer()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(this)
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.sourceLang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        try {
            recognizer?.startListening(intent)
            isRecording = true
            btnMic?.text = getString(R.string.btn_stop)
            btnMic?.contentDescription = getString(R.string.cd_stop)
            setStatus(getString(R.string.status_listening))
        } catch (e: Exception) {
            setStatus(getString(R.string.status_error, e.message ?: "tidak diketahui"))
            releaseRecognizer()
        }
    }

    private fun stopListeningManually() {
        try { recognizer?.stopListening() } catch (_: Exception) {}
        setStatus(getString(R.string.status_processing))
    }

    private fun releaseRecognizer() {
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {}
        recognizer = null
    }

    override fun onReadyForSpeech(params: Bundle?) { setStatus(getString(R.string.status_listening)) }
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() { setStatus(getString(R.string.status_processing)) }
    override fun onEvent(eventType: Int, params: Bundle?) {}

    override fun onError(error: Int) {
        isRecording = false
        btnMic?.text = getString(R.string.btn_record)
        btnMic?.contentDescription = getString(R.string.cd_record)
        val msg = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> getString(R.string.status_no_speech)
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> getString(R.string.status_permission)
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> getString(R.string.status_error, "jaringan")
            else -> getString(R.string.status_error, "kode $error")
        }
        setStatus(msg)
        releaseRecognizer()
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val text = partialResults
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()?.trim()
        if (!text.isNullOrEmpty()) setStatus("Mendengar: $text")
    }

    override fun onResults(results: Bundle?) {
        isRecording = false
        btnMic?.text = getString(R.string.btn_record)
        btnMic?.contentDescription = getString(R.string.cd_record)
        val raw = results
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()?.trim().orEmpty()
        releaseRecognizer()
        if (raw.isEmpty()) { setStatus(getString(R.string.status_no_speech)); return }
        handleTranscription(raw)
    }

    private fun handleTranscription(raw: String) {
        scope.launch {
            val processed = SmartTextProcessor.process(
                raw,
                emojiEnabled = prefs.autoEmoji,
                punctEnabled = prefs.autoPunct
            )
            if (!prefs.translate) {
                commitAndSave(raw, processed.text, processed.isQuestion, false, null)
                return@launch
            }
            setStatus(getString(R.string.status_translating))
            val translated = TranslationManager.translate(
                processed.text, prefs.sourceLang, prefs.targetLang
            )
            if (translated.isNullOrBlank()) {
                commitAndSave(raw, processed.text, processed.isQuestion, false, null)
                setStatus(getString(R.string.status_error, "terjemahan gagal, teks asli dikirim"))
            } else {
                commitAndSave(raw, translated, processed.isQuestion, true, prefs.targetLang)
            }
        }
    }

    private fun commitAndSave(
        raw: String,
        finalText: String,
        isQuestion: Boolean,
        translated: Boolean,
        targetLang: String?
    ) {
        currentInputConnection?.commitText(finalText, 1)
        setStatus("✔ $finalText")
        scope.launch(Dispatchers.IO) {
            try {
                repo.save(
                    VoiceEntry(
                        timestamp = System.currentTimeMillis(),
                        rawText = raw,
                        finalText = finalText,
                        isQuestion = isQuestion,
                        translated = translated,
                        targetLang = targetLang,
                        committedToPackage = currentPackage
                    )
                )
            } catch (_: Exception) {}
        }
    }

    private fun setupSettingsPanel() {
        val p = panelSettings ?: return
        val swNumber = p.findViewById<Switch>(R.id.swNumberRow)
        val swEmoji = p.findViewById<Switch>(R.id.swAutoEmoji)
        val swPunct = p.findViewById<Switch>(R.id.swAutoPunct)
        val swTranslate = p.findViewById<Switch>(R.id.swTranslate)
        val swVibrate = p.findViewById<Switch>(R.id.swVibrate)
        val spSource = p.findViewById<Spinner>(R.id.spSourceLang)
        val spTarget = p.findViewById<Spinner>(R.id.spTargetLang)
        val btnHeightSmall = p.findViewById<Button>(R.id.btnHeightSmall)
        val btnHeightMedium = p.findViewById<Button>(R.id.btnHeightMedium)
        val btnHeightLarge = p.findViewById<Button>(R.id.btnHeightLarge)
        val btnOpenHistory = p.findViewById<Button>(R.id.btnOpenHistory)
        val btnOpenSystem = p.findViewById<Button>(R.id.btnOpenSystem)

        swNumber.isChecked = prefs.showNumberRow
        swEmoji.isChecked = prefs.autoEmoji
        swPunct.isChecked = prefs.autoPunct
        swTranslate.isChecked = prefs.translate
        swVibrate.isChecked = prefs.vibrate

        swNumber.setOnCheckedChangeListener { _, checked ->
            prefs.showNumberRow = checked
            applyNumberRowVisibility()
        }
        swEmoji.setOnCheckedChangeListener { _, checked -> prefs.autoEmoji = checked }
        swPunct.setOnCheckedChangeListener { _, checked -> prefs.autoPunct = checked }
        swTranslate.setOnCheckedChangeListener { _, checked ->
            prefs.translate = checked
            refreshVoiceTranslateBtn()
        }
        swVibrate.setOnCheckedChangeListener { _, checked -> prefs.vibrate = checked }

        btnHeightSmall.setOnClickListener { setKeyboardHeight(320) }
        btnHeightMedium.setOnClickListener { setKeyboardHeight(380) }
        btnHeightLarge.setOnClickListener { setKeyboardHeight(460) }

        val langs = TranslationManager.languages
        val labels = langs.map { "${it.second} (${it.first})" }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        spSource.adapter = adapter
        spTarget.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)

        spSource.setSelection(langs.indexOfFirst { it.first == prefs.sourceLang }.coerceAtLeast(0))
        spTarget.setSelection(langs.indexOfFirst { it.first == prefs.targetLang }.coerceAtLeast(0))

        spSource.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long
            ) { prefs.sourceLang = langs[position].first }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
        spTarget.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long
            ) { prefs.targetLang = langs[position].first }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        btnOpenHistory.setOnClickListener {
            val i = Intent(this, HistoryActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        }
        btnOpenSystem.setOnClickListener {
            val i = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        }
    }

    private fun setKeyboardHeight(dpValue: Int) {
        prefs.keyboardHeightDp = dpValue
        rootView?.layoutParams = rootView?.layoutParams?.also {
            it.height = dp(dpValue)
        }
        rootView?.requestLayout()
        rootView?.announceForAccessibility("Tinggi keyboard diatur ke $dpValue")
    }

    private fun setStatus(message: String) {
        tvStatus?.text = message
        tvStatus?.contentDescription = message
        tvStatus?.announceForAccessibility(message)
    }

    private fun commitPlain(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun sendBackspace() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
    }

    private fun vibrateIfEnabled() {
        if (!prefs.vibrate) return
        try {
            val v = getSystemService(Vibrator::class.java)
            if (v != null && v.hasVibrator()) {
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    v.vibrate(VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(15)
                }
            }
        } catch (_: Exception) {}
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}