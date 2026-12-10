package com.pla.voice.ime

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.appcompat.widget.AppCompatButton
import com.pla.voice.sound.SoundEngine
import java.util.concurrent.atomic.AtomicInteger

class TwoFingerButton @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AppCompatButton(context, attrs, defStyleAttr) {

    var soundEnabled: Boolean = true
    var soundVolume: Int = 50
    var vibrateEnabled: Boolean = true
    var vibrateDuration: Int = 15
    /** Gaya getaran terpilih (ronde 17, dari Prefs lewat VoiceImeService). */
    var vibrateStyle: String = "klasik"
    var touchSensitivity: Int = 1
    /**
     * Keadaan ketuk-dua EFEKTIF tombol ini — sejak RONDE 20 tidak
     * lagi diisi langsung dari luar, melainkan DITURUNKAN dari
     * [topButton] dan [doubleTapScope] oleh applyDoubleTapScope().
     * Seluruh logika sentuh di kelas ini tetap membaca dua var ini.
     */
    var requireDoubleTap: Boolean = false
    var doubleTapMode: Boolean = false

    /**
     * RONDE 20 (perintah Lutfi): penanda "tombol di atas" — tab bar
     * dan tombol pengalih panel/kategori. Tombol biasa (huruf,
     * angka, simbol, emoji, saran) BUKAN tombol atas.
     */
    var topButton: Boolean = false
        set(value) { field = value; applyDoubleTapScope() }

    /**
     * RONDE 20: cakupan Mode Ketuk Dua Kali dari Prefs, diisi oleh
     * VoiceImeService.setupButtonProperties untuk SEMUA tombol:
     * 0 = mati (semua satu sentuhan), 1 = hanya tombol di atas,
     * 2 = semua tombol (model universal ronde 9: ketukan pertama
     * memilih, ketukan kedua mengaktifkan).
     */
    var doubleTapScope: Int = 0
        set(value) { field = value; applyDoubleTapScope() }

    /**
     * RONDE 21: ketik jelajah (hover) untuk tombol ini — diisi oleh
     * VoiceImeService.setupButtonProperties dari deteksi
     * AccessibilityManager.isTouchExplorationEnabled. Bila true,
     * event hover diproses oleh [onHoverEvent]: geser jari membacakan
     * tombol yang dilewati, angkat jari mengetik tombol terakhir.
     * Bila false, event hover diteruskan ke perilaku bawaan dan TIDAK
     * ada perubahan apa pun pada jalur sentuh biasa.
     */
    var exploreTyping: Boolean = false
        set(value) {
            field = value
            hoverTyping.enabled = value
            if (!value) hoverTyping.cancelIfActive(hoverUid)
        }

    /** Identitas unik tombol ini untuk koordinator hover bersama. */
    private val hoverUid: Int = nextHoverUid()

    /**
     * Turunkan keadaan ketuk-dua efektif dari cakupan + penanda:
     * - cakupan 2 (semua): model universal ronde 9 untuk semua.
     * - cakupan 1 (atas saja): tombol atas memakai model wajib
     *   ketuk-dua ronde 6; tombol lain satu sentuhan.
     * - cakupan 0 (mati): semua satu sentuhan — termasuk tab,
     *   inilah bawaan baru yang diminta Lutfi.
     */
    private fun applyDoubleTapScope() {
        doubleTapMode = doubleTapScope == 2
        requireDoubleTap = topButton && doubleTapScope == 1
    }

    /** Tombol ini wajib ketuk dua kali bila memang selalu wajib, atau bila mode global aktif. */
    private val needsDoubleTap: Boolean get() = requireDoubleTap || doubleTapMode

    var onActionClick: (() -> Unit)? = null

    /** Bila true (dipakai tombol Backspace), aksi diulang selama tombol ditahan. */
    var repeatOnHold: Boolean = false

