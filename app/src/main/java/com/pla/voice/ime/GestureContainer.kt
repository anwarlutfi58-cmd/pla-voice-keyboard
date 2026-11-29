package com.pla.voice.ime

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

class GestureContainer @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var slideEnabled: Boolean = false
    private var lastSlideTarget: TwoFingerButton? = null
    private var lastSlideTime = 0L
    private var cachedButtons: List<TwoFingerButton> = emptyList()
    private var cacheDirty = true

    override fun onViewAdded(child: View?) { super.onViewAdded(child); cacheDirty = true }
    override fun onViewRemoved(child: View?) { super.onViewRemoved(child); cacheDirty = true }

    private fun ensureCache() {
        if (!cacheDirty) return
        val list = mutableListOf<TwoFingerButton>()
        collectButtons(this, list)
        cachedButtons = list
        cacheDirty = false
    }

    private fun collectButtons(v: View, out: MutableList<TwoFingerButton>) {
        if (v is TwoFingerButton && v.visibility == View.VISIBLE) { out.add(v); return }
        if (v is ViewGroup) { for (i in 0 until v.childCount) collectButtons(v.getChildAt(i), out) }
    }

    fun dispatchSlide(event: MotionEvent, from: TwoFingerButton) {
        if (!slideEnabled) return
        ensureCache()
        val x = from.left + event.x
        val y = from.top + event.y
        var target: TwoFingerButton? = null
        for (btn in cachedButtons) {
            if (btn !== from && x >= btn.left && x <= btn.right && y >= btn.top && y <= btn.bottom) { target = btn; break }
        }
        if (target != null && target !== from) {
            val now = System.currentTimeMillis()
            // PERBAIKAN: debounce 60ms (dari 120ms) agar geser antar huruf jauh lebih responsif
            if (target !== lastSlideTarget || now - lastSlideTime > 60) {
                lastSlideTarget = target
                lastSlideTime = now
                target.fireFromSlide()
            }
        }
    }

    fun invalidateCache() { cacheDirty = true; lastSlideTarget = null }
}