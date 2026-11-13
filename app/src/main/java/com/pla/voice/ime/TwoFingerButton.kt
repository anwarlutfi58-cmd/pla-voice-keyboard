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
    
    // Pengaturan Suara & Getar
    var soundEnabled: Boolean = true
    var soundVolume: Int = 50
    var vibrateEnabled: Boolean = true
    var vibrateDuration: Int = 15

    var onActionClick: (() -> Unit)? = null

    private var actionTriggered = false
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator

    init {
        isSoundEffectsEnabled = false // Kita atur suara manual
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
        // 1. Mainkan Suara
        if (soundEnabled) {
            val vol = soundVolume / 100f
            audioManager.playSoundEffect(AudioManager.FX_KEY_CLICK, vol)
        }

        // 2. Mainkan Getaran
        if (vibrateEnabled && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= 26) {
                vibrator.vibrate(VibrationEffect.createOneShot(vibrateDuration.toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(vibrateDuration.toLong())
            }
        }

        // 3. Jalankan Aksi
        onActionClick?.invoke()
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}