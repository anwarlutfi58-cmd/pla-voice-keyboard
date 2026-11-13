package com.pla.voice.ime

import android.content.Context
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatButton

class TwoFingerButton(context: Context) : AppCompatButton(context) {

    var twoFingerModeEnabled: Boolean = false
    var onActionClick: (() -> Unit)? = null
    var onActionLongClick: (() -> Boolean)? = null

    private var isLongPressed = false

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!twoFingerModeEnabled) {
            return super.onTouchEvent(event)
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.pointerCount < 2) {
                    return true // Tahan event, jangan teruskan
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // Jika jari kedua mendarat, picu getaran/aksi
                if (event.pointerCount == 2) {
                    performClick()
                    return true
                }
            }
        }
        return true // Selalu konsumsi event agar mode 1 jari tidak memicu klik
    }

    override fun performClick(): Boolean {
        super.performClick()
        onActionClick?.invoke()
        return true
    }
}