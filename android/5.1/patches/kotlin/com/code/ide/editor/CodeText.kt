package com.code.ide.editor

import android.text.Selection
import android.text.Spanned
import com.code.ide.compat.PieceTableEditable

/** CODEVIEW: tekst [CodeView]. Każda zmiana (klawiatura, schowek, kod aplikacji) i każdy ruch zaznaczenia trafia do widoku; indeks linii zmienia się razem z tekstem pod blokadą kolorów. */
class CodeText(t: CharSequence, private val view: CodeView) : PieceTableEditable(t) {
    private var editing = false

    override fun replace(start: Int, end: Int, tb: CharSequence, tbstart: Int, tbend: Int): PieceTableEditable {
        if (start == end && tbstart == tbend) return this
        val removed = substring(start, end)
        val added = tb.subSequence(tbstart, tbend).toString()
        view.before(this, start, end - start, added.length)
        val change = synchronized(view.colors ?: view) {
            editing = true
            try { super.replace(start, end, tb, tbstart, tbend) } finally { editing = false }   // ze spanami: znacznik składanego słowa
            view.indexed(this, start, removed, added)
        }
        view.edited(change, start, removed, added)
        return this
    }

    override fun setSpan(what: Any?, start: Int, end: Int, flags: Int) {
        super.setSpan(what, start, end, flags)
        // początek zaznaczenia przychodzi z SPAN_INTERMEDIATE, a zaraz po nim koniec
        if (!editing && (what === Selection.SELECTION_END || what === Selection.SELECTION_START) && flags and Spanned.SPAN_INTERMEDIATE == 0) view.moved()
    }
}
