package com.code.ide.preview

import com.code.ide.preview.Markdown.css
import com.code.ide.preview.Markdown.escape

/**
 * PREVIEW2: CSV/TSV jako tabela: pierwszy wiersz to nagłówek (zostaje na górze), kolumny liczb do prawej. Pola w cudzysłowach mogą mieć
 * separator, `""` i nowe linie. Separator (`,` `;` tabulator `|`) z pierwszych linii albo z `sep=;`. Pokazuje najwyżej [ROWS] wierszy i [CELLS] pól.
 */
object CsvTable {
    private const val ROWS = 1000
    private const val CELLS = 20_000
    private const val COLUMNS = 200
    private const val TEXT = 500
    private const val SAMPLE = 64 * 1024
    private val NUMBER = Regex("[-+]?[0-9][0-9 \u00A0.,]*%?")

    /** Pokazywane wiersze i liczba wszystkich (z nagłówkiem). */
    class Table(val rows: List<List<String>>, val total: Int)

    fun delimiter(s: String, from: Int = 0): Char {
        val marks = ",;\t|"
        val lines = ArrayList<IntArray>()
        var now = IntArray(marks.length)
        var quoted = false
        var filled = false
        for (i in from until minOf(s.length, from + SAMPLE)) {
            val c = s[i]
            if (c == '"') quoted = !quoted
            if ((c == '\n' || c == '\r') && !quoted) {
                if (filled) lines.add(now)
                if (lines.size == 10) break
                now = IntArray(marks.length); filled = false
                continue
            }
            if (!c.isWhitespace()) filled = true
            if (!quoted) marks.indexOf(c).let { if (it >= 0) now[it]++ }
        }
        if (filled && lines.size < 10) lines.add(now)
        if (lines.isEmpty()) return ','
        // separator powtarza się w każdej linii, najlepiej tyle samo razy
        val best = marks.indices.maxByOrNull { k ->
            val least = lines.minOf { it[k] }
            if (least > 0 && lines.all { it[k] == least }) 1_000_000 + least else if (least > 0) 1000 + least else minOf(lines[0][k], 999)
        }!!
        return marks[best]
    }

    fun parse(s: String, tabs: Boolean = false): Table {
        var i = if (s.startsWith("\uFEFF")) 1 else 0
        var mark = if (tabs) '\t' else delimiter(s, i)
        if (s.startsWith("sep=", i) && i + 4 < s.length && (i + 5 == s.length || s[i + 5] == '\r' || s[i + 5] == '\n')) {
            mark = s[i + 4]
            i = s.indexOf('\n', i).let { if (it < 0) s.length else it + 1 }
        }
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        var total = 0
        var cells = 0
        val field = StringBuilder()
        fun put(c: Char) { if (field.length <= TEXT) field.append(c) }
        while (i < s.length) {
            var blank = true
            while (true) {   // pola jednego wiersza
                field.setLength(0)
                if (i < s.length && s[i] == '"') {
                    blank = false; i++
                    while (i < s.length) {
                        if (s[i] == '"') { if (i + 1 < s.length && s[i + 1] == '"') i++ else { i++; break } }
                        put(s[i++])
                    }
                }
                while (i < s.length && s[i] != mark && s[i] != '\n' && s[i] != '\r') { if (!s[i].isWhitespace()) blank = false; put(s[i++]) }
                if (row.size < COLUMNS) row.add(if (field.length > TEXT) field.substring(0, TEXT) + "…" else field.toString())
                if (i < s.length && s[i] == mark) { i++; blank = false; continue }
                break
            }
            if (i < s.length && s[i] == '\r') i++
            if (i < s.length && s[i] == '\n') i++
            if (!blank) {
                total++
                if (rows.size <= ROWS && (rows.isEmpty() || cells + row.size <= CELLS)) { rows.add(row); cells += row.size } else cells = CELLS
            }
            row = ArrayList()
        }
        return Table(rows, total)
    }

    /** [colors]: tło, tekst, tekst drugorzędny. */
    fun page(source: String, tabs: Boolean, colors: IntArray, texts: PreviewTexts): String {
        val table = parse(source, tabs)
        val (bg, fg, dim) = colors.map(::css)
        val out = StringBuilder("<div class=\"view\">")
        if (table.rows.isEmpty()) out.append("<p class=\"note\">").append(escape(texts.empty)).append("</p>")
        else {
            val width = table.rows.maxOf { it.size }
            val body = table.rows.drop(1).take(maxOf(1, CELLS / width))   // krótkie wiersze są dopełniane do szerokości najdłuższego
            val numbers = BooleanArray(width) { k ->
                val filled = body.mapNotNull { r -> r.getOrNull(k)?.trim()?.ifEmpty { null } }
                filled.isNotEmpty() && filled.all(NUMBER::matches)
            }
            fun row(tag: String, number: String, values: List<String>) {
                out.append("<tr><th class=\"x\">").append(number).append("</th>")
                for (k in 0 until width) out.append('<').append(tag).append(if (numbers[k]) " class=\"n\">" else ">").append(escape(values.getOrElse(k) { "" }))
                    .append("</").append(tag).append('>')
                out.append("</tr>\n")
            }
            out.append("<table><thead>\n")
            row("th", "", table.rows[0])
            out.append("</thead><tbody>\n")
            for ((k, r) in body.withIndex()) row("td", (k + 1).toString(), r)
            out.append("</tbody></table>\n")
            if (body.size < table.total - 1) out.append("<p class=\"note\">").append(escape(texts.part(body.size, table.total - 1))).append("</p>\n")
        }
        out.append("</div>")
        // .view: przewija się tabela, nie strona – szersza strona powiększa w WebView obszar układu i nagłówek odjeżdża z ekranu
        val line = "1px solid rgba(127,127,127,.4)"
        // obramowania osobno (nie collapse): inaczej przyklejony nagłówek gubi linie
        return PreviewTexts.page("body{background:$bg;color:$fg;font:14px/1.5 sans-serif;margin:0}.view{position:fixed;inset:0;overflow:auto;box-sizing:border-box;padding-bottom:32px}.note{color:$dim;margin:16px 24px;position:sticky;left:24px;width:max-content}" +
            "table{border-spacing:0;width:max-content}td,th{border-right:$line;border-bottom:$line;padding:6px 10px;text-align:left;vertical-align:top;white-space:pre-wrap;" +
            "min-width:3em;max-width:18em;overflow-wrap:break-word}thead th{position:sticky;top:0;background:$bg;box-shadow:inset 0 0 0 99px rgba(127,127,127,.15)}" +
            "tr>.x{color:$dim;font-weight:normal;text-align:right;min-width:0}tr>.n{text-align:right}", out)
    }
}
