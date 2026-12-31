package com.code.ide.textops

import android.content.Context
import com.code.ide.compat.TextChars
import com.code.ide.util.Prefs

/** „Porządkuj przy zapisie”: bez spacji i tabulatorów na końcach linii, plik zakończony znakiem nowej linii. */
object SaveTidy {
    const val PREF = "saveTidy"
    private const val CHUNK = 8192

    /** Tu białe znaki na końcu linii są treścią: złamanie wiersza, pusta linia kontekstu, pusta kolumna. */
    private val LITERAL = setOf("markdown", "md", "mdx", "rmd", "patch", "diff", "csv", "tsv")

    @JvmStatic
    fun enabled(c: Context): Boolean = Prefs.of(c).getBoolean(PREF, false)

    /** Czy wolno usuwać końcówki linii – po składni i rozszerzeniu, bo składnia z rozszerzenia bywa wyłączona. */
    fun trims(syntax: String?, extension: String?): Boolean =
        syntax?.lowercase(java.util.Locale.ROOT) !in LITERAL && extension?.lowercase(java.util.Locale.ROOT) !in LITERAL

    /** Jedna zmiana (jeden krok cofania) od pierwszej do ostatniej poprawki; null = nie ma czego poprawiać. */
    fun edit(text: CharSequence, selStart: Int, selEnd: Int, trim: Boolean): LineComments.Edit? {
        val length = text.length
        val cuts = ArrayList<IntArray>()   // [od, do) – do usunięcia
        var blank = -1
        var last = '\n'   // ostatni znak, który zostaje; pusty plik nie dostaje nowej linii
        val buf = CharArray(CHUNK)
        var pos = 0
        while (pos < length) {
            val n = minOf(CHUNK, length - pos)
            TextChars.copy(text, pos, pos + n, buf)
            for (i in 0 until n) {
                val c = buf[i]
                if (trim && (c == ' ' || c == '\t')) { if (blank < 0) blank = pos + i; continue }
                if (blank >= 0 && c == '\n') cuts += intArrayOf(blank, pos + i)
                blank = -1
                last = c
            }
            pos += n
        }
        if (blank >= 0) cuts += intArrayOf(blank, length)
        val newline = last != '\n'
        if (cuts.isEmpty() && !newline) return null
        val from = if (cuts.isEmpty()) length else cuts[0][0]
        val to = if (newline) length else cuts.last()[1]
        val out = StringBuilder()
        var at = from
        for ((a, b) in cuts) { out.append(text, at, a); at = b }
        out.append(text, at, to)
        if (newline) out.append('\n')
        fun moved(p: Int): Int = p - cuts.sumOf { (a, b) -> (minOf(p, b) - a).coerceAtLeast(0) }
        return LineComments.Edit(from, to, out.toString(), moved(selStart), moved(selEnd))
    }
}
