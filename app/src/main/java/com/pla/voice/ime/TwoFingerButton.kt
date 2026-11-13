package com.pla.voice.ime

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatButton

class TwoFingerButton @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AppCompatButton(context, attrs, defStyleAttr) {

    var twoFingerModeEnabled: Boolean = false
    var onActionClick: (() -> Unit)? = null

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!twoFingerModeEnabled) {
            return super.onTouchEvent(event)
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Tahan event, jangan picu klik jika hanya 1 jari
                return true 
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // Jika jari kedua mendarat, picu aksi klik
                if (event.pointerCount == 2) {
                    performClick()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        onActionClick?.invoke()
        return true
    }
}