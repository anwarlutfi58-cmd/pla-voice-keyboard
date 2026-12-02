package com.pla.voice.ime

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.widget.FrameLayout

class KeyboardRootLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var forcedHeightPx: Int = 0

    init {
        // PERBAIKAN: keyboard selalu menempel di bawah layar
        // seperti Gboard, tidak ikut naik saat ukuran diubah
        foregroundGravity = Gravity.BOTTOM
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (forcedHeightPx > 0) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            setMeasuredDimension(width, forcedHeightPx)
            val newHeightSpec = MeasureSpec.makeMeasureSpec(forcedHeightPx, MeasureSpec.EXACTLY)
            super.onMeasure(widthMeasureSpec, newHeightSpec)
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        // Tegaskan jangkar bawah secara eksplisit: bila ada child yang tidak
        // mengisi penuh tinggi root (mis. setelah ganti panel), geser child
        // ke dasar supaya keyboard selalu menempel di bawah layar dan tidak
        // "naik" meninggalkan celah.
        val h = bottom - top
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.bottom < h) child.offsetTopAndBottom(h - child.bottom)
        }
    }
}