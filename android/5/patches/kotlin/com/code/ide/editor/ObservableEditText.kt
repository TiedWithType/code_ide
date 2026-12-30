package com.code.ide.editor

import android.content.ClipData
import android.content.Context
import android.text.Editable
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.util.AttributeSet
import android.view.ContentInfo
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import com.code.ide.editor.EditorAssist
import com.code.ide.compat.LineIndex
import com.code.ide.compat.PieceTableFactory
import com.code.ide.textops.Indents
import com.code.ide.textops.TabWidth
import com.code.ide.util.Prefs

/** Wybór i zaznaczenie w edytorze (EditorController). */
fun interface TextSelectionListener { fun selectionChanged(start: Int, end: Int) }

/**
 * Pole edytora: para nawiasów przy kursorze, kolumna przy strzałkach góra/dół, szybki pomiar bez zawijania
 * (szerokość z najdłuższej linii), tryb „surowe klawisze” (bez podpowiedzi IME) i asystent pisania (EditorAssist).
 */
open class ObservableEditText : EditText, CodeField {
    constructor(c: Context) : super(c)
    constructor(c: Context, a: AttributeSet?) : super(c, a)
    constructor(c: Context, a: AttributeSet?, s: Int) : super(c, a, s)

    private var selectionListener: TextSelectionListener? = null
    private var openBracket = BackgroundColorSpan(BRACKET)
    private var closeBracket = BackgroundColorSpan(BRACKET)
    private var lastLine = -1
    private var lastColumn = -1
    private var arrowKeyPressed = false
    private var editable = false
    private var wrapped = false
    private var numberLines = 0
    private var numberCols = 0
    private var numberColsChanged = false
    /** TAG2: przesunięcie drugiego kursora (w nazwie tagu do pary) albo -1. */
    private var mirrorCaret = -1
    private val mirrorPaint = android.graphics.Paint()
    /** TAG2b: faza migania jak kursor systemowy (start przy ruchu kursora / zmianie tekstu) i ten sam wygląd (textCursorDrawable). */
    private var blinkStart = 0L
    private var mirrorDrawable: android.graphics.drawable.Drawable? = null

    override fun setMirrorCaret(offset: Int) {
        if (offset == mirrorCaret) return
        mirrorCaret = offset
        blinkStart = android.os.SystemClock.uptimeMillis()
        invalidate()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        scripts?.draw(canvas)
        super.onDraw(canvas)
        (context as? com.code.ide.CodeActivity)?.problems?.draw(canvas)
        val at = mirrorCaret
        val l = layout
        if (at < 0 || l == null || !isFocused || at > (text?.length ?: 0)) return
        val line = l.getLineForOffset(at)
        val x = (l.getPrimaryHorizontal(at) + compoundPaddingLeft).toInt()
        val top = l.getLineTop(line) + extendedPaddingTop
        val bottom = l.getLineBottom(line) + extendedPaddingTop
        val since = android.os.SystemClock.uptimeMillis() - blinkStart
        postInvalidateDelayed(500 - since % 500)   // tylko na zmianę fazy migania
        if (isCursorVisible && since % 1000 >= 500) return
        val d = mirrorDrawable ?: textCursorDrawable?.constantState?.newDrawable(resources)?.mutate()?.also { mirrorDrawable = it }
        if (d != null) {
            val w = d.intrinsicWidth.takeIf { it > 0 } ?: (resources.displayMetrics.density * 2f).toInt()
            d.setBounds(x - w / 2, top, x - w / 2 + w, bottom)
            d.draw(canvas)
        } else {
            // TAG2c: textCursorDrawable="@null" w układzie edytora – kursor systemowy to linia „hairline” (1 px, STROKE,
            // grubość 0) w kolorze tekstu w miejscu getPrimaryHorizontal − 0,5; drugi kursor rysowany identycznie
            mirrorPaint.color = currentTextColor
            mirrorPaint.style = android.graphics.Paint.Style.STROKE
            mirrorPaint.strokeWidth = 0f
            val hx = l.getPrimaryHorizontal(at) - 0.5f + compoundPaddingLeft
            canvas.drawLine(hx, top.toFloat(), hx, bottom.toFloat(), mirrorPaint)
        }
    }

