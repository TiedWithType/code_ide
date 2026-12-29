package com.code.ide.textops


import android.app.Activity
import android.widget.EditText
import com.code.ide.editor.ObservableEditText
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice
import java.util.Locale

/**
 * Akcje na liniach i zaznaczeniu (menu Edycja, skróty): przenieś linie w górę/dół, zmień wielkość liter,
 * sortuj linie, usuń zduplikowane linie. Funkcje tekstowe są czyste (testy hosta), edytor tylko stosuje [Edit].
 */
object LineActions {
    // ---------------------------------------------------------------- zmiany tekstu

    /** Linie objęte zaznaczeniem: [od, do) bez końcowego `\n`; zaznaczenie kończące się na początku linii jej nie obejmuje. */
    internal fun block(text: CharSequence, selStart: Int, selEnd: Int): IntArray {
        val lo = minOf(selStart, selEnd).coerceIn(0, text.length)
        var hi = maxOf(selStart, selEnd).coerceIn(0, text.length)
        if (hi > lo && text[hi - 1] == '\n') hi--
        return intArrayOf(lineStart(text, lo), lineEnd(text, hi))
    }

    /** Przenosi linie zaznaczenia o jedną w górę ([up]) albo w dół; zaznaczenie idzie razem z liniami. */
    @JvmStatic
    fun move(text: CharSequence, selStart: Int, selEnd: Int, up: Boolean): LineComments.Edit? {
        val (from, to) = block(text, selStart, selEnd).let { it[0] to it[1] }
        val lines = text.subSequence(from, to).toString()
        if (up) {
            if (from == 0) return null
            val prev = lineStart(text, from - 1)
            val above = text.subSequence(prev, from - 1).toString()
            val shift = above.length + 1
            return LineComments.Edit(prev, to, lines + "\n" + above, selStart - shift, selEnd - shift)
        }
        if (to >= text.length) return null
        val next = lineEnd(text, to + 1)
        val below = text.subSequence(to + 1, next).toString()
        val shift = below.length + 1
        return LineComments.Edit(from, next, below + "\n" + lines, selStart + shift, selEnd + shift)
    }

    /** Wielkość liter w zaznaczeniu (bez zaznaczenia – słowo przy kursorze): WIELKIE → małe → Jak W Tytule → WIELKIE. */
    @JvmStatic
    fun changeCase(text: CharSequence, selStart: Int, selEnd: Int): LineComments.Edit? {
        var lo = minOf(selStart, selEnd).coerceIn(0, text.length)
        var hi = maxOf(selStart, selEnd).coerceIn(0, text.length)
        if (lo == hi) {
            while (lo > 0 && isWord(text[lo - 1])) lo--
            while (hi < text.length && isWord(text[hi])) hi++
        }
        val s = text.subSequence(lo, hi).toString()
        if (s.none { it.isLetter() }) return null
        val upper = s.uppercase(Locale.ROOT)
        val lower = s.lowercase(Locale.ROOT)
        val out = when (s) {
            upper -> lower
            lower -> title(s)
            else -> upper
        }
        if (out == s) return null
        return if (selStart == selEnd) LineComments.Edit(lo, hi, out, minOf(selStart, lo + out.length), minOf(selStart, lo + out.length))
        else LineComments.Edit(lo, hi, out, lo, lo + out.length)
    }

    internal fun title(s: String): String {
        val b = StringBuilder(s.length)
        var start = true
        for (c in s) {
            b.append(if (start) c.titlecaseChar() else c.lowercaseChar())
            start = !isWord(c)
        }
        return b.toString()
    }

    private fun isWord(c: Char) = c.isLetterOrDigit() || c == '_'

    /**
     * Sortuje linie zaznaczenia (bez zaznaczenia – cały dokument) bez rozróżniania wielkości liter;
     * linie już posortowane rosnąco – malejąco. Zachowuje końce linii CRLF.
     */
    @JvmStatic
    fun sort(text: CharSequence, selStart: Int, selEnd: Int): LineComments.Edit? = lines(text, selStart, selEnd) { list ->
        val order = Comparator<String> { a, b -> String.CASE_INSENSITIVE_ORDER.compare(a, b).let { if (it != 0) it else a.compareTo(b) } }
        val asc = list.sortedWith(order)
        if (asc == list) list.sortedWith(order.reversed()) else asc
    }

