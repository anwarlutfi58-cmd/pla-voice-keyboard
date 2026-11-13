package com.pla.voice.ime

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout
import kotlin.math.abs

class GestureContainer @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    enum class Direction { LEFT, RIGHT, UP, DOWN }

    var onSwipe: ((Direction) -> Unit)? = null
    var gestureEnabled: Boolean = true

    private var downX = 0f
    private var downY = 0f
    private val threshold: Float = 60f * resources.displayMetrics.density

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!gestureEnabled) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (abs(dx) > threshold || abs(dy) > threshold) return true
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!gestureEnabled) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> return true
            MotionEvent.ACTION_UP -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                val dir = when {
                    abs(dx) > abs(dy) && abs(dx) > threshold ->
                        if (dx > 0) Direction.RIGHT else Direction.LEFT
                    abs(dy) > abs(dx) && abs(dy) > threshold ->
                        if (dy > 0) Direction.DOWN else Direction.UP
                    else -> null
                }
                dir?.let { onSwipe?.invoke(it) }
                downX = 0f; downY = 0f
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                downX = 0f; downY = 0f
                return true
            }
        }
        return super.onTouchEvent(ev)
    }
}