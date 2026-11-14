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

    init {
        isSoundEffectsEnabled = false 
        minWidth = 0
        minHeight = 0
        minimumWidth = 0
        minimumHeight = 0
        
        // Klik normal (1 sentuhan) langsung tembak aksinya
        setOnClickListener {
            triggerFeedback()
            onActionClick?.invoke()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Jika Mode 2 Sentuhan (CSR) AKTIF
        if (twoFingerModeEnabled) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    return true // Tahan, jangan biarkan klik normal terjadi
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount == 2) {
                        performClick() // Pemicu klik (jalankan aksi)
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    return true
                }
            }
            return true
        }

        // Jika Mode Normal (1 sentuhan), biarkan sistem Android yang mengurus klik
        return super.onTouchEvent(event)
    }

    private fun triggerFeedback() {
        try {
            if (soundEnabled && audioManager != null) {
                val vol = soundVolume / 100f
                audioManager.playSoundEffect(AudioManager.FX_KEY_CLICK, vol)
            }
        } catch (_: Exception) {}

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
    }
}