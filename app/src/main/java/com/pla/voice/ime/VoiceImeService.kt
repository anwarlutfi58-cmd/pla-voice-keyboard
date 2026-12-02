package com.pla.voice.ime

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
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
import android.widget.FrameLayout
import android.widget.ImageView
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
import kotlinx.coroutines.withContext
import java.io.File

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

    // Pembelajaran koreksi: koreksi terakhir menunggu vonis pengguna.
    // Diterima bila kata berikutnya selesai; ditolak bila segera dihapus
    // lalu kata asalnya diketik ulang.
    private var pendingCorrection: Pair<String, String>? = null
    private var deletedCorrection: Pair<String, String>? = null
    // Generasi terjemahan: ketikan baru membatalkan hasil terjemahan lama.
    private var translateGeneration = 0
    private var bgImageView: ImageView? = null
    // Semua tombol yang sudah diberi properti dari Prefs, agar propertinya
    // (saklar/volume bunyi, getar, sensitivitas) bisa dibaca ULANG dari
    // Prefs setiap keyboard dibuka — bukan hanya saat input view dibuat.
    private val propButtons = mutableListOf<TwoFingerButton>()
    // Pengumuman "bahasa sumber = tujuan" maksimal sekali per sesi masukan.
    private var sameLangAnnounced = false

    private val settingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "com.pla.voice.SETTINGS_CHANGED") {
                try { pendingPanel = currentPanel; setInputView(onCreateInputView()) } catch (_: Exception) {}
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
            propButtons.clear()
            bindViews(root)
            // Muat ulang gaya suara aktif tiap input view dibuat (termasuk
            // setelah pengaturan berubah), bukan hanya saat service dibuat.
            SoundEngine.loadStyle(this, prefs.soundStyle)
            applyKeyboardBackground(root)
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
            tv.setTextColor(Color.RED); tv.setBackgroundColor(Color.WHITE)
            tv.setPadding(32, 32, 32, 32); tv.textSize = 12f
            return tv
        }
    }

    // PERBAIKAN: symbolPage hanya reset saat keyboard BENAR-BENAR DITUTUP lalu dibuka lagi
    // Bukan saat pindah kolom teks dalam aplikasi yang sama (restarting = true)
    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        // Segarkan properti semua tombol langsung dari Prefs (sumber
        // kebenaran tunggal yang sama dengan yang ditulis layar
        // pengaturan): saklar/volume/gaya bunyi yang diubah pengguna
        // tidak mungkin basi di tombol.
        propButtons.forEach { setupButtonProperties(it) }
        if (!restarting) sameLangAnnounced = false
        currentPackage = attribute?.packageName
        val variation = (attribute?.inputType ?: 0) and InputType.TYPE_MASK_VARIATION
        isPasswordField = variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        btnMic?.isEnabled = !isPasswordField
        if (isRecording && isPasswordField) { releaseRecognizer(); abandonAudioFocus(); isRecording = false; btnMic?.text = getString(R.string.btn_record) }
        // Hanya reset ke huruf kalau BUKAN restart (keyboard benar-benar baru dibuka)
        if (!restarting) {
            symbolPage = 0
            switchPanel(Panel.QWERTY, announce = false)
        }
        tvStatus?.text = if (isPasswordField) getString(R.string.status_password) else getString(R.string.status_idle)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        mainHandler.removeCallbacks(idleTranslateRunnable); releaseRecognizer(); abandonAudioFocus()
        isRecording = false; btnMic?.text = getString(R.string.btn_record)
        // Simpan posisi simbol saat ini agar tetap saat dibuka lagi dalam sesi yang sama
        // Reset hanya terjadi di onStartInput(!restarting)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(idleTranslateRunnable); scope.cancel(); releaseRecognizer(); abandonAudioFocus()
        TranslationManager.release(); SoundEngine.release()
        try { unregisterReceiver(settingsReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun bindViews(root: View) {
        panelQwerty = root.findViewById(R.id.panelQwerty); panelEmoji = root.findViewById(R.id.panelEmoji)
        panelVoice = root.findViewById(R.id.panelVoice); panelSuggest = root.findViewById(R.id.panelSuggest)
        panelSettings = root.findViewById(R.id.panelSettings); tabBar = root.findViewById(R.id.tabBar)
        tabQwerty = root.findViewById(R.id.tabQwerty); tabEmoji = root.findViewById(R.id.tabEmoji)
        tabVoice = root.findViewById(R.id.tabVoice); tabSuggest = root.findViewById(R.id.tabSuggest)
        tabSettings = root.findViewById(R.id.tabSettings); tvStatus = root.findViewById(R.id.tvStatus)
        btnMic = root.findViewById(R.id.btnMic); btnVoiceTranslate = root.findViewById(R.id.btnVoiceTranslate)
        qwertyContainer = root.findViewById(R.id.qwertyContainer); emojiContainer = root.findViewById(R.id.emojiContainer)
        emojiCategoryRow = root.findViewById(R.id.emojiCategoryRow); emojiScroll = root.findViewById(R.id.emojiScroll)
        suggestContainer = root.findViewById(R.id.suggestContainer); tvSuggestInfo = root.findViewById(R.id.tvSuggestInfo)
        root.findViewById<TwoFingerButton>(R.id.btnEmojiBack)?.apply { setupButtonProperties(this); requireDoubleTap = true; contentDescription = getString(R.string.cd_emoji_back); onActionClick = { switchPanel(Panel.QWERTY) } }
        root.findViewById<TwoFingerButton>(R.id.btnEmojiDelete)?.apply { setupButtonProperties(this); contentDescription = getString(R.string.cd_backspace_char); repeatOnHold = true; onActionClick = { sendBackspace() } }
        root.findViewById<TwoFingerButton>(R.id.btnSuggestBack)?.apply { setupButtonProperties(this); requireDoubleTap = true; contentDescription = getString(R.string.cd_emoji_back); onActionClick = { switchPanel(Panel.QWERTY) } }
    }

    /**
     * Pasang foto latar pilihan pengguna sebagai lapisan paling belakang
     * keyboard, dengan lapisan panel semi-transparan di atasnya supaya
     * tombol tetap terbaca. Bila tidak ada foto / berkas rusak, latar
     * bawaan @color/bg_panel dari XML dipakai seperti sebelumnya.
     */
    // Cache bitmap latar: decode JPEG hanya saat path berubah, bukan
    // setiap onCreateInputView (decode di main thread ikut membebani
    // saat keyboard dibuka / pengaturan berubah).
    private var cachedBgPath: String? = null
    private var cachedBgBitmap: android.graphics.Bitmap? = null

    private fun applyKeyboardBackground(root: KeyboardRootLayout) {
        bgImageView = null
        val path = prefs.keyboardBackgroundPath ?: return
        val file = File(path)
        if (!file.exists()) return
        try {
            val bmp: android.graphics.Bitmap
            val cached = cachedBgBitmap
            if (cached != null && cachedBgPath == path && !cached.isRecycled) {
                bmp = cached
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while ((bounds.outWidth / sample) > 1440 || (bounds.outHeight / sample) > 1440) sample *= 2
                bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return
                cachedBgPath = path
                cachedBgBitmap = bmp
            }
            val iv = ImageView(this).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val scrim = View(this).apply {
                setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, R.color.bg_panel))
                alpha = 0.72f
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            root.addView(iv, 0)
            root.addView(scrim, 1)
            root.setBackgroundColor(Color.TRANSPARENT)
            bgImageView = iv
        } catch (_: Exception) {}
    }

    private fun setupButtonProperties(btn: TwoFingerButton) {
        btn.soundEnabled = prefs.soundEnabled; btn.soundVolume = prefs.soundVolume
        btn.vibrateEnabled = prefs.vibrate; btn.vibrateDuration = prefs.vibrateDurationMs
        btn.touchSensitivity = prefs.touchSensitivity
        if (btn !in propButtons) propButtons.add(btn)
    }

    private fun setupTabs() {
        tabQwerty?.let { setupButtonProperties(it); it.requireDoubleTap = true; it.onActionClick = { switchPanel(Panel.QWERTY) } }
        tabEmoji?.let { setupButtonProperties(it); it.requireDoubleTap = true; it.onActionClick = { switchPanel(Panel.EMOJI) } }
        tabVoice?.let { setupButtonProperties(it); it.requireDoubleTap = true; it.onActionClick = { switchPanel(Panel.VOICE) } }
        tabSuggest?.let { setupButtonProperties(it); it.requireDoubleTap = true; it.onActionClick = { openSuggestPanel() } }
        tabSettings?.let { setupButtonProperties(it); it.requireDoubleTap = true; it.onActionClick = { switchPanel(Panel.SETTINGS) } }
    }

    private fun currentPrefix(): String {
        if (isPasswordField) return ""
        val before = try { currentInputConnection?.getTextBeforeCursor(30, 0)?.toString() ?: "" } catch (_: Exception) { "" }
        return Regex("([A-Za-z]+)$").find(before)?.groupValues?.get(1) ?: ""
    }

    private fun openSuggestPanel() { buildSuggestList(); switchPanel(Panel.SUGGEST) }

    private fun buildSuggestList() {
        val container = suggestContainer ?: return; container.removeAllViews()
        val prefix = currentPrefix()
        if (prefix.isNotEmpty()) tvSuggestInfo?.text = getString(R.string.suggest_prefix, prefix)
        else tvSuggestInfo?.text = getString(R.string.suggest_general)
        // PERBAIKAN DELAY RONDE 3: perhitungan saran (pemindaian kamus
        // WordBank) dipindah ke thread latar; panel tampil seketika dan
        // daftar tombol dibangun kembali di main thread begitu hasil
        // siap, bukan memblokir main thread saat panel dibuka.
        scope.launch {
            val words = withContext(Dispatchers.Default) {
                if (prefix.isNotEmpty()) WordBank.suggest(prefix, 30)
                else listOf("aku","yang","dan","sudah","bisa","mau","tidak","terima kasih","saya","kami","mereka","untuk","dengan","dari","akan","lagi","juga","ada","apa","siapa","kapan","kenapa","bagaimana","kalau","tapi","karena","jadi","atau","ini","itu","sangat","lebih","paling")
            }
            if (suggestContainer !== container) return@launch // panel sudah dibangun ulang
            container.removeAllViews()
            val distinct = words.distinct().take(40)
            if (distinct.isEmpty()) { container.addView(TextView(this@VoiceImeService).apply { text = getString(R.string.suggest_empty); setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.text_secondary)); textSize = 14f; setPadding(dp(12), dp(16), dp(12), dp(16)) }); return@launch }
            for (word in distinct) {
                container.addView(TwoFingerButton(this@VoiceImeService).apply {
                    text = word; textSize = 18f; isAllCaps = false
                    setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.text_primary))
                    setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, R.color.bg_key))
                    setPadding(dp(16), dp(12), dp(16), dp(12))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(2), dp(4), dp(2)) }
                    contentDescription = getString(R.string.cd_suggest_word, word)
                    setupButtonProperties(this); requireDoubleTap = true; onActionClick = { applySuggestion(word) }
                })
            }
        }
    }

    private fun applySuggestion(word: String) {
        val ic = currentInputConnection ?: return; val prefix = currentPrefix()
        val out = if (prefs.uppercase) { prefs.uppercase = false; refreshLetterLabels(); word.replaceFirstChar { it.uppercase() } } else word
        // Batch edit: hapus + sisip dikirim sebagai satu paket ke editor
        // (mengurangi panggilan IPC antar-proses pada jalur ketukan).
        ic.beginBatchEdit()
        try {
            if (prefix.isNotEmpty()) ic.deleteSurroundingText(prefix.length, 0)
            ic.commitText("$out ", 1)
        } finally { ic.endBatchEdit() }
        scope.launch(Dispatchers.IO) { WordBank.noteSuggestionPicked(out) }
        rootView?.announceForAccessibility("$out disisipkan"); switchPanel(Panel.QWERTY)
    }

    private fun switchPanel(panel: Panel, announce: Boolean = true) {
        currentPanel = panel
        panelQwerty?.visibility = if (panel == Panel.QWERTY) View.VISIBLE else View.GONE
        panelEmoji?.apply { visibility = if (panel == Panel.EMOJI) View.VISIBLE else View.GONE; importantForAccessibility = if (panel == Panel.EMOJI) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        panelVoice?.apply { visibility = if (panel == Panel.VOICE) View.VISIBLE else View.GONE; importantForAccessibility = if (panel == Panel.VOICE) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        panelSuggest?.apply { visibility = if (panel == Panel.SUGGEST) View.VISIBLE else View.GONE; importantForAccessibility = if (panel == Panel.SUGGEST) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        panelSettings?.apply { visibility = if (panel == Panel.SETTINGS) View.VISIBLE else View.GONE; importantForAccessibility = if (panel == Panel.SETTINGS) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        highlightTab(tabQwerty, panel == Panel.QWERTY); highlightTab(tabEmoji, panel == Panel.EMOJI)
        highlightTab(tabVoice, panel == Panel.VOICE); highlightTab(tabSuggest, panel == Panel.SUGGEST); highlightTab(tabSettings, panel == Panel.SETTINGS)
        if (announce) { rootView?.announceForAccessibility(when (panel) { Panel.QWERTY -> "Panel huruf"; Panel.EMOJI -> "Panel emoji"; Panel.VOICE -> "Panel suara"; Panel.SUGGEST -> "Panel saran kata"; Panel.SETTINGS -> "Panel pengaturan" }) }
    }

    private fun highlightTab(btn: TwoFingerButton?, active: Boolean) { btn?.setBackgroundColor(ContextCompat.getColor(this, if (active) R.color.bg_tab_active else R.color.bg_tab_inactive)) }

    private fun buildQwerty() {
        val container = qwertyContainer ?: return; container.removeAllViews(); letterButtons.clear(); backspaceButtons.clear()
        // PERBAIKAN TINGGI: slot baris atas SELALU disediakan. Halaman huruf
        // dan semua halaman simbol kini sama-sama 5 baris (slot atas + 3 baris
        // isi + baris bawah), jadi tinggi tombol tidak berubah dan baris
        // bawah tidak melonjak saat membuka tanda baca. Di halaman simbol,
        // baris simbol pertama menempati slot atas sehingga numberRow GONE;
        // di halaman huruf tanpa baris angka, slotnya INVISIBLE (dikosongkan,
        // bukan dihilangkan).
        numberRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f); visibility = when { symbolPage != 0 -> View.GONE; prefs.showNumberRow -> View.VISIBLE; else -> View.INVISIBLE } }
        for (n in listOf("1","2","3","4","5","6","7","8","9","0")) numberRow?.addView(createButton(n, prefs.textSizeSp.toFloat(), 1f) { typeChar(n) })
        container.addView(numberRow)
        when (symbolPage) {
            0 -> { container.addView(createKeyRow(listOf("q","w","e","r","t","y","u","i","o","p"))); container.addView(createKeyRow(listOf("a","s","d","f","g","h","j","k","l"), 0.5f)); container.addView(createKeyRow(listOf("SHIFT","z","x","c","v","b","n","m","BACKSPACE"))) }
            1 -> { for (r in SymbolPages.page1) container.addView(createKeyRow(r)); container.addView(createSymbolShiftRow()) }
            2 -> { for (r in SymbolPages.page2) container.addView(createKeyRow(r)); container.addView(createSymbolShiftRow()) }
            else -> { for (r in SymbolPages.page3) container.addView(createKeyRow(r)); container.addView(createSymbolShiftRow()) }
        }
        container.addView(createBottomRow()); refreshLetterLabels(); refreshBackspaceDescription()
    }

    private fun createSymbolShiftRow(): GestureContainer {
        val row = GestureContainer(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f); setPadding(dp(2), dp(4), dp(2), dp(4)); slideEnabled = false }
        row.addView(createButton(getString(R.string.btn_shift), prefs.textSizeSp.toFloat(), 1.5f) { toggleShift() })
        row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 7f) })
        val bs = createButton(getString(R.string.btn_backspace), prefs.textSizeSp.toFloat(), 1.5f) { sendBackspace() }; bs.repeatOnHold = true; backspaceButtons.add(bs); row.addView(bs); return row
    }

    private fun createKeyRow(labels: List<String>, sideSpacerWeight: Float = 0f): GestureContainer {
        val row = GestureContainer(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f); setPadding(dp(2), dp(4), dp(2), dp(4)); slideEnabled = prefs.touchSensitivity >= 2 && symbolPage == 0 }
        if (sideSpacerWeight > 0f) row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, sideSpacerWeight) })
        for (label in labels) {
            val btn = createButton(label = when (label) { "SHIFT" -> getString(R.string.btn_shift); "BACKSPACE" -> getString(R.string.btn_backspace); else -> label }, textSize = prefs.textSizeSp.toFloat(), weight = 1f, action = { when (label) { "SHIFT" -> toggleShift(); "BACKSPACE" -> sendBackspace(); else -> typeChar(label) } })
            if (label == "BACKSPACE") { btn.repeatOnHold = true; backspaceButtons.add(btn) } else if (label != "SHIFT" && symbolPage == 0) letterButtons.add(btn)
            row.addView(btn)
        }
        if (sideSpacerWeight > 0f) row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, sideSpacerWeight) }); return row
    }

    // PERBAIKAN: TIDAK auto-return ke ABC setelah ketik simbol
    // Tetap di mode simbol sampai pengguna tekan tombol ABC sendiri
    // atau keyboard ditutup lalu dibuka lagi (onStartInput !restarting)
    private fun typeChar(label: String) {
        if (symbolPage == 0) {
            val text = if (prefs.uppercase) label.uppercase() else label
            commitPlain(text)
            if (prefs.uppercase) { prefs.uppercase = false; refreshLetterLabels() }
        } else {
            commitPlain(label)
            // Tidak lagi auto-return, tetap di halaman simbol yang sama
        }
        noteTyped()
    }

    private fun createBottomRow(): GestureContainer {
        val row = GestureContainer(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f); setPadding(dp(2), dp(4), dp(2), dp(4)); slideEnabled = false }
        val modeLabel = when (symbolPage) { 0 -> "?123"; 1 -> "=\\<"; 2 -> "§±←"; else -> "ABC" }
        row.addView(createButton(modeLabel, prefs.textSizeSp.toFloat() - 2, 1.5f) { symbolPage = (symbolPage + 1) % 4; buildQwerty(); rootView?.announceForAccessibility(when (symbolPage) { 0 -> "Mode huruf"; 1 -> "Simbol umum"; 2 -> "Simbol komputer"; else -> "Simbol ekstra" }) })
        if (prefs.showCommaDot) row.addView(createButton(",", prefs.textSizeSp + 4f, 1f) { commitPlain(","); noteTyped() })
        val btnSpace = createButton(getString(R.string.btn_space), prefs.textSizeSp.toFloat() - 2, if (prefs.showCommaDot) 4.5f else 5.5f) { commitSpaceWithFix() }
        btnSpace.setOnLongClickListener { switchPanel(Panel.VOICE); true }; row.addView(btnSpace)
        if (prefs.showCommaDot) row.addView(createButton(".", prefs.textSizeSp + 4f, 1f) { completeWordBeforePunctuation(); commitPlain("."); maybeTranslateTyping(idle = false) })
        if (prefs.showEnterBtn) row.addView(createButton(getString(R.string.btn_enter), prefs.textSizeSp + 2f, 1.5f) { performEnter() })
        return row
    }

    private fun lastWordBeforeCursor(): String? {
        val ic = currentInputConnection ?: return null
        val before = try { ic.getTextBeforeCursor(40, 0)?.toString() ?: "" } catch (_: Exception) { return null }
        return Regex("([A-Za-z]+)$").find(before)?.groupValues?.get(1)
    }

    /**
     * Sebuah kata selesai diketik (diakhiri spasi/tanda baca/enter).
     * Di sinilah memori cerdas belajar sendiri:
     * - vonis koreksi sebelumnya: diterima di sini, kecuali sudah ditandai
     *   dihapus (lihat sendBackspace) lalu kata asalnya diketik ulang persis
     *   -> itu penolakan, versi pengguna diperkuat dan koreksinya dipenalti;
     * - kata versi pengguna yang dibiarkan apa adanya dicatat frekuensinya.
     */
    private fun onWordCompleted(word: String) {
        val w = word.lowercase()
        val pending = pendingCorrection
        if (pending != null) {
            pendingCorrection = null
            scope.launch(Dispatchers.IO) { WordBank.noteCorrectionAccepted(pending.first, pending.second) }
        }
        val deleted = deletedCorrection
        if (deleted != null) {
            deletedCorrection = null
            if (w == deleted.first) {
                scope.launch(Dispatchers.IO) { WordBank.noteCorrectionRejected(deleted.first, deleted.second) }
            }
        }
        if (w.length >= 2 && !w.any { it.isDigit() }) {
            scope.launch(Dispatchers.IO) { WordBank.learnWord(w) }
        }
    }

    /** Kata terakhir sebelum tanda baca/enter juga dihitung selesai. */
    private fun completeWordBeforePunctuation() {
        if (isPasswordField) return
        lastWordBeforeCursor()?.let { onWordCompleted(it) }
    }

    private fun commitSpaceWithFix() {
        val ic = currentInputConnection ?: run { Toast.makeText(this, "Kolom teks tidak aktif", Toast.LENGTH_SHORT).show(); return }
        val word = if (isPasswordField) null else lastWordBeforeCursor()
        // Kasus khusus belajar: pengguna menghapus hasil koreksi lalu
        // mengetik ulang kata asalnya persis -> itu PENOLAKAN. Jangan
        // koreksi lagi kata yang sama; catat penolakannya dan perkuat
        // versi pengguna sebagai kata pribadi.
        val deleted = deletedCorrection
        if (word != null && deleted != null && word.lowercase() == deleted.first) {
            deletedCorrection = null
            ic.commitText(" ", 1)
            scope.launch(Dispatchers.IO) {
                WordBank.noteCorrectionRejected(deleted.first, deleted.second)
                WordBank.learnWord(deleted.first)
            }
            noteTyped()
            if (!isPasswordField) triggerTypingTranslate()
            return
        }
        var corrected = false
        if (word != null && prefs.spaceAutoFix) {
            // Urutan: (a) map singkatan persis lebih dulu, (b) koreksi typo
            // berdasarkan kemiripan ejaan bila map tidak menemukan padanan.
            val fixed = AutoCorrect.fixWord(word) ?: AutoCorrect.fixTypo(word)
            if (fixed != null && fixed != word) {
                try {
                    // Koreksi lama yang belum divonis dianggap diterima:
                    // pengguna sudah lanjut menyelesaikan kata lain.
                    pendingCorrection?.let { p ->
                        pendingCorrection = null
                        scope.launch(Dispatchers.IO) { WordBank.noteCorrectionAccepted(p.first, p.second) }
                    }
                    ic.beginBatchEdit()
                    try {
                        ic.deleteSurroundingText(word.length, 0)
                        ic.commitText("$fixed ", 1)
                    } finally { ic.endBatchEdit() }
                    rootView?.announceForAccessibility("$word dibetulkan menjadi $fixed")
                    pendingCorrection = word.lowercase() to fixed.lowercase()
                    deletedCorrection = null
                    corrected = true
                } catch (_: Exception) {}
            }
        }
        if (!corrected) {
            ic.commitText(" ", 1)
            if (word != null) onWordCompleted(word)
        }
        noteTyped()
        // PERBAIKAN: spasi adalah pemicu nyata terjemahan ketikan — tidak
        // lagi hanya menunggu timer diam 1,5 detik.
        if (!isPasswordField) triggerTypingTranslate()
    }

    /**
     * PERBAIKAN RONDE 2: terjemahan ketikan kini aktif bila SALAH SATU
     * saklar terjemahan menyala. Dulu hanya saklar terpisah
     * "translateTyping" (bawaan mati) yang dihitung, jadi pengguna yang
     * menyalakan saklar utama "Terjemahan" mengira terjemahan ketikan
     * sudah aktif padahal tidak pernah jalan sama sekali.
     */
    private fun typingTranslateEnabled(): Boolean = prefs.translateTyping || prefs.translate

    private fun noteTyped() { lastTypeTime = System.currentTimeMillis(); translateGeneration++; if (!typingTranslateEnabled() || isPasswordField) return; mainHandler.removeCallbacks(idleTranslateRunnable); mainHandler.postDelayed(idleTranslateRunnable, 1500) }
    private fun typingAllowed(): Boolean = typingTranslateEnabled() && !isPasswordField && !isTranslatingTyping && prefs.sourceLang != prefs.targetLang && currentInputConnection != null

    /** Segmen berjalan: (teks segmen, panjangnya, true bila segmen = seluruh isi kolom dari awal). */
    private fun pendingSegment(): Triple<String, Int, Boolean>? {
        val ic = currentInputConnection ?: return null; val before = try { ic.getTextBeforeCursor(300, 0)?.toString() ?: "" } catch (_: Exception) { return null }; if (before.isBlank()) return null
        val boundary = Regex("[.!?]\\s|\\n").findAll(before).lastOrNull(); val start = boundary?.range?.last?.plus(1) ?: 0; val segment = before.substring(start)
        if (segment.isBlank() || segment.count { it.isLetter() } < 2) return null; return Triple(segment, segment.length, boundary == null)
    }

    /** Pemicu terjemahan ketikan dari tombol spasi. */
    private fun triggerTypingTranslate() {
        if (!typingTranslateEnabled() || isPasswordField) return
        // Penyebab diam yang terbukti dari kode: typingAllowed() menuntut
        // bahasa sumber != tujuan, dan TranslationManager mengembalikan
        // null bila keduanya sama — tanpa pengumuman apa pun, pengguna
        // hanya melihat "tidak terjadi apa-apa". Sekarang penyebab ini
        // diumumkan dengan kata sendiri (maksimal sekali per sesi
        // masukan, hanya bila memang ada segmen yang bisa diterjemahkan).
        if (prefs.sourceLang == prefs.targetLang) {
            if (!sameLangAnnounced && pendingSegment() != null) {
                sameLangAnnounced = true
                rootView?.announceForAccessibility("Bahasa sumber dan bahasa tujuan sama, jadi terjemahan tidak jalan. Ubah bahasa tujuan di pengaturan aplikasi.")
            }
            return
        }
        if (!typingAllowed()) return
        maybeTranslateTyping(idle = false, fromSpace = true, explicit = true)
    }

    private fun maybeTranslateTyping(idle: Boolean, fromSpace: Boolean = false, explicit: Boolean = false) {
        if (!typingAllowed()) return; val (segment, len, isFieldStart) = pendingSegment() ?: return; val trimmed = segment.trim()
        val endsSentence = trimmed.lastOrNull() in listOf('.', '!', '?'); val wordCount = trimmed.split(Regex("\\s+")).count { it.isNotBlank() }
        // Spasi memicu terjemahan untuk segmen berjalan (>= 2 kata), tidak
        // menunggu jeda 1,5 detik. RONDE 2: dilonggarkan — satu kata pun
        // (min. 3 huruf) diterjemahkan bila ia kata pertama di kolom teks,
        // supaya uji singkat seperti mengetik "halo" lalu spasi langsung
        // terlihat hasilnya, bukan diam saja.
        val should = when { endsSentence -> true; fromSpace && wordCount >= 2 -> true; fromSpace && wordCount == 1 && trimmed.length >= 3 && isFieldStart -> true; idle && wordCount >= 2 -> true; idle && trimmed.length >= 6 -> true; else -> false }; if (!should) return
        isTranslatingTyping = true; mainHandler.removeCallbacks(idleTranslateRunnable); rootView?.announceForAccessibility("Menerjemahkan ketikan")
        val gen = ++translateGeneration
        scope.launch {
            try {
                // Hasil TERPERINCI: setiap jenis gagal diumumkan dengan
                // kata berbeda pada pemicu eksplisit (spasi), supaya
                // pengguna tahu persis penyebabnya — versi lama hanya
                // mengembalikan null yang sama untuk semuanya.
                val detailed = try {
                    TranslationManager.translateDetailed(trimmed, prefs.sourceLang, prefs.targetLang)
                } catch (e: Exception) {
                    TranslationManager.TranslateResult.NetworkError(e.message)
                }
                if (gen != translateGeneration) return@launch
                when (detailed) {
                    is TranslationManager.TranslateResult.Success -> {
                        val result = detailed.text
                        val ic = currentInputConnection
                        val nowBefore = try { ic?.getTextBeforeCursor(len, 0)?.toString() ?: "" } catch (_: Exception) { "" }
                        if (ic != null && nowBefore == segment) {
                            val trailing = if (segment.last().isWhitespace()) " " else ""
                            ic.beginBatchEdit()
                            try {
                                ic.deleteSurroundingText(len, 0)
                                ic.commitText(result.trim() + trailing, 1)
                            } finally { ic.endBatchEdit() }
                            rootView?.announceForAccessibility("Ketikan diterjemahkan: ${result.trim()}")
                        } else if (explicit) {
                            // Dulu ketidakcocokan ini DIAM saja: pengguna
                            // mendengar "Menerjemahkan ketikan" lalu tidak
                            // ada kelanjutan apa pun.
                            rootView?.announceForAccessibility("Teks sudah berubah, terjemahan dibatalkan")
                        }
                    }
                    is TranslationManager.TranslateResult.SameLanguage -> {
                        if (explicit) rootView?.announceForAccessibility("Bahasa sumber dan bahasa tujuan sama, jadi terjemahan tidak jalan. Ubah bahasa tujuan di pengaturan aplikasi.")
                    }
                    is TranslationManager.TranslateResult.HttpError -> {
                        if (explicit) rootView?.announceForAccessibility("Terjemahan gagal, server terjemahan menolak dengan kode ${detailed.code}")
                    }
                    is TranslationManager.TranslateResult.NetworkError -> {
                        if (explicit) rootView?.announceForAccessibility("Terjemahan gagal, periksa koneksi internet")
                    }
                    is TranslationManager.TranslateResult.EmptyResponse -> {
                        if (explicit) rootView?.announceForAccessibility("Terjemahan gagal, hasil dari server kosong")
                    }
                }
            } catch (_: Exception) {
                if (explicit) rootView?.announceForAccessibility("Terjemahan gagal, periksa koneksi internet")
            } finally { isTranslatingTyping = false }
        }
    }

    private fun performEnter() {
        val ic = currentInputConnection ?: run { Toast.makeText(this, "Kolom teks tidak aktif", Toast.LENGTH_SHORT).show(); return }
        completeWordBeforePunctuation()
        if (typingAllowed()) { val pending = pendingSegment(); if (pending != null) { val (segment, len) = pending; isTranslatingTyping = true; scope.launch { val result = try { TranslationManager.translate(segment.trim(), prefs.sourceLang, prefs.targetLang) } catch (_: Exception) { null }; val conn = currentInputConnection; val nowBefore = try { conn?.getTextBeforeCursor(len, 0)?.toString() ?: "" } catch (_: Exception) { "" }; if (conn != null && result != null && result.isNotBlank() && nowBefore == segment) { conn.deleteSurroundingText(len, 0); conn.commitText(result.trim(), 1) }; isTranslatingTyping = false; doEnter() }; return } }
        doEnter()
    }

    private fun doEnter() {
        val ic = currentInputConnection ?: return; val info = currentInputEditorInfo; val imeOptions = info?.imeOptions ?: 0; val action = imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnterAction = (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val multiline = info != null && ((info.inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT) && ((info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0)
        if (!noEnterAction && !multiline && (action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_SEND || action == EditorInfo.IME_ACTION_NEXT || action == EditorInfo.IME_ACTION_DONE)) { ic.performEditorAction(action) }
        else { ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)); ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)) }
    }

    private fun createButton(label: String, textSize: Float, weight: Float, action: () -> Unit): TwoFingerButton {
        return TwoFingerButton(this).apply { text = label; this.textSize = textSize; isAllCaps = false; setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.text_primary)); backgroundTintList = ContextCompat.getColorStateList(this@VoiceImeService, prefs.keyColorResId); layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply { setMargins(dp(2), 0, dp(2), 0) }; contentDescription = label; setupButtonProperties(this); onActionClick = { action() } }
    }

    private fun toggleShift() { prefs.uppercase = !prefs.uppercase; refreshLetterLabels(); rootView?.announceForAccessibility(if (prefs.uppercase) "Huruf besar" else "Huruf kecil") }
    private fun refreshLetterLabels() { letterButtons.forEach { b -> val base = b.contentDescription.toString(); b.text = if (prefs.uppercase) base.uppercase() else base } }
    private fun refreshBackspaceDescription() { val desc = when (prefs.deleteMode) { "word" -> getString(R.string.cd_backspace_word); "paragraph" -> getString(R.string.cd_backspace_paragraph); else -> getString(R.string.cd_backspace_char) }; backspaceButtons.forEach { it.contentDescription = desc } }
    private fun applyVisibilitySettings() { tabBar?.visibility = if (prefs.showTabBar) View.VISIBLE else View.GONE; tabVoice?.visibility = if (prefs.hideMicTab) View.GONE else View.VISIBLE; tabEmoji?.visibility = if (prefs.hideEmojiTab) View.GONE else View.VISIBLE }

    private fun buildEmojiCategories() {
        val row = emojiCategoryRow ?: return; row.removeAllViews()
        row.addView(TwoFingerButton(this).apply { text = "🕘"; textSize = 18f; setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, if (currentEmojiCat == -1) R.color.bg_tab_active else R.color.bg_tab_inactive)); setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.text_primary)); layoutParams = LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.MATCH_PARENT).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }; contentDescription = "Kategori sering dipakai"; setupButtonProperties(this); requireDoubleTap = true; onActionClick = { selectEmojiCategory(-1) } })
        EmojiRepository.categories.forEachIndexed { idx, cat -> row.addView(TwoFingerButton(this).apply { text = cat.icon; textSize = 18f; setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, if (currentEmojiCat == idx) R.color.bg_tab_active else R.color.bg_tab_inactive)); setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.text_primary)); layoutParams = LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.MATCH_PARENT).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }; contentDescription = "Kategori ${cat.name}"; setupButtonProperties(this); requireDoubleTap = true; onActionClick = { selectEmojiCategory(idx) } }) }
    }

    private fun selectEmojiCategory(idx: Int) { currentEmojiCat = idx; buildEmojiCategories(); buildEmojiGrid(idx); emojiScroll?.post { emojiScroll?.fullScroll(View.FOCUS_UP) }; rootView?.announceForAccessibility("Kategori ${if (idx == -1) "Sering dipakai" else EmojiRepository.categories[idx].name}") }

    private fun buildEmojiGrid(catIndex: Int) {
        val container = emojiContainer ?: return; container.removeAllViews()
        if (catIndex == -1) { val recent = prefs.recentEmojis(); if (recent.isEmpty()) { container.addView(TextView(this).apply { text = "Belum ada emoji yang sering dipakai."; setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.text_secondary)); textSize = 14f; setPadding(dp(12), dp(16), dp(12), dp(16)) }); addEmojiSection(container, "Wajah & perasaan", EmojiRepository.faces) } else { addEmojiSection(container, "Sering dipakai", recent) }; return }
        addEmojiSection(container, EmojiRepository.categories[catIndex].name, EmojiRepository.categories[catIndex].emojis)
    }

    private fun addEmojiSection(parent: LinearLayout, title: String, emojis: List<String>) {
        parent.addView(TextView(this).apply { text = title; setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.green_primary)); textSize = 13f; setPadding(dp(8), dp(8), dp(8), dp(4)); contentDescription = "Kategori $title" })
        val cols = 7; var i = 0
        while (i < emojis.size) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)) }
            for (j in 0 until cols) { if (i + j < emojis.size) { val emoji = emojis[i + j]; row.addView(TwoFingerButton(this).apply { text = emoji; textSize = 22f; isAllCaps = false; setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.text_primary)); setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, R.color.bg_panel)); layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(1), 0, dp(1), 0) }; contentDescription = EmojiRepository.describe(emoji); setupButtonProperties(this); requireDoubleTap = true; onActionClick = { commitPlain(emoji); prefs.addRecentEmoji(emoji); rootView?.announceForAccessibility("${EmojiRepository.describe(emoji)} disisipkan") } }) } else row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }) }
            parent.addView(row); i += cols
        }
    }

    private fun setupVoicePanel() {
        btnMic?.apply { setupButtonProperties(this); onActionClick = { if (isPasswordField) setStatus(getString(R.string.status_password)) else if (isRecording) stopListeningManually() else startRecording() } }
        btnVoiceTranslate?.apply { setupButtonProperties(this); onActionClick = { prefs.translate = !prefs.translate; refreshVoiceTranslateBtn() } }; refreshVoiceTranslateBtn()
    }

    private fun refreshVoiceTranslateBtn() { btnVoiceTranslate?.text = getString(R.string.settings_translate) + if (prefs.translate) " ✔" else " ✘"; btnVoiceTranslate?.contentDescription = getString(R.string.settings_translate) + if (prefs.translate) " aktif" else " mati" }
    private fun hasMicPermission(): Boolean = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun startRecording() {
        if (!hasMicPermission()) { setStatus(getString(R.string.status_permission)); Toast.makeText(this, getString(R.string.status_permission), Toast.LENGTH_LONG).show(); return }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { setStatus(getString(R.string.status_error, "Pengenal suara tidak tersedia")); return }
        requestAudioFocus(); releaseRecognizer(); recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { it.setRecognitionListener(this) }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.sourceLang); putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true); putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1); putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName); val (pause, complete) = when (prefs.micSensitivity) { 0 -> 2500L to 1500L; 2 -> 600L to 300L; else -> 1200L to 800L }; putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1000L); putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, complete); putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, pause) }
        try { recognizer?.startListening(intent); isRecording = true; btnMic?.text = getString(R.string.btn_stop); btnMic?.contentDescription = getString(R.string.cd_stop); setStatus(getString(R.string.status_listening)) } catch (e: Exception) { setStatus(getString(R.string.status_error, e.message ?: "tidak diketahui")); abandonAudioFocus(); releaseRecognizer() }
    }

    private fun stopListeningManually() { try { recognizer?.stopListening() } catch (_: Exception) {}; setStatus(getString(R.string.status_processing)) }
    private fun releaseRecognizer() { try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}; recognizer = null }

    private fun requestAudioFocus() { val am = getSystemService(AudioManager::class.java) ?: return; if (Build.VERSION.SDK_INT >= 26) { val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setOnAudioFocusChangeListener { }.build(); audioFocusRequest = req; am.requestAudioFocus(req) } else { @Suppress("DEPRECATION") am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) } }
    private fun abandonAudioFocus() { val am = getSystemService(AudioManager::class.java) ?: return; if (Build.VERSION.SDK_INT >= 26) { audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }; audioFocusRequest = null } else { @Suppress("DEPRECATION") am.abandonAudioFocus(null) } }

    override fun onReadyForSpeech(params: Bundle?) { setStatus(getString(R.string.status_listening)) }
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() { setStatus(getString(R.string.status_processing)) }
    override fun onEvent(eventType: Int, params: Bundle?) {}

    override fun onError(error: Int) {
        isRecording = false; btnMic?.text = getString(R.string.btn_record); btnMic?.contentDescription = getString(R.string.cd_record)
        val msg = when (error) { SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> getString(R.string.status_no_speech); SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> getString(R.string.status_permission); SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> getString(R.string.status_error, "jaringan"); else -> getString(R.string.status_error, "kode $error") }
        setStatus(msg); abandonAudioFocus(); releaseRecognizer()
    }

    override fun onPartialResults(partialResults: Bundle?) { val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim(); if (!text.isNullOrEmpty()) setStatus("Mendengar: $text") }

    override fun onResults(results: Bundle?) {
        isRecording = false; btnMic?.text = getString(R.string.btn_record); btnMic?.contentDescription = getString(R.string.cd_record)
        val raw = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty(); releaseRecognizer()
        if (raw.isEmpty()) { setStatus(getString(R.string.status_no_speech)); abandonAudioFocus(); return }; handleTranscription(raw)
    }

    private fun handleTranscription(raw: String) {
        scope.launch { val processed = SmartTextProcessor.process(raw, emojiEnabled = prefs.autoEmoji, punctEnabled = prefs.autoPunct); if (!prefs.translate) { commitAndSave(raw, processed.text, processed.isQuestion, false, null); abandonAudioFocus(); return@launch }; setStatus(getString(R.string.status_translating)); val translated = TranslationManager.translate(processed.text, prefs.sourceLang, prefs.targetLang); if (translated.isNullOrBlank()) { commitAndSave(raw, processed.text, processed.isQuestion, false, null); setStatus(getString(R.string.status_error, "terjemahan gagal, teks asli dikirim")) } else commitAndSave(raw, translated, processed.isQuestion, true, prefs.targetLang); abandonAudioFocus() }
    }

    private fun commitAndSave(raw: String, finalText: String, isQuestion: Boolean, translated: Boolean, targetLang: String?) {
        val ic = currentInputConnection ?: run { Toast.makeText(this, "Kolom teks tidak aktif", Toast.LENGTH_SHORT).show(); setStatus(getString(R.string.status_error, "kolom input tidak aktif")); return }
        ic.commitText(finalText, 1); setStatus("✔ $finalText")
        scope.launch(Dispatchers.IO) { try { repo.save(VoiceEntry(timestamp = System.currentTimeMillis(), rawText = raw, finalText = finalText, isQuestion = isQuestion, translated = translated, targetLang = targetLang, committedToPackage = currentPackage)) } catch (_: Exception) {} }
    }

    private fun setupSettingsPanel() { panelSettings?.findViewById<TwoFingerButton>(R.id.btnOpenAppSettings)?.apply { setupButtonProperties(this); onActionClick = { startActivity(Intent(this@VoiceImeService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
    private fun setStatus(message: String) { if (currentPanel != Panel.VOICE) return; tvStatus?.text = message; tvStatus?.contentDescription = message }
    private fun commitPlain(text: String) { val ic = currentInputConnection ?: run { Toast.makeText(this, "Kolom teks tidak aktif", Toast.LENGTH_SHORT).show(); return }; ic.commitText(text, 1) }

    private fun sendBackspace() {
        val ic = currentInputConnection ?: return; mainHandler.removeCallbacks(idleTranslateRunnable)
        // Bila pengguna langsung menghapus hasil koreksi terakhir, tandai:
        // bila ia lalu mengetik ulang kata asalnya persis, itu penolakan
        // (ditangani di onWordCompleted). Sekali hapus = vonis selesai.
        pendingCorrection?.let { p ->
            pendingCorrection = null
            deletedCorrection = p
        }
        val selected = ic.getSelectedText(0); if (!selected.isNullOrEmpty()) { ic.commitText("", 1); return }
        when (prefs.deleteMode) {
            "word" -> { val before = ic.getTextBeforeCursor(200, 0)?.toString() ?: ""; if (before.isEmpty()) { ic.deleteSurroundingText(1, 0); return }; var i = before.length; while (i > 0 && before[i - 1].isWhitespace()) i--; while (i > 0 && !before[i - 1].isWhitespace() && before[i - 1] !in ".,!?;:()[]{}\"'") i--; ic.deleteSurroundingText((before.length - i).coerceAtLeast(1), 0) }
            "paragraph" -> { val before = ic.getTextBeforeCursor(2000, 0)?.toString() ?: ""; if (before.isEmpty()) { ic.deleteSurroundingText(1, 0); return }; val body = before.trimEnd('\n'); val lastNewline = body.lastIndexOf('\n'); ic.deleteSurroundingText((body.length - (lastNewline + 1)).coerceAtLeast(1), 0) }
            else -> ic.deleteSurroundingText(1, 0)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}