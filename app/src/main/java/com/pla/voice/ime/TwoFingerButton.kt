package com.pla.voice.ime

import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatButton

class TwoFingerButton @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AppCompatButton(context, attrs, defStyleAttr) {

    var twoFingerModeEnabled: Boolean = false
    var onActionClick: (() -> Unit)? = null

    private var actionTriggered = false

    init {
        // Mematikan suara klik bawaan agar tidak dobel dengan getaran
        isSoundEffectsEnabled = false
        
        // Membuat tombol tidak memiliki padding minimum bawaan Android yang bikin lambat
        minWidth = 0
        minHeight = 0
        minimumWidth = 0
        minimumHeight = 0
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Jika Mode 2 Sentuhan (CSR) AKTIF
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

        // Jika Mode 1 Sentuhan (Normal / Cepat seperti Gboard)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // LANGSUNG KETIK SAAT JARI MENYENTUH LAYAR (Tanpa menunggu diangkat)
                triggerAction()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // Jari diangkat, abaikan karena aksi sudah dijalankan saat ACTION_DOWN
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun triggerAction() {
        // Getaran native bawaan Android (Sangat instan, 0 milidetik delay)
        performHapticFeedback(
            HapticFeedbackConstants.KEYBOARD_TAP,
            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        )
        
        // Jalankan aksi (ketik huruf / hapus)
        onActionClick?.invoke()
    }

    // Fungsi ini wajib ada agar tetap kompatibel dengan sistem Android
    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}