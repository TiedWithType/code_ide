package com.code.ide.editor

import android.content.Context
import android.preference.PreferenceManager
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ScrollView

/** Przewinięcie pionowe edytora (kolorowanie widocznych linii). */
fun interface ScrollViewListener { fun onScrollChanged(v: ObservableScrollView, x: Int, y: Int, oldX: Int, oldY: Int) }

class ObservableScrollView : ScrollView {
    constructor(c: Context) : super(c)
    constructor(c: Context, a: AttributeSet?) : super(c, a)
    constructor(c: Context, a: AttributeSet?, s: Int) : super(c, a, s)

    private var listener: ScrollViewListener? = null
    fun setScrollViewListener(l: ScrollViewListener?) { listener = l }

    override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
        super.onScrollChanged(x, y, oldX, oldY)
        listener?.onScrollChanged(this, x, y, oldX, oldY)
    }
}

/** Przewijanie poziome bez zawijania: dziecko (ObservableEditText) mierzone szybką ścieżką. */
class FastHorizontalScrollView : HorizontalScrollView {
    constructor(c: Context) : super(c)
    constructor(c: Context, a: AttributeSet?) : super(c, a)
    constructor(c: Context, a: AttributeSet?, s: Int) : super(c, a, s)

    override fun measureChildWithMargins(child: View, wSpec: Int, wUsed: Int, hSpec: Int, hUsed: Int) {
        val lp = child.layoutParams as ViewGroup.MarginLayoutParams
        val h = getChildMeasureSpec(hSpec, lp.topMargin + lp.bottomMargin + hUsed, lp.height)
        val w = getChildMeasureSpec(wSpec, lp.leftMargin + lp.rightMargin + wUsed, lp.width)
        (child as ObservableEditText).fastMeasure(w, h)
    }

    /** LONG2: przewinięcie w bok koloruje widoczny fragment długiej linii (zminifikowany kod). */
    override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
        super.onScrollChanged(x, y, oldX, oldY)
        if (x != oldX) (context as? com.code.ide.CodeActivity)?.syntaxHighlight(-1, -1, false)
    }
}

/** Pole tekstowe okien (szukaj/zamień, skróty): w trybie „surowe klawisze” bez podpowiedzi IME. */
class SoftEditText : EditText {
    constructor(c: Context) : super(c)
    constructor(c: Context, a: AttributeSet?) : super(c, a)
    constructor(c: Context, a: AttributeSet?, s: Int) : super(c, a, s)

    @Suppress("DEPRECATION")
    override fun onCreateInputConnection(info: EditorInfo): InputConnection? {
        if (!PreferenceManager.getDefaultSharedPreferences(context).getBoolean("rawKeys", false)) return super.onCreateInputConnection(info)
        info.actionLabel = null
        info.inputType = 0
        info.imeOptions = EditorInfo.IME_ACTION_NONE
        return BaseInputConnection(this, false)
    }
}
