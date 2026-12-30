package com.code.ide.textops

import android.text.TextUtils

/** Wcięcie bieżącej linii (spacje i tabulatory od początku linii do kursora). */
object LineText {
    @JvmStatic
    fun indentPrefix(text: CharSequence, offset: Int): String {
        val pos = offset.coerceIn(0, text.length)
        var start = pos
        while (start > 0 && text[start - 1] != '\n') start--
        var end = start
        while (end < pos && (text[end] == ' ' || text[end] == '\t')) end++
        return TextUtils.substring(text, start, end)
    }

    /** Początek linii zawierającej [offset]. */
    @JvmStatic
    fun lineStart(text: CharSequence, offset: Int): Int {
        var p = offset.coerceIn(0, text.length)
        while (p > 0 && text[p - 1] != '\n') p--
        return p
    }

    /** Wcięcie bloku linii (od początku linii): [tab] przed każdą linią, bez wcięcia pustej linii po końcowym '\n'. */
    @JvmStatic
    fun indentBlock(block: String, tab: String): String {
        val s = tab + block.replace("\n", "\n" + tab)
        return if (s.endsWith("\n" + tab)) s.substring(0, s.length - tab.length) else s
    }

    /** Cofnięcie wcięcia bloku linii: usuwa [tab] z początku każdej linii, która się nim zaczyna. */
    @JvmStatic
    fun unindentBlock(block: String, tab: String): String {
        val s = block.replace("\n" + tab, "\n")
        return if (s.startsWith(tab)) s.substring(tab.length) else s
    }
}
