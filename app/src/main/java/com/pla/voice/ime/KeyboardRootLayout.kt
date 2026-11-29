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
        // Pastikan child layout mengisi penuh area yang sudah diukur
        super.onLayout(changed, left, top, right, bottom)
    }
}