    // RONDE 16: layanan sistem diambil dari cache bersama (companion),
    // bukan getSystemService() per tombol. Membangun panel = membangun
    // puluhan-ratusan tombol; dulu SETIAP tombol membayar panggilan
    // layanan sistem sendiri saat konstruksi, ikut memperlambat
    // kemunculan keyboard.
    private val audioManager: AudioManager? get() = sharedAudioManager(context)
    private val vibrator: Vibrator? get() = sharedVibrator(context)

    private var firedOnDown = false
    private var lastTapTime = 0L
    private val activePointerIds = mutableSetOf<Int>()
    private val repeatHandler = Handler(Looper.getMainLooper())
    private var repeatRunnable: Runnable? = null
    private var cachedVibrationEffect: VibrationEffect? = null
    private var cachedVibDuration = -1
    private var cachedVibStyle: String? = null

    // --- ATURAN KERAS LUTFI: bunyi & getar TIDAK BOLEH memperlambat sentuhan ---
    // vibrate() adalah IPC ke layanan sistem dan SoundPool.play()
    // panggilan native. Keduanya TIDAK PERNAH dipanggil sinkron di
    // dalam rantai dispatch sentuh: eksekusiAksi() dan getarPendek()
    // hanya MENGANTREKAN pekerjaan efek ke handler ini (fire-and-
    // forget). Antrean berjalan SETELAH dispatch sentuh dan commit
    // selesai, di sela sebelum event sentuh berikutnya diproses —
    // jadi dengan bunyi DAN getar menyala bersamaan pun, jalur
    // sentuh tidak menunggu keduanya sama sekali. Runnable yang sama
    // boleh diantrekan berkali-kali (satu antrean per ketukan), jadi
    // mengetik cepat tidak menghilangkan bunyi ketukan mana pun.
    private val effectHandler = Handler(Looper.getMainLooper())
    private val effectsRunnable = Runnable { jalankanEfekKetukan() }
    private val shortVibRunnable = Runnable { jalankanGetarPendek() }
    // hasVibrator() adalah panggilan layanan sistem; hasilnya tidak
    // berubah selama proses hidup, jadi cukup ditanya sekali (dulu
    // ditanya pada SETIAP ketukan, sebelum karakter terkirim).
    private var cachedHasVibrator: Boolean? = null

    // --- Keadaan aktivasi ketuk-dua (requireDoubleTap), RONDE 6 ---
    // Cara lama menggagalkan pengguna berkali-kali: aktivasi bergantung
    // pada Click Android (jendela hanya 400 ms, menunggu jari DIANGKAT,
    // dan goyangan kecil melewati touch slop membatalkan click).
    // Cara baru: ketukan pertama "mengunci" tombol saat jari MENYENTUH
    // (ACTION_DOWN); ketukan kedua mengaktifkan SEKETIKA saat jari
    // kedua menyentuh — baik sebagai ketukan terpisah dalam jendela
    // 1000 ms, maupun sebagai jari kedua yang mengetuk DI MANA PUN
    // saat jari pertama masih menahan tombol (ACTION_POINTER_DOWN
    // memang terkirim ke tombol yang ditahan). Gerakan jari tidak
    // pernah membatalkan kunci.
    private var firstTapAtMs = 0L
    private var holdingPointers = 0
    private var firedThisHold = false

    // --- Keadaan "terpilih" Mode Ketuk Dua Kali universal (RONDE 9) ---
    // Ketukan pertama pada tombol biasa (yang tidak selalu wajib ketuk
    // dua) menandai tombol ini TERPILIH: penanda visual berupa lapisan
    // warna di atas tombol + fokus aksesibilitas diminta agar pembaca
    // layar (TalkBack atau lainnya) membacakan nama tombolnya. TIDAK
    // ada pengumuman suara buatan baru. Hanya satu tombol terpilih
    // pada satu waktu (dikoordinasikan lewat companion).
    private var selectionMarked = false

