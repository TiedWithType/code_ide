package com.code.ide.editor

import android.content.Context
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import com.code.ide.util.Prefs

/** Pole tekstowe okien (szukaj/zamień, skróty): w trybie „surowe klawisze” bez podpowiedzi IME. */
class SoftEditText : EditText {
    constructor(c: Context) : super(c)
    constructor(c: Context, a: AttributeSet?) : super(c, a)
    constructor(c: Context, a: AttributeSet?, s: Int) : super(c, a, s)

    override fun onCreateInputConnection(info: EditorInfo): InputConnection? {
        if (!Prefs.of(context).getBoolean("rawKeys", false)) return super.onCreateInputConnection(info)
        info.actionLabel = null
        info.inputType = 0
        info.imeOptions = EditorInfo.IME_ACTION_NONE
        return BaseInputConnection(this, false)
    }
}

/** Bez IME: Backspace jako zdarzenie klawisza (DEL), żeby działał w każdej klawiaturze. */
class RawKeys(v: View) : BaseInputConnection(v, false) {
    override fun deleteSurroundingText(before: Int, after: Int): Boolean =
        if (before == 1 && after == 0)
            super.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL)) &&
                super.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        else super.deleteSurroundingText(before, after)
}
