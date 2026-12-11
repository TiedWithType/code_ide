package com.code.ide.compat

import java.util.Locale

/**
 * Bloki kodu – własne rozwinięcia dosłownego tekstu (dowolny język), bez silnika Emmet.
 *
 * Składnia treści:
 *  - `$1`, `${1}`, `${1:tekst}` – pola (Tab przechodzi do następnego), `$0` / `${0}` – końcowy kursor;
 *  - `\$` – dosłowny znak „$”, w tekście pola `\}` – dosłowne „}”;
 *  - inne `$…` (np. `$var`, `${HOME}`) i odwrotne ukośniki zostają bez zmian;
 *  - tabulatory na początku linii zamieniane na wcięcie edytora; kolejne linie dostają wcięcie linii bazowej.
 * Powtórzony numer pola nie jest lustrem – kursor odwiedza tylko pierwsze wystąpienie.
 */
object CodeBlocks {
    /** Wynik: zamiana [start, end) na [text]; pola względem start; [select] – zaznaczenie po wstawieniu. */
    class Expansion(val start: Int, val end: Int, val text: String, val fields: List<IntArray>, val select: IntArray)

    class Rendered(val text: String, val fields: List<IntArray>, val select: IntArray)

    private const val MAX_TOKEN = 64

    /** Języki, w których szukane są bloki dla składni dokumentu (od najbardziej szczegółowego). */
    @JvmStatic
    fun languages(syntax: String?): List<String> {
        val lower = (syntax ?: "").lowercase(Locale.ROOT)
        val group = when (lower) {
            "tsx" -> "jsx"
            "xsl", "svg" -> "xml"
            "php", "shtml", "rhtml", "jsp", "gsp", "asp", "vue", "fhtml", "jhtml", "django", "smarty" -> "html"
            else -> null
        }
        return listOfNotNull(lower.ifEmpty { null }, group, SnippetData.ALL).distinct()
    }

    private fun wordChar(c: Char) = Character.isLetterOrDigit(c) || c == '_'

    /** Skrót przed kursorem (albo zaznaczony) pasujący do bloku; zwraca (początek, skrót). */
    @JvmStatic
    fun find(text: CharSequence, selStart: Int, selEnd: Int, keys: Set<String>): Pair<Int, String>? {
        if (keys.isEmpty()) return null
        val lo = minOf(selStart, selEnd)
        val hi = maxOf(selStart, selEnd)
        if (lo < 0 || hi > text.length) return null
        if (lo != hi) {
            val sel = text.subSequence(lo, hi).toString()
            return if (sel in keys) lo to sel else null
        }
        var start = hi
        while (start > 0 && hi - start < MAX_TOKEN && !Character.isWhitespace(text[start - 1])) start--
        val token = text.subSequence(start, hi).toString()
        for (i in token.indices) { // najdłuższy pasujący sufiks na granicy słowa
            val key = token.substring(i)
            if (key !in keys) continue
            if (i == 0 || !wordChar(token[i - 1]) || !wordChar(key[0])) return start + i to key
        }
        return null
    }

    /** Słowo przed kursorem (do podpowiedzi): litery, cyfry, _ i znaki interpunkcji bez spacji. */
    @JvmStatic
    fun prefix(text: CharSequence, cursor: Int): String {
        var start = cursor
        while (start > 0 && cursor - start < MAX_TOKEN && !Character.isWhitespace(text[start - 1])) start--
        val token = text.subSequence(start, cursor).toString()
        var i = token.length
        while (i > 0 && (wordChar(token[i - 1]) || token[i - 1] in "-.!@#")) i--
        return token.substring(i)
    }

    @JvmStatic
    fun render(body: String, baseIndent: String, indentUnit: String): Rendered {
        val out = StringBuilder()
        val fields = LinkedHashMap<Int, IntArray>()
        var lineStart = true
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (lineStart && c == '\t') { out.append(indentUnit); i++; continue }
            lineStart = false
            when {
                c == '\\' && i + 1 < body.length && body[i + 1] == '$' -> { out.append('$'); i += 2 }
                c == '\n' -> { out.append('\n').append(baseIndent); lineStart = true; i++ }
                c == '$' && i + 1 < body.length && body[i + 1].isDigit() -> {
                    var j = i + 1
                    while (j < body.length && body[j].isDigit()) j++
                    field(fields, body.substring(i + 1, j).toInt(), out.length, out.length)
                    i = j
                }
                c == '$' && i + 2 < body.length && body[i + 1] == '{' && body[i + 2].isDigit() -> {
                    var j = i + 2
                    while (j < body.length && body[j].isDigit()) j++
                    val index = body.substring(i + 2, j).toInt()
                    if (j < body.length && body[j] == '}') {
                        field(fields, index, out.length, out.length); i = j + 1
                    } else if (j < body.length && body[j] == ':') {
                        val begin = out.length
                        var k = j + 1
                        val text = StringBuilder()
                        while (k < body.length && body[k] != '}') {
                            if (body[k] == '\\' && k + 1 < body.length && (body[k + 1] == '}' || body[k + 1] == '$')) { text.append(body[k + 1]); k += 2; continue }
                            if (body[k] == '\n') { text.append('\n').append(baseIndent); k++; continue }
                            text.append(body[k]); k++
                        }
                        if (k >= body.length) { out.append(body, i, body.length); i = body.length } // brak „}” – dosłownie
                        else { out.append(text); field(fields, index, begin, out.length); i = k + 1 }
                    } else {
                        out.append(c); i++
                    }
                }
                else -> { out.append(c); i++ }
            }
        }
        val ordered = fields.entries.filter { it.key != 0 }.sortedBy { it.key }.map { it.value }.toMutableList()
        val final = fields[0]
        if (ordered.isNotEmpty()) ordered.add(final ?: intArrayOf(out.length, out.length))
        val select = ordered.firstOrNull()?.clone() ?: final?.clone() ?: intArrayOf(out.length, out.length)
        return Rendered(out.toString(), ordered, select)
    }

    private fun field(fields: MutableMap<Int, IntArray>, index: Int, start: Int, end: Int) {
        if (index !in fields) fields[index] = intArrayOf(start, end)
    }

    /** Pełne rozwinięcie w tekście: wyszukanie skrótu i wyrenderowanie treści. */
    @JvmStatic
    fun expand(text: CharSequence, selStart: Int, selEnd: Int, blocks: Map<String, SnippetData.Entry>, indentUnit: String): Expansion? {
        val (start, key) = find(text, selStart, selEnd, blocks.keys) ?: return null
        val entry = blocks[key] ?: return null
        val r = render(entry.body, LineText.indentPrefix(text, start), indentUnit)
        val end = maxOf(selStart, selEnd)
        return Expansion(start, end, r.text, r.fields, r.select)
    }
}