    init {
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false
        isClickable = true
        isFocusable = false
        isLongClickable = false
        stateListAnimator = null
        // PERBAIKAN: hilangkan background ripple yang menambah latency
        background = null

        setOnClickListener {
            if (firedOnDown) return@setOnClickListener
            if (needsDoubleTap) {
                // Jalur click tetap ada untuk aktivasi aksesibilitas
                // (TalkBack mengubah ketuk-dua menjadi click pada
                // tombol yang sedang difokuskan). Jendelanya kini sama
                // longgarnya dengan jalur sentuh: 1000 ms.
                val now = System.currentTimeMillis()
                val tracker = if (requireDoubleTap) lastTapTime else firstTapAtMs
                if (tracker != 0L && now - tracker <= DOUBLE_TAP_WINDOW_MS) {
                    lastTapTime = 0L
                    clearDoubleTapSelection()
                    eksekusiAksi()
                } else {
                    if (requireDoubleTap) {
                        // Tombol yang memang selalu wajib ketuk dua:
                        // perilaku ronde 6 persis (isyarat + petunjuk).
                        lastTapTime = now; getarPendek(); announceForAccessibility(context.getString(com.pla.voice.R.string.cd_doubletap_hint))
                    } else {
                        // Mode Ketuk Dua Kali universal: click pertama
                        // hanya MEMILIH tombol ini (penanda visual +
                        // fokus pembaca layar), tanpa pengumuman buatan.
                        selectUniversal(now)
                    }
                }
            } else { eksekusiAksi() }
        }
    }

    // PERBAIKAN UTAMA: intercept di dispatchTouchEvent (lebih awal dari onTouchEvent)
    // Ini melewati SEMUA pemrosesan internal AppCompatButton
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // RONDE 23: ACTION_DOWN yang sampai ke sini membuktikan jalur
        // sentuh langsung bekerja di HP ini — kunci ketik jelajah
        // (hover) agar tidak ikut campur dan memperlambat ketikan.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) hoverTyping.noteDirectTouch()
        if (needsDoubleTap) {
            if (!isEnabled) return super.dispatchTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    holdingPointers = 1
                    firedThisHold = false
                    val now = System.currentTimeMillis()
                    if (firstTapAtMs != 0L && now - firstTapAtMs <= DOUBLE_TAP_WINDOW_MS) {
                        // Ketukan kedua terpisah: aktif SEKARANG, saat
                        // jari menyentuh — tidak menunggu jari diangkat.
                        firstTapAtMs = 0L
                        firedThisHold = true
                        isPressed = true
                        clearDoubleTapSelection()
                        eksekusiAksi()
                        // RONDE 9: hapus tahan-ulang tetap berlaku dalam
                        // Mode Ketuk Dua Kali — setelah ketuk kedua
                        // mengaktifkan tombol hapus, menahan jari di
                        // situ mengulang penghapusan seperti biasa
                        // (mulai setelah jeda 400 ms, tiap 60 ms).
                        // Untuk tombol lain startRepeatIfNeeded diam.
                        startRepeatIfNeeded()
                    } else {
                        // Ketukan pertama: kunci tombol ini. Goyangan
                        // atau geseran sesudahnya tidak membatalkan.
                        if (requireDoubleTap) {
                            // Tombol yang memang selalu wajib ketuk dua
                            // (tab, saran, emoji): perilaku ronde 6
                            // persis — isyarat getar + petunjuk suara.
                            clearOtherSelection()
                            firstTapAtMs = now
                            getarPendek()
                            announceForAccessibility(context.getString(com.pla.voice.R.string.cd_doubletap_hint))
                        } else {
                            // Mode Ketuk Dua Kali universal: ketukan
                            // pertama hanya MEMILIH tombol ini.
                            selectUniversal(now)
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    holdingPointers++
                    if (requireDoubleTap) {
                        // Jari kedua mengetuk saat jari pertama masih
                        // menahan tombol ini: aktif seketika, di mana pun
                        // posisi jari kedua (event pointer lanjutan memang
                        // dikirim ke tombol yang ditahan). Perilaku ronde 6
                        // untuk tombol yang memang selalu wajib ketuk dua.
                        if (!firedThisHold) {
                            firedThisHold = true
                            firstTapAtMs = 0L
                            isPressed = true
                            eksekusiAksi()
                        }
                    }
                    // Mode Ketuk Dua Kali universal: jari kedua TIDAK
                    // mengaktifkan apa pun — mode ini memang
                    // MENGGANTIKAN gestur dua jari (perintah Lutfi).
                    // Ketukan pada tombol lain tiba sebagai ACTION_DOWN
                    // di tombol itu dan memindahkan pilihan ke sana.
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (holdingPointers > 0) holdingPointers--
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    // RONDE 9: penjelajahan geser dalam Mode Ketuk Dua
                    // Kali memindahkan PILIHAN ke tombol yang dilewati,
                    // tanpa mengaktifkan apa pun (jalur geser yang sama
                    // seperti mode biasa, hanya sasarannya "pilih",
                    // bukan "tembak" — lihat fireFromSlide).
                    if (!requireDoubleTap && doubleTapMode && touchSensitivity >= 2) {
                        val inside = event.x >= 0 && event.x <= width && event.y >= 0 && event.y <= height
                        if (!inside) {
                            (parent as? GestureContainer)?.dispatchSlide(event, this)
                            return true
                        }
                    }
                    return super.dispatchTouchEvent(event)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    // UP/CANCEL tidak menghapus kunci ketukan pertama
                    // (firstTapAtMs dipertahankan): ketukan yang
                    // tergelincir tetap dihitung sebagai ketukan
                    // pertama dalam jendela 1000 ms. Penanda pilihan
                    // juga dipertahankan agar terlihat tombol mana
                    // yang sedang terpilih.
                    holdingPointers = 0
                    stopRepeat()
                    isPressed = false
                    return true
                }
                // Event lain: jangan konsumsi — biarkan induk (mis.
                // gulir kategori emoji) bekerja seperti sebelumnya;
                // gerakan tidak memengaruhi kunci kami.
                else -> return super.dispatchTouchEvent(event)
            }
        }

