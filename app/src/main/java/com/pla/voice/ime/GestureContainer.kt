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
    private var expandedTarget: TwoFingerButton? = null

    /**
     * PERBAIKAN zona mati: sentuhan pada celah kecil di sekitar tombol
     * (margin 2dp antar tombol + padding baris 4dp) diteruskan ke tombol
     * terdekat, supaya ketukan tidak hilang di antara tombol seperti
     * keluhan "sentuhan belum sensitif". Sentuhan yang tepat mengenai
     * tombol tetap diproses normal oleh Android.
     */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                expandedTarget = findExpandedTarget(ev.x, ev.y)
                val target = expandedTarget
                if (target != null) {
                    if (forwardTo(target, ev)) return true
                    expandedTarget = null
                }
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val target = expandedTarget
                if (target != null) {
                    val handled = forwardTo(target, ev)
                    if (ev.actionMasked != MotionEvent.ACTION_MOVE) expandedTarget = null
                    if (handled) return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun forwardTo(target: TwoFingerButton, ev: MotionEvent): Boolean {
        val copy = MotionEvent.obtain(ev)
        return try {
            copy.setLocation(ev.x - target.left, ev.y - target.top)
            target.dispatchTouchEvent(copy)
        } catch (_: Exception) {
            false
        } finally {
            copy.recycle()
        }
    }

    private fun findExpandedTarget(x: Float, y: Float): TwoFingerButton? {
        val density = resources.displayMetrics.density
        val expandX = 3f * density
        val expandY = 5f * density
        var candidate: TwoFingerButton? = null
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child !is TwoFingerButton || child.visibility != View.VISIBLE || !child.isEnabled) continue
            if (x >= child.left && x < child.right && y >= child.top && y < child.bottom) {
                return null // kena tombol beneran, biarkan jalur normal
            }
            if (candidate == null &&
                x >= child.left - expandX && x < child.right + expandX &&
                y >= child.top - expandY && y < child.bottom + expandY
            ) {
                candidate = child
            }
        }
        return candidate
    }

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