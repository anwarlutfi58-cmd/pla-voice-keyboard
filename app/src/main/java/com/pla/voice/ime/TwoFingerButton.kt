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

    var onActionClick: (() -> Unit)? = null

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    // PERBAIKAN: cegah aksi dobel saat jari kedua mendarat bergantian
    private var lastTwoFingerActionTime = 0L

    init {
        isSoundEffectsEnabled = false
        setOnClickListener {
            if (!twoFingerModeEnabled) eksekusiAksi()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (twoFingerModeEnabled) {
            if (!isEnabled) return true
            if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN && event.pointerCount == 2) {
                val now = System.currentTimeMillis()
                if (now - lastTwoFingerActionTime > 400) {
                    lastTwoFingerActionTime = now
                    eksekusiAksi()
                }
            }
            return true // tahan sentuhan 1 jari agar tidak memicu klik
        }
        return super.onTouchEvent(event)
    }

    private fun eksekusiAksi() {
        // PERBAIKAN: tombol nonaktif tidak boleh getar/suara/aksi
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