package com.pla.voice.ime

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatButton
import com.pla.voice.sound.SoundEngine

class TwoFingerButton @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AppCompatButton(context, attrs, defStyleAttr) {

    var soundEnabled: Boolean = true
    var soundVolume: Int = 50
    var vibrateEnabled: Boolean = true
    var vibrateDuration: Int = 15
    var touchSensitivity: Int = 1
    var requireDoubleTap: Boolean = false
    var onActionClick: (() -> Unit)? = null

    /** Bila true (dipakai tombol Backspace), aksi diulang selama tombol ditahan. */
    var repeatOnHold: Boolean = false

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    private var firedOnDown = false
    private var lastTapTime = 0L
    private val activePointerIds = mutableSetOf<Int>()
    private val repeatHandler = Handler(Looper.getMainLooper())
    private var repeatRunnable: Runnable? = null
    private var cachedVibrationEffect: VibrationEffect? = null
    private var cachedVibDuration = -1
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
            if (requireDoubleTap) {
                // Jalur click tetap ada untuk aktivasi aksesibilitas
                // (TalkBack mengubah ketuk-dua menjadi click pada
                // tombol yang sedang difokuskan). Jendelanya kini sama
                // longgarnya dengan jalur sentuh: 1000 ms.
                val now = System.currentTimeMillis()
                if (now - lastTapTime <= DOUBLE_TAP_WINDOW_MS) { lastTapTime = 0L; eksekusiAksi() }
                else { lastTapTime = now; getarPendek(); announceForAccessibility(context.getString(com.pla.voice.R.string.cd_doubletap_hint)) }
            } else { eksekusiAksi() }
        }
    }

    // PERBAIKAN UTAMA: intercept di dispatchTouchEvent (lebih awal dari onTouchEvent)
    // Ini melewati SEMUA pemrosesan internal AppCompatButton
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (requireDoubleTap) {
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
                        eksekusiAksi()
                    } else {
                        // Ketukan pertama: kunci tombol ini. Goyangan
                        // atau geseran sesudahnya tidak membatalkan.
                        firstTapAtMs = now
                        getarPendek()
                        announceForAccessibility(context.getString(com.pla.voice.R.string.cd_doubletap_hint))
                    }
                    return true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    // Jari kedua mengetuk saat jari pertama masih
                    // menahan tombol ini: aktif seketika, di mana pun
                    // posisi jari kedua (event pointer lanjutan memang
                    // dikirim ke tombol yang ditahan).
                    holdingPointers++
                    if (!firedThisHold) {
                        firedThisHold = true
                        firstTapAtMs = 0L
                        isPressed = true
                        eksekusiAksi()
                    }
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (holdingPointers > 0) holdingPointers--
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    // UP/CANCEL tidak menghapus kunci ketukan pertama
                    // (firstTapAtMs dipertahankan): ketukan yang
                    // tergelincir tetap dihitung sebagai ketukan
                    // pertama dalam jendela 1000 ms.
                    holdingPointers = 0
                    isPressed = false
                    return true
                }
                // ACTION_MOVE dan lainnya: jangan konsumsi — biarkan
                // induk (mis. gulir kategori emoji) bekerja seperti
                // sebelumnya; gerakan tidak memengaruhi kunci kami.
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
        stopRepeat()
        activePointerIds.clear()
        super.onDetachedFromWindow()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Untuk mode cepat, semua sudah ditangani di dispatchTouchEvent
        if (touchSensitivity >= 1 && !requireDoubleTap && isEnabled) return true
        return super.onTouchEvent(event)
    }

    fun fireFromSlide() {
        if (!isEnabled || requireDoubleTap) return
        firedOnDown = true
        isPressed = true
        eksekusiAksi()
    }

    private fun hasVibrator(): Boolean {
        val cached = cachedHasVibrator
        if (cached != null) return cached
        val v = try { vibrator?.hasVibrator() == true } catch (_: Exception) { false }
        cachedHasVibrator = v
        return v
    }

    private fun getarPendek() {
        try {
            if (vibrator != null && hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) { vibrator.vibrate(VibrationEffect.createOneShot(8, VibrationEffect.DEFAULT_AMPLITUDE)) }
                else { @Suppress("DEPRECATION") vibrator.vibrate(8) }
            }
        } catch (_: Exception) {}
    }

    private fun eksekusiAksi() {
        if (!isEnabled) return
        // RONDE 6 (anti-delay): AKSI DULU, bunyi/getar SESUDAHNYA.
        // vibrator.vibrate() adalah panggilan IPC ke layanan sistem
        // dan SoundPool.play() panggilan native — keduanya dulu
        // berjalan SEBELUM karakter terkirim ke editor, jadi setiap
        // milidetik mereka adalah delay yang dirasakan jari. Sekarang
        // commit karakter terjadi lebih dulu; bunyi dan getar menyusul
        // pada ketukan yang sama.
        onActionClick?.invoke()
        try {
            if (vibrateEnabled && vibrator != null && hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) {
                    if (cachedVibDuration != vibrateDuration) { cachedVibrationEffect = VibrationEffect.createOneShot(vibrateDuration.toLong(), VibrationEffect.DEFAULT_AMPLITUDE); cachedVibDuration = vibrateDuration }
                    cachedVibrationEffect?.let { vibrator.vibrate(it) }
                } else { @Suppress("DEPRECATION") vibrator.vibrate(vibrateDuration.toLong()) }
            }
        } catch (_: Exception) {}
        try {
            if (soundEnabled && soundVolume > 0) {
                val vol = soundVolume / 100f
                // Semua gaya punya contoh WAV bawaan (termasuk default).
                // SoundEngine.play kini memulihkan diri (muat ulang contoh
                // + putar tertunda) dan hanya mengembalikan FAILED bila
                // SoundPool benar-benar tidak ada — hanya saat itu tombol
                // memakai fallback bunyi sistem.
                if (SoundEngine.play(vol) == SoundEngine.PlayResult.FAILED) {
                    audioManager?.playSoundEffect(AudioManager.FX_KEY_CLICK, vol)
                }
            }
        } catch (_: Exception) {}
    }

    companion object {
        /** Jendela ketuk-dua untuk tombol yang wajib diketuk dua kali. */
        const val DOUBLE_TAP_WINDOW_MS = 1000L
    }
}