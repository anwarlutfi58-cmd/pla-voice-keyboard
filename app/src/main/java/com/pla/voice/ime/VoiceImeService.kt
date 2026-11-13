package com.pla.voice.ime

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.pla.voice.PlaApplication
import com.pla.voice.R
import com.pla.voice.data.VoiceEntry
import com.pla.voice.data.VoiceRepository
import com.pla.voice.smart.SmartTextProcessor
import com.pla.voice.translate.TranslationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class VoiceImeService : InputMethodService(), RecognitionListener {

    private var keyboardView: View? = null
    private var btnMic: Button? = null
    private var btnSpace: Button? = null
    private var btnBackspace: Button? = null
    private var btnEnter: Button? = null
    private var btnTranslate: Button? = null
    private var tvStatus: TextView? = null

    private var recognizer: SpeechRecognizer? = null
    private var isRecording = false
    private var isPasswordField = false
    private var currentPackage: String? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val repo: VoiceRepository by lazy {
        val app = application as PlaApplication
        VoiceRepository(app.database.voiceDao())
    }
    private lateinit var prefs: SharedPreferences

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    override fun onCreateInputView(): View {
        val view = layoutInflater.inflate(R.layout.keyboard_view, null)
        keyboardView = view
        btnMic = view.findViewById(R.id.btnMic)
        btnSpace = view.findViewById(R.id.btnSpace)
        btnBackspace = view.findViewById(R.id.btnBackspace)
        btnEnter = view.findViewById(R.id.btnEnter)
        btnTranslate = view.findViewById(R.id.btnTranslate)
        tvStatus = view.findViewById(R.id.tvStatus)

        btnMic?.setOnClickListener {
            if (isPasswordField) {
                setStatus(getString(R.string.status_error, "Kolom sandi tidak mendukung input suara"))
                return@setOnClickListener
            }
            if (isRecording) stopListeningManually() else startRecording()
        }
        btnSpace?.setOnClickListener { commitPlain(" ") }
        btnBackspace?.setOnClickListener {
            currentInputConnection?.sendKeyEvent(android.view.KeyEvent(
                android.view.KeyEvent.ACTION_DOWN,
                android.view.KeyEvent.KEYCODE_DEL
            ))
            currentInputConnection?.sendKeyEvent(android.view.KeyEvent(
                android.view.KeyEvent.ACTION_UP,
                android.view.KeyEvent.KEYCODE_DEL
            ))
        }
        btnEnter?.setOnClickListener { commitPlain("\n") }
        btnTranslate?.setOnClickListener { toggleTranslate() }

        refreshTranslateButton()
        setStatus(getString(R.string.status_idle))
        return view
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        currentPackage = attribute?.packageName
        isPasswordField = attribute?.let {
            it.inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD != 0 ||
            it.inputType and InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD != 0 ||
            it.inputType and InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD != 0
        } ?: false
        btnMic?.isEnabled = !isPasswordField
        if (isPasswordField) setStatus("Kolom sandi — input suara dinonaktifkan")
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
        super.onDestroy()
    }

    // ---------- Speech ----------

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

        val sourceLang = prefs.getString(KEY_SOURCE_LANG, "id") ?: "id"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, sourceLang)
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
    override fun onBeginningOfSpeech() { setStatus(getString(R.string.status_listening)) }
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() { setStatus(getString(R.string.status_processing)) }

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

        if (raw.isEmpty()) {
            setStatus(getString(R.string.status_no_speech))
            return
        }
        handleTranscription(raw)
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}

    // ---------- Processing ----------

    private fun handleTranscription(raw: String) {
        val translateEnabled = prefs.getBoolean(KEY_TRANSLATE_ENABLED, false)
        val sourceLang = prefs.getString(KEY_SOURCE_LANG, "id") ?: "id"
        val targetLang = prefs.getString(KEY_TARGET_LANG, "en") ?: "en"

        scope.launch {
            val processed = SmartTextProcessor.process(raw, emojiEnabled = true)

            if (!translateEnabled) {
                commitAndSave(raw, processed.text, processed.isQuestion, false, null)
                return@launch
            }

            setStatus(getString(R.string.status_translating))
            val translated = TranslationManager.translate(
                this@VoiceImeService, processed.text, sourceLang, targetLang
            )
            if (translated.isNullOrBlank()) {
                // fallback: kirim teks asli
                commitAndSave(raw, processed.text, processed.isQuestion, false, null)
                setStatus(getString(R.string.status_error, "terjemahan gagal, teks asli dikirim"))
            } else {
                commitAndSave(raw, translated, processed.isQuestion, true, targetLang)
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
        val ic: InputConnection = currentInputConnection ?: run {
            setStatus(getString(R.string.status_error, "kolom tidak fokus"))
            return
        }
        ic.commitText(finalText, 1)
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

    private fun commitPlain(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    // ---------- UI helpers ----------

    private fun setStatus(message: String) {
        tvStatus?.text = message
        tvStatus?.contentDescription = message
        tvStatus?.announceForAccessibility(message)
    }

    private fun toggleTranslate() {
        val newValue = !prefs.getBoolean(KEY_TRANSLATE_ENABLED, false)
        prefs.edit().putBoolean(KEY_TRANSLATE_ENABLED, newValue).apply()
        refreshTranslateButton()
        setStatus(if (newValue) "Terjemah aktif → ${prefs.getString(KEY_TARGET_LANG, "en")}" else "Terjemah dimatikan")
    }

    private fun refreshTranslateButton() {
        val enabled = prefs.getBoolean(KEY_TRANSLATE_ENABLED, false)
        btnTranslate?.text = if (enabled) {
            getString(R.string.btn_translate_on)
        } else {
            getString(R.string.btn_translate_off)
        }
        btnTranslate?.contentDescription = getString(R.string.cd_translate) +
                if (enabled) " — aktif" else " — mati"
    }

    companion object {
        const val PREFS = "pla_voice_prefs"
        const val KEY_TRANSLATE_ENABLED = "translate_enabled"
        const val KEY_TARGET_LANG = "target_lang"
        const val KEY_SOURCE_LANG = "source_lang"
    }
}