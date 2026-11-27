package com.pla.voice.ime

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

// Wadah baris tombol yang meneruskan geseran jari ke tombol tetangga
// saat mode "super cepat" aktif.
class GestureContainer @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var slideEnabled: Boolean = false
    private var lastSlideTarget: TwoFingerButton? = null
    private var lastSlideTime = 0L

    fun dispatchSlide(event: MotionEvent, from: TwoFingerButton) {
        if (!slideEnabled) return
        val root = rootView ?: return
        val loc = IntArray(2)
        root.getLocationOnScreen(loc)
        // Perkiraan posisi jari di layar: posisi tombol asal + offset sentuhan
        val fromLoc = IntArray(2)
        from.getLocationOnScreen(fromLoc)
        val x = fromLoc[0] + event.x
        val y = fromLoc[1] + event.y
        val target = findButtonAt(root, x, y)
        if (target != null && target !== from) {
            val now = System.currentTimeMillis()
            if (target !== lastSlideTarget || now - lastSlideTime > 250) {
                lastSlideTarget = target
                lastSlideTime = now
                target.fireFromSlide()
            }
        }
    }

    private fun findButtonAt(v: View, x: Float, y: Float): TwoFingerButton? {
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        val inside = x >= loc[0] && x <= loc[0] + v.width && y >= loc[1] && y <= loc[1] + v.height
        if (!inside || v.visibility != View.VISIBLE) return null
        if (v is TwoFingerButton) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val hit = findButtonAt(v.getChildAt(i), x, y)
                if (hit != null) return hit
            }
        }
        return null
    }
}