    init {
        PieceTableFactory.install(this)
        // tekst karty dostaje przystanki tabulatora, zanim powstanie jego układ
        setEditableFactory(object : Editable.Factory() {
            override fun newEditable(source: CharSequence?): Editable =
                PieceTableFactory.INSTANCE.newEditable(source).also { tabbed = TabWidth.apply(it, paint, tabSize) }
        })
        // BUF3: autofill i stan widoku wysyłają całą treść przez Binder (limit ~1 MB) – przy dużym pliku awaria
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        freezesText = false
        isSaveEnabled = false   // AUD-C: EditText zawsze zamraża tekst – treść nie może trafić do Bundle (karty: tabs.dat/EditorState)
    }

    /** null tylko w konstruktorze TextView. */
    override val scripts: ScriptLinks? = ScriptLinks(this)

    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        if (scripts?.tapped(e) != true) return super.onTouchEvent(e)
        super.onTouchEvent(android.view.MotionEvent.obtain(e).apply { action = android.view.MotionEvent.ACTION_CANCEL })
        return true
    }

    override fun getAutofillType(): Int = View.AUTOFILL_TYPE_NONE

    /** Dostępność: zamiast całej treści (Binder) okno wokół kursora. */
    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        val t = text ?: return
        if (t.length > A11Y_MAX) {
            val from = (selectionStart.coerceAtLeast(0) - A11Y_MAX / 2).coerceIn(0, t.length - A11Y_MAX)
            info.text = t.subSequence(from, from + A11Y_MAX).toString()
        }
    }

    override fun isEditable() = editable
    override fun setEditable(e: Boolean) { editable = e }
    override fun isWrapped() = wrapped
    fun setWrapped(w: Boolean) { wrapped = w }
    override fun setArrowKeyPressed(p: Boolean) { arrowKeyPressed = p }
    override fun setTextSelectionListener(l: TextSelectionListener?) { selectionListener = l }

    override fun setBracketSpanColor(color: Int) {
        openBracket = BackgroundColorSpan(color)
        closeBracket = BackgroundColorSpan(color)
    }

    /** Numer wiersza ekranu dla przesunięcia (0 bez układu). */
    fun getLineNumber(offset: Int): Int = layout?.getLineForOffset(offset) ?: 0

    override fun requestReflow() = TabWidth.reflow(this)

    /** Szerokość tabulatora w znakach („Wcięcia i zapis”). Układ tekstu odświeża [requestReflow] wywołującego. */
    override var tabSize = Indents.size(Prefs.of(context))
        set(size) { if (field != size) { field = size; retab() } }
    private var tabbed = false

    private fun retab() { if (tabbed) tabbed = TabWidth.apply(text, paint, tabSize) }

    // przystanki liczone z szerokości znaku: nowa czcionka albo rozmiar (super usuwa układ tekstu) = nowe przystanki
    override fun setTypeface(tf: android.graphics.Typeface?) { super.setTypeface(tf); retab() }
    override fun setTextSize(unit: Int, size: Float) { super.setTextSize(unit, size); retab() }

    override fun caretLine(): IntRange? {
        val l = layout ?: return null
        val at = IntArray(2)
        getLocationOnScreen(at)
        val line = l.getLineForOffset(maxOf(selectionStart, 0)); val top = at[1] + totalPaddingTop - scrollY
        return top + l.getLineTop(line)..top + l.getLineBottom(line)
    }

    override fun areas(start: Int, end: Int, use: (Float, Float, Float, Float) -> Unit) {
        val l = layout ?: return
        if (end > l.text.length) return
        val left = compoundPaddingLeft; val top = extendedPaddingTop
        for (row in l.getLineForOffset(start)..l.getLineForOffset(end)) {
            val from = maxOf(start, l.getLineStart(row)); val to = minOf(end, l.getLineEnd(row))
            if (from >= to) continue
            val x = if (to == l.getLineEnd(row)) l.getLineRight(row) else l.getPrimaryHorizontal(to)
            use(l.getPrimaryHorizontal(from) + left, (l.getLineTop(row) + top).toFloat(), x + left, (l.getLineBottom(row) + top).toFloat())
        }
    }

    override fun showProblems(list: List<com.code.ide.tools.Problem>) = invalidate()

    override fun replay(steps: List<Step>, caret: Int) {
        for ((a, b, s) in steps) text.replace(a, b, s)
        setSelection(caret)
    }

    private val scroll get() = (context as com.code.ide.CodeActivity).scrollView
    override fun scrollState() = intArrayOf(scroll.scrollX, scroll.scrollY)

    /** Przed pierwszym rysowaniem po ułożeniu tekstu. */
    override fun restoreScroll(x: Int, y: Int) {
        val s = scroll
        if (x == 0 && y == 0) { s.scrollTo(0, 0); return }
        s.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (s.viewTreeObserver.isAlive) s.viewTreeObserver.removeOnPreDrawListener(this)
                s.scrollTo(x, y)
                return true
            }
        })
    }

    override fun setWidth(pixels: Int) { if (pixels != 0) super.setWidth(pixels) }

    override fun onCheckIsTextEditor() = editable

    /** Wklejanie i upuszczanie tekstu: wcięcia według ustawień ([EditorAssist.pasted]). */
    override fun onReceiveContent(payload: ContentInfo): ContentInfo? {
        val text = payload.clip.takeIf { it.itemCount == 1 }?.getItemAt(0)?.text ?: return super.onReceiveContent(payload)
        val changed = EditorAssist.pasted(this, text)
        if (changed === text) return super.onReceiveContent(payload)
        return super.onReceiveContent(ContentInfo.Builder(payload).setClip(ClipData.newPlainText(null, changed)).build())
    }

    override fun onCreateInputConnection(info: EditorInfo): InputConnection? {
        val ic = if (Prefs.of(context).getBoolean("rawKeys", false)) {
            info.actionLabel = null
            info.inputType = 0x20001
            info.imeOptions = 0x50000000
            RawKeys(this)
        } else super.onCreateInputConnection(info)
        return EditorAssist.wrap(this, ic)
    }

    /** Pomiar bez onMeasure EditText dla układu bez zawijania (FastHorizontalScrollView). */
    fun fastMeasure(w: Int, h: Int) = onMeasure(w, h)

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        if (wrapped) { super.onMeasure(widthSpec, heightSpec); return }
        val charW = paint.measureText("X")
        val lineH = lineHeight
        updateFastLineCount()
        val w = maxOf(((numberLines.toString().length + numberCols) * charW).toInt() + 10, MeasureSpec.getSize(widthSpec))
        val h = maxOf(numberLines * lineH + 10, MeasureSpec.getSize(heightSpec))
        setMeasuredDimension(w, h)
        if (numberColsChanged) requestReflow()
    }

    /** Liczba linii i najdłuższa linia (dla szerokości bez zawijania). */
    // BUF3: jeden indeks linii pola, aktualizowany przyrostowo w onTextChanged (wcześniej pełny skan przy każdym pomiarze)
    private var lineIdx: LineIndex? = null
    private var lineIdxText: CharSequence? = null

    /** Indeks linii bieżącej treści pola (przyrostowy; pełna budowa tylko po setText lub niezgodności długości). */
    override fun lineIndex(): LineIndex {
        val t: CharSequence = text
        var i = lineIdx
        if (i == null || lineIdxText !== t || i.textLength() != t.length) {
            i = LineIndex.of(t)
            lineIdx = i
            lineIdxText = t
        }
        return i
    }

    fun updateFastLineCount() {
        val idx = lineIndex()
        val before = numberCols
        numberCols = 0
        numberLines = idx.count()
        for (i in 0 until idx.count()) numberCols = maxOf(numberCols, idx.length(i) + idx.tabs(i) * (tabSize - 1))
        if (numberLines == 0) numberLines = 1
        numberColsChanged = before != numberCols
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        blinkStart = android.os.SystemClock.uptimeMillis()   // TAG2b: jak kursor systemowy – widoczny od razu po ruchu
        EditorAssist.selection(this)
        com.code.ide.textops.TagRename.moved(this)
        var s = selStart
        var e = selEnd
        try {
            if (s == e) {
                val line = getLineNumber(s)
                val lineStart = layout.getLineStart(line)
                if (arrowKeyPressed && Math.abs(line - lastLine) == 1) {
                    val lineEnd = layout.getLineEnd(line) - 1
                    if (s < lastColumn + lineStart) s = minOf(lastColumn + lineStart, lineEnd)
                    setSelection(s)
                } else lastColumn = s - lineStart
                lastLine = line
                e = s
            } else {
                lastLine = -1
                lastColumn = -1
            }
            super.onSelectionChanged(s, e)
            selectionListener?.selectionChanged(s, e)
            if (s == e) matchBracket(s)
        } catch (_: Exception) {}
    }

    override fun onTextChanged(t: CharSequence?, start: Int, before: Int, after: Int) {
        super.onTextChanged(t, start, before, after)
        scripts?.reset()
        // TAG2b: drugi kursor przesuwa się razem z tekstem (bez skoku do czasu przeliczenia przez TagRename)
        @Suppress("SENSELESS_COMPARISON")
        if (mirrorPaint != null && mirrorCaret >= 0) {
            blinkStart = android.os.SystemClock.uptimeMillis()
            if (start + before <= mirrorCaret) mirrorCaret += after - before
            else if (start < mirrorCaret) mirrorCaret = -1
        }
        @Suppress("SENSELESS_COMPARISON")
        val i = if (lineIdxText === t) lineIdx else null
        if (i != null && t != null) {
            lineIdx = try { i.updated(t, start, before, t.subSequence(start, start + after)) } catch (_: Exception) { null }
        }
        if (!tabbed && after > 0 && t != null && tabSize > 0 && TabWidth.has(t, start, start + after)) {
            tabbed = true
            post { TabWidth.typed(this, tabSize) }   // po zakończeniu bieżącej zmiany tekstu
        }
        // onTextChanged przychodzi już z konstruktora TextView – pola klasy mogą być jeszcze puste
        @Suppress("SENSELESS_COMPARISON")
        if (openBracket != null && selectionStart == selectionEnd) matchBracket(selectionStart)
    }

    /** Podświetla nawias przed kursorem i jego parę. */
    private fun matchBracket(pos: Int) {
        val t = text
        t.removeSpan(openBracket)
        t.removeSpan(closeBracket)
        if (pos <= 0 || pos > t.length) return
        val c = t[pos - 1]
        for (i in BRACKETS.indices) {
            if (BRACKETS[i] != c) continue
            val pair = BRACKETS[(i + 3) % 6]
            var depth = 1
            if (i <= 2) {
                var j = pos
                while (j < t.length) {
                    if (t[j] == pair) depth--
                    if (t[j] == c) depth++
                    if (depth == 0) { show(pos - 1, j); break }
                    j++
                }
            } else {
                var j = pos - 2
                while (j >= 0) {
                    if (t[j] == pair) depth--
                    if (t[j] == c) depth++
                    if (depth == 0) { show(j, pos - 1); break }
                    j--
                }
            }
        }
    }

    private fun show(open: Int, close: Int) {
        text.setSpan(openBracket, open, open + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text.setSpan(closeBracket, close, close + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private companion object {
        const val BRACKET = -0x100
        const val A11Y_MAX = 64 * 1024
        val BRACKETS = charArrayOf('{', '[', '(', '}', ']', ')')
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
