package com.code.ide.ui

import android.content.Context
import android.view.View
import android.widget.ScrollView

/** ScrollView, który rośnie z zawartością do [maxHeightDp], a dłuższą zawartość przewija (podgląd, pole kodu). */
class MaxHeightScroll(context: Context, private val maxHeightDp: Int) : ScrollView(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val max = (maxHeightDp * resources.displayMetrics.density).toInt()
        super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(max, View.MeasureSpec.AT_MOST))
    }
}