        if (touchSensitivity >= 1 && isEnabled) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activePointerIds.clear()
                    activePointerIds.add(event.getPointerId(0))
                    firedOnDown = true
                    isPressed = true
                    eksekusiAksi()
                    startRepeatIfNeeded()
                    return true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    // PERBAIKAN: jari kedua yang menyentuh tombol ini saat jari
                    // pertama masih menahan tombol lain harus tetap memicu aksi,
                    // seperti di Gboard (mengetik dua ibu jari / Shift + huruf).
                    val pid = event.getPointerId(event.actionIndex)
                    if (activePointerIds.add(pid)) {
                        firedOnDown = true
                        isPressed = true
                        eksekusiAksi()
                    }
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    activePointerIds.remove(event.getPointerId(event.actionIndex))
                    if (activePointerIds.isEmpty()) {
                        stopRepeat()
                        isPressed = false
                    }
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val inside = event.x >= 0 && event.x <= width && event.y >= 0 && event.y <= height
                    if (!inside) {
                        isPressed = false
                        stopRepeat()
                        if (touchSensitivity >= 2) {
                            (parent as? GestureContainer)?.dispatchSlide(event, this)
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    activePointerIds.clear()
                    stopRepeat()
                    isPressed = false
                    firedOnDown = false
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun startRepeatIfNeeded() {
        if (!repeatOnHold) return
        stopRepeat()
        val runnable = object : Runnable {
            override fun run() {
                if (!isEnabled) return
                // Pengulangan tahan tidak perlu bunyi/getar tiap kali
                onActionClick?.invoke()
                repeatHandler.postDelayed(this, 60)
            }
        }
        repeatRunnable = runnable
        repeatHandler.postDelayed(runnable, 400)
    }

    private fun stopRepeat() {
        repeatRunnable?.let { repeatHandler.removeCallbacks(it) }
        repeatRunnable = null
    }

    override fun onDetachedFromWindow() {
        // RONDE 21: tombol yang dilepas dari jendela tidak boleh
        // meninggalkan commit hover tertunda.
        hoverTyping.cancelIfActive(hoverUid)
        stopRepeat()
        effectHandler.removeCallbacks(effectsRunnable)
        effectHandler.removeCallbacks(shortVibRunnable)
        activePointerIds.clear()
        if (selectedButton === this) selectedButton = null
        selectionMarked = false
        super.onDetachedFromWindow()
    }

    /**
     * RONDE 21: KETIK JELAJAH ala Gboard. Hanya aktif bila
     * [exploreTyping] menyala (pembaca layar dengan jelajah sentuh
     * terdeteksi oleh VoiceImeService). Dalam mode itu sentuhan
     * mentah tidak pernah sampai ke keyboard — framework mengirim
     * HOVER_ENTER/HOVER_EXIT sebagai gantinya:
     * - ENTER: tombol ini jadi sasaran jelajah; fokus aksesibilitas
     *   diminta supaya pembaca layar membacakan nama tombolnya, dan
     *   commit tombol ini didaftarkan ke koordinator bersama.
     * - EXIT: koordinator memutuskan — geser ke tombol lain membatalkan
     *   commit ini, angkat jari menjalankannya (lihat HoverTyping).
     * Eksekusinya memakai eksekusiAksi() yang sama dengan jalur
     * sentuh (commit dulu, bunyi/getar fire-and-forget sesudahnya).
     * Jalur ini TIDAK menyentuh dispatchTouchEvent sama sekali, dan
     * ketuk-dua aksesibilitas (fokus lalu ketuk dua kali = ACTION_CLICK)
     * tetap bekerja seperti sebelumnya.
     */
    override fun onHoverEvent(event: MotionEvent): Boolean {
        // RONDE 23: bila sentuhan langsung terbukti sampai (kunci
        // terkunci), hover lumpuh total — tanpa permintaan fokus
        // aksesibilitas, tanpa commit tertunda, persis perilaku
        // sebelum ronde 21.
        if (!exploreTyping || !isEnabled || hoverTyping.directTouchSeen) return super.onHoverEvent(event)
        return when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                hoverTyping.enter(hoverUid) { eksekusiAksi() }
                if (!isAccessibilityFocused) {
                    try {
                        performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
                    } catch (_: Exception) {}
                }
                true
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                hoverTyping.exit(hoverUid)
                true
            }
            else -> super.onHoverEvent(event)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Untuk mode cepat, semua sudah ditangani di dispatchTouchEvent
        if (touchSensitivity >= 1 && !needsDoubleTap && isEnabled) return true
        return super.onTouchEvent(event)
    }

    fun fireFromSlide() {
        // RONDE 23: ketik geser hanya terjadi dari sentuhan langsung.
        hoverTyping.noteDirectTouch()
        if (!isEnabled || requireDoubleTap) return
        if (doubleTapMode) {
            // RONDE 9: geseran dalam Mode Ketuk Dua Kali memindahkan
            // pilihan ke tombol ini — TIDAK mengaktifkan.
            selectUniversal(System.currentTimeMillis())
            return
        }
        firedOnDown = true
        isPressed = true
        eksekusiAksi()
    }

    // --- RONDE 9: penolong pilihan Mode Ketuk Dua Kali universal ---

    /**
     * Jadikan tombol ini yang TERPILIH: tombol terpilih sebelumnya
     * (bila lain) kehilangan kuncinya, tombol ini dikunci sebagai
     * ketukan pertama, diberi penanda visual, getar pendek (pola
     * umpan balik yang sudah ada), dan fokus aksesibilitas diminta
     * supaya pembaca layar membacakan nama tombol ini. Tanpa
     * pengumuman suara buatan.
     */
    private fun selectUniversal(now: Long) {
        clearOtherSelection()
        selectedButton = this
        // Kedua pelacak diisi: jalur sentuh membaca firstTapAtMs dan
        // jalur click membaca salah satunya — pilihan yang dibuat lewat
        // satu jalur tetap dikenali jalur lain dalam jendela yang sama.
        firstTapAtMs = now
        lastTapTime = now
        markSelected()
        getarPendek()
        try {
            performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        } catch (_: Exception) {}
    }

    /** Lepaskan pilihan tombol LAIN yang sedang terpilih (bila ada). */
    private fun clearOtherSelection() {
        val prev = selectedButton
        if (prev != null && prev !== this) prev.clearDoubleTapSelection()
    }

    /** Bersihkan keadaan ketuk-dua + penanda pada tombol ini sendiri. */
    private fun clearDoubleTapSelection() {
        firstTapAtMs = 0L
        lastTapTime = 0L
        if (selectedButton === this) selectedButton = null
        if (selectionMarked) {
            selectionMarked = false
            isSelected = false
            try { foreground = null } catch (_: Exception) {}
        }
    }

    private fun markSelected() {
        if (selectionMarked) return
        selectionMarked = true
        isSelected = true
        try { foreground = ColorDrawable(SELECTION_OVERLAY_COLOR) } catch (_: Exception) {}
    }

    private fun hasVibrator(): Boolean {
        val cached = cachedHasVibrator
        if (cached != null) return cached
        val v = try { vibrator?.hasVibrator() == true } catch (_: Exception) { false }
        cachedHasVibrator = v
        return v
    }

    /** Getar penanda singkat — hanya MENGANTREKAN, tidak pernah memanggil vibrator di jalur sentuh. */
    private fun getarPendek() {
        effectHandler.post(shortVibRunnable)
    }

    private fun jalankanGetarPendek() {
        try {
            val vib = vibrator
            if (vib != null && hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) { vib.vibrate(VibrationEffect.createOneShot(8, VibrationEffect.DEFAULT_AMPLITUDE)) }
                else { @Suppress("DEPRECATION") vib.vibrate(8) }
            }
        } catch (_: Exception) {}
    }

