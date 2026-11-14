package com.pla.voice.ime

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout

class KeyboardRootLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var forcedHeightPx: Int = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (forcedHeightPx > 0) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            // PAKSA tinggi keyboard sesuai yang diatur di Prefs
            setMeasuredDimension(width, forcedHeightPx)
            // Ukur anak-anaknya dengan tinggi yang sudah dipaksa
            val newHeightSpec = MeasureSpec.makeMeasureSpec(forcedHeightPx, MeasureSpec.EXACTLY)
            super.onMeasure(widthMeasureSpec, newHeightSpec)
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }
}