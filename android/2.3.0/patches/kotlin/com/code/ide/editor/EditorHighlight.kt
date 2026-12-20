package com.code.ide.editor

import com.code.ide.CodeActivity

import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.ViewTreeObserver
import com.code.ide.document.Document
import com.code.ide.theme.Theme
import com.code.ide.compat.LineIndex

/**
 * Odroczone kolorowanie składni: zbiera
 * zakres zmian, po krótkiej przerwie koloruje widoczne linie ± highlightSize. Jedna instancja na aktywność (pole shTask).
 */
class EditorHighlight private constructor(private val a: CodeActivity) : Runnable {
    private val handler = Handler(Looper.getMainLooper())
    /** Początek zmienionego zakresu od ostatniego kolorowania (-1: brak). */
    var start = -1
        private set
    private var end = -1
    private var change = false

    fun request(s: Int, e: Int, ch: Boolean) {
        if (!a.syntaxHighlighting) return
        if (start == -1 || s < start) start = s
        if (end == -1 || e > end) end = e
        change = ch
        handler.removeCallbacks(this)
        handler.postDelayed(this, if (a.autoTextChange) AUTO_DELAY else if (!ch) SCROLL_DELAY else TYPE_DELAY)
    }

    override fun run() {
        val d = a.compatDocument() as? Document ?: return
        if (a.mTextInfo) a.textInfo.text = d.getNumberWords()
        val r = Rect()
        if (a.textEditor.getLocalVisibleRect(r)) visible(d, r)
        else {
            // Pole jeszcze bez układu: kolorowanie zakresu teraz, widoczne linie po pierwszym układzie.
            d.syntaxHighlight(a.textEditor, theme(), start, end, -1, -1, change, a.applicationContext)
            val vto = a.textEditor.viewTreeObserver
            vto.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    a.textEditor.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    if (a.textEditor.getLocalVisibleRect(r)) visible(d, r)
                }
            })
        }
        start = -1
        end = -1
        change = false
    }

    private fun theme() = a.currentTheme as Theme

    /** Linie widoczne w [r] (przy zawijaniu przeliczone z wierszy ekranu na linie tekstu) ± highlightSize. */
    private fun visible(d: Document, r: Rect) {
        try {
            val e = a.textEditor
            var first = r.top / e.lineHeight
            var last = (r.top + e.rootView.height) / e.lineHeight
            if (a.textWrap) {
                val idx = e.lineIndex()   // BUF3: indeks pola (przyrostowy) zamiast pełnego skanu
                val lay = e.layout
                if (lay != null && lay.lineCount > 0) {
                    // BUF3: wiersz ekranu → offset → linia tekstu (2 wyszukiwania zamiast pętli po wszystkich liniach)
                    val top = lay.lineCount - 1
                    first = idx.lineForOffset(lay.getLineStart(first.coerceIn(0, top)))
                    last = idx.lineForOffset(lay.getLineStart(last.coerceIn(0, top)))
                }
            }
            d.syntaxHighlight(e, theme(), start, end, first - a.highlightSize, last + a.highlightSize, change, a.applicationContext)
        } catch (_: Exception) {}
    }

    companion object {
        private const val TYPE_DELAY = 400L
        private const val SCROLL_DELAY = 100L
        private const val AUTO_DELAY = 300L

        @JvmStatic fun of(a: CodeActivity): EditorHighlight =
            a.shTask as? EditorHighlight ?: EditorHighlight(a).also { a.shTask = it }

        @JvmStatic fun request(a: CodeActivity, start: Int, end: Int, change: Boolean) = of(a).request(start, end, change)
    }
}
