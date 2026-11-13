package com.pla.voice.ime

import android.content.Context
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatButton

class TwoFingerButton(context: Context) : AppCompatButton(context) {

    var twoFingerModeEnabled: Boolean = false
    var onActionClick: (() -> Unit)? = null

    private var isTwoFinger = false

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!twoFingerModeEnabled) {
            return super.onTouchEvent(event)
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isTwoFinger = false
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount == 2) {
                    isTwoFinger = true
                    performClick()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                isTwoFinger = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                isTwoFinger = false
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        if (twoFingerModeEnabled && !isTwoFinger) return false
        super.performClick()
        onActionClick?.invoke()
        return true
    }
}