    private fun eksekusiAksi() {
        if (!isEnabled) return
        // ATURAN KERAS (penegasan Lutfi): jalur sentuh hanya melakukan
        // COMMIT, lalu selesai. Bunyi dan getar BUKAN bagian dari
        // rantai ini — keduanya diantrekan sebagai fire-and-forget dan
        // berjalan setelah dispatch sentuh berakhir (lihat
        // effectHandler di atas). Urutan per ketukan sekarang:
        //   1) onActionClick: karakter terkirim ke editor (commit);
        //   2) post antrean efek: kembali seketika, tanpa menunggu
        //      SoundPool/Vibrator sama sekali;
        //   3) dispatchTouchEvent selesai dan mengembalikan true.
        // Efek menyusul di antrean utama sebelum event berikutnya.
        onActionClick?.invoke()
        effectHandler.post(effectsRunnable)
    }

    /**
     * Posisi tombol ini di papan, diskalakan -1 (paling kiri) sampai
     * +1 (paling kanan): titik tengah tombol dibagi lebar papan.
     * Tombol lebar seperti spasi jatuh wajar di tengah. Mengembalikan
     * 0 (tengah) bila letak belum terukur.
     */
    private fun posisiPan(): Float {
        return try {
            val root = rootView ?: return 0f
            val rootW = root.width
            if (rootW <= 0 || width <= 0) return 0f
            val rootLoc = IntArray(2); root.getLocationInWindow(rootLoc)
            val myLoc = IntArray(2); getLocationInWindow(myLoc)
            val center = (myLoc[0] - rootLoc[0]) + width / 2f
            ((center / rootW.toFloat()).coerceIn(0f, 1f) * 2f - 1f)
        } catch (_: Exception) { 0f }
    }

