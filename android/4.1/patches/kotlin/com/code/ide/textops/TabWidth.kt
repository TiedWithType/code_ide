package com.code.ide.textops

import android.graphics.Paint
import android.text.Editable
import android.text.Spannable
import android.text.Spanned
import android.text.TextUtils
import android.text.style.TabStopSpan
import android.widget.TextView

/**
 * Szerokość tabulatora na ekranie: tyle znaków, ile ma jedno wcięcie w „Wcięcia i zapis” (Android rysuje tabulator co stałe 20 px,
 * czyli zwykle na jeden znak). Przystanki obejmują cały tekst i rosną razem z nim; tekst bez tabulatorów ich nie dostaje.
 */
object TabWidth {
    /** Dalej w linii tabulator ma szerokość systemową; każda linia przegląda wszystkie przystanki. */
    private const val STOPS = 24

    private class Stop(private val px: Int) : TabStopSpan { override fun getTabStop() = px }

    @JvmStatic fun has(text: CharSequence, from: Int = 0, to: Int = text.length) = TextUtils.indexOf(text, '\t', from, to) >= 0

    /** Ustawia przystanki co [size] znaków [paint]; false = w tekście nie ma tabulatora. Układ tekstu odświeża wywołujący. */
    @JvmStatic fun apply(text: Spannable, paint: Paint, size: Int): Boolean {
        for (s in text.getSpans(0, text.length, Stop::class.java)) text.removeSpan(s)
        if (!has(text)) return false
        val step = paint.measureText("X") * size
        for (i in 1..STOPS) text.setSpan(Stop(Math.round(step * i)), 0, text.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        return true
    }

    /** Pole [view] dostało pierwszy tabulator: przystanki i nowy układ tekstu. */
    @JvmStatic fun typed(view: TextView, size: Int) {
        val text = view.text as? Editable ?: return
        if (text.getSpans(0, text.length, Stop::class.java).isNotEmpty() || !apply(text, view.paint, size)) return
        reflow(view)
        view.post { if (view.selectionEnd >= 0) view.bringPointIntoView(view.selectionEnd) }   // linia jest dłuższa; po ułożeniu widoku
    }

    /** Wymusza ponowne ułożenie tekstu (zmiana flag farby w tę i z powrotem). */
    @JvmStatic fun reflow(view: TextView) {
        view.paintFlags = view.paintFlags + 1
        view.paintFlags = view.paintFlags - 1
    }
}
