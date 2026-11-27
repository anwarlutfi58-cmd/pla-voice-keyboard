package com.pla.voice.ime

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

// Wadah baris tombol yang meneruskan geseran jari ke tombol tetangga.
// Dioptimalkan untuk HP RAM rendah: tanpa getLocationOnScreen rekursif,
// hanya hitung koordinat relatif terhadap baris ini sendiri.
class GestureContainer @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var slideEnabled: Boolean = false
    private var lastSlideTarget: TwoFingerButton? = null
    private var lastSlideTime = 0L

    // Cache child buttons agar tidak traversal tiap frame geser
    private var cachedButtons: List<TwoFingerButton> = emptyList()
    private var cacheDirty = true

    override fun onViewAdded(child: View?) {
        super.onViewAdded(child)
        cacheDirty = true
    }

    override fun onViewRemoved(child: View?) {
        super.onViewRemoved(child)
        cacheDirty = true
    }

    private fun ensureCache() {
        if (!cacheDirty) return
        val list = mutableListOf<TwoFingerButton>()
        collectButtons(this, list)
        cachedButtons = list
        cacheDirty = false
    }

    private fun collectButtons(v: View, out: MutableList<TwoFingerButton>) {
        if (v is TwoFingerButton && v.visibility == View.VISIBLE) {
            out.add(v)
            return
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                collectButtons(v.getChildAt(i), out)
            }
        }
    }

    fun dispatchSlide(event: MotionEvent, from: TwoFingerButton) {
        if (!slideEnabled) return
        ensureCache()

        // Hitung posisi jari RELATIF terhadap baris ini (tanpa getLocationOnScreen)
        // event.x/y sudah relatif terhadap 'from', jadi tambahkan posisi 'from' dalam baris
        val x = from.left + event.x
        val y = from.top + event.y

        // Cari tombol target dari cache (O(n) tapi n <= 10, sangat cepat)
        var target: TwoFingerButton? = null
        for (btn in cachedButtons) {
            if (btn !== from &&
                x >= btn.left && x <= btn.right &&
                y >= btn.top && y <= btn.bottom
            ) {
                target = btn
                break
            }
        }

        if (target != null && target !== from) {
            val now = System.currentTimeMillis()
            // Kurangi debounce dari 250ms → 120ms agar geser terasa lebih responsif
            if (target !== lastSlideTarget || now - lastSlideTime > 120) {
                lastSlideTarget = target
                lastSlideTime = now
                target.fireFromSlide()
            }
        }
    }

    // Reset cache saat keyboard dibangun ulang
    fun invalidateCache() {
        cacheDirty = true
        lastSlideTarget = null
    }
}