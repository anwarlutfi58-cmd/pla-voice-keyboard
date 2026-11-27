package com.pla.voice.ime

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatButton

class TwoFingerButton @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AppCompatButton(context, attrs, defStyleAttr) {

    var twoFingerModeEnabled: Boolean = false
    var soundEnabled: Boolean = true
    var soundVolume: Int = 50
    var vibrateEnabled: Boolean = true
    var vibrateDuration: Int = 15

    // BARU: 0 = ketuk biasa, 1 = ketik saat jari mendarat, 2 = mode 1 + geser antar tombol
    var touchSensitivity: Int = 1

    var onActionClick: (() -> Unit)? = null

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    private var lastTwoFingerActionTime = 0L
    private var firedOnDown = false

    init {
        isSoundEffectsEnabled = false
        setOnClickListener {
            // Kalau sudah diketik saat ACTION_DOWN, jangan dobel saat klik standar
            if (!twoFingerModeEnabled && !firedOnDown) eksekusiAksi()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Mode wajib 2 jari (untuk kebutuhan khusus, bukan TalkBack)
        if (twoFingerModeEnabled) {
            if (!isEnabled) return true
            if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN && event.pointerCount == 2) {
                val now = System.currentTimeMillis()
                if (now - lastTwoFingerActionTime > 400) {
                    lastTwoFingerActionTime = now
                    eksekusiAksi()
                }
            }
            return true
        }

        // BARU: mode cepat — huruf masuk begitu jari menyentuh tombol
        if (touchSensitivity >= 1 && isEnabled) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    firedOnDown = true
                    isPressed = true
                    eksekusiAksi()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val inside = event.x >= 0 && event.x <= width && event.y >= 0 && event.y <= height
                    if (!inside) {
                        isPressed = false
                        // Mode super cepat: serahkan ke induk agar tombol lain bisa langsung diketik
                        if (touchSensitivity >= 2) {
                            (parent as? GestureContainer)?.dispatchSlide(event, this)
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isPressed = false
                    firedOnDown = false
                    return true
                }
            }
        }

        // Mode biasa ATAU TalkBack aktif (ACTION_CLICK dari pembaca layar) → klik standar
        return super.onTouchEvent(event)
    }

    // Dipanggil induk saat jari menggeser masuk ke tombol ini (mode super cepat)
    fun fireFromSlide() {
        if (!isEnabled || twoFingerModeEnabled) return
        firedOnDown = true
        isPressed = true
        eksekusiAksi()
    }

    private fun eksekusiAksi() {
        if (!isEnabled) return

        try {
            if (vibrateEnabled && vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) {
                    vibrator.vibrate(VibrationEffect.createOneShot(vibrateDuration.toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(vibrateDuration.toLong())
                }
            }
        } catch (_: Exception) {}

        try {
            if (soundEnabled && audioManager != null) {
                audioManager.playSoundEffect(AudioManager.FX_KEY_CLICK, soundVolume / 100f)
            }
        } catch (_: Exception) {}

        onActionClick?.invoke()
    }
}