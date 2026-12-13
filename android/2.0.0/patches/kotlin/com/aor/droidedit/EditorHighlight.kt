package com.aor.droidedit

import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.ViewTreeObserver
import com.aor.droidedit.document.Document
import com.aor.droidedit.theme.Theme
import com.code.ide.compat.LineIndex

/**
 * Odroczone kolorowanie składni (M5z; dawniej syntaxHighlight i DroidEditActivity$SyntaxHighLight z $1): zbiera
 * zakres zmian, po krótkiej przerwie koloruje widoczne linie ± highlightSize. Jedna instancja na aktywność (pole shTask).
 */
class EditorHighlight private constructor(private val a: DroidEditActivity) : Runnable {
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
                val idx = LineIndex.of(e.text)
                var offset = 0
                var f = 0
                var l = 0
                for (i in 0 until idx.count()) {
                    val row = e.getLineNumber(offset)
                    offset += idx.length(i) + 1
                    if (row <= first) f = i
                    if (row <= last) l = i
                }
                first = f
                last = l
            }
            d.syntaxHighlight(e, theme(), start, end, first - a.highlightSize, last + a.highlightSize, change, a.applicationContext)
        } catch (_: Exception) {}
    }

    companion object {
        private const val TYPE_DELAY = 400L
        private const val SCROLL_DELAY = 100L
        private const val AUTO_DELAY = 300L

        @JvmStatic fun of(a: DroidEditActivity): EditorHighlight =
            a.shTask as? EditorHighlight ?: EditorHighlight(a).also { a.shTask = it }

        /** Dawne DroidEditActivity.syntaxHighlight(start, end, change). */
        @JvmStatic fun request(a: DroidEditActivity, start: Int, end: Int, change: Boolean) = of(a).request(start, end, change)
    }
}
