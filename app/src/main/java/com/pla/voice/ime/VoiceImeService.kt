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
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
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
import com.pla.voice.data.StickerRepository
import com.pla.voice.data.UsageStore
import com.pla.voice.data.VoiceEntry
import com.pla.voice.data.VoiceRepository
import com.pla.voice.smart.AutoCorrect
import com.pla.voice.smart.BangCommand
import com.pla.voice.smart.SmartTextProcessor
import com.pla.voice.smart.SymbolPages
import com.pla.voice.smart.ContactMemory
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

    private companion object {
        // RONDE 15: jumlah slot baris berbobot pada rangka panel di
        // qwertyContainer — ditegakkan assemblePanel() untuk SEMUA
        // panel selayar penuh (huruf, tanda baca 1, tanda baca 2,
        // papan angka), supaya posisi baris bawah tidak bergantung
        // pada hitungan tangan tiap cabang pembangunan panel.
        const val PANEL_ROW_SLOTS = 5
    }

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
    // RONDE 12: pemilih cakupan hapus + tombol hapus di panel suara.
    private var btnDelScopeChar: TwoFingerButton? = null
    private var btnDelScopeWord: TwoFingerButton? = null
    private var btnDelScopePara: TwoFingerButton? = null
    private var btnDelScopeAll: TwoFingerButton? = null
    private var btnVoiceDelete: TwoFingerButton? = null
    // Teks yang dihasilkan sesi ucapan pada sesi masukan ini, diakumulasi
    // dari setiap commitAndSave. Dipakai cakupan hapus "Semua" di panel
    // suara untuk menghapus tepat teks sesi ini (bukan teks lain).
    private val voiceSessionText = StringBuilder()
    private var qwertyContainer: LinearLayout? = null
    private var numberRow: LinearLayout? = null
    private val letterButtons = mutableListOf<TwoFingerButton>()
    private val backspaceButtons = mutableListOf<TwoFingerButton>()
    private var emojiContainer: LinearLayout? = null
    private var emojiCategoryRow: LinearLayout? = null
    private var emojiScroll: ScrollView? = null
    private var currentEmojiCat = -1
    // RONDE 11: panel emoji punya dua mode — Emoji dan Stiker.
    private enum class EmojiMode { EMOJI, STICKER }
    private var emojiMode = EmojiMode.EMOJI
    private var currentStickerPack = -1
    private var btnModeEmoji: TwoFingerButton? = null
    private var btnModeSticker: TwoFingerButton? = null
    private var suggestContainer: LinearLayout? = null
    private var tvSuggestInfo: TextView? = null
    private var recognizer: SpeechRecognizer? = null
    private var isRecording = false
    private var isPasswordField = false
    // RONDE 14: kolom angka/PIN (kelas inputType NUMBER atau PHONE)
    // membuka PAPAN ANGKA-saja secara otomatis. numericField = sifat
    // kolom saat ini; numericPadActive = papan angka sedang tampil
    // (pengguna bisa pindah ke huruf lewat tombol ABC di papan, dan
    // kembali ke papan lewat tombol pengalih mode di Tanda Baca 2).
    private var numericField = false
    // RONDE 19b: kolom email / telepon, untuk panel Saran kontak.
    private var emailField = false
    private var phoneField = false
    private var numericPadActive = false
    // Penjaga banjir pengumuman "dihapus" di kolom kata sandi saat
    // tombol hapus DITAHAN dan mengulang (pengulangan berjalan tiap
    // 60 ms — pengumuman dibatasi agar tidak menenggelamkan pembaca
    // layar; penghapusan pertamanya selalu diumumkan).
    private var lastPasswordDeleteAnnounceAt = 0L
    private var currentPackage: String? = null
    private var currentPanel: Panel = Panel.QWERTY
    private var pendingPanel: Panel? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastTypeTime = 0L
    private var isTranslatingTyping = false
    private val idleTranslateRunnable = Runnable { onTypingIdleForTranslate() }
    private val idleAutoPunctRunnable = Runnable { applyAutoPunctIdle() }

    // --- RONDE 6: jalur ketukan seminimal mungkin ---
    // Keadaan shift disimpan di field ini (disegarkan dari Prefs saat
    // input dimulai), supaya jalur per huruf tidak membaca
    // SharedPreferences pada setiap ketukan.
    private var shiftOn = false
    // Kata yang sedang diketik dilacak LOKAL dari karakter yang memang
    // dikirim service ini sendiri. Dulu jalur spasi memanggil
    // getTextBeforeCursor() — IPC sinkron antar-proses ke aplikasi
    // editor — pada SETIAP tekanan spasi sebelum spasi itu sendiri
    // terkirim. Sekarang kata terakhir diketahui tanpa IPC apa pun;
    // IPC hanya dipakai untuk MEMVERIFIKASI sebelum koreksi asinkron
    // diterapkan (di luar jalur tombol).
    private val currentWord = StringBuilder()
    // Generasi ketikan: naik pada setiap perubahan teks dari jalur
    // tombol. Koreksi spasi asinkron hanya diterapkan bila generasi
    // belum berubah sejak spasi ditekan (pengguna belum mengetik lagi).
    private var typeGen = 0
    private val labelRefreshRunnable = Runnable { refreshLetterLabels() }

    // Pembelajaran koreksi: koreksi terakhir menunggu vonis pengguna.
    // Diterima bila kata berikutnya selesai; ditolak bila segera dihapus
    // lalu kata asalnya diketik ulang.
    private var pendingCorrection: Pair<String, String>? = null
    private var deletedCorrection: Pair<String, String>? = null
    // RONDE 19b (memori cerdas): tangkapan kata yang dihapus utuh
    // oleh pengguna, untuk diajarkan sebagai pasangan singkatan ->
    // bentuk lengkap bila ia menulis kata pengganti sesudahnya.
    private val deleteCapture = StringBuilder()
    private var lastDeletedWord: String? = null
    // Generasi terjemahan: ketikan baru membatalkan hasil terjemahan lama.
    private var translateGeneration = 0
    private var bgImageView: ImageView? = null
    // Semua tombol yang sudah diberi properti dari Prefs, agar propertinya
    // (saklar/volume bunyi, getar, sensitivitas) bisa dibaca ULANG dari
    // Prefs setiap keyboard dibuka — bukan hanya saat input view dibuat.
    private val propButtons = mutableListOf<TwoFingerButton>()

    // --- RONDE 16 (kecepatan): snapshot preferensi untuk jalur panas ---
    // Dulu setupButtonProperties membaca SharedPreferences 6x PER TOMBOL
    // (ratusan bacaan per pembangunan panel, dan panel dibangun ulang
    // tiap sesi). Sekarang nilai yang dipakai tombol dibaca SEKALI per
    // sesi ke field-field ini; tombol hanya menyalin field.
    private var cSoundEnabled = true
    private var cSoundVolume = 50
    private var cVibrate = true
    private var cVibrateDuration = 25
    private var cTouchSensitivity = 1
    private var cDoubleTapScope = 0
    private var cTranslateTyping = false
    private var cVibrateStyle = "klasik"
    private var cTranslateMode = "paragraf"
    private var cAutoPunct = false
    private var cAutoPunctMode = "kalimat"
    private var cAutoBangReq = false

    // RONDE 21: ketik jelajah untuk pemakai pembaca layar dengan
    // jelajah sentuh (explore by touch). Terdeteksi dari
    // AccessibilityManager — BUKAN preferensi aplikasi: bila layanan
    // aksesibilitas jelajah sentuh aktif, sentuhan mentah tidak
    // pernah sampai ke keyboard, jadi tombol dioperasikan lewat
    // event hover (geser membacakan, angkat mengetik — lihat
    // HoverTyping). Bila tidak aktif, tidak ada perubahan apa pun.
    private var cExploreTyping = false
    private var touchExplorationListener: AccessibilityManager.TouchExplorationStateChangeListener? = null

    private fun detectExploreTyping(): Boolean {
        return try {
            (getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
                ?.isTouchExplorationEnabled == true
        } catch (_: Exception) { false }
    }

    private fun refreshPropsCache() {
        cSoundEnabled = prefs.soundEnabled
        cSoundVolume = prefs.soundVolume
        cVibrate = prefs.vibrate
        cVibrateDuration = prefs.vibrateDurationMs
        cTouchSensitivity = prefs.touchSensitivity
        cDoubleTapScope = prefs.doubleTapScope
        cTranslateTyping = prefs.translateTyping
        cVibrateStyle = prefs.vibrateStyle
        cTranslateMode = prefs.translateMode
        cAutoPunct = prefs.autoPunctTyping
        cAutoPunctMode = prefs.autoPunctMode
        cAutoBangReq = prefs.autoBangReq
        // RONDE 21: deteksi jelajah sentuh disegarkan bersama snapshot
        // lain (murah — keadaan yang dipelihara framework sendiri).
        // RONDE 26: keputusan akhir lewat ExploreTypingPolicy — dalam
        // mode Otomatis, sekali sentuh langsung terbukti di HP ini
        // (tersimpan permanen), ketik jelajah tidak pernah menyala
        // lagi. Inilah yang menghilangkan bayangan huruf sebelumnya
        // dan rasa delay di HP seperti Samsung Lutfi, tanpa
        // mengorbankan ketik jelajah di HP yang sentuhannya dicegat
        // pembaca layar.
        cExploreTyping = ExploreTypingPolicy.exploreTypingEnabled(
            prefs.exploreTypingMode, detectExploreTyping(), prefs.directTouchProven
        )
        // Pengguna memaksa Selalu aktif: matikan kunci dalam-proses
        // dan buka yang sudah terkunci, agar hover langsung bekerja
        // lagi dan tidak dimatikan sentuhan langsung yang lolos.
        val always = prefs.exploreTypingMode == ExploreTypingPolicy.MODE_ALWAYS
        TwoFingerButton.hoverTyping.latchEnabled = !always
        if (always) TwoFingerButton.hoverTyping.resetDirectTouchLatch()
    }

    // --- RONDE 16: panel emoji/stiker MALAS (lazy) ---
    // Dulu kisi emoji (100+ tombol) + stiker dibangun di
    // onCreateInputView DAN dibangun ulang di SETIAP onStartInput,
    // walau panelnya tidak pernah dibuka — pekerjaan terberat di jalur
    // kemunculan. Sekarang panel hanya dibangun saat benar-benar
    // dibuka, dan dibangun ulang hanya bila kotor (aplikasi berganti
    // atau ada pemakaian baru sejak terakhir dibangun).
    private var emojiBuilt = false
    private var emojiDirty = true
    private var emojiBuiltPackage: String? = null

    // --- RONDE 16: tanda tangan pembangunan panel huruf ---
    // onStartInput dulu membangun ulang SELURUH panel huruf tanpa
    // syarat. Sekarang pembangunan dilewati bila tidak ada yang
    // berubah sejak pembangunan terakhir (mode, jenis kolom, dan
    // preferensi tampilan yang memengaruhi panel semuanya sama).
    private var qwertyBuiltSignature: String? = null
    private var lastLabelShift: Boolean? = null

    private fun qwertySignature(): String = listOf(
        symbolPage, numericPadActive, numericField,
        prefs.showNumberRow, prefs.showCommaDot, prefs.showEnterBtn,
        prefs.textSizeSp, prefs.keyTheme, prefs.keyColorResId,
        prefs.perKeyColors, prefs.perKeyPattern, prefs.matchPhotoColors,
        prefs.photoDerivedStamp, prefs.deleteMode
    ).joinToString("|")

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
        // RONDE 26: sekali sentuhan langsung terbukti sampai ke
        // tombol, simpan buktinya PERMANEN dan matikan ketik jelajah
        // di semua tombol saat itu juga (mode Otomatis). Sesudah ini
        // hover tidak pernah ikut campur lagi di HP ini — mengetik
        // secepat sebelum ronde 21, tanpa bayangan huruf sebelumnya.
        TwoFingerButton.hoverTyping.onDirectTouchProven = {
            if (!prefs.directTouchProven) {
                prefs.directTouchProven = true
                refreshPropsCache()
                propButtons.forEach { setupButtonProperties(it) }
            }
        }
        refreshPropsCache()
        // RONDE 16: WordBank.init kini memuat di latar (lihat WordBank)
        // — tidak ada lagi baca-disk/parse JSON di thread utama sini.
        WordBank.init(this)
        ContactMemory.init(this)
        UsageStore.init(this)
        SoundEngine.init(this)
        SoundEngine.loadStyle(this, prefs.soundStyle)
        val filter = IntentFilter("com.pla.voice.SETTINGS_CHANGED")
        // RONDE 28 (keamanan): penerima siaran pengaturan TIDAK
        // diekspor di semua versi Android — dulu di bawah Android 13
        // aplikasi lain bisa mengirim siaran ini dan memaksa keyboard
        // membangun ulang tampilannya. ContextCompat menerapkan
        // NOT_EXPORTED juga di API lama.
        ContextCompat.registerReceiver(this, settingsReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        // RONDE 21: dengarkan perubahan jelajah sentuh selagi service
        // hidup — pengguna yang menyalakan/mematikan pembaca layar
        // tidak perlu mengganti kolom dulu agar ketik jelajah
        // mengikuti; keadaan baru langsung diterapkan ke semua tombol.
        try {
            val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            val listener = AccessibilityManager.TouchExplorationStateChangeListener {
                // RONDE 26: keadaan jelajah berubah -> hitung ulang
                // keputusan ketik jelajah. Kunci sentuh langsung TIDAK
                // dibuka lagi di sini: bukti permanen di Prefs yang
                // menentukan (ExploreTypingPolicy), bukan sesi ini.
                refreshPropsCache()
                propButtons.forEach { setupButtonProperties(it) }
            }
            touchExplorationListener = listener
            am?.addTouchExplorationStateChangeListener(listener)
        } catch (_: Exception) {}
    }

    override fun onCreateInputView(): View {
        try {
            val h = prefs.keyboardHeightPx()
            val root = layoutInflater.inflate(R.layout.keyboard_view, null) as KeyboardRootLayout
            root.forcedHeightPx = h
            rootView = root
            propButtons.clear()
            bindViews(root)
            refreshPropsCache()
            // Muat ulang gaya suara aktif tiap input view dibuat (termasuk
            // setelah pengaturan berubah), bukan hanya saat service dibuat.
            SoundEngine.loadStyle(this, prefs.soundStyle)
            applyKeyboardBackground(root)
            applyTheme(root)
            panelEmoji?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            panelVoice?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            panelSuggest?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            panelSettings?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            btnMic?.contentDescription = getString(R.string.cd_record)
            tvStatus?.contentDescription = getString(R.string.status_idle)
            setupTabs()
            buildQwerty()
            // RONDE 16: panel emoji/stiker TIDAK dibangun di sini —
            // dibangun malas saat panelnya pertama dibuka (switchPanel).
            emojiBuilt = false
            emojiDirty = true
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

    // RONDE 10: symbolPage selalu direset ke Mode Huruf pada setiap
    // onStartInput — keyboard tidak pernah mengingat halaman tanda
    // baca dari sesi sebelumnya (ciri khas Google Keyboard).
    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        // Segarkan properti semua tombol langsung dari Prefs (sumber
        // kebenaran tunggal yang sama dengan yang ditulis layar
        // pengaturan): saklar/volume/gaya bunyi yang diubah pengguna
        // tidak mungkin basi di tombol.
        refreshPropsCache()
        // RONDE 26: kunci sentuh langsung TIDAK dibuka lagi di sesi
        // masukan baru. Pembukaan tiap sesi itulah yang membuat hover
        // ikut campur berulang-ulang (huruf sebelumnya masih
        // "terbayang", mengetik terasa belum cepat — laporan Lutfi).
        // Bukti sentuh langsung kini permanen di Prefs; lihat
        // ExploreTypingPolicy.
        propButtons.forEach { setupButtonProperties(it) }
        shiftOn = prefs.uppercase
        currentWord.setLength(0)
        // RONDE 12: konteks "hapus semua" hanya berlaku untuk teks yang
        // dihasilkan sesi ucapan pada sesi masukan ini.
        voiceSessionText.setLength(0)
        currentPackage = attribute?.packageName
        val variation = (attribute?.inputType ?: 0) and InputType.TYPE_MASK_VARIATION
        isPasswordField = variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        // RONDE 14: deteksi kolom angka dari KELAS inputType (bukan
        // variasi): NUMBER mencakup kolom PIN angka (variasinya kata
        // sandi angka) dan PHONE kolom nomor telepon. Kolom seperti
        // itu membuka papan angka-saja; kolom lain mulai dari huruf
        // seperti biasa (aturan ronde 10 tidak berubah).
        val inputClass = (attribute?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        numericField = inputClass == InputType.TYPE_CLASS_NUMBER || inputClass == InputType.TYPE_CLASS_PHONE
        emailField = variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
        phoneField = inputClass == InputType.TYPE_CLASS_PHONE
        numericPadActive = numericField
        btnMic?.isEnabled = !isPasswordField
        if (isRecording && isPasswordField) { releaseRecognizer(); abandonAudioFocus(); isRecording = false; btnMic?.text = getString(R.string.btn_record) }
        // RONDE 10 (perintah Lutfi, ciri khas Google Keyboard): SETIAP
        // sesi masukan baru SELALU mulai dari Mode Huruf — halaman
        // tanda baca tidak pernah diingat lintas sesi. Dulu reset
        // hanya terjadi bila !restarting; sekarang tanpa syarat,
        // karena Lutfi menegaskan keyboard yang dibuka lagi tidak
        // boleh langsung membuka di tanda baca tempat ia berhenti.
        symbolPage = 0
        lastDeletedWord = null; deleteCapture.setLength(0)
        // RONDE 16: panel huruf dibangun ulang HANYA bila tanda tangan
        // pembangunannya berubah (reset ke huruf mengubah symbolPage,
        // kolom angka mengubah numericPadActive, dst.). Bila sama
        // persis dengan yang sudah tampil — keadaan paling umum saat
        // berpindah kolom/aplikasi sejenis — pembangunan dilewati
        // seluruhnya; cukup samakan label huruf dengan keadaan shift.
        // (Ronde 10 tetap ditegakkan: symbolPage SELALU direset di
        // atas, jadi sesi baru pasti mulai dari huruf; bila panel
        // sedang menampilkan simbol, tanda tangannya beda dan panel
        // memang dibangun ulang ke huruf.)
        if (qwertyContainer != null) {
            if (qwertyContainer!!.childCount == 0 || qwertyBuiltSignature != qwertySignature()) {
                buildQwerty()
            } else {
                if (lastLabelShift != shiftOn) refreshLetterLabels()
                refreshBackspaceDescription()
            }
        }
        // RONDE 16: panel emoji/stiker TIDAK dibangun ulang di sini.
        // Aplikasi yang baru dibuka hanya menandai panel kotor;
        // urutan per aplikasi diterapkan saat panel benar-benar
        // dibuka berikutnya (switchPanel), bukan di jalur kemunculan.
        if (currentPackage != emojiBuiltPackage) emojiDirty = true
        if (!restarting) {
            switchPanel(Panel.QWERTY, announce = false)
        }
        tvStatus?.text = if (isPasswordField) getString(R.string.status_password) else getString(R.string.status_idle)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        mainHandler.removeCallbacks(idleTranslateRunnable); releaseRecognizer(); abandonAudioFocus()
        isRecording = false; btnMic?.text = getString(R.string.btn_record)
        // Posisi halaman tanda baca TIDAK disimpan untuk sesi
        // berikutnya: onStartInput selalu mengembalikan ke Mode
        // Huruf (ronde 10, ciri khas Google Keyboard).
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(idleTranslateRunnable); scope.cancel(); releaseRecognizer(); abandonAudioFocus()
        TranslationManager.release(); SoundEngine.release()
        try { unregisterReceiver(settingsReceiver) } catch (_: Exception) {}
        try {
            touchExplorationListener?.let { listener ->
                (getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
                    ?.removeTouchExplorationStateChangeListener(listener)
            }
        } catch (_: Exception) {}
        touchExplorationListener = null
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
        btnDelScopeChar = root.findViewById(R.id.btnDelScopeChar); btnDelScopeWord = root.findViewById(R.id.btnDelScopeWord)
        btnDelScopePara = root.findViewById(R.id.btnDelScopePara); btnDelScopeAll = root.findViewById(R.id.btnDelScopeAll)
        btnVoiceDelete = root.findViewById(R.id.btnVoiceDelete)
        qwertyContainer = root.findViewById(R.id.qwertyContainer); emojiContainer = root.findViewById(R.id.emojiContainer)
        // RONDE 15 (perintah Lutfi): jangkar bawah lapis kedua untuk
        // wadah panel — isi selalu menempel ke DASAR wadah. Gravity
        // XML bawaan LinearLayout adalah TOP; dengan gravity BOTTOM,
        // bila total isi suatu saat kurang dari tinggi wadah, celahnya
        // terkumpul di ATAS dan baris bawah (berisi spasi) tidak ikut
        // terangkat. Rangka berbobot assemblePanel() tetap penjamin
        // utamanya; ini lapisan penegasnya.
        qwertyContainer?.gravity = Gravity.BOTTOM
        emojiCategoryRow = root.findViewById(R.id.emojiCategoryRow); emojiScroll = root.findViewById(R.id.emojiScroll)
        suggestContainer = root.findViewById(R.id.suggestContainer); tvSuggestInfo = root.findViewById(R.id.tvSuggestInfo)
        btnModeEmoji = root.findViewById(R.id.btnModeEmoji)
        btnModeSticker = root.findViewById(R.id.btnModeSticker)
        btnModeEmoji?.apply { setupButtonProperties(this); topButton = true; contentDescription = "Tab emoji"; onActionClick = { switchEmojiMode(EmojiMode.EMOJI) } }
        btnModeSticker?.apply { setupButtonProperties(this); topButton = true; contentDescription = "Tab stiker"; onActionClick = { switchEmojiMode(EmojiMode.STICKER) } }
        root.findViewById<TwoFingerButton>(R.id.btnEmojiBack)?.apply { setupButtonProperties(this); topButton = true; contentDescription = getString(R.string.cd_emoji_back); onActionClick = { switchPanel(Panel.QWERTY) } }
        root.findViewById<TwoFingerButton>(R.id.btnEmojiDelete)?.apply { setupButtonProperties(this); contentDescription = getString(R.string.cd_backspace_char); repeatOnHold = true; onActionClick = { sendBackspace() } }
        root.findViewById<TwoFingerButton>(R.id.btnSuggestBack)?.apply { setupButtonProperties(this); topButton = true; contentDescription = getString(R.string.cd_emoji_back); onActionClick = { switchPanel(Panel.QWERTY) } }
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
    // Cap berkas (waktu ubah : ukuran) milik bitmap cache. Foto selalu
    // ditulis aplikasi ke path yang sama, jadi path saja tidak cukup:
    // tanpa cap ini, foto yang baru diganti akan tetap menampilkan
    // bitmap lama dari cache sampai service dimulai ulang — dan warna
    // turunan foto (tambahan ronde 7) ikut salah sumber.
    private var cachedBgStamp: String? = null

    // Warna turunan foto latar untuk sesi input view ini (tambahan
    // ronde 7). Diisi applyKeyboardBackground hanya bila saklar
    // "Sesuaikan Warna dengan Foto Latar" aktif dan foto terpasang;
    // null dalam semua keadaan lain (fitur tidak berpengaruh).
    private var photoDerived: com.pla.voice.data.PhotoColors.Derived? = null

    /**
     * Warna turunan foto: dibaca dari simpanan Prefs bila cap berkas
     * (waktu ubah + ukuran) masih cocok; bila foto baru diganti,
     * diekstrak SEKALI dari bitmap yang sudah ter-decode untuk latar,
     * lalu disimpan. Tidak pernah berjalan per ketukan.
     */
    private fun loadOrExtractPhotoColors(file: File, bmp: android.graphics.Bitmap): com.pla.voice.data.PhotoColors.Derived? {
        val stamp = "${file.lastModified()}:${file.length()}"
        if (prefs.photoDerivedStamp == stamp) {
            val fam = prefs.photoFamilyColors
            if (fam.isNotEmpty()) return com.pla.voice.data.PhotoColors.Derived(prefs.photoKeyColor, prefs.photoPanelColor, fam)
        }
        val derived = try { com.pla.voice.data.PhotoColors.extract(bmp) } catch (_: Exception) { null } ?: return null
        prefs.photoKeyColor = derived.keyColor
        prefs.photoPanelColor = derived.panelColor
        prefs.photoFamilyColors = derived.family
        prefs.photoDerivedStamp = stamp
        return derived
    }

    private fun applyKeyboardBackground(root: KeyboardRootLayout) {
        bgImageView = null
        photoDerived = null
        val path = prefs.keyboardBackgroundPath ?: return
        val file = File(path)
        if (!file.exists()) return
        val stamp = "${file.lastModified()}:${file.length()}"
        val cached = cachedBgBitmap
        if (cached != null && cachedBgPath == path && cachedBgStamp == stamp && !cached.isRecycled) {
            installBackgroundBitmap(root, file, cached)
            return
        }
        // RONDE 16: decode foto TIDAK lagi sinkron di thread utama.
        // Dulu BitmapFactory.decodeFile berjalan di onCreateInputView,
        // jadi keyboard yang memakai foto latar membayar decode gambar
        // penuh SEBELUM tampil. Sekarang keyboard tampil seketika
        // dengan latar bawaan; foto ter-decode di latar dan dipasang
        // begitu siap (biasanya sekejap, dan sesudah itu selalu dari
        // cache bitmap di atas). Ekstraksi warna turunan foto ikut di
        // latar; warna tombol disegarkan saat foto terpasang.
        scope.launch {
            val bmp = withContext(Dispatchers.Default) {
                try {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(path, bounds)
                    var sample = 1
                    while ((bounds.outWidth / sample) > 1440 || (bounds.outHeight / sample) > 1440) sample *= 2
                    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                } catch (_: Exception) { null }
            } ?: return@launch
            if (rootView !== root) return@launch
            if (prefs.keyboardBackgroundPath != path) return@launch
            cachedBgPath = path
            cachedBgBitmap = bmp
            cachedBgStamp = stamp
            installBackgroundBitmap(root, file, bmp)
            // Warna per tombol / turunan foto mungkin terlewat pada
            // pembangunan panel pertama (foto belum siap saat itu).
            applyPerKeyColors()
        }
    }

    /** Pasang bitmap latar + scrim ke root (dipakai jalur cache sinkron dan jalur decode latar ronde 16). */
    private fun installBackgroundBitmap(root: KeyboardRootLayout, file: File, bmp: android.graphics.Bitmap) {
        try {
            // Warna menyesuaikan foto hanya dihitung bila saklarnya
            // aktif; selain itu tidak ada biaya apa pun dari fitur ini.
            if (prefs.matchPhotoColors) {
                photoDerived = loadOrExtractPhotoColors(file, bmp)
            }
            val iv = ImageView(this).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                // RONDE 6: foto + scrim diberi lapisan hardware sendiri
                // supaya gambar ulang wilayah tombol saat ditekan cukup
                // mengompositkan tekstur yang sudah jadi, bukan
                // menggambar ulang bitmap besar pada setiap ketukan.
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
            }
            val scrim = View(this).apply {
                // Scrim mengikuti warna gelap turunan foto bila fitur
                // sesuaikan-foto aktif; selain itu warna panel tema
                // seperti sebelumnya.
                setBackgroundColor(photoDerived?.panelColor ?: ContextCompat.getColor(this@VoiceImeService, activeTheme()?.panelRes ?: R.color.bg_panel))
                alpha = 0.72f
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
            }
            root.addView(iv, 0)
            root.addView(scrim, 1)
            root.setBackgroundColor(Color.TRANSPARENT)
            bgImageView = iv
        } catch (_: Exception) {}
    }

    // --- RONDE 6: tema warna keyboard ---
    // Preset selain "bawaan" menimpa tiga hal secara konsisten: latar
    // panel (root + tab bar + scrim foto), warna tombol, dan warna teks
    // tombol. Tema "bawaan" mengembalikan perilaku persis seperti
    // sebelumnya (warna tombol dari pemilih Warna Tombol di Prefs).
    private fun activeTheme(): com.pla.voice.data.KeyTheme? =
        com.pla.voice.data.KeyThemes.byId(prefs.keyTheme)

    private fun applyTheme(root: View) {
        val theme = activeTheme() ?: return
        val panel = ContextCompat.getColor(this, theme.panelRes)
        val text = ContextCompat.getColor(this, theme.textRes)
        // Bila foto latar terpasang, root sudah transparan dan foto
        // menang secara visual; tema tetap berlaku untuk tombol, teks,
        // tab, dan warna scrim (diatur di applyKeyboardBackground).
        if (bgImageView == null) root.setBackgroundColor(panel)
        tabBar?.setBackgroundColor(panel)
        listOf(tabQwerty, tabEmoji, tabVoice, tabSuggest, tabSettings).forEach { it?.setTextColor(text) }
        tvSuggestInfo?.setTextColor(text)
    }

    private fun setupButtonProperties(btn: TwoFingerButton) {
        // RONDE 16: dari snapshot refreshPropsCache() — tanpa bacaan
        // SharedPreferences per tombol sama sekali.
        btn.soundEnabled = cSoundEnabled; btn.soundVolume = cSoundVolume
        btn.vibrateEnabled = cVibrate; btn.vibrateDuration = cVibrateDuration
        btn.vibrateStyle = cVibrateStyle
        btn.touchSensitivity = cTouchSensitivity
        // RONDE 9: Mode Ketuk Dua Kali dibaca dari Prefs yang sama untuk
        // SEMUA tombol (huruf, angka, simbol, spasi, hapus, enter, tab,
        // saran, emoji, mikrofon) — dan disegarkan di onStartInput lewat
        // daftar propButtons, jadi perubahan saklar di pengaturan
        // langsung berlaku tanpa membangun ulang service.
        btn.doubleTapScope = cDoubleTapScope
        // RONDE 21: ketik jelajah mengikuti deteksi jelajah sentuh
        // (lihat cExploreTyping) — diterapkan ke SEMUA tombol lewat
        // jalur properti yang sama dengan properti lainnya.
        btn.exploreTyping = cExploreTyping
        if (btn !in propButtons) propButtons.add(btn)
    }

    private fun setupTabs() {
        tabQwerty?.let { setupButtonProperties(it); it.topButton = true; it.onActionClick = { switchPanel(Panel.QWERTY) } }
        tabEmoji?.let { setupButtonProperties(it); it.topButton = true; it.onActionClick = { switchPanel(Panel.EMOJI) } }
        tabVoice?.let { setupButtonProperties(it); it.topButton = true; it.onActionClick = { switchPanel(Panel.VOICE) } }
        tabSuggest?.let { setupButtonProperties(it); it.topButton = true; it.onActionClick = { openSuggestPanel() } }
        tabSettings?.let { setupButtonProperties(it); it.topButton = true; it.onActionClick = { switchPanel(Panel.SETTINGS) } }
    }

    private fun currentPrefix(): String {
        if (isPasswordField) return ""
        // RONDE 6: dari pelacak kata lokal — tanpa IPC ke editor.
        return currentWord.toString()
    }

    private fun openSuggestPanel() { buildSuggestList(); switchPanel(Panel.SUGGEST) }

    private fun buildSuggestList() {
        val container = suggestContainer ?: return; container.removeAllViews()
        val prefix = currentPrefix()
        if (prefix.isNotEmpty()) tvSuggestInfo?.text = getString(R.string.suggest_prefix, prefix)
        else tvSuggestInfo?.text = getString(R.string.suggest_general)
        // RONDE 19b: konteks kontak — token email sebagian yang
        // menempel di kursor (satu IPC saat panel dibuka saja).
        val beforeText = if (!isPasswordField) try { currentInputConnection?.getTextBeforeCursor(64, 0)?.toString() } catch (_: Exception) { null } else null
        val partialEmail = beforeText?.let { Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]*$").find(it)?.value }
        // PERBAIKAN DELAY RONDE 3: perhitungan saran (pemindaian kamus
        // WordBank) dipindah ke thread latar; panel tampil seketika dan
        // daftar tombol dibangun kembali di main thread begitu hasil
        // siap, bukan memblokir main thread saat panel dibuka.
        scope.launch {
            // RONDE 19b: kontak tersimpan didahulukan — pasangan
            // (nilai, panjang teks yang diganti saat diketuk).
            val contacts = withContext(Dispatchers.Default) {
                when {
                    prefix.isNotEmpty() && prefix.all { it.isDigit() } && prefix.length >= 3 ->
                        ContactMemory.suggestPhones(prefix).map { it to prefix.length }
                    partialEmail != null ->
                        ContactMemory.suggestEmails(partialEmail).map { it to partialEmail.length }
                    prefix.isEmpty() && emailField ->
                        ContactMemory.suggestEmails("").map { it to 0 }
                    prefix.isEmpty() && phoneField ->
                        ContactMemory.allPhones().map { it to 0 }
                    else -> emptyList()
                }
            }
            val words = withContext(Dispatchers.Default) {
                if (prefix.isNotEmpty()) WordBank.suggest(prefix, 30)
                else listOf("aku","yang","dan","sudah","bisa","mau","tidak","terima kasih","saya","kami","mereka","untuk","dengan","dari","akan","lagi","juga","ada","apa","siapa","kapan","kenapa","bagaimana","kalau","tapi","karena","jadi","atau","ini","itu","sangat","lebih","paling")
            }
            if (suggestContainer !== container) return@launch // panel sudah dibangun ulang
            container.removeAllViews()
            val distinct = words.distinct().take(40)
            if (distinct.isEmpty() && contacts.isEmpty()) { container.addView(TextView(this@VoiceImeService).apply { text = getString(R.string.suggest_empty); setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.text_secondary)); textSize = 14f; setPadding(dp(12), dp(16), dp(12), dp(16)) }); return@launch }
            for ((contact, delLen) in contacts) {
                container.addView(TwoFingerButton(this@VoiceImeService).apply {
                    text = contact; textSize = 18f; isAllCaps = false
                    setTextColor(ContextCompat.getColor(this@VoiceImeService, activeTheme()?.textRes ?: R.color.text_primary))
                    setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, activeTheme()?.keyRes ?: R.color.bg_key))
                    setPadding(dp(16), dp(12), dp(16), dp(12))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(2), dp(4), dp(2)) }
                    contentDescription = getString(R.string.cd_suggest_contact, contact)
                    setupButtonProperties(this); onActionClick = { applySuggestion(contact, delLen, true) }
                })
            }
            for (word in distinct) {
                container.addView(TwoFingerButton(this@VoiceImeService).apply {
                    text = word; textSize = 18f; isAllCaps = false
                    setTextColor(ContextCompat.getColor(this@VoiceImeService, activeTheme()?.textRes ?: R.color.text_primary))
                    setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, activeTheme()?.keyRes ?: R.color.bg_key))
                    setPadding(dp(16), dp(12), dp(16), dp(12))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(2), dp(4), dp(2)) }
                    contentDescription = getString(R.string.cd_suggest_word, word)
                    setupButtonProperties(this); onActionClick = { applySuggestion(word) }
                })
            }
        }
    }

    private fun applySuggestion(word: String, deleteLen: Int = -1, isContact: Boolean = false) {
        val ic = currentInputConnection ?: return; val prefix = currentPrefix()
        val out = if (!isContact && shiftOn) { shiftOn = false; prefs.uppercase = false; refreshLetterLabels(); word.replaceFirstChar { it.uppercase() } } else word
        // Batch edit: hapus + sisip dikirim sebagai satu paket ke editor
        // (mengurangi panggilan IPC antar-proses pada jalur ketukan).
        ic.beginBatchEdit()
        try {
            val del = if (deleteLen >= 0) deleteLen else prefix.length
            if (del > 0) ic.deleteSurroundingText(del, 0)
            ic.commitText("$out ", 1)
        } finally { ic.endBatchEdit() }
        // RONDE 14: di kolom kata sandi, pilihan saran tidak dicatat
        // sebagai pembelajaran WordBank — tidak ada aktivitas kolom
        // sandi yang boleh masuk memori cerdas.
        if (!isPasswordField) scope.launch(Dispatchers.IO) {
            if (isContact) ContactMemory.notePicked(out) else WordBank.noteSuggestionPicked(out)
        }
        currentWord.setLength(0); typeGen++
        rootView?.announceForAccessibility("$out disisipkan"); switchPanel(Panel.QWERTY)
    }

    private fun switchPanel(panel: Panel, announce: Boolean = true) {
        // RONDE 16: bangun panel emoji/stiker tepat saat akan dibuka,
        // hanya bila belum dibangun / kotor / aplikasi berganti.
        if (panel == Panel.EMOJI && (!emojiBuilt || emojiDirty || emojiBuiltPackage != currentPackage)) {
            refreshEmojiPanel()
        }
        currentPanel = panel
        panelQwerty?.visibility = if (panel == Panel.QWERTY) View.VISIBLE else View.GONE
        panelEmoji?.apply { visibility = if (panel == Panel.EMOJI) View.VISIBLE else View.GONE; importantForAccessibility = if (panel == Panel.EMOJI) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        panelVoice?.apply { visibility = if (panel == Panel.VOICE) View.VISIBLE else View.GONE; importantForAccessibility = if (panel == Panel.VOICE) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        panelSuggest?.apply { visibility = if (panel == Panel.SUGGEST) View.VISIBLE else View.GONE; importantForAccessibility = if (panel == Panel.SUGGEST) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        panelSettings?.apply { visibility = if (panel == Panel.SETTINGS) View.VISIBLE else View.GONE; importantForAccessibility = if (panel == Panel.SETTINGS) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        highlightTab(tabQwerty, panel == Panel.QWERTY); highlightTab(tabEmoji, panel == Panel.EMOJI)
        highlightTab(tabVoice, panel == Panel.VOICE); highlightTab(tabSuggest, panel == Panel.SUGGEST); highlightTab(tabSettings, panel == Panel.SETTINGS)
        if (panel == Panel.VOICE) refreshVoiceDeleteScopeUi()
        if (announce) { rootView?.announceForAccessibility(when (panel) { Panel.QWERTY -> "Panel huruf"; Panel.EMOJI -> "Panel emoji"; Panel.VOICE -> "Panel suara"; Panel.SUGGEST -> "Panel saran kata"; Panel.SETTINGS -> "Panel pengaturan" }) }
    }

    private fun highlightTab(btn: TwoFingerButton?, active: Boolean) {
        val theme = activeTheme()
        val res = when {
            theme != null && active -> theme.keyRes
            theme != null -> theme.panelRes
            active -> R.color.bg_tab_active
            else -> R.color.bg_tab_inactive
        }
        btn?.setBackgroundColor(ContextCompat.getColor(this, res))
    }

    private fun buildQwerty() {
        val container = qwertyContainer ?: return; container.removeAllViews(); letterButtons.clear(); backspaceButtons.clear()
        // PERBAIKAN TINGGI (dipertahankan): slot baris atas selalu
        // disediakan lewat numberRow. Di halaman huruf ia berisi baris
        // angka (VISIBLE) atau dikosongkan (INVISIBLE — slotnya tetap
        // ada, tidak dihilangkan); di halaman tanda baca dan papan
        // angka ia GONE dan tempat slotnya diambil baris isi pertama.
        // Penjangkaran baris bawahnya sendiri TIDAK lagi diserahkan ke
        // hitungan tangan tiap cabang di bawah ini: semua panel —
        // huruf, tanda baca, papan angka — dirakit oleh
        // assemblePanel() yang menegakkan rangka yang sama (ronde 15).
        numberRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f); visibility = when { numericPadActive -> View.GONE; symbolPage != 0 -> View.GONE; prefs.showNumberRow -> View.VISIBLE; else -> View.INVISIBLE } }
        for (n in listOf("1","2","3","4","5","6","7","8","9","0")) numberRow?.addView(createButton(n, prefs.textSizeSp.toFloat(), 1f) { typeChar(n) })
        container.addView(numberRow)
        val contentRows = mutableListOf<View>()
        val bottomRow: View = if (numericPadActive) {
            // RONDE 14: papan angka-saja untuk kolom angka/PIN —
            // 3 baris digit + baris ke-4, baris bawahnya khusus papan
            // angka (pengalih tanda baca + enter lebar, tanpa spasi).
            contentRows.addAll(buildNumberPadRows())
            createNumberPadBottomRow()
        } else when (symbolPage) {
            0 -> {
                contentRows.add(createKeyRow(listOf("q","w","e","r","t","y","u","i","o","p")))
                contentRows.add(createKeyRow(listOf("a","s","d","f","g","h","j","k","l"), 0.5f))
                contentRows.add(createKeyRow(listOf("SHIFT","z","x","c","v","b","n","m","BACKSPACE")))
                createBottomRow()
            }
            // RONDE 10: tiga mode — Huruf, Tanda Baca 1 (set lengkap
            // keyboard komputer), Tanda Baca 2 (sisanya).
            // RONDE 20 (rangka Gboard yang sebenarnya): baris ke-3
            // tiap halaman dibangun createSymbolRow3 — tombol
            // pengalih halaman di posisi SHIFT dan tombol hapus di
            // kanan MENGAPIT simbol-simbol baris ke-3, persis
            // Gboard; baris ke-4 adalah baris simbol biasa.
            // RONDE 22: halaman 1 dan 2 kini TIGA baris isi + baris
            // bawah, persis Gboard — tidak ada baris simbol ke-4;
            // koma/titik (halaman 1) dan </> (halaman 2) tinggal di
            // baris bawah. Pengalih halaman 2 kembali ke halaman 1
            // (label ?123), bukan maju ke halaman 3; halaman 3
            // (lanjutan) hanya dicapai lewat putaran tombol mode.
            1 -> {
                contentRows.add(createKeyRow(SymbolPages.page1[0]))
                contentRows.add(createKeyRow(SymbolPages.page1[1]))
                contentRows.add(createSymbolRow3(SymbolPages.page1[2], fromPage = 1, targetPage = 2))
                createBottomRow()
            }
            2 -> {
                contentRows.add(createKeyRow(SymbolPages.page2[0]))
                contentRows.add(createKeyRow(SymbolPages.page2[1]))
                contentRows.add(createSymbolRow3(SymbolPages.page2[2], fromPage = 2, targetPage = 1))
                createBottomRow()
            }
            else -> {
                contentRows.add(createKeyRow(SymbolPages.page3[0]))
                contentRows.add(createKeyRow(SymbolPages.page3[1]))
                contentRows.add(createSymbolRow3(SymbolPages.page3[2], fromPage = 3, targetPage = 1))
                contentRows.add(createKeyRow(SymbolPages.page3Row4))
                createBottomRow()
            }
        }
        assemblePanel(container, contentRows, bottomRow)
        refreshLetterLabels(); refreshBackspaceDescription(); applyPerKeyColors()
        qwertyBuiltSignature = qwertySignature()
    }

    /**
     * RONDE 15 (perintah Lutfi): perakit rangka panel SATU-SATUNYA
     * untuk semua panel selayar penuh di qwertyContainer — halaman
     * huruf, Tanda Baca 1, Tanda Baca 2, dan papan angka.
     *
     * Latar masalahnya: sebelumnya tiap panel dirakit jalannya
     * sendiri-sendiri, dan kesamaan posisi baris bawah antar panel
     * hanya hasil hitungan tangan yang KEBETULAN sama di tiga tempat
     * berbeda — halaman huruf mencapainya lewat slot baris angka
     * (numberRow yang di-GONE/INVISIBLE-kan) + 3 baris isi + baris
     * bawah; halaman tanda baca lewat 4 baris isi + baris bawah
     * (blok isinya mulai satu slot lebih di atas daripada baris
     * huruf); papan angka lewat jalur kembali-dini dengan baris
     * bawahnya sendiri. Tidak ada satu pun yang MENJAMIN baris bawah
     * tidak bisa bergeser: satu suntingan yang mengubah jumlah baris
     * di satu cabang akan mengangkat/menurunkan baris spasi di panel
     * itu saja, diam-diam — persis keluhan Lutfi bahwa di tanda baca
     * "yang bawah" tidak duduk persis seperti di huruf.
     *
     * Aturan rangka yang kini ditegakkan di satu tempat ini:
     * - total slot baris berbobot selalu tepat PANEL_ROW_SLOTS (5);
     *   setiap slot tingginya 0 + bobot 1, jadi tinggi tiap baris dan
     *   posisi piksel tiap slot identik di semua panel;
     * - baris bawah (yang berisi spasi; di papan angka: enter lebar)
     *   SELALU anak terakhir wadah — duduk di slot terbawah, menempel
     *   ke dasar keyboard, di posisi piksel yang sama pada halaman
     *   huruf, Tanda Baca 1, Tanda Baca 2, dan papan angka;
     * - baris isi terbawah selalu tepat di atas baris bawah, tanpa
     *   celah kosong di antaranya;
     * - bila suatu panel menyediakan baris lebih sedikit dari
     *   rangka, kekurangannya diisi slot kosong INVISIBLE di ATAS
     *   (sesudah slot baris angka, sebelum baris isi pertama): sisa
     *   ruang selalu terkumpul di atas, tidak pernah di bawah,
     *   sehingga dua slot terbawah tidak bisa bergeser apa pun isi
     *   panelnya.
     *
     * Slot kosong memakai View polos (bukan ViewGroup), jadi lewati
     * begitu saja oleh applyPerKeyColors yang hanya mengolah baris
     * berisi tombol. Lapisan penegas kedua: gravity wadah BOTTOM
     * (diatur di bindViews) menempelkan isi ke dasar bila total isi
     * suatu saat kurang dari tinggi wadah.
     */
    private fun assemblePanel(container: LinearLayout, contentRows: List<View>, bottomRow: View) {
        val topSlot = if (numberRow?.visibility != View.GONE) 1 else 0
        val missing = PANEL_ROW_SLOTS - (topSlot + contentRows.size + 1)
        repeat(missing.coerceAtLeast(0)) {
            container.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                visibility = View.INVISIBLE
            })
        }
        for (row in contentRows) container.addView(row)
        container.addView(bottomRow)
    }

    /**
     * RONDE 14: papan angka-saja untuk kolom angka/PIN. Susunan:
     * baris 1-2-3, 4-5-6, 7-8-9, lalu baris ke-4 berisi tombol ABC
     * (kembali ke huruf), angka 0, dan tombol hapus — pola papan
     * angka telepon pada umumnya. Keempat barisnya DIKEMBALIKAN
     * sebagai daftar, tidak lagi ditambahkan langsung ke wadah:
     * perakitan ke qwertyContainer — beserta baris bawahnya dari
     * createNumberPadBottomRow (tombol pengalih ke tanda baca dan
     * tombol enter/selesai yang lebar, selalu tampil; kolom PIN
     * membutuhkan tombol selesai, spasi tidak ada di papan ini) —
     * dilakukan assemblePanel() di buildQwerty (ronde 15), supaya
     * rangka papan angka dijamin sama dengan panel lain.
     * Semua tombol dibangun lewat createButton yang sama, jadi Mode
     * Ketuk Dua Kali (ronde 9), zona mati GestureContainer, dan efek
     * bunyi/getar fire-and-forget berlaku persis seperti tombol lain.
     */
    private fun buildNumberPadRows(): List<View> {
        val rows = mutableListOf<View>()
        rows.add(createNumberPadRow(listOf("1", "2", "3")))
        rows.add(createNumberPadRow(listOf("4", "5", "6")))
        rows.add(createNumberPadRow(listOf("7", "8", "9")))
        val row4 = GestureContainer(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f); setPadding(dp(2), dp(4), dp(2), dp(4)); slideEnabled = false }
        val abcBtn = createButton("ABC", prefs.textSizeSp.toFloat() - 2, 1.3f) {
            numericPadActive = false
            symbolPage = 0
            buildQwerty()
            rootView?.announceForAccessibility("Mode huruf")
        }
        abcBtn.contentDescription = getString(R.string.cd_symbol_abc)
        row4.addView(abcBtn)
        row4.addView(createButton("0", prefs.textSizeSp.toFloat() + 4f, 1f) { typeChar("0") })
        val bs = createButton(getString(R.string.btn_backspace), prefs.textSizeSp.toFloat(), 1.3f) { sendBackspace() }
        bs.repeatOnHold = true; backspaceButtons.add(bs); row4.addView(bs)
        rows.add(row4)
        return rows
    }

    private fun createNumberPadRow(digits: List<String>): GestureContainer {
        val row = GestureContainer(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f); setPadding(dp(2), dp(4), dp(2), dp(4)); slideEnabled = false }
        for (d in digits) row.addView(createButton(d, prefs.textSizeSp.toFloat() + 4f, 1f) { typeChar(d) })
        return row
    }

    /** Baris bawah papan angka: pengalih ke Tanda Baca 1 + enter/selesai lebar (selalu ada, tidak tergantung saklar tombol enter). */
    private fun createNumberPadBottomRow(): GestureContainer {
        val row = GestureContainer(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f); setPadding(dp(2), dp(4), dp(2), dp(4)); slideEnabled = false }
        val modeBtn = createButton("?123", prefs.textSizeSp.toFloat() - 2, 1.5f) {
            numericPadActive = false
            symbolPage = 1
            buildQwerty()
            rootView?.announceForAccessibility("Tanda baca 1")
        }
        modeBtn.contentDescription = getString(R.string.cd_symbol_open)
        row.addView(modeBtn)
        row.addView(createButton(getString(R.string.btn_enter), prefs.textSizeSp.toFloat() + 2f, 4.5f) { performEnter() })
        return row
    }

    /**
     * RONDE 7: warna PER TOMBOL (perintah Lutfi). Hanya berjalan bila
     * saklar "Warna Setiap Tombol" aktif; bila mati, fungsi ini tidak
     * melakukan apa pun dan tombol mempertahankan warna tema/pemilih
     * Warna Tombol persis seperti sebelumnya.
     *
     * Diterapkan SATU KALI di akhir pembangunan panel (buildQwerty) —
     * warna dihitung dari posisi tombol, bukan per ketukan, jadi jalur
     * ketukan anti-delay ronde 6 tidak bertambah pekerjaan apa pun.
     * Mencakup semua panel yang dibangun buildQwerty: baris angka,
     * huruf, semua halaman simbol, baris geser simbol, dan baris bawah
     * (tombol mode, koma, spasi, titik, enter mengikuti coraknya juga).
     *
     * Setiap tombol: latar diganti warnanya (tint tema dibersihkan agar
     * warnanya persis) dan warna teks menyesuaikan kontras. Fitur ini
     * MURNI VISUAL: deskripsi aksesibilitas (contentDescription) tombol
     * TIDAK diubah sama sekali — Lutfi secara eksplisit meminta nama
     * warna tidak disebutkan, karena penyebutan per tombol akan
     * memperlambat dan menyusahkannya yang suka mengetik cepat.
     *
     * Kombinasi dengan "Sesuaikan Warna dengan Foto Latar" (photoDerived
     * terisi hanya bila saklar foto aktif DAN foto terpasang):
     * - warna per tombol + foto: corak tetap dari pemilih corak, tetapi
     *   warnanya diambil dari keluarga warna foto, bukan palet tetap;
     * - foto saja (tanpa warna per tombol): semua tombol memakai warna
     *   turunan foto yang seragam;
     * - tanpa foto: persis perilaku palet/tema seperti sebelumnya.
     */
    private fun applyPerKeyColors() {
        val perKey = prefs.perKeyColors
        val derived = photoDerived
        if (!perKey && derived == null) return
        val container = qwertyContainer ?: return
        val pattern = prefs.perKeyPattern
        val family = derived?.family
        var rowIndex = 0
        var globalIndex = 0
        for (r in 0 until container.childCount) {
            val row = container.getChildAt(r) as? ViewGroup ?: continue
            if (row.visibility != View.VISIBLE) continue
            var colIndex = 0
            var rowHasButton = false
            for (c in 0 until row.childCount) {
                val btn = row.getChildAt(c) as? TwoFingerButton ?: continue
                val colorInt = when {
                    perKey && family != null -> family[com.pla.voice.data.KeyColors.indexFor(pattern, rowIndex, colIndex, globalIndex) % family.size]
                    perKey -> ContextCompat.getColor(this, com.pla.voice.data.KeyColors.entryFor(pattern, rowIndex, colIndex, globalIndex).res)
                    else -> derived!!.keyColor
                }
                btn.backgroundTintList = null
                btn.setBackgroundColor(colorInt)
                btn.setTextColor(com.pla.voice.data.KeyColors.readableTextColor(colorInt))
                // contentDescription SENGAJA tidak disentuh sama sekali
                // (koreksi Lutfi: nama warna tidak boleh disebutkan).
                colIndex++
                globalIndex++
                rowHasButton = true
            }
            if (rowHasButton) rowIndex++
        }
    }

    /**
     * RONDE 10: baris ke-4 halaman tanda baca. Posisi tombol SHIFT di
     * halaman huruf di sini menjadi TOMBOL PENGALIH HALAMAN (pola
     * Gboard: di Tanda Baca 1 tertulis "=\<" menuju Tanda Baca 2; di
     * Tanda Baca 2 tertulis "ABC" kembali ke huruf) — bukan tombol
     * shift yang tidak berguna di halaman simbol. Sesudahnya simbol-
     * simbol baris ke-4 halaman itu, lalu tombol hapus seperti biasa.
     * Tombol pengalih dan simbol dibangun lewat createButton yang
     * sama, jadi Mode Ketuk Dua Kali (ronde 9) dan efek bunyi/getar
     * fire-and-forget berlaku untuk mereka juga.
     */
    // RONDE 20: baris ke-3 halaman tanda baca, berapit seperti
    // Gboard — tombol pengalih halaman di kiri (posisi bekas SHIFT)
    // dan tombol hapus di kanan mengapit simbol-simbol baris ke-3.
    // (Ronde 19 menaruh keduanya di baris ke-4; akibatnya tombol di
    // atas hapus bukan "/" seperti di Gboard — itulah keluhan
    // Lutfi yang diperbaiki ronde ini.)
    private fun createSymbolRow3(symbols: List<String>, fromPage: Int, targetPage: Int): GestureContainer {
        val row = GestureContainer(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f); setPadding(dp(2), dp(4), dp(2), dp(4)); slideEnabled = false }
        // Tombol pengalih berpindah ANTAR halaman tanda baca —
        // RONDE 22 (persis Gboard): 1 -> 2 (label "=\\<"), lalu
        // 2 -> 1 dan 3 -> 1 (label "?123"). Halaman 3 tidak dicapai
        // dari sini, melainkan dari putaran tombol mode di baris
        // bawah. Ke huruf lewat tombol mode, seperti Gboard.
        val switchBtn = createButton(SymbolPages.switchLabel(fromPage), prefs.textSizeSp.toFloat() - 2, 1.3f) {
            symbolPage = targetPage
            buildQwerty()
            rootView?.announceForAccessibility("Tanda baca $targetPage")
        }
        switchBtn.contentDescription = getString(when (targetPage) { 2 -> R.string.cd_symbol_page2; 3 -> R.string.cd_symbol_page3; else -> R.string.cd_symbol_page1 })
        row.addView(switchBtn)
        for (s in symbols) {
            val b = createButton(s, prefs.textSizeSp.toFloat(), 0.8f) { typeChar(s) }
            b.contentDescription = SymbolPages.nameFor(s)
            row.addView(b)
        }
        val bs = createButton(getString(R.string.btn_backspace), prefs.textSizeSp.toFloat(), 1.3f) { sendBackspace() }; bs.repeatOnHold = true; backspaceButtons.add(bs); row.addView(bs); return row
    }

    private fun createKeyRow(labels: List<String>, sideSpacerWeight: Float = 0f): GestureContainer {
        val row = GestureContainer(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f); setPadding(dp(2), dp(4), dp(2), dp(4)); slideEnabled = prefs.touchSensitivity >= 2 && symbolPage == 0 }
        if (sideSpacerWeight > 0f) row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, sideSpacerWeight) })
        for (label in labels) {
            val btn = createButton(label = when (label) { "SHIFT" -> getString(R.string.btn_shift); "BACKSPACE" -> getString(R.string.btn_backspace); else -> label }, textSize = prefs.textSizeSp.toFloat(), weight = 1f, action = { when (label) { "SHIFT" -> toggleShift(); "BACKSPACE" -> sendBackspace(); else -> typeChar(label) } })
            // RONDE 10: di halaman tanda baca, deskripsi TalkBack
            // tombol menyebut NAMA tandanya dalam bahasa Indonesia
            // (mis. "tanda seru", "kurung buka"), bukan karakter
            // mentahnya. Halaman huruf tidak berubah sama sekali.
            if (symbolPage != 0 && label != "SHIFT" && label != "BACKSPACE") btn.contentDescription = SymbolPages.nameFor(label)
            if (label == "BACKSPACE") { btn.repeatOnHold = true; backspaceButtons.add(btn) } else if (label != "SHIFT" && symbolPage == 0) letterButtons.add(btn)
            row.addView(btn)
        }
        if (sideSpacerWeight > 0f) row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, sideSpacerWeight) }); return row
    }

    // PERBAIKAN: TIDAK auto-return ke ABC setelah ketik simbol
    // Tetap di mode simbol sampai pengguna tekan tombol ABC sendiri
    // atau sesi masukan baru dimulai (onStartInput selalu kembali
    // ke Mode Huruf — ronde 10)
    private fun typeChar(label: String) {
        // RONDE 6: jalur huruf seminimal mungkin — satu-satunya
        // pekerjaan sinkron adalah commit karakter itu sendiri.
        // Keadaan shift dibaca dari field (bukan SharedPreferences),
        // kata berjalan dicatat lokal, dan penyegaran label huruf
        // setelah one-shot shift ditunda ke frame berikutnya
        // (digabung bila beruntun), bukan dikerjakan di jalur tombol.
        typeGen++
        if (symbolPage == 0) {
            val text = if (shiftOn) label.uppercase() else label
            commitPlain(text)
            // RONDE 14: karakter kolom kata sandi TIDAK dicatat ke
            // pelacak kata — kata sandi tidak boleh masuk jalur
            // pembelajaran/koreksi dalam bentuk apa pun, bahkan
            // catatan di memori proses sekalipun.
            if (!isPasswordField && currentWord.length < 40) currentWord.append(label.lowercase())
            if (shiftOn) {
                shiftOn = false
                prefs.uppercase = false
                mainHandler.removeCallbacks(labelRefreshRunnable)
                mainHandler.post(labelRefreshRunnable)
            }
        } else {
            commitPlain(label)
            currentWord.setLength(0)
            // Tidak lagi auto-return, tetap di halaman simbol yang sama
        }
        noteTyped()
    }

    private fun createBottomRow(): GestureContainer {
        val row = GestureContainer(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f); setPadding(dp(2), dp(4), dp(2), dp(4)); slideEnabled = false }
        // RONDE 10: tombol pengalih berputar di TIGA mode — Huruf ->
        // Tanda Baca 1 -> Tanda Baca 2 -> Huruf. Setiap sentuhan
        // berpindah tepat satu mode.
        // RONDE 14: di kolom ANGKA, putaran dari Tanda Baca 2 kembali
        // ke PAPAN ANGKA (rumah kolom itu, label tombolnya "123"),
        // bukan ke huruf — papan angka adalah titik awal kolom angka.
        val modeLabel = when (symbolPage) { 0 -> "?123"; 1 -> "=\\<"; 2 -> "=\\<"; else -> if (numericField) "123" else "ABC" }
        val modeBtn = createButton(modeLabel, prefs.textSizeSp.toFloat() - 2, 1.5f) {
            if (numericField && symbolPage == 2) {
                symbolPage = 0; numericPadActive = true; buildQwerty(); rootView?.announceForAccessibility("Papan angka")
            } else {
                symbolPage = (symbolPage + 1) % 4; buildQwerty(); rootView?.announceForAccessibility(when (symbolPage) { 0 -> "Mode huruf"; 1 -> "Tanda baca 1"; 2 -> "Tanda baca 2"; else -> "Tanda baca 3" })
            }
        }
        modeBtn.contentDescription = getString(when (symbolPage) { 0 -> R.string.cd_symbol_open; 1 -> R.string.cd_symbol_page2; 2 -> R.string.cd_symbol_page3; else -> if (numericField) R.string.cd_number_pad else R.string.cd_symbol_abc })
        row.addView(modeBtn)
        // RONDE 22 (persis Gboard): di halaman tanda baca 2, slot
        // koma diisi "<" dan slot titik diisi ">" — koma/titik hanya
        // ada di baris bawah halaman huruf, halaman 1, dan halaman
        // lanjutan. Tombol </> adalah tombol simbol biasa (lewat
        // typeChar, dengan nama TalkBack dari SymbolPages).
        if (prefs.showCommaDot) {
            if (symbolPage == 2) {
                val bLt = createButton("<", prefs.textSizeSp + 4f, 1f) { typeChar("<") }
                bLt.contentDescription = SymbolPages.nameFor("<")
                row.addView(bLt)
            } else {
                row.addView(createButton(",", prefs.textSizeSp + 4f, 1f) { val wComma = if (isPasswordField) null else currentWord.toString().ifEmpty { null }; typeGen++; commitPlain(","); currentWord.setLength(0); if (wComma != null) launchWordTranslate(wComma, typeGen, ","); noteTyped() })
            }
        }
        val btnSpace = createButton(getString(R.string.btn_space), prefs.textSizeSp.toFloat() - 2, if (prefs.showCommaDot) 4.5f else 5.5f) { commitSpaceWithFix() }
        btnSpace.setOnLongClickListener { switchPanel(Panel.VOICE); true }; row.addView(btnSpace)
        if (prefs.showCommaDot) {
            if (symbolPage == 2) {
                val bGt = createButton(">", prefs.textSizeSp + 4f, 1f) { typeChar(">") }
                bGt.contentDescription = SymbolPages.nameFor(">")
                row.addView(bGt)
            } else {
                row.addView(createButton(".", prefs.textSizeSp + 4f, 1f) { val wDot = if (isPasswordField) null else currentWord.toString().ifEmpty { null }; completeWordBeforePunctuation(); typeGen++; commitPlain("."); currentWord.setLength(0); if (wDot != null) launchWordTranslate(wDot, typeGen, ".") })
            }
        }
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
        // RONDE 14 (pertahanan berlapis): kata dari kolom kata sandi/
        // PIN tidak pernah dipelajari atau divonis koreksinya. Jalur
        // pemanggil sebenarnya sudah menyaring (commitSpaceWithFix
        // memberi word=null dan completeWordBeforePunctuation mundur
        // lebih awal di kolom sandi); penjaga ini memastikan tidak
        // ada jalur sekarang atau nanti yang membocorkan kata sandi
        // ke WordBank.
        if (isPasswordField) return
        // RONDE 19b: ajarkan pasangan kata yang tadi dihapus utuh ->
        // kata yang kini ditulis sebagai gantinya (WordBank sendiri
        // yang menyaringnya dengan aturan subsekuens singkatan).
        val taughtFrom = lastDeletedWord
        if (taughtFrom != null) {
            lastDeletedWord = null
            val replacement = word.trim()
            if (deletedCorrection == null && replacement.isNotEmpty() && !replacement.contains(' ')) {
                scope.launch(Dispatchers.IO) { WordBank.learnFix(taughtFrom, replacement) }
            }
        }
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
            // RONDE 16: learnWord kini hanya mencatat ke antrean batch
            // konkuren WordBank (tanpa coroutine, tanpa I/O, tanpa
            // kunci) — aman dan murah dipanggil langsung di sini.
            WordBank.learnWord(w)
        }
    }

    /** Kata terakhir sebelum tanda baca/enter juga dihitung selesai. */
    private fun completeWordBeforePunctuation() {
        if (isPasswordField) return
        // Pelacak lokal lebih dulu; IPC hanya cadangan bila pelacak
        // kosong (mis. kata sudah ada di kolom sebelum keyboard dibuka).
        val w = currentWord.toString().ifEmpty { lastWordBeforeCursor() ?: "" }
        if (w.isNotEmpty()) onWordCompleted(w)
    }

    // RONDE 19b: tangkap email / nomor telepon yang baru selesai
    // ditulis (token terakhir menempel di kursor) ke Memori Kontak.
    // Berjalan di latar; tidak pernah di kolom kata sandi.
    private fun captureContactBeforeCursor() {
        if (isPasswordField) return
        val ic = currentInputConnection ?: return
        val before = try { ic.getTextBeforeCursor(64, 0)?.toString() } catch (_: Exception) { null } ?: return
        scope.launch(Dispatchers.IO) {
            val email = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}").findAll(before).lastOrNull { it.range.last == before.length - 1 }
            if (email != null) ContactMemory.learnEmail(email.value)
            val phone = Regex("\\+?\\d[\\d \\-]{7,}\\d").findAll(before).lastOrNull { it.range.last == before.length - 1 }
            if (phone != null) ContactMemory.learnPhone(phone.value)
        }
    }

    private fun commitSpaceWithFix() {
        captureContactBeforeCursor()
        val ic = currentInputConnection ?: run { Toast.makeText(this, "Kolom teks tidak aktif", Toast.LENGTH_SHORT).show(); return }
        // RONDE 6: kata terakhir diambil dari pelacak LOKAL (tanpa IPC
        // getTextBeforeCursor di jalur tombol), dan SPASI DIKIRIM
        // SEKETIKA. Perhitungan koreksi (fixWord/fixTypo) berjalan di
        // thread latar; hasilnya diterapkan sesudahnya hanya bila
        // teks di editor masih persis "kata + spasi" dan pengguna
        // belum mengetik apa pun lagi (generasi ketikan sama) —
        // verifikasi itu memakai IPC di luar jalur tombol.
        val word = if (isPasswordField) null else currentWord.toString().ifEmpty { null }
        currentWord.setLength(0)
        val genAtSpace = ++typeGen
        // RONDE 19 (permintaan Lutfi): TANDA SERU OTOMATIS untuk
        // perintah req di komentar TikTok. Mengetik "req" (atau
        // "request") di AWAL baris lalu spasi -> teks menjadi
        // "!req " supaya perintah request lagu terbaca bot TikTok
        // walau pengguna lupa tanda serunya. Hanya di TikTok, hanya
        // bila saklarnya dinyalakan, tidak pernah di kolom sandi.
        // RONDE 27 (laporan Lutfi): "play" perintah yang sama
        // ("!play ...") — sebelumnya tidak mendapat tanda seru
        // sehingga request-nya tidak terbaca. Daftar perintahnya
        // di BangCommand; "!play" manual tidak digandakan.
        if (cAutoBangReq && word != null && !isPasswordField &&
            BangCommand.isBangCommand(word) &&
            isTikTokField() && isLineStartBefore(word)) {
            try {
                ic.deleteSurroundingText(word.length, 0)
                ic.commitText("!$word ", 1)
            } catch (_: Exception) { ic.commitText(" ", 1) }
            rootView?.announceForAccessibility("Tanda seru ditambahkan: !$word")
            noteTyped()
            return
        }
        // Kasus khusus belajar: pengguna menghapus hasil koreksi lalu
        // mengetik ulang kata asalnya persis -> itu PENOLAKAN. Jangan
        // koreksi lagi kata yang sama; catat penolakannya dan perkuat
        // versi pengguna sebagai kata pribadi.
        val deleted = deletedCorrection
        if (word != null && deleted != null && word.lowercase() == deleted.first) {
            deletedCorrection = null
            ic.commitText(" ", 1)
            announcePasswordChar(" ")
            scope.launch(Dispatchers.IO) {
                WordBank.noteCorrectionRejected(deleted.first, deleted.second)
                WordBank.learnWord(deleted.first)
            }
            noteTyped()
            // RONDE 17: kata yang diketik ulang persis oleh pengguna
            // tidak diterjemahkan dan tidak dikoreksi lagi (penolakan).
            return
        }
        ic.commitText(" ", 1)
        announcePasswordChar(" ")
        if (word != null && prefs.spaceAutoFix) {
            scope.launch {
                val fixed = withContext(Dispatchers.Default) {
                    // Urutan: (a) map singkatan persis lebih dulu,
                    // (b) koreksi typo berdasarkan kemiripan ejaan.
                    AutoCorrect.fixWord(word) ?: AutoCorrect.fixTypo(word)
                }
                if (fixed == null || fixed == word) {
                    onWordCompleted(word)
                    launchWordTranslate(word, genAtSpace)
                    return@launch
                }
                // Terapkan hanya bila tidak ada ketukan lain sejak
                // spasi dan editor masih persis "kata + spasi".
                if (genAtSpace != typeGen) { onWordCompleted(word); return@launch }
                val conn = currentInputConnection ?: run { onWordCompleted(word); return@launch }
                val tail = try { conn.getTextBeforeCursor(word.length + 1, 0)?.toString() ?: "" } catch (_: Exception) { "" }
                if (tail != "$word ") { onWordCompleted(word); return@launch }
                try {
                    // Koreksi lama yang belum divonis dianggap diterima:
                    // pengguna sudah lanjut menyelesaikan kata lain.
                    pendingCorrection?.let { p ->
                        pendingCorrection = null
                        scope.launch(Dispatchers.IO) { WordBank.noteCorrectionAccepted(p.first, p.second) }
                    }
                    conn.beginBatchEdit()
                    try {
                        conn.deleteSurroundingText(word.length + 1, 0)
                        conn.commitText("$fixed ", 1)
                    } finally { conn.endBatchEdit() }
                    rootView?.announceForAccessibility("$word dibetulkan menjadi $fixed")
                    pendingCorrection = word.lowercase() to fixed.lowercase()
                    deletedCorrection = null
                    launchWordTranslate(fixed, genAtSpace)
                } catch (_: Exception) { onWordCompleted(word) }
            }
        } else if (word != null) {
            onWordCompleted(word)
            launchWordTranslate(word, genAtSpace)
        }
        noteTyped()
        // RONDE 17: spasi TIDAK lagi memicu terjemahan segmen. Sesuai
        // pilihan pengguna: mode "kata" menerjemahkan kata yang baru
        // selesai (launchWordTranslate di atas), mode "paragraf"
        // menunggu paragraf selesai (enter / diam sesudah tanda akhir).
    }

    /**
     * RONDE 4 (perintah Lutfi): terjemahan ketikan TIDAK lagi menyala
     * secara bawaan dan TIDAK lagi ikut menyala dari saklar terjemahan
     * suara. Ia hanya berjalan bila pengguna menyalakan sendiri saklar
     * khususnya, "Terjemahkan ketikan" (translateTyping, bawaan mati),
     * dan itupun sepenuhnya DIAM — tanpa pengumuman apa pun saat
     * mengetik (lihat blok Mode Terjemahan ronde 17).
     */
    private fun typingTranslateEnabled(): Boolean = cTranslateTyping // RONDE 16: snapshot per sesi, tanpa bacaan Prefs per ketukan (noteTyped memanggil ini tiap karakter)

    private fun noteTyped() {
        lastTypeTime = System.currentTimeMillis(); translateGeneration++
        // RONDE 18: jadwalkan perapian tanda baca Per Kalimat saat
        // pengguna berhenti mengetik (jalur terpisah dari terjemahan).
        if (cAutoPunct && cAutoPunctMode == "kalimat" && !isPasswordField) {
            mainHandler.removeCallbacks(idleAutoPunctRunnable)
            mainHandler.postDelayed(idleAutoPunctRunnable, 1400)
        }
        if (!typingTranslateEnabled() || isPasswordField) return
        mainHandler.removeCallbacks(idleTranslateRunnable); mainHandler.postDelayed(idleTranslateRunnable, 1500)
    }
    private fun typingAllowed(): Boolean = typingTranslateEnabled() && !isPasswordField && !isTranslatingTyping && prefs.sourceLang != prefs.targetLang && currentInputConnection != null

    // ============================================================
    // RONDE 17: MODE TERJEMAHAN KETIKAN — pilihan pengguna di menu
    // Terjemahan: "kata" (Per Kata) atau "paragraf" (Per Paragraf).
    //
    // Aturan ronde 4 tetap berlaku penuh untuk KEDUA mode: jalur ini
    // sepenuhnya DIAM — tidak ada pengumuman menerjemahkan, berhasil,
    // maupun gagal dalam bentuk apa pun saat mengetik. Keberhasilan
    // hanya mengganti teks secara diam-diam; kegagalan tidak
    // melakukan apa-apa. Diagnosis hanya lewat tombol Uji Terjemahan
    // di pengaturan, atas tindakan eksplisit pengguna sendiri.
    // ============================================================

    /**
     * Mode PER KATA: terjemahkan SATU kata yang baru selesai diketik.
     * [finalWord] adalah kata persis seperti yang kini ada di editor
     * (sudah termasuk hasil autocorrect bila ada), [suffix] adalah
     * penutupnya di editor (" " dari spasi, "." / "," dari tombol
     * tanda baca). Hasil hanya diterapkan bila generasi ketikan belum
     * berubah dan teks di depan kursor masih persis kata + penutup
     * itu — selain itu dibatalkan diam-diam.
     */
    private fun launchWordTranslate(finalWord: String, genAtSpace: Int, suffix: String = " ") {
        if (!typingTranslateEnabled() || isPasswordField) return
        if (cTranslateMode != "kata") return
        if (prefs.sourceLang == prefs.targetLang) return
        if (finalWord.length < 2 || finalWord.any { it.isDigit() } || finalWord.contains(' ')) return
        scope.launch {
            val result = try { TranslationManager.translate(finalWord, prefs.sourceLang, prefs.targetLang) } catch (_: Exception) { null }
            if (result.isNullOrBlank() || result.trim() == finalWord) return@launch
            if (genAtSpace != typeGen) return@launch
            val conn = currentInputConnection ?: return@launch
            val tailLen = finalWord.length + suffix.length
            val tail = try { conn.getTextBeforeCursor(tailLen, 0)?.toString() ?: "" } catch (_: Exception) { "" }
            if (tail != finalWord + suffix) return@launch
            try {
                conn.beginBatchEdit()
                try {
                    conn.deleteSurroundingText(tailLen, 0)
                    conn.commitText(result.trim() + suffix, 1)
                } finally { conn.endBatchEdit() }
            } catch (_: Exception) {}
        }
    }

    /** Apakah kolom teks saat ini milik aplikasi TikTok? Paket tak dikenal dianggap boleh (sebagian kolom tidak melapor). */
    private fun isTikTokField(): Boolean {
        val pkg = try { currentInputEditorInfo?.packageName } catch (_: Exception) { null } ?: return true
        return pkg.contains("musically") || pkg.contains("trill") || pkg.contains("tiktok", ignoreCase = true)
    }

    /** Apakah [word] (yang baru diketik, belum termasuk spasi) berdiri di awal baris/kolom? */
    private fun isLineStartBefore(word: String): Boolean {
        val ic = currentInputConnection ?: return false
        val before = try { ic.getTextBeforeCursor(word.length + 1, 0)?.toString() ?: "" } catch (_: Exception) { return false }
        return BangCommand.isLineStart(before, word)
    }

    /** Paragraf berjalan: teks sejak baris baru terakhir sampai kursor. */
    private fun paragraphBeforeCursor(): Pair<String, Int>? {
        val ic = currentInputConnection ?: return null
        val before = try { ic.getTextBeforeCursor(2000, 0)?.toString() ?: "" } catch (_: Exception) { return null }
        if (before.isBlank()) return null
        val para = before.substring(before.lastIndexOf('\n') + 1)
        if (para.isBlank() || para.count { it.isLetter() } < 2) return null
        return para to para.length
    }

    /**
     * Mode PER PARAGRAF: terjemahkan SATU paragraf utuh sekaligus dan
     * ganti teksnya secara diam-diam, lalu jalankan [after] (dipakai
     * tombol enter supaya enter terkirim sesudah paragraf berganti).
     * Bila teks berubah selama menerjemahkan, penggantian dibatalkan
     * diam-diam tetapi [after] tetap dijalankan.
     */
    private fun translateParagraphText(para: String, len: Int, after: () -> Unit) {
        isTranslatingTyping = true
        mainHandler.removeCallbacks(idleTranslateRunnable)
        val gen = ++translateGeneration
        scope.launch {
            try {
                val result = try { TranslationManager.translate(para.trim(), prefs.sourceLang, prefs.targetLang) } catch (_: Exception) { null }
                if (gen == translateGeneration && !result.isNullOrBlank()) {
                    val conn = currentInputConnection
                    val nowBefore = try { conn?.getTextBeforeCursor(len, 0)?.toString() ?: "" } catch (_: Exception) { "" }
                    if (conn != null && nowBefore == para) {
                        val trailing = if (para.last().isWhitespace()) " " else ""
                        conn.beginBatchEdit()
                        try {
                            conn.deleteSurroundingText(len, 0)
                            conn.commitText(result.trim() + trailing, 1)
                        } finally { conn.endBatchEdit() }
                    }
                }
            } catch (_: Exception) {
                // Diam sepenuhnya (ronde 4).
            } finally { isTranslatingTyping = false; after() }
        }
    }

    /**
     * Jeda mengetik 1,5 detik berakhir. Hanya mode PER PARAGRAF yang
     * bekerja di sini, dan hanya bila paragrafnya memang sudah
     * selesai (berakhir tanda titik/seru/tanya, minimal 2 kata) —
     * paragraf yang masih ditulis tidak diterjemahkan di tengah jalan.
     * Mode PER KATA tidak memakai jalur diam ini sama sekali.
     */
    private fun onTypingIdleForTranslate() {
        if (!typingAllowed()) return
        if (cTranslateMode != "paragraf") return
        val (para, len) = paragraphBeforeCursor() ?: return
        val trimmed = para.trim()
        if (trimmed.lastOrNull() !in listOf('.', '!', '?')) return
        if (trimmed.split(Regex("\\s+")).count { it.isNotBlank() } < 2) return
        translateParagraphText(para, len) {}
    }

    // ============================================================
    // RONDE 18: TANDA BACA OTOMATIS — penerapan di editor.
    // Keduanya DIAM (tanpa pengumuman), terverifikasi persis seperti
    // jalur terjemahan: teks diganti hanya bila isi di depan kursor
    // masih persis sama seperti yang dibaca; selain itu dibatalkan.
    // Kolom sandi tidak pernah disentuh.
    // ============================================================

    /** Mode Per Kalimat: rapikan kalimat berjalan saat pengguna berhenti mengetik. */
    private fun applyAutoPunctIdle() {
        if (!cAutoPunct || cAutoPunctMode != "kalimat" || isPasswordField) return
        val ic = currentInputConnection ?: return
        val before = try { ic.getTextBeforeCursor(600, 0)?.toString() ?: "" } catch (_: Exception) { return }
        if (before.isBlank()) return
        val boundary = Regex("[.!?\n]").findAll(before).lastOrNull()
        val start = (boundary?.range?.last ?: -1) + 1
        val segment = before.substring(start)
        if (segment.isBlank() || segment.trim().length < 4) return
        val fixed = com.pla.voice.smart.AutoPunctuator.punctuateSentence(segment)
        if (fixed == segment) return
        val now = try { ic.getTextBeforeCursor(600, 0)?.toString() ?: "" } catch (_: Exception) { return }
        if (now != before) return
        try {
            ic.beginBatchEdit()
            try {
                ic.deleteSurroundingText(segment.length, 0)
                ic.commitText(fixed, 1)
            } finally { ic.endBatchEdit() }
        } catch (_: Exception) {}
    }

    /** Mode Per Paragraf: rapikan seluruh paragraf berjalan (dipanggil dari enter). */
    private fun applyAutoPunctToParagraph() {
        val (para, len) = paragraphBeforeCursor() ?: return
        if (para.trim().length < 4) return
        val fixed = com.pla.voice.smart.AutoPunctuator.punctuateParagraph(para)
        if (fixed == para) return
        val ic = currentInputConnection ?: return
        val now = try { ic.getTextBeforeCursor(len, 0)?.toString() ?: "" } catch (_: Exception) { return }
        if (now != para) return
        try {
            ic.beginBatchEdit()
            try {
                ic.deleteSurroundingText(len, 0)
                ic.commitText(fixed, 1)
            } finally { ic.endBatchEdit() }
        } catch (_: Exception) {}
    }

    private fun performEnter() {
        captureContactBeforeCursor()
        val ic = currentInputConnection ?: run { Toast.makeText(this, "Kolom teks tidak aktif", Toast.LENGTH_SHORT).show(); return }
        completeWordBeforePunctuation()
        // RONDE 18: Tanda Baca Otomatis mode Per Paragraf — enter
        // berarti paragraf selesai: rapikan SELURUH paragraf lebih
        // dulu (koma + . ? ! per kalimat), baru lanjut ke terjemahan
        // paragraf / enter seperti biasa.
        if (cAutoPunct && cAutoPunctMode == "paragraf" && !isPasswordField) {
            applyAutoPunctToParagraph()
        }
        // RONDE 17: mode PER PARAGRAF — enter berarti paragraf selesai:
        // seluruh paragraf diterjemahkan sekaligus, baru enter dikirim.
        // Mode PER KATA: kata-kata sudah diterjemahkan satu per satu
        // saat diketik, jadi enter langsung dikirim tanpa menunggu.
        if (typingAllowed() && cTranslateMode == "paragraf") {
            val para = paragraphBeforeCursor()
            if (para != null) { translateParagraphText(para.first, para.second) { doEnter() }; return }
        }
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
        // Tema warna aktif menimpa warna tombol + teks; tema bawaan
        // memakai pemilih Warna Tombol seperti sebelumnya.
        val theme = activeTheme()
        return TwoFingerButton(this).apply { text = label; this.textSize = textSize; isAllCaps = false; setTextColor(ContextCompat.getColor(this@VoiceImeService, theme?.textRes ?: R.color.text_primary)); backgroundTintList = ContextCompat.getColorStateList(this@VoiceImeService, theme?.keyRes ?: prefs.keyColorResId); layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply { setMargins(dp(2), 0, dp(2), 0) }; contentDescription = label; setupButtonProperties(this); onActionClick = { action() } }
    }

    private fun toggleShift() { shiftOn = !shiftOn; prefs.uppercase = shiftOn; refreshLetterLabels(); rootView?.announceForAccessibility(if (shiftOn) "Huruf besar" else "Huruf kecil") }
    private fun refreshLetterLabels() { lastLabelShift = shiftOn; letterButtons.forEach { b -> val base = b.contentDescription.toString(); b.text = if (shiftOn) base.uppercase() else base } }
    private fun refreshBackspaceDescription() { val desc = when (prefs.deleteMode) { "word" -> getString(R.string.cd_backspace_word); "paragraph" -> getString(R.string.cd_backspace_paragraph); else -> getString(R.string.cd_backspace_char) }; backspaceButtons.forEach { it.contentDescription = desc } }
    private fun applyVisibilitySettings() { tabBar?.visibility = if (prefs.showTabBar) View.VISIBLE else View.GONE; tabVoice?.visibility = if (prefs.hideMicTab) View.GONE else View.VISIBLE; tabEmoji?.visibility = if (prefs.hideEmojiTab) View.GONE else View.VISIBLE }

    /** RONDE 11: bangun ulang tab kategori + kisi panel sesuai mode aktif (Emoji/Stiker). */
    private fun refreshEmojiPanel() {
        highlightEmojiModeButtons()
        buildEmojiCategories()
        if (emojiMode == EmojiMode.EMOJI) buildEmojiGrid(currentEmojiCat) else buildStickerGrid(currentStickerPack)
        emojiBuilt = true
        emojiDirty = false
        emojiBuiltPackage = currentPackage
    }

    private fun highlightEmojiModeButtons() {
        val activeRes = activeTheme()?.keyRes ?: R.color.bg_tab_active
        val inactiveRes = activeTheme()?.panelRes ?: R.color.bg_tab_inactive
        btnModeEmoji?.setBackgroundColor(ContextCompat.getColor(this, if (emojiMode == EmojiMode.EMOJI) activeRes else inactiveRes))
        btnModeSticker?.setBackgroundColor(ContextCompat.getColor(this, if (emojiMode == EmojiMode.STICKER) activeRes else inactiveRes))
    }

    private fun switchEmojiMode(mode: EmojiMode) {
        if (emojiMode == mode) return
        emojiMode = mode
        refreshEmojiPanel()
        emojiScroll?.post { emojiScroll?.fullScroll(View.FOCUS_UP) }
        rootView?.announceForAccessibility(if (mode == EmojiMode.EMOJI) "Mode emoji" else "Mode stiker")
    }

    private fun buildEmojiCategories() {
        val row = emojiCategoryRow ?: return; row.removeAllViews()
        val selected = if (emojiMode == EmojiMode.EMOJI) currentEmojiCat else currentStickerPack
        row.addView(TwoFingerButton(this).apply { text = "🕘"; textSize = 18f; setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, if (selected == -1) activeTheme()?.keyRes ?: R.color.bg_tab_active else activeTheme()?.panelRes ?: R.color.bg_tab_inactive)); setTextColor(ContextCompat.getColor(this@VoiceImeService, activeTheme()?.textRes ?: R.color.text_primary)); layoutParams = LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.MATCH_PARENT).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }; contentDescription = "Kategori terakhir dipakai"; setupButtonProperties(this); topButton = true; onActionClick = { selectEmojiCategory(-1) } })
        if (emojiMode == EmojiMode.EMOJI) {
            EmojiRepository.categories.forEachIndexed { idx, cat -> row.addView(TwoFingerButton(this).apply { text = cat.icon; textSize = 18f; setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, if (selected == idx) activeTheme()?.keyRes ?: R.color.bg_tab_active else activeTheme()?.panelRes ?: R.color.bg_tab_inactive)); setTextColor(ContextCompat.getColor(this@VoiceImeService, activeTheme()?.textRes ?: R.color.text_primary)); layoutParams = LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.MATCH_PARENT).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }; contentDescription = "Kategori ${cat.name}"; setupButtonProperties(this); topButton = true; onActionClick = { selectEmojiCategory(idx) } }) }
        } else {
            StickerRepository.packs.forEachIndexed { idx, pack -> row.addView(TwoFingerButton(this).apply { text = pack.icon; textSize = 18f; setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, if (selected == idx) activeTheme()?.keyRes ?: R.color.bg_tab_active else activeTheme()?.panelRes ?: R.color.bg_tab_inactive)); setTextColor(ContextCompat.getColor(this@VoiceImeService, activeTheme()?.textRes ?: R.color.text_primary)); layoutParams = LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.MATCH_PARENT).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }; contentDescription = "Paket stiker ${pack.name}"; setupButtonProperties(this); topButton = true; onActionClick = { selectEmojiCategory(idx) } }) }
        }
    }

    private fun selectEmojiCategory(idx: Int) {
        if (emojiMode == EmojiMode.EMOJI) {
            currentEmojiCat = idx; buildEmojiCategories(); buildEmojiGrid(idx)
            rootView?.announceForAccessibility("Kategori ${if (idx == -1) "Terakhir dipakai" else EmojiRepository.categories[idx].name}")
        } else {
            currentStickerPack = idx; buildEmojiCategories(); buildStickerGrid(idx)
            rootView?.announceForAccessibility(if (idx == -1) "Stiker terakhir dipakai" else "Paket stiker ${StickerRepository.packs[idx].name}")
        }
        emojiScroll?.post { emojiScroll?.fullScroll(View.FOCUS_UP) }
    }

    private fun buildEmojiGrid(catIndex: Int) {
        val container = emojiContainer ?: return; container.removeAllViews()
        if (catIndex == -1) {
            // RONDE 11: "Terakhir Dipakai" kini dari UsageStore —
            // diutamakan catatan pada aplikasi yang sedang dibuka,
            // dengan catatan lama di Prefs sebagai cadangan.
            val fromStore = UsageStore.recentEmojis(currentPackage, 24)
            val recent = if (fromStore.isNotEmpty()) fromStore else prefs.recentEmojis()
            if (recent.isEmpty()) { container.addView(TextView(this).apply { text = "Belum ada emoji yang pernah dipakai."; setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.text_secondary)); textSize = 14f; setPadding(dp(12), dp(16), dp(12), dp(16)) }); addEmojiSection(container, EmojiRepository.categories[0].name, EmojiRepository.faces) } else { addEmojiSection(container, "Terakhir Dipakai", recent) }; return
        }
        addEmojiSection(container, EmojiRepository.categories[catIndex].name, EmojiRepository.categories[catIndex].emojis)
    }

    // --- RONDE 11: panel stiker ---

    private fun buildStickerGrid(packIndex: Int) {
        val container = emojiContainer ?: return; container.removeAllViews()
        val pkg = currentPackage
        if (packIndex == -1) {
            val recentIds = UsageStore.recentStickers(pkg, 10)
            val recent = recentIds.mapNotNull { StickerRepository.byId(it) }
            if (recent.isNotEmpty()) addStickerSection(container, "Terakhir Dipakai", recent)
            else container.addView(TextView(this).apply { text = "Belum ada stiker yang pernah dipakai. Stiker yang Anda pencet akan tersimpan dan tampil di sini."; setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.text_secondary)); textSize = 14f; setPadding(dp(12), dp(16), dp(12), dp(16)) })
            // Semua paket menyusul, isinya diurutkan menurut kebiasaan
            // pada aplikasi yang sedang dibuka ini.
            for (pack in StickerRepository.packs) {
                addStickerSection(container, pack.name, UsageStore.sortStickersForApp(pack.stickers, pkg) { it.id })
            }
            return
        }
        val pack = StickerRepository.packs[packIndex]
        addStickerSection(container, pack.name, UsageStore.sortStickersForApp(pack.stickers, pkg) { it.id })
    }

    private fun addStickerSection(parent: LinearLayout, title: String, stickers: List<StickerRepository.Sticker>) {
        parent.addView(TextView(this).apply { text = title; setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.green_primary)); textSize = 13f; setPadding(dp(8), dp(8), dp(8), dp(4)); contentDescription = "Paket stiker $title" })
        val cols = 5; var i = 0
        while (i < stickers.size) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)) }
            for (j in 0 until cols) { if (i + j < stickers.size) { val sticker = stickers[i + j]; row.addView(TwoFingerButton(this).apply { text = sticker.emoji; textSize = 36f; isAllCaps = false; setTextColor(ContextCompat.getColor(this@VoiceImeService, activeTheme()?.textRes ?: R.color.text_primary)); setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, activeTheme()?.panelRes ?: R.color.bg_panel)); layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(1), 0, dp(1), 0) }; contentDescription = "Stiker ${sticker.name}"; setupButtonProperties(this); onActionClick = { sendSticker(sticker) } }) } else row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }) }
            parent.addView(row); i += cols
        }
    }

    /**
     * RONDE 11: pencet stiker -> catat pemakaiannya (memori, tanpa
     * menyentuh disk di jalur ketukan) lalu kirim sebagai gambar PNG
     * lewat commitContent; bila aplikasi tujuan tidak menerima
     * gambar dari keyboard, stiker masuk sebagai emoji teks.
     * Pengumuman mengikuti pola panel emoji yang sudah ada
     * ("... disisipkan"), ditambah bentuk "dikirim" untuk gambar.
     */
    private fun sendSticker(sticker: StickerRepository.Sticker) {
        typeGen++; currentWord.setLength(0)
        UsageStore.recordSticker(sticker.id, currentPackage)
        emojiDirty = true
        val ic = currentInputConnection ?: run { Toast.makeText(this, "Kolom teks tidak aktif", Toast.LENGTH_SHORT).show(); return }
        val ei = currentInputEditorInfo
        scope.launch {
            val result = StickerSender.send(this@VoiceImeService, ic, ei, sticker)
            rootView?.announceForAccessibility(
                if (result == StickerSender.Result.IMAGE) "Stiker ${sticker.name} dikirim"
                else "Stiker ${sticker.name} disisipkan sebagai teks"
            )
        }
    }

    private fun addEmojiSection(parent: LinearLayout, title: String, emojis: List<String>) {
        parent.addView(TextView(this).apply { text = title; setTextColor(ContextCompat.getColor(this@VoiceImeService, R.color.green_primary)); textSize = 13f; setPadding(dp(8), dp(8), dp(8), dp(4)); contentDescription = "Kategori $title" })
        val cols = 7; var i = 0
        while (i < emojis.size) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)) }
            for (j in 0 until cols) { if (i + j < emojis.size) { val emoji = emojis[i + j]; row.addView(TwoFingerButton(this).apply { text = emoji; textSize = 22f; isAllCaps = false; setTextColor(ContextCompat.getColor(this@VoiceImeService, activeTheme()?.textRes ?: R.color.text_primary)); setBackgroundColor(ContextCompat.getColor(this@VoiceImeService, activeTheme()?.panelRes ?: R.color.bg_panel)); layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(1), 0, dp(1), 0) }; contentDescription = EmojiRepository.describe(emoji); setupButtonProperties(this); onActionClick = { typeGen++; commitPlain(emoji); currentWord.setLength(0); UsageStore.recordEmoji(emoji, currentPackage); emojiDirty = true; scope.launch(Dispatchers.IO) { prefs.addRecentEmoji(emoji) }; rootView?.announceForAccessibility("${EmojiRepository.describe(emoji)} disisipkan") } }) } else row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }) }
            parent.addView(row); i += cols
        }
    }

    private fun setupVoicePanel() {
        btnMic?.apply { setupButtonProperties(this); onActionClick = { if (isPasswordField) setStatus(getString(R.string.status_password)) else if (isRecording) stopListeningManually() else startRecording() } }
        btnVoiceTranslate?.apply { setupButtonProperties(this); onActionClick = { prefs.translate = !prefs.translate; refreshVoiceTranslateBtn() } }; refreshVoiceTranslateBtn()
        // RONDE 12: cakupan hapus diganti di panel ini juga.
        // RONDE 25 (perintah Lutfi, 12 Des 2026): nilainya kini
        // ditulis ke prefs.voiceDeleteMode — pengaturan SENDIRI
        // panel suara, TIDAK lagi mengikuti prefs.deleteMode milik
        // tombol ⌫ saat mengetik. Mengganti cakupan di sini tidak
        // mengubah hapus saat mengetik, dan sebaliknya.
        btnDelScopeChar?.apply { setupButtonProperties(this); onActionClick = { setVoiceDeleteScope("char") } }
        btnDelScopeWord?.apply { setupButtonProperties(this); onActionClick = { setVoiceDeleteScope("word") } }
        btnDelScopePara?.apply { setupButtonProperties(this); onActionClick = { setVoiceDeleteScope("paragraph") } }
        btnDelScopeAll?.apply { setupButtonProperties(this); onActionClick = { setVoiceDeleteScope("all") } }
        btnVoiceDelete?.apply { setupButtonProperties(this); onActionClick = { sendVoiceDelete() } }
        refreshVoiceDeleteScopeUi()
    }

    private fun setVoiceDeleteScope(scope: String) {
        prefs.voiceDeleteMode = scope
        refreshVoiceDeleteScopeUi()
        // Sengaja TIDAK menyentuh deskripsi tombol ⌫: cakupan panel
        // suara dan cakupan mengetik kini berdiri sendiri.
    }

    /** Tandai cakupan terpilih di panel suara (✔ + deskripsi "terpilih")
     *  dan sesuaikan deskripsi tombol Hapus panel suara dengan
     *  cakupannya sendiri (prefs.voiceDeleteMode). */
    private fun refreshVoiceDeleteScopeUi() {
        val scope = prefs.voiceDeleteMode
        fun mark(btn: TwoFingerButton?, label: String, active: Boolean) {
            btn?.text = label + if (active) " ✔" else ""
            btn?.contentDescription = getString(if (active) R.string.cd_del_scope_selected else R.string.cd_del_scope, label)
        }
        mark(btnDelScopeChar, getString(R.string.del_scope_char), scope == "char")
        mark(btnDelScopeWord, getString(R.string.del_scope_word), scope == "word")
        mark(btnDelScopePara, getString(R.string.del_scope_paragraph), scope == "paragraph")
        mark(btnDelScopeAll, getString(R.string.del_scope_all), scope == "all")
        btnVoiceDelete?.contentDescription = getString(when (scope) {
            "word" -> R.string.cd_voice_delete_word
            "paragraph" -> R.string.cd_voice_delete_paragraph
            "all" -> R.string.cd_voice_delete_all
            else -> R.string.cd_voice_delete_char
        })
    }

    /**
     * RONDE 12: tombol Hapus di panel suara. Menghapus teks di editor
     * sesuai cakupan panel suara sendiri (prefs.voiceDeleteMode —
     * sejak ronde 25 terpisah dari cakupan tombol ⌫ saat mengetik):
     * - "char": 1 karakter terakhir.
     * - "word": kata terakhir beserta spasi pengiringnya.
     * - "paragraph": paragraf terakhir (sampai baris baru sebelumnya).
     * - "all": tepat teks yang dihasilkan sesi ucapan pada sesi masukan
     *   ini (terverifikasi masih menempel di depan kursor); bila konteks
     *   sesi itu tidak ditemukan (teks sudah disunting di antaranya),
     *   jatuh ke semua teks sebelum kursor di kolom ini — sesuai nama
     *   tombolnya, dan hanya terjadi atas pilihan sadar pengguna.
     * Semua penghapusan dibungkus batch edit; tidak ada pekerjaan berat.
     */
    private fun sendVoiceDelete() {
        val ic = currentInputConnection ?: return
        mainHandler.removeCallbacks(idleTranslateRunnable)
        typeGen++
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) { ic.beginBatchEdit(); ic.commitText("", 1); ic.endBatchEdit(); return }
        when (prefs.voiceDeleteMode) {
            "all" -> {
                ic.beginBatchEdit()
                val session = voiceSessionText.toString()
                val before = ic.getTextBeforeCursor(10000, 0)?.toString() ?: ""
                val n = when {
                    session.isNotEmpty() && before.endsWith(session) -> session.length
                    else -> before.length
                }
                if (n > 0) ic.deleteSurroundingText(n, 0)
                ic.endBatchEdit()
                voiceSessionText.setLength(0)
                currentWord.setLength(0)
                setStatus(getString(R.string.status_deleted_all))
            }
            else -> { ic.beginBatchEdit(); deleteBeforeCursorByScope(ic, prefs.voiceDeleteMode); ic.endBatchEdit() }
        }
    }

    /** Inti penghapusan sebelum kursor per cakupan (dipakai tombol ⌫
     *  dan tombol Hapus panel suara). Cakupan selain "word"/"paragraph"
     *  — termasuk "all" — jatuh ke 1 karakter: tombol ⌫ yang menahan-
     *  ulang tidak pernah boleh menghapus semua teks. */
    private fun deleteBeforeCursorByScope(ic: InputConnection, scope: String) {
        when (scope) {
            "word" -> { val before = ic.getTextBeforeCursor(200, 0)?.toString() ?: ""; if (before.isEmpty()) { ic.deleteSurroundingText(1, 0); return }; var i = before.length; while (i > 0 && before[i - 1].isWhitespace()) i--; while (i > 0 && !before[i - 1].isWhitespace() && before[i - 1] !in ".,!?;:()[]{}\"'") i--; ic.deleteSurroundingText((before.length - i).coerceAtLeast(1), 0) }
            "paragraph" -> { val before = ic.getTextBeforeCursor(2000, 0)?.toString() ?: ""; if (before.isEmpty()) { ic.deleteSurroundingText(1, 0); return }; val body = before.trimEnd('\n'); val lastNewline = body.lastIndexOf('\n'); ic.deleteSurroundingText((body.length - (lastNewline + 1)).coerceAtLeast(1), 0) }
            else -> ic.deleteSurroundingText(1, 0)
        }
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
        ic.commitText(finalText, 1); currentWord.setLength(0); typeGen++; voiceSessionText.append(finalText); setStatus("✔ $finalText")
        scope.launch(Dispatchers.IO) { try { repo.save(VoiceEntry(timestamp = System.currentTimeMillis(), rawText = raw, finalText = finalText, isQuestion = isQuestion, translated = translated, targetLang = targetLang, committedToPackage = currentPackage)) } catch (_: Exception) {} }
    }

    private fun setupSettingsPanel() { panelSettings?.findViewById<TwoFingerButton>(R.id.btnOpenAppSettings)?.apply { setupButtonProperties(this); onActionClick = { startActivity(Intent(this@VoiceImeService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
    private fun setStatus(message: String) { if (currentPanel != Panel.VOICE) return; tvStatus?.text = message; tvStatus?.contentDescription = message }
    private fun commitPlain(text: String) { val ic = currentInputConnection ?: run { Toast.makeText(this, "Kolom teks tidak aktif", Toast.LENGTH_SHORT).show(); return }; ic.commitText(text, 1); announcePasswordChar(text) }

    /**
     * RONDE 14 (perintah Lutfi): pada kolom kata sandi/PIN, setiap
     * karakter yang dikirim keyboard DIBACAKAN saat dipencet —
     * karena di kolom itu karakter langsung hilang tertutup masking
     * aplikasi tujuan, dan Lutfi (pengguna pembaca layar) perlu
     * mendengar persis apa yang baru saja masuk. Pengumuman berjalan
     * SETELAH commit terkirim, diantrekan lewat handler seperti efek
     * bunyi/getar — tidak pernah menahan jalur tombol (aturan
     * anti-delay). Di kolom biasa fungsi ini diam total: tidak ada
     * pengumuman karakter baru apa pun (aturan diam saat mengetik).
     * Dikendalikan saklar "Baca Karakter Kata Sandi" (Prefs.
     * readPasswordChars, bawaan menyala). Karakter sandi tidak
     * disimpan ke mana pun — hanya diumumkan sesaat.
     */
    private fun announcePasswordChar(text: String) {
        if (!isPasswordField || !prefs.readPasswordChars) return
        val spoken = when {
            text.length == 1 -> passwordCharName(text[0])
            // Teks multi-karakter (mis. emoji dari panel): serahkan
            // pembacaannya ke pembaca layar apa adanya.
            else -> text
        }
        if (spoken.isEmpty()) return
        mainHandler.post { rootView?.announceForAccessibility(spoken) }
    }

    /** Nama lisan satu karakter untuk pengumuman kolom sandi: huruf
     *  dan angka disebut apa adanya ("a", "5"), spasi disebut
     *  "spasi", simbol disebut nama Indonesianya dari SymbolPages
     *  ("bintang", "tanda tanya", dst.). */
    private fun passwordCharName(c: Char): String = when {
        c == ' ' -> "spasi"
        c.isLetterOrDigit() -> c.toString()
        else -> SymbolPages.nameFor(c.toString())
    }

    /**
     * RONDE 14: tombol hapus pada kolom kata sandi dibacakan
     * "dihapus" (tanpa menyebut karakter yang terhapus). Dibatasi
     * satu pengumuman per 700 ms karena tombol hapus bisa ditahan
     * dan mengulang tiap 60 ms — penghapusan tetap berjalan penuh,
     * hanya pengumumannya yang tidak membanjiri pembaca layar.
     */
    private fun announcePasswordDeleted() {
        if (!isPasswordField || !prefs.readPasswordChars) return
        val now = System.currentTimeMillis()
        if (now - lastPasswordDeleteAnnounceAt < 700) return
        lastPasswordDeleteAnnounceAt = now
        val msg = getString(R.string.announce_deleted)
        mainHandler.post { rootView?.announceForAccessibility(msg) }
    }

    private fun sendBackspace() {
        val ic = currentInputConnection ?: return; mainHandler.removeCallbacks(idleTranslateRunnable)
        // Jaga pelacak kata lokal tetap sejalan dengan teks.
        typeGen++
        if (currentWord.isNotEmpty()) {
            if (prefs.deleteMode == "char") currentWord.deleteCharAt(currentWord.length - 1) else currentWord.setLength(0)
        }
        // Bila pengguna langsung menghapus hasil koreksi terakhir, tandai:
        // bila ia lalu mengetik ulang kata asalnya persis, itu penolakan
        // (ditangani di onWordCompleted). Sekali hapus = vonis selesai.
        pendingCorrection?.let { p ->
            pendingCorrection = null
            deletedCorrection = p
        }
        val selected = ic.getSelectedText(0); if (!selected.isNullOrEmpty()) { ic.commitText("", 1); announcePasswordDeleted(); return }
        // RONDE 19b: tangkap kata yang sedang dihapus utuh (mode
        // hapus per karakter saja) — huruf-hurufnya dikumpulkan
        // terbalik; saat hapusan menembus spasi di depannya, kata
        // itu resmi "dihapus utuh" dan menunggu kata penggantinya
        // di onWordCompleted untuk diajarkan ke WordBank.
        if (prefs.deleteMode == "char" && !isPasswordField) {
            val ch = try { ic.getTextBeforeCursor(1, 0)?.toString()?.firstOrNull() } catch (_: Exception) { null }
            if (ch != null) {
                when {
                    ch.isLetter() -> deleteCapture.append(ch)
                    ch == ' ' && deleteCapture.isNotEmpty() -> {
                        lastDeletedWord = deleteCapture.reverse().toString().lowercase()
                        deleteCapture.setLength(0)
                    }
                    ch != ' ' -> deleteCapture.setLength(0)
                }
            }
        }
        deleteBeforeCursorByScope(ic, prefs.deleteMode)
        // RONDE 14: di kolom kata sandi, hapus dibacakan "dihapus"
        // (dibatasi agar tahan-ulang tidak membanjiri pembaca layar).
        announcePasswordDeleted()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}