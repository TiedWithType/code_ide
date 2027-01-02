package com.code.ide.text

import android.text.Editable
import android.text.InputFilter
import android.text.Selection
import android.text.Spanned

/**
 * Tekst edytora: znaki w [PieceTable], a znaczniki (zaznaczenie i słowo składane przez klawiaturę – kilka naraz) na krótkiej liście.
 * Przesuwanie znaczników przy zmianie tekstu jak w `SpannableStringBuilder`. Z wklejanego tekstu zostają tylko znaczniki składania;
 * stylów, akapitów, filtrów i obserwatorów nie ma: [com.code.ide.editor.CodeView] rysuje sam i sam ogłasza zmiany.
 */
open class PieceTableEditable(text: CharSequence) : Editable {
    private class Mark(val what: Any?, var start: Int, var end: Int, var flags: Int)

    private val chars = PieceTable.of(text)
    private val marks = ArrayList<Mark>()

    private fun mark(what: Any?) = marks.find { it.what === what }

    override val length: Int get() = chars.length
    override fun get(index: Int): Char = chars[index]
    fun copy(start: Int, end: Int, dst: CharArray, at: Int) = chars.copy(start, end, dst, at)
    override fun getChars(start: Int, end: Int, dest: CharArray, destoff: Int) = copy(start, end, dest, destoff)
    override fun toString(): String = chars.toString()
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = substring(startIndex, endIndex)
    fun substring(start: Int, end: Int): String = CharArray(end - start).let { copy(start, end, it, 0); String(it) }

    override fun getSpanStart(tag: Any?): Int = mark(tag)?.start ?: -1
    override fun getSpanEnd(tag: Any?): Int = mark(tag)?.end ?: -1
    override fun getSpanFlags(tag: Any?): Int = mark(tag)?.flags ?: 0
    override fun removeSpan(what: Any?) { marks.removeAll { it.what === what } }
    override fun clearSpans() = marks.clear()

    override fun setSpan(what: Any?, start: Int, end: Int, flags: Int) {
        if (start < 0 || end < start || end > length) throw IndexOutOfBoundsException("setSpan $start..$end, length $length")
        if (start == end && flags and SIDES == Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) return   // pusty nic nie znaczy
        val m = mark(what)
        if (m == null) marks += Mark(what, start, end, flags) else { m.start = start; m.end = end; m.flags = flags }
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T> getSpans(start: Int, end: Int, kind: Class<T>?): Array<T> {
        val type = kind ?: Any::class.java as Class<T>
        val found = marks.filter {
            it.start <= end && it.end >= start && (it.start == it.end || start == end || it.start != end && it.end != start) && type.isInstance(it.what)
        }.sortedByDescending { it.flags and Spanned.SPAN_PRIORITY }
        val r = java.lang.reflect.Array.newInstance(type, found.size) as Array<T>
        found.forEachIndexed { i, m -> r[i] = m.what as T }
        return r
    }

    override fun nextSpanTransition(start: Int, limit: Int, type: Class<*>?): Int {
        var next = limit
        for (m in marks) if (type == null || type.isInstance(m.what)) { if (m.start in start + 1 until next) next = m.start; if (m.end in start + 1 until next) next = m.end }
        return next
    }

    override fun replace(start: Int, end: Int, tb: CharSequence, tbstart: Int, tbend: Int): PieceTableEditable {
        if (start < 0 || end < start || end > length) throw IndexOutOfBoundsException("replace $start..$end, length $length")
        val cut = end - start; val put = tbend - tbstart
        if (cut == 0 && put == 0) return this
        val from = getSpanStart(Selection.SELECTION_START); val to = getSpanStart(Selection.SELECTION_END)
        chars.replace(start, cut, tb, tbstart, tbend)
        // objęty zmianą znacznik, który nie rośnie, znika
        if (cut > 0) marks.removeAll {
            it.flags and SIDES == Spanned.SPAN_EXCLUSIVE_EXCLUSIVE && it.start in start until end && it.end <= end && (put == 0 || it.start > start || it.end < end)
        }
        for (m in marks) {
            m.start = moved(m.start, m.flags shr 4 and SIDE, start, end, put)
            m.end = moved(m.end, m.flags and SIDE, start, end, put)
        }
        if (cut > 0 && put > 0) {   // kursor wewnątrz zamienianego tekstu zostaje w tym samym względnym miejscu
            fun keep(what: Any?, was: Int) { if (was > start && was < end) mark(what)?.let { it.start = start + ((was - start).toLong() * put / cut).toInt(); it.end = it.start } }
            keep(Selection.SELECTION_START, from); keep(Selection.SELECTION_END, to)
        }
        if (tb is Spanned) for (s in tb.getSpans(tbstart, tbend, Any::class.java)) {
            val flags = tb.getSpanFlags(s)
            if (flags and Spanned.SPAN_COMPOSING != 0 && mark(s) == null)
                setSpan(s, maxOf(tb.getSpanStart(s), tbstart) - tbstart + start, minOf(tb.getSpanEnd(s), tbend) - tbstart + start, flags)
        }
        return this
    }

    /** Miejsce [p] po zamianie [start]..[end] na [put] znaków; punkt idzie za wstawiony tekst, znacznik zostaje przed nim. */
    private fun moved(p: Int, side: Int, start: Int, end: Int, put: Int): Int = when {
        p < start -> p
        p > end -> p + put - (end - start)
        side == POINT -> if (p == start && end > start && put > 0) start else start + put
        else -> if (p == end && end > start) start + put else start
    }

    override fun replace(st: Int, en: Int, text: CharSequence): PieceTableEditable = replace(st, en, text, 0, text.length)
    override fun insert(where: Int, text: CharSequence, start: Int, end: Int): PieceTableEditable = replace(where, where, text, start, end)
    override fun insert(where: Int, text: CharSequence): PieceTableEditable = replace(where, where, text, 0, text.length)
    override fun delete(st: Int, en: Int): PieceTableEditable = replace(st, en, "", 0, 0)
    override fun append(text: CharSequence?): PieceTableEditable = (text ?: "null").let { replace(length, length, it, 0, it.length) }
    override fun append(text: CharSequence?, start: Int, end: Int): PieceTableEditable = replace(length, length, text ?: "null", start, end)
    override fun append(text: Char): PieceTableEditable = append(text.toString())
    override fun clear() { replace(0, length, "", 0, 0) }
    override fun getFilters(): Array<InputFilter> = emptyArray()
    override fun setFilters(filters: Array<InputFilter>?) {}

    private companion object { const val POINT = 2; const val SIDE = 15; const val SIDES = 255 }
}
