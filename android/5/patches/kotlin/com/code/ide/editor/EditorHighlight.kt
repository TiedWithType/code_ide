package com.code.ide.editor

import com.code.ide.CodeActivity

import android.graphics.Rect
import android.view.ViewTreeObserver
import com.code.ide.document.Document
import com.code.ide.theme.Theme

/**
 * Odroczone kolorowanie składni: zbiera
 * zakres zmian, po krótkiej przerwie koloruje widoczne linie ± highlightSize. Jedna instancja na aktywność (pole shTask).
 */
class EditorHighlight private constructor(private val a: CodeActivity) : Runnable {
    private val handler = com.code.ide.ui.Ui.main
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
        if (a.mTextInfo) {
            if (d.textLength() < EditorLoad.LARGE) a.textInfo.text = d.getNumberWords()
            else {   // liczenie słów w całym dużym pliku
                val at = d.textVersion()
                Thread({
                    val words = try { d.getNumberWords() } catch (_: RuntimeException) { return@Thread }   // tekst zmienił się w trakcie
                    handler.post { if (a.compatDocument() === d && d.textVersion() == at) a.textInfo.text = words }
                }, "words").start()
            }
        }
        val e = a.textEditor
        if (e is CodeView) paint(d, e) else if (e is ObservableEditText) color(d, e)
        EditorToolbar.preview(a, d)
        start = -1
        end = -1
        change = false
    }

    /** Własny edytor koloruje sam w tle; tu tylko składnia karty i motyw. */
    fun paint(d: Document, e: CodeView) = e.colorize(if (a.syntaxHighlighting) d.tokenMarker(a.applicationContext) else null, a.currentTheme as? Theme)

    private fun color(d: Document, e: ObservableEditText) {
        val r = Rect()
        if (e.getLocalVisibleRect(r)) visible(d, e, r)
        else {
            // Pole jeszcze bez układu: kolorowanie zakresu teraz, widoczne linie po pierwszym układzie.
            d.syntaxHighlight(e, theme(), start, end, -1, -1, change, a.applicationContext)
            val vto = e.viewTreeObserver
            vto.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    e.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    if (e.getLocalVisibleRect(r)) visible(d, e, r)
                }
            })
        }
    }

    private fun theme() = a.currentTheme as Theme

    /** Linie widoczne w [r] (przy zawijaniu przeliczone z wierszy ekranu na linie tekstu) ± highlightSize. */
    private fun visible(d: Document, e: ObservableEditText, r: Rect) {
        try {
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
            focus(e, r)
            try {
                d.syntaxHighlight(e, theme(), start, end, first - a.highlightSize, last + a.highlightSize, change, a.applicationContext)
            } finally {
                com.code.ide.syntax.Highlighter.focusFrom = -1; com.code.ide.syntax.Highlighter.focusTo = -1
            }
        } catch (_: Exception) {}
    }

    /**
     * LONG2: widoczny zakres znaków do kolorowania długich linii – przy zawijaniu od pierwszego do ostatniego wiersza ekranu,
     * bez zawijania od lewej do prawej krawędzi widoku w wierszach na ekranie (najwyżej 200 wierszy).
     */
    private fun focus(e: ObservableEditText, r: Rect) {
        val H = com.code.ide.syntax.Highlighter
        val lay = e.layout ?: return
        if (lay.lineCount == 0) return
        val top = lay.lineCount - 1
        val rowFirst = lay.getLineForVertical(r.top).coerceIn(0, top)
        val rowLast = lay.getLineForVertical(r.bottom).coerceIn(rowFirst, top)
        if (a.textWrap) {
            H.focusFrom = lay.getLineStart(rowFirst); H.focusTo = lay.getLineEnd(rowLast)
            return
        }
        var from = Int.MAX_VALUE; var to = -1
        for (row in rowFirst..minOf(rowLast, rowFirst + 200)) {
            if (lay.getLineEnd(row) - lay.getLineStart(row) <= com.code.ide.textops.LongLines.MAX_HIGHLIGHT) continue
            from = minOf(from, lay.getOffsetForHorizontal(row, r.left.toFloat()))
            to = maxOf(to, lay.getOffsetForHorizontal(row, r.right.toFloat()))
        }
        if (to >= 0) { H.focusFrom = from; H.focusTo = to }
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