    /** Isi antrean efek ketukan: getar + bunyi. Berjalan DI LUAR jalur sentuh. */
    private fun jalankanEfekKetukan() {
        try {
            val vib2 = vibrator
            if (vibrateEnabled && vib2 != null && hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) {
                    // RONDE 17: efek dari gaya getaran terpilih (pola
                    // halus VibrationStyles), di-cache per gaya+durasi.
                    if (cachedVibDuration != vibrateDuration || cachedVibStyle != vibrateStyle) {
                        // PERBAIKAN getar mati ronde 17: pembuatan efek
                        // dibungkus sendiri — bila suatu gaya gagal
                        // dibuat, jatuh ke getar satu ketuk biasa
                        // supaya getaran TIDAK PERNAH mati diam-diam.
                        cachedVibrationEffect = try {
                            com.pla.voice.data.VibrationStyles.effect(vibrateStyle, vibrateDuration)
                        } catch (_: Exception) {
                            VibrationEffect.createOneShot(vibrateDuration.toLong().coerceIn(5, 200), VibrationEffect.DEFAULT_AMPLITUDE)
                        }
                        cachedVibDuration = vibrateDuration
                        cachedVibStyle = vibrateStyle
                    }
                    cachedVibrationEffect?.let { vib2.vibrate(it) }
                } else { @Suppress("DEPRECATION") vib2.vibrate(com.pla.voice.data.VibrationStyles.legacyPattern(vibrateStyle, vibrateDuration), -1) }
            }
        } catch (_: Exception) {}
        try {
            if (soundEnabled && soundVolume > 0) {
                val vol = soundVolume / 100f
                // STEREO POSISI TOMBOL: pan dihitung dari letak tombol
                // ini sendiri di papan (dihitung di sini, di luar
                // jalur sentuh). Hanya keluarga stereo yang memakai
                // nilainya; gaya lain tetap mono seperti sebelumnya.
                val pan = posisiPan()
                // Semua gaya punya contoh WAV bawaan (termasuk default).
                // SoundEngine.play kini memulihkan diri (muat ulang contoh
                // + putar tertunda) dan hanya mengembalikan FAILED bila
                // SoundPool benar-benar tidak ada — hanya saat itu tombol
                // memakai fallback bunyi sistem.
                if (SoundEngine.play(vol, pan) == SoundEngine.PlayResult.FAILED) {
                    audioManager?.playSoundEffect(AudioManager.FX_KEY_CLICK, vol)
                }
            }
        } catch (_: Exception) {}
    }

    companion object {
        /** Jendela ketuk-dua untuk tombol yang wajib diketuk dua kali. */
        const val DOUBLE_TAP_WINDOW_MS = 1000L

        // RONDE 16: cache layanan sistem bersama seluruh tombol.
        @Volatile private var cachedAudioManager: AudioManager? = null
        @Volatile private var cachedVibrator: Vibrator? = null

        private fun sharedAudioManager(context: Context): AudioManager? {
            cachedAudioManager?.let { return it }
            val v = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            cachedAudioManager = v
            return v
        }

        private fun sharedVibrator(context: Context): Vibrator? {
            cachedVibrator?.let { return it }
            val v = context.applicationContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            cachedVibrator = v
            return v
        }

        /** Warna lapisan penanda tombol terpilih pada Mode Ketuk Dua Kali (kuning tembus pandang). */
        private const val SELECTION_OVERLAY_COLOR = 0x4DFFC107.toInt()

        /**
         * RONDE 9: satu-satunya tombol yang sedang terpilih dalam Mode
         * Ketuk Dua Kali di seluruh keyboard. Mengetuk tombol lain
         * memindahkan pilihan ke tombol itu (pilihan lama dibersihkan).
         */
        private var selectedButton: TwoFingerButton? = null

        // --- RONDE 21: ketik jelajah (hover) bersama seluruh tombol ---
        // Satu koordinator untuk seluruh keyboard, karena "tombol yang
        // sedang dijelajahi" memang hanya satu pada satu waktu.
        // Penjadwalnya Handler utas utama — event hover sendiri tiba
        // di utas utama, jadi tidak ada perlombaan utas.
        private val hoverHandler = Handler(Looper.getMainLooper())
        val hoverTyping = HoverTyping(
            schedule = { delayMs, action ->
                val r = Runnable { action() }
                hoverHandler.postDelayed(r, delayMs)
                r
            },
            cancel = { token -> hoverHandler.removeCallbacks(token as Runnable) }
        )

        private val hoverUidCounter = AtomicInteger(1)
        private fun nextHoverUid(): Int = hoverUidCounter.getAndIncrement()
    }
}