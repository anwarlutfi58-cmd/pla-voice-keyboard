package com.pla.voice.ime

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.pla.voice.MainActivity
import com.pla.voice.PlaApplication
import com.pla.voice.R
import com.pla.voice.data.EmojiRepository
import com.pla.voice.data.Prefs
import com.pla.voice.data.VoiceEntry
import com.pla.voice.data.VoiceRepository
import com.pla.voice.smart.AutoCorrect
import com.pla.voice.smart.SmartTextProcessor
import com.pla.voice.smart.SymbolPages
import com.pla.voice.smart.WordBank
import com.pla.voice.sound.SoundEngine
import com.pla.voice.translate.TranslationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class VoiceImeService : InputMethodService(), RecognitionListener {

    private enum class Panel { QWERTY, EMOJI, VOICE, SUGGEST, SETTINGS }

    private var symbolPage = 0

    private lateinit var prefs: Prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val repo by lazy { VoiceRepository((application as PlaApplication).database.voiceDao()) }

    private var rootView: KeyboardRootLayout? = null
    private var panelQwerty: View? = null
    private var panelEmoji: View? = null
    private var panelVoice: View? = null
    private var panelSuggest: View? = null
    private var panelSettings: View? = null
    private var tabBar: View? = null

    private var tabQwerty: TwoFingerButton? = null
    private var tabEmoji: TwoFingerButton? = null
    private var tabVoice: TwoFingerButton? = null
    private var tabSuggest: TwoFingerButton? = null
    private var tabSettings: TwoFingerButton? = null

    private var tvStatus: TextView? = null
    private var btnMic: TwoFingerButton? = null
    private var btnVoiceTranslate: TwoFingerButton? = null

    private var qwertyContainer: LinearLayout? = null
    private var numberRow: LinearLayout? = null

    private val letterButtons = mutableListOf<TwoFingerButton>()
    private val backspaceButtons = mutableListOf<TwoFingerButton>()

    private var emojiContainer: LinearLayout? = null
    private var emojiCategoryRow: LinearLayout? = null
    private var emojiScroll: ScrollView? = null
    private var currentEmojiCat = -1

    private var suggestContainer: LinearLayout? = null
    private var tvSuggestInfo: TextView? = null

    private var recognizer: SpeechRecognizer? = null
    private var isRecording = false
    private var isPasswordField = false
    private var currentPackage: String? = null
    private var currentPanel: Panel = Panel.QWERTY
    private var pendingPanel: Panel? = null

    private var audioFocusRequest: AudioFocusRequest? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastTypeTime = 0L
    private var isTranslatingTyping = false
    private val idleTranslateRunnable = Runnable { maybeTranslateTyping(idle = true) }

    private val settingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "com.pla.voice.SETTINGS_CHANGED") {
                try {
                    pendingPanel = currentPanel
                    setInputView(onCreateInputView())
                } catch (_: Exception) {}
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        WordBank.init(this)
        SoundEngine.init(this)
        SoundEngine.loadStyle(this, prefs.soundStyle)
        val filter = IntentFilter("com.pla.voice.SETTINGS_CHANGED")
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(settingsReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(settingsReceiver, filter)
    }

    override fun onCreateInputView(): View {
        try {
            val h = prefs.keyboardHeightPx()
            val root = layoutInflater.inflate(R.layout.keyboard_view, null) as KeyboardRootLayout
            root.forcedHeightPx = h
            rootView = root

            bindViews(root)
            panelEmoji?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            panelVoice?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            panelSuggest?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            panelSettings?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS

            btnMic?.contentDescription = getString(R.string.cd_record)
            tvStatus?.contentDescription = getString(R.string.status_idle)

            setupTabs()
            buildQwerty()
            buildEmojiCategories()
            buildEmojiGrid(currentEmojiCat)
            setupVoicePanel()
            setupSettingsPanel()
            applyVisibilitySettings()

            val panelToShow = pendingPanel ?: Panel.QWERTY
            pendingPanel = null
            switchPanel(panelToShow, announce = false)

            return root
        } catch (e: Throwable) {
            val tv = TextView(this)
            tv.text = "KEYBOARD ERROR:\n${e.message}\n\n${e.stackTraceToString()}"
            tv.setTextColor(Color.RED)
            tv.setBackgroundColor(Color.WHITE)
            tv.setPadding(32, 32, 32, 32)
            tv.textSize = 12f
            return tv
        }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        currentPackage = attribute?.packageName

        val variation = (attribute?.inputType ?: 0) and InputType.TYPE_MASK_VARIATION
        isPasswordField = variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD

        btnMic?.isEnabled = !isPasswordField
        if (isRecording && isPasswordField) {
            releaseRecognizer()
            abandonAudioFocus()
            isRecording = false
            btnMic?.text = getString(R.string.btn_record)
        }

        // PERBAIKAN: saat pindah percakapan / kolom teks baru (!restarting),
        // reset symbolPage ke 0 dan kembali ke huruf ABC.
        // Selama masih di percakapan yang sama (restarting=true),
        // symbolPage TETAP bertahan supaya bisa ketik banyak tanda baca.
        if (!restarting) {
            symbolPage = 0
            buildQwerty()
            switchPanel(Panel.QWERTY, announce = false)
        }

        tvStatus?.text = if (isPasswordField) getString(R.string.status_password) else getString(R.string.status_idle)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        mainHandler.removeCallbacks(idleTranslateRunnable)
        releaseRecognizer()
        abandonAudioFocus()
        isRecording = false
        btnMic?.text = getString(R.string.btn_record)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(idleTranslateRunnable)
        scope.cancel()
        releaseRecognizer()
        abandonAudioFocus()
        TranslationManager.release()
        SoundEngine.release()
        try { unregisterReceiver(settingsReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun bindViews(root: View) {
        panelQwerty = root.findViewById(R.id.panelQwerty)
        panelEmoji = root.findViewById(R.id.panelEmoji)
        panelVoice = root.findViewById(R.id.panelVoice)
        panelSuggest = root.findViewById(R.id.panelSuggest)
        panelSettings = root.findViewById(R.id.panelSettings)
        tabBar = root.findViewById(R.id.tabBar)
        tabQwerty = root.findViewById(R.id.tabQwerty)
        tabEmoji = root.findViewById(R.id.tabEmoji)
        tabVoice = root.findViewById(R.id.tabVoice)
        tabSuggest = root.findViewById(R.id.tabSuggest)
        tabSettings = root.findViewById(R.id.tabSettings)
        tvStatus = root.findViewById(R.id.tvStatus)
        btnMic = root.findViewById(R.id.btnMic)
        btnVoiceTranslate = root.findViewById(R.id.btnVoiceTranslate)
        qwertyContainer = root.findViewById(R.id.qwertyContainer)
        emojiContainer = root.findViewById(R.id.emojiContainer)
        emojiCategoryRow = root.findViewById(R.id.emojiCategoryRow)
        emojiScroll = root.findViewById(R.id.emojiScroll)
        suggestContainer = root.findViewById(R.id.suggestContainer)
        tvSuggestInfo = root.findViewById(R.id.tvSuggestInfo)

        root.findViewById<TwoFingerButton>(R.id.btnEmojiBack)?.apply {
            setupButtonProperties(this)
            requireDoubleTap = true
            contentDescription = getString(R.string.cd_emoji_back)
            onActionClick = { switchPanel(Panel.QWERTY) }
        }
        root.findViewById<TwoFingerButton>(R.id.btnEmojiDelete)?.apply {
            setupButtonProperties(this)
            contentDescription = getString(R.string.cd_backspace_char)
            onActionClick = { sendBackspace() }
        }
        root.findViewById<TwoFingerButton>(R.id.btnSuggestBack)?.apply {
            setupButtonProperties(this)
            requireDoubleTap = true
            contentDescription = getString(R.string.cd_emoji_back)
            onActionClick = { switchPanel(Panel.QWERTY) }
        }
    }

    private fun setupButtonProperties(btn: TwoFingerButton) {
        btn.soundEnabled = prefs.soundEnabled
        btn.soundVolume = prefs.soundVolume
        btn.vibrateEnabled = prefs.vibrate
        btn.vibrateDuration = prefs.vibrateDurationMs
        btn.touchSensitivity = prefs.touchSensitivity
    }

    private fun setupTabs() {
        tabQwerty?.let { setupButtonProperties(it); it.requireDoubleTap = true; it.onActionClick = { switchPanel(Panel.QWERTY) } }
        tabEmoji?.let { setupButtonProperties(it); it.requireDoubleTap = true; it.onActionClick = { switchPanel(Panel.EMOJI) } }
        tabVoice?.let { setupButtonProperties(it); it.requireDoubleTap = true; it.onActionClick = { switchPanel(Panel.VOICE) } }
        tabSuggest?.let { setupButtonProperties(it); it.requireDoubleTap = true; it.onActionClick = { openSuggestPanel() } }
        tabSettings?.let { setupButtonProperties(it); it.requireDoubleTap = true; it.onActionClick = { switchPanel(Panel.SETTINGS) } }
    }

    // ===== PANEL SARAN KATA =====

    private fun currentPrefix(): String {
        if (isPasswordField) return ""
        val before = try { currentInputConnection?.getTextBeforeCursor(30, 0)?.toString() ?: "" } catch (_: Exception) { "" }
        val m = Regex("([A-Za-z]+)$").find(before)
        return m?.groupValues?.get(1) ?: ""
    }

    private fun openSuggestPanel() {
        buildSuggestList()
        switchPanel(Panel.SUGGEST)
    }

    private fun buildSuggestList() {
        val container = suggestContainer ?: return
        container.removeAllViews()

        val prefix = currentPrefix()
        val words = mutableListOf<String>()

        if (prefix.isNotEmpty()) {
            words += WordBank.suggest(prefix, 30)
            tvSuggestInfo?.text = getString(R.string.suggest_prefix, prefix)
        } else {
            words += listOf("aku","yang","dan","sudah","bisa","mau","tidak","terima kasih",
                "saya","kami","mereka","untuk","dengan","dari","akan","lagi","juga",
                "ada","apa","siapa","kapan","kenapa","bagaimana","kalau","tapi",
                "karena","jadi","atau","ini","itu","sangat","lebih","paling")
            tvSuggestInfo?.text = getString(R.string.suggest_general)
        }

        val distinct = words.distinct().take(40)

        if (distinct.isEmpty()) {
            val info = TextView(this).apply {
                text = getString(R.string.suggest_empty)
                setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.text_secondary))
                textSize = 14f
                setPadding(dp(12), dp(16), dp(12), dp(16))
            }
            container.addView(info)
            return
        }

        for (word in distinct) {
            val btn = TwoFingerButton(this).apply {
                text = word
                textSize = 18f
                isAllCaps = false
                setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.text_primary))
                setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, R.color.bg_key))
                setPadding(dp(16), dp(12), dp(16), dp(12))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(4), dp(2), dp(4), dp(2))
                }
                contentDescription = getString(R.string.cd_suggest_word, word)
                setupButtonProperties(this)
                requireDoubleTap = true
                onActionClick = { applySuggestion(word) }
            }
            container.addView(btn)
        }
    }

    private fun applySuggestion(word: String) {
        val ic = currentInputConnection ?: return
        val prefix = currentPrefix()
        if (prefix.isNotEmpty()) ic.deleteSurroundingText(prefix.length, 0)
        val out = if (prefs.uppercase) { prefs.uppercase = false; refreshLetterLabels(); word.replaceFirstChar { it.uppercase() } } else word
        ic.commitText("$out ", 1)
        scope.launch(Dispatchers.IO) { WordBank.learn(out) }
        rootView?.announceForAccessibility("$out disisipkan")
        switchPanel(Panel.QWERTY)
    }

    // ===== PANEL & TOMBOL =====