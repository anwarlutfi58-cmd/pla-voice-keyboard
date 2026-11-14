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
    var isHighSensitivity: Boolean = true
    
    var soundEnabled: Boolean = true
    var soundVolume: Int = 50
    var vibrateEnabled: Boolean = true
    var vibrateDuration: Int = 15

    var onActionClick: (() -> Unit)? = null

    private var actionTriggered = false
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    init {
        isSoundEffectsEnabled = false 
        minWidth = 0
        minHeight = 0
        minimumWidth = 0
        minimumHeight = 0
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (twoFingerModeEnabled) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    actionTriggered = false
                    return true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount == 2 && !actionTriggered) {
                        actionTriggered = true
                        triggerAction()
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
            }
            return true
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (isHighSensitivity) {
                    triggerAction()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!isHighSensitivity && !actionTriggered) {
                    triggerAction()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> return true
        }
        return super.onTouchEvent(event)
    }

    private fun triggerAction() {
        // 1. Coba mainkan Suara (Dibungkus try-catch agar tidak crash)
        try {
            if (soundEnabled && audioManager != null) {
                val vol = soundVolume / 100f
                audioManager.playSoundEffect(AudioManager.FX_KEY_CLICK, vol)
            }
        } catch (_: Exception) {}

        // 2. Coba mainkan Getaran (Dibungkus try-catch agar tidak crash)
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

        // 3. EKSEKUSI KETIKAN (Ini yang paling penting, harus selalu jalan)
        onActionClick?.invoke()
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}