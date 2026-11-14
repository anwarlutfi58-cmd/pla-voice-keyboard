package com.pla.voice.ime

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.Toast
import androidx.appcompat.widget.AppCompatButton

class TwoFingerButton @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AppCompatButton(context, attrs, defStyleAttr) {

    var twoFingerModeEnabled: Boolean = false
    var soundEnabled: Boolean = true
    var soundVolume: Int = 50
    var vibrateEnabled: Boolean = true
    var vibrateDuration: Int = 15

    var onActionClick: (() -> Unit)? = null

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    init {
        isSoundEffectsEnabled = false
        
        // PENGGUNAAN STANDAR ANDROID: Klik 1 jari
        setOnClickListener {
            if (!twoFingerModeEnabled) {
                eksekusiAksi()
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Jika mode 2 sentuhan dinyalakan
        if (twoFingerModeEnabled) {
            if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN && event.pointerCount == 2) {
                eksekusiAksi()
                return true
            }
            return true // Tahan sentuhan 1 jari agar tidak memicu klik
        }
        // Jika mode 1 sentuhan, serahkan ke sistem standar Android
        return super.onTouchEvent(event)
    }

    private fun eksekusiAksi() {
        // Getar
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

        // Suara
        try {
            if (soundEnabled && audioManager != null) {
                audioManager.playSoundEffect(AudioManager.FX_KEY_CLICK, soundVolume / 100f)
            }
        } catch (_: Exception) {}

        // Jalankan perintah ketik
        onActionClick?.invoke()
    }
}