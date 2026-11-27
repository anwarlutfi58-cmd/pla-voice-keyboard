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

class TwoFingerButton @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AppCompatButton(context, attrs, defStyleAttr) {

    var soundEnabled: Boolean = true
    var soundVolume: Int = 50
    var vibrateEnabled: Boolean = true
    var vibrateDuration: Int = 15

    // 0 = ketuk biasa, 1 = ketik saat disentuh, 2 = sentuh + geser
    var touchSensitivity: Int = 1

    // Wajib ketuk dua kali cepat (untuk saran kata, emoji, tab atas)
    var requireDoubleTap: Boolean = false

    var onActionClick: (() -> Unit)? = null

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    private val accManager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager

    private var firedOnDown = false
    private var lastTapTime = 0L

    // Cache getar & suara agar tidak alokasi ulang tiap ketukan
    private var cachedVibrationEffect: VibrationEffect? = null
    private var cachedVibDuration = -1

    private fun talkBackActive(): Boolean = accManager?.isTouchExplorationEnabled == true

    init {
        isSoundEffectsEnabled = false
        setOnClickListener {
            if (firedOnDown) return@setOnClickListener
            if (requireDoubleTap && !talkBackActive()) {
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
        if (requireDoubleTap) return super.onTouchEvent(event)

        if (touchSensitivity >= 1 && isEnabled && !talkBackActive()) {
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

        // Getar: reuse object VibrationEffect agar tidak GC tiap ketukan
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

        // Suara: playSoundEffect sudah ringan, tapi skip kalau volume 0
        try {
            if (soundEnabled && soundVolume > 0 && audioManager != null) {
                audioManager.playSoundEffect(AudioManager.FX_KEY_CLICK, soundVolume / 100f)
            }
        } catch (_: Exception) {}

        onActionClick?.invoke()
    }
}