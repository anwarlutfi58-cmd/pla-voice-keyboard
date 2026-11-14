package com.pla.voice.ime

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout

class GestureContainer @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var onSwipe: ((Direction) -> Unit)? = null
    var gestureEnabled: Boolean = false // DIMATIKAN TOTAL AGAR TOMBOL BISA DIKLIK

    enum class Direction { LEFT, RIGHT, UP, DOWN }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        // Jangan pernah merebut sentuhan dari tombol (Button)
        return false 
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        return super.onTouchEvent(ev)
    }
}