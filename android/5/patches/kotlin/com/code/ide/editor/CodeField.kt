package com.code.ide.editor

import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import com.code.ide.compat.LineIndex
import com.code.ide.tools.Problem

/** Zmiana przyniesiona przez historię cofania: zakres w obecnym tekście i to, co ma w nim stanąć. */
typealias Step = Triple<Int, Int, String>

/**
 * Pole edytora: własne [CodeView] albo dawne [ObservableEditText] (Ustawienia → Edytor). Składowe są funkcjami, bo EditText ma już
 * takie metody; w kodzie działają jak własności dzięki rozszerzeniom niżej.
 */
interface CodeField {
    fun getText(): Editable
    fun setText(text: CharSequence)
    fun length(): Int
    fun getSelectionStart(): Int
    fun getSelectionEnd(): Int
    fun setSelection(at: Int)
    fun setSelection(start: Int, end: Int)
    fun selectAll()
    fun beginBatchEdit()
    fun endBatchEdit()
    fun addTextChangedListener(w: TextWatcher)
    fun removeTextChangedListener(w: TextWatcher)
    fun onTextContextMenuItem(id: Int): Boolean

    fun getTypeface(): Typeface?
    fun setTypeface(tf: Typeface?)
    fun setTextSize(unit: Int, size: Float)
    fun setTextColor(color: Int)
    fun getInputType(): Int
    fun setInputType(type: Int)
    fun setBracketSpanColor(color: Int)
    var tabSize: Int

    fun isEditable(): Boolean
    fun setEditable(e: Boolean)
    fun isWrapped(): Boolean
    fun setArrowKeyPressed(p: Boolean)
    fun setTextSelectionListener(l: TextSelectionListener?)
    fun setMirrorCaret(offset: Int)
    val scripts: ScriptLinks?
    /** Indeks linii bieżącej treści. */
    fun lineIndex(): LineIndex
    fun requestReflow()

    /** Góra i dół wiersza z kursorem na ekranie; null, gdy tekst nie jest jeszcze ułożony. */
    fun caretLine(): IntRange?
    /** Widoczne części wierszy z tekstem [start]..[end], we współrzędnych rysowania: lewa, góra, prawa, dół. */
    fun areas(start: Int, end: Int, use: (Float, Float, Float, Float) -> Unit)
    fun showProblems(list: List<Problem>)
    /** Kroki cofania po kolei, potem kursor. */
    fun replay(steps: List<Step>, caret: Int)
    /** Przewinięcie zapamiętywane z kartą. */
    fun scrollState(): IntArray
    fun restoreScroll(x: Int, y: Int)
}

val CodeField.view: View get() = this as View
val CodeField.text: Editable get() = getText()
val CodeField.editableText: Editable get() = getText()
val CodeField.selectionStart: Int get() = getSelectionStart()
val CodeField.selectionEnd: Int get() = getSelectionEnd()
val CodeField.typeface: Typeface? get() = getTypeface()
var CodeField.inputType: Int
    get() = getInputType()
    set(v) = setInputType(v)
val CodeField.context: android.content.Context get() = view.context

fun CodeField.setSelectionNoHack(start: Int, end: Int) { try { setSelection(start, end) } catch (_: Exception) {} }
fun CodeField.post(r: Runnable) = view.post(r)
fun CodeField.postDelayed(r: Runnable, ms: Long) = view.postDelayed(r, ms)
fun CodeField.removeCallbacks(r: Runnable) = view.removeCallbacks(r)
fun CodeField.requestFocus() = view.requestFocus()