    /** Usuwa powtórzone linie zaznaczenia (bez zaznaczenia – całego dokumentu), zostawia pierwsze wystąpienie. */
    @JvmStatic
    fun removeDuplicates(text: CharSequence, selStart: Int, selEnd: Int): LineComments.Edit? =
        lines(text, selStart, selEnd) { it.distinct() }

    private fun lines(text: CharSequence, selStart: Int, selEnd: Int, f: (List<String>) -> List<String>): LineComments.Edit? {
        val whole = selStart == selEnd
        val from: Int
        var to: Int
        if (whole) {
            from = 0; to = text.length
            while (to > 0 && (text[to - 1] == '\n' || text[to - 1] == '\r')) to--   // końcowy pusty wiersz zostaje
        } else block(text, selStart, selEnd).let { from = it[0]; to = it[1] }
        val raw = text.subSequence(from, to).toString()
        val crlf = raw.contains("\r\n")
        val list = raw.split('\n').map { if (crlf) it.removeSuffix("\r") else it }
        if (list.size < 2) return null
        val out = f(list).joinToString(if (crlf) "\r\n" else "\n")
        if (out == raw) return null
        return if (whole) LineComments.Edit(from, to, out, selStart.coerceAtMost(from + out.length), selStart.coerceAtMost(from + out.length))
        else LineComments.Edit(from, to, out, from, from + out.length)
    }

    private fun lineStart(t: CharSequence, at: Int): Int { var i = at; while (i > 0 && t[i - 1] != '\n') i--; return i }
    private fun lineEnd(t: CharSequence, at: Int): Int { var i = at; while (i < t.length && t[i] != '\n') i++; return i }

    // ---------------------------------------------------------------- edytor (wywołania z CodeActivity)

    /** Czy edytor przyjmuje zmiany (przełącznik „tylko do odczytu”). */
    @JvmStatic
    fun writable(editor: EditText?): Boolean = editor != null && (editor as? ObservableEditText)?.isEditable() != false

    /** Stosuje zmianę jednym krokiem cofania. */
    @JvmStatic
    fun apply(editor: EditText, edit: LineComments.Edit) {
        val text = editor.text
        editor.beginBatchEdit()
        try {
            text.replace(edit.start, edit.end, edit.text)
            editor.setSelection(edit.selStart.coerceIn(0, text.length), edit.selEnd.coerceIn(0, text.length))
        } finally {
            editor.endBatchEdit()
        }
    }

    /** Ile linii usuwa zmiana ([removeDuplicates]); brak zmiany – 0. */
    @JvmStatic
    fun removedLines(text: CharSequence, edit: LineComments.Edit?): Int =
        if (edit == null) 0 else (edit.start until edit.end).count { text[it] == '\n' } - edit.text.count { it == '\n' }

    private inline fun run(editor: EditText?, f: (CharSequence, Int, Int) -> LineComments.Edit?) {
        if (!writable(editor)) return
        val e = editor!!
        val s = e.selectionStart
        val t = e.selectionEnd
        if (s < 0 || t < 0) return
        f(e.text, s, t)?.let { apply(e, it) }
    }

    @JvmStatic fun moveUp(activity: Activity, editor: EditText?, syntax: String?) = run(editor) { t, s, e -> move(t, s, e, true) }
    @JvmStatic fun moveDown(activity: Activity, editor: EditText?, syntax: String?) = run(editor) { t, s, e -> move(t, s, e, false) }
    @JvmStatic fun changeCase(activity: Activity, editor: EditText?, syntax: String?) = run(editor) { t, s, e -> changeCase(t, s, e) }
    @JvmStatic fun sortLines(activity: Activity, editor: EditText?, syntax: String?) = run(editor) { t, s, e -> sort(t, s, e) }
    @JvmStatic fun removeDuplicates(activity: Activity, editor: EditText?, syntax: String?) = run(editor) { t, s, e ->
        removeDuplicates(t, s, e).also {   // powtórzenia bywają poza ekranem – wynik zawsze w powiadomieniu
            val n = removedLines(t, it)
            Notice.show(activity, if (n > 0) AppUi.text(activity, "duplicates_removed", n) else AppUi.text(activity, "duplicates_none"))
        }
    }
}
