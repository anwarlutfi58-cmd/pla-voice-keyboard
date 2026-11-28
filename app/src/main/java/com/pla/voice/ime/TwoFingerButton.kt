package com.pla.voice.ime

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.accessibility.AccessibilityManager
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

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    private val accManager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager

    private var firedOnDown = false
    private var lastTapTime = 0L

    private var cachedVibrationEffect: VibrationEffect? = null
    private var cachedVibDuration = -1

    // PERBAIKAN: deteksi SEMUA pembaca layar (TalkBack, CSR, Jieshuo, dll)
    // bukan hanya isTouchExplorationEnabled tapi juga isEnabled
    private fun screenReaderActive(): Boolean {
        return accManager?.isEnabled == true && accManager?.isTouchExplorationEnabled == true
    }

    init {
        isSoundEffectsEnabled = false
        setOnClickListener {
            if (firedOnDown) return@setOnClickListener
            // PERBAIKAN: requireDoubleTap berlaku UNTUK SEMUA termasuk CSR/TalkBack
            // Tidak ada pengecualian screen reader lagi
            if (requireDoubleTap) {
                val now = System.currentTimeMillis()
                if (now - lastTapTime <= 400) {
                    lastTapTime = 0L
                    eksekusiAksi()
                } else {
                    lastTapTime = now
                    getarPendek()
                    announceForAccessibility(context.getString(com.pla.voice.R.string.cd_doubletap_hint))
                }
            } else {
                eksekusiAksi()
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Tombol double-tap selalu lewat klik standar (kompatibel semua pembaca layar)
        if (requireDoubleTap) return super.onTouchEvent(event)

        // Mode cepat: langsung ketik saat ACTION_DOWN tanpa filtering
        // Berlaku baik dengan maupun tanpa pembaca layar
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
        return super.onTouchEvent(event)
    }

    fun fireFromSlide() {
        if (!isEnabled || requireDoubleTap) return
        firedOnDown = true
        isPressed = true
        eksekusiAksi()
    }

    private fun getarPendek() {
        try {
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) {
                    vibrator.vibrate(VibrationEffect.createOneShot(8, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(8)
                }
            }
        } catch (_: Exception) {}
    }

    private fun eksekusiAksi() {
        if (!isEnabled) return

        try {
            if (vibrateEnabled && vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) {
                    if (cachedVibDuration != vibrateDuration) {
                        cachedVibrationEffect = VibrationEffect.createOneShot(vibrateDuration.toLong(), VibrationEffect.DEFAULT_AMPLITUDE)
                        cachedVibDuration = vibrateDuration
                    }
                    cachedVibrationEffect?.let { vibrator.vibrate(it) }
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(vibrateDuration.toLong())
                }
            }
        } catch (_: Exception) {}

        try {
            if (soundEnabled && soundVolume > 0) {
                val vol = soundVolume / 100f
                if (SoundEngine.isCustomStyle(SoundEngine.currentStyle)) {
                    SoundEngine.play(vol)
                } else {
                    audioManager?.playSoundEffect(AudioManager.FX_KEY_CLICK, vol)
                }
            }
        } catch (_: Exception) {}

        onActionClick?.invoke()
    }
}