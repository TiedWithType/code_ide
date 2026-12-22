package com.code.ide.update

/**
 * REL1: mały konwerter Markdown → HTML dla opisu wydania i podglądu plików .md (podzbiór GitHub: nagłówki z kotwicami
 * i Setext, akapity, listy zagnieżdżone i zadań, cytaty, tabele, linie poziome, bloki kodu, front matter, `kod`,
 * **pogrubienie**, *kursywa*, ~~przekreślenie~~, [linki](https://…), autolinki, obrazy). Cały tekst jest escapowany;
 * HTML ze źródła nie przechodzi. Linki tylko https:, http: i #kotwica; obrazy tylko ze ścieżek względnych.
 */
object Markdown {
    private val HEADING = Regex("^(#{1,6})\\s+(.*?)\\s*#*\\s*$")
    private val RULE = Regex("^\\s{0,3}([-*_])(\\s*\\1){2,}\\s*$")
    private val BULLET = Regex("^\\s{0,3}[-*+]\\s+(.*)$")
    private val QUOTE = Regex("^\\s{0,3}>\\s?(.*)$")
    private val FENCE = Regex("^\\s{0,3}(```|~~~)")
    private val LINK = Regex("\\[([^\\]\\n]+)\\]\\(([^)\\s]+)\\)")
    private val SAFE_URL = Regex("^(https?://[^\\s\"'<>\u0000]+|#[\\w-]+)$")
    private val WEB_URL = Regex("^https?://[^\\s\"'<>]+$")

    // limity: głębokość zagnieżdżeń, kolumny tabeli i długość adresu/tytułu – bez nich wynik lub czas rośnie kwadratowo
    private const val DEPTH = 20
    private const val COLUMNS = 64
    private const val URL_MAX = 2000

    /** Znacznik listy: [indent] w kolumnach (tabulator do wielokrotności 4), [chars] – liczba białych znaków przed nim. */
    private class Item(val indent: Int, val chars: Int, val kind: String, val text: String)
    private class Level(val indent: Int, val kind: String)

    private fun isWs(c: Char) = c == ' ' || c == '\t' || c == '\u000B' || c == '\u000C'

    private fun leading(line: String): Int {
        var n = 0
        while (n < line.length && isWs(line[n])) n++
        return n
    }

    private fun columns(line: String, chars: Int): Int {
        var col = 0
        for (k in 0 until chars) col = if (line[k] == '\t') col + 4 - col % 4 else col + 1
        return col
    }

    private fun item(line: String): Item? {
        val start = leading(line)
        var p = start
        if (p >= line.length) return null
        val kind: String
        if (line[p] == '-' || line[p] == '*' || line[p] == '+') { kind = "ul"; p++ }
        else {
            while (p < line.length && p - start < 9 && line[p] in '0'..'9') p++
            if (p == start || p >= line.length || (line[p] != '.' && line[p] != ')')) return null
            kind = "ol"; p++
        }
        if (p >= line.length || !isWs(line[p])) return null
        while (p < line.length && isWs(line[p])) p++
        return Item(columns(line, start), start, kind, line.substring(p))
    }

    // nagłówek, linia i cytat ręcznie: regexy z zagnieżdżonymi powtórzeniami przepełniają stos na długich liniach
    private fun heading(line: String): Pair<Int, String>? {
        var n = 0
        while (n < line.length && line[n] == '#') n++
        if (n !in 1..6 || n >= line.length || !isWs(line[n])) return null
        var from = n
        while (from < line.length && isWs(line[from])) from++
        var to = line.length
        while (to > from && isWs(line[to - 1])) to--
        while (to > from && line[to - 1] == '#') to--
        while (to > from && isWs(line[to - 1])) to--
        return n to line.substring(from, to)
    }

    private fun isRule(line: String): Boolean {
        val start = leading(line)
        if (start > 3 || start >= line.length) return false
        val mark = line[start]
        if (mark != '-' && mark != '*' && mark != '_') return false
        var count = 0
        for (k in start until line.length) if (line[k] == mark) count++ else if (!isWs(line[k])) return false
        return count >= 3
    }

    /** Poziom nagłówka Setext (linia z samych „=” lub „-”) albo 0. */
    private fun setext(line: String): Int {
        if (leading(line) > 3) return 0
        val t = line.trim()
        return if (t.isEmpty()) 0 else if (t.all { it == '=' }) 1 else if (t.all { it == '-' }) 2 else 0
    }

    /** Głębokość cytatu (bez limitu) i tekst po wszystkich „>”. */
    private fun quoteOf(line: String): Pair<Int, String>? {
        var p = leading(line)
        if (p > 3) return null
        var depth = 0
        var from = 0
        while (p < line.length && line[p] == '>') {
            depth++; p++
            if (p < line.length && isWs(line[p])) p++
            from = p
            while (p < line.length && isWs(line[p])) p++
        }
        return if (depth == 0) null else depth to line.substring(from)
    }

    private fun hardBreak(line: String): Boolean {
        if (line.endsWith("  ")) return true
        var n = 0
        while (n < line.length && line[line.length - 1 - n] == '\\') n++
        return n % 2 == 1
    }

    private fun unbroken(line: String) = if (hardBreak(line)) line.trim().removeSuffix("\\").trim() else line.trim()

    /** Komórki wiersza tabeli: dzieli „|”, ale nie „\|” ani „|” wewnątrz `kodu`. */
    private fun cells(line: String): List<String> {
        val t = line.trim()
        val out = ArrayList<String>()
        val cell = StringBuilder()
        var k = if (t.startsWith("|")) 1 else 0
        var closed = false
        while (k < t.length && out.size <= COLUMNS) {
            val c = t[k]
            closed = false
            if (c == '\\' && k + 1 < t.length) {
                if (t[k + 1] != '|') cell.append(c)
                cell.append(t[k + 1]); k += 2; continue
            }
            if (c == '`') {
                val end = t.indexOf('`', k + 1)
                if (end > 0) { cell.append(t.substring(k, end + 1).replace("\\|", "|")); k = end + 1; continue }
            }
            if (c == '|') { out.add(cell.toString().trim()); cell.setLength(0); closed = true } else cell.append(c)
            k++
        }
        if (!closed) out.add(cell.toString().trim())
        return out
    }

    /** Wyrównania kolumn, gdy [line] jest separatorem tabeli (`|---|:-:|`). */
    private fun alignments(line: String): List<String>? {
        if ('|' !in line) return null
        val parts = cells(line)
        if (parts.isEmpty() || parts.size > COLUMNS) return null
        return parts.map { c ->
            val left = c.startsWith(":")
            val right = c.length > 1 && c.endsWith(":")
            val dashes = c.substring(if (left) 1 else 0, c.length - if (right) 1 else 0)
            if (dashes.isEmpty() || dashes.any { it != '-' }) return null
            if (left && right) "center" else if (right) "right" else if (left) "left" else ""
        }
    }

    private fun row(out: StringBuilder, tag: String, values: List<String>, align: List<String>, images: Boolean) {
        out.append("<tr>")
        for ((k, a) in align.withIndex()) {
            out.append('<').append(tag)
            if (a.isNotEmpty()) out.append(" style=\"text-align:").append(a).append('"')
            out.append('>').append(inline(values.getOrElse(k) { "" }, images)).append("</").append(tag).append('>')
        }
        out.append("</tr>\n")
    }

    /** Treść elementu listy, z polem wyboru dla zadania `[ ]` / `[x]`. */
    private fun entry(text: String, images: Boolean): String {
        val task = text.length >= 3 && text[0] == '[' && text[2] == ']' && text[1] in " xX" && (text.length == 3 || isWs(text[3]))
        if (!task) return inline(unbroken(text), images)
        return "<input type=\"checkbox\" disabled" + (if (text[1] == ' ') "" else " checked") + "> " + inline(unbroken(text.substring(3)), images)
    }

    @JvmStatic
    @JvmOverloads
    fun toHtml(markdown: String, images: Boolean = false): String {
        val lines = markdown.replace("\r", "").replace("\u0000", "").split('\n').toMutableList()
        val out = StringBuilder()
        val para = ArrayList<String>()
        val lists = ArrayList<Level>()
        var quote = 0
        var blank = true          // poprzednia linia pusta (lub początek) – tylko wtedy wcięcie 4 spacji to kod
        var broke = false         // poprzednia linia cytatu/elementu kończyła się twardym łamaniem
        var noCommentEnd = false
        fun joint() = if (broke) "<br>\n" else " "
        fun flush() {
            if (para.isEmpty()) return
            val text = StringBuilder()
            for ((k, l) in para.withIndex()) {
                if (k == para.lastIndex) text.append(l.trim())
                else if (hardBreak(l)) text.append(unbroken(l)).append('\n')
                else text.append(l.trim()).append(' ')
            }
            out.append("<p>").append(inline(text.toString(), images)).append("</p>\n")
            para.clear()
        }
        fun pop() { out.append("</li></").append(lists.removeAt(lists.lastIndex).kind).append(">\n") }
        fun close() {
            while (lists.isNotEmpty()) pop()
            repeat(quote) { out.append("</blockquote>\n") }
            quote = 0
        }
        fun code(text: String) { out.append("<pre><code>").append(escape(text.trimEnd('\n'))).append("</code></pre>\n") }

        var i = 0
        // front matter YAML
        if (lines[0].trimEnd() == "---" && lines.size > 1 && lines[1].isNotBlank()) {
            var end = 1
            while (end < lines.size && lines[end].trimEnd() != "---") end++
            if (end < lines.size) { code(lines.subList(1, end).joinToString("\n")); i = end + 1 }
        }
        while (i < lines.size) {
            val line = lines[i++]
            if (line.isBlank()) {
                flush()
                while (i < lines.size && lines[i].isBlank()) i++
                // lista trwa, gdy dalej jest jej kolejny element albo ciąg dalszy wcięty pod element
                val next = lines.getOrNull(i)
                if (quote > 0 || lists.isNotEmpty() && (next == null || columns(next, leading(next)) < lists.last().indent + 2 && (item(next) == null || isRule(next)))) close()
                blank = true; broke = false
                continue
            }
            val afterBlank = blank
            blank = false
            val chars = leading(line)
            val indent = columns(line, chars)

            if (afterBlank && indent >= 4 && lists.isEmpty() && quote == 0 && para.isEmpty()) {
                val text = StringBuilder()
                i--
                while (i < lines.size) {
                    val l = lines[i]
                    val n = leading(l)
                    if (l.isNotBlank() && columns(l, n) < 4) break
                    var cut = 0
                    while (cut < n && columns(l, cut) < 4) cut++
                    text.append(l, cut, l.length).append('\n')
                    i++
                }
                code(text.toString())
                blank = lines[i - 1].isBlank()
                continue
            }

            // komentarze HTML na początku linii (także wielowierszowe) są pomijane
            if (!noCommentEnd && indent < 4 && line.startsWith("<!--", chars)) {
                var row = i - 1
                var from = chars
                while (line.startsWith("<!--", chars) && lines[row].startsWith("<!--", from)) {
                    var r = row
                    var end = lines[r].indexOf("-->", from + 4)
                    while (end < 0 && ++r < lines.size) end = lines[r].indexOf("-->")
                    if (end < 0) { noCommentEnd = true; break }
                    row = r; from = end + 3
                    while (from < lines[row].length && isWs(lines[row][from])) from++
                }
                if (row != i - 1 || from != chars) {
                    val rest = lines[row].substring(from)
                    if (rest.isBlank()) { i = row + 1; blank = afterBlank } else { lines[row] = rest; i = row; blank = afterBlank }
                    continue
                }
            }

            val inItem = lists.isNotEmpty() && indent >= lists.last().indent + 2
            if (line.startsWith("```", chars) || line.startsWith("~~~", chars)) {
                if (chars <= 3 || lists.isNotEmpty()) {
                    flush()
                    var cut = 0
                    if (lists.isNotEmpty() && indent >= lists[0].indent + 2) {
                        while (indent < lists.last().indent + 2) pop()
                        out.append('\n'); cut = chars
                    } else close()
                    val mark = line.substring(chars, chars + 3)
                    val text = StringBuilder()
                    while (i < lines.size && !lines[i].trimStart().startsWith(mark)) {
                        val l = lines[i++]
                        text.append(l, minOf(cut, leading(l)), l.length).append('\n')
                    }
                    i++
                    code(text.toString())
                    continue
                }
            }

            if (para.isNotEmpty() && lists.isEmpty() && quote == 0) {
                val level = setext(line)
                if (level > 0) {
                    val text = para.joinToString(" ") { unbroken(it) }
                    para.clear()
                    out.append("<h").append(level).append(" id=\"").append(slug(text)).append("\">").append(inline(text, images))
                        .append("</h").append(level).append(">\n")
                    continue
                }
            }
            val heading = heading(line)
            if (heading != null) {
                flush(); close()
                val (n, text) = heading
                out.append("<h").append(n).append(" id=\"").append(slug(text)).append("\">").append(inline(text, images))
                    .append("</h").append(n).append(">\n")
                continue
            }
            if (isRule(line)) { flush(); close(); out.append("<hr>\n"); continue }

            val quoted = quoteOf(line)
            if (quoted == null && chars <= 3 && '|' in line && i < lines.size) {
                val align = alignments(lines[i])
                val head = if (align != null) cells(line) else null
                if (align != null && head != null && head.size == align.size) {
                    flush(); close()
                    i++
                    out.append("<div class=\"t\"><table>\n<thead>\n")
                    row(out, "th", head, align, images)
                    out.append("</thead>\n")
                    var body = false
                    while (i < lines.size && '|' in lines[i] && heading(lines[i]) == null && quoteOf(lines[i]) == null &&
                        !FENCE.containsMatchIn(lines[i])) {
                        if (!body) { out.append("<tbody>\n"); body = true }
                        row(out, "td", cells(lines[i++]), align, images)
                    }
                    if (body) out.append("</tbody>\n")
                    out.append("</table></div>\n")
                    continue
                }
            }

            val item = item(line)
            if (item != null && (lists.isNotEmpty() || item.chars <= 3)) {
                flush()
                if (quote > 0) close()
                while (lists.size > 1 && item.indent < lists.last().indent) pop()
                val top = lists.lastOrNull()
                if (top == null || item.indent >= top.indent + 2 && lists.size < DEPTH) {
                    if (top != null) out.append('\n')
                    out.append('<').append(item.kind).append(">\n<li>")
                    lists.add(Level(item.indent, item.kind))
                } else if (top.kind != item.kind) {
                    pop()
                    out.append('<').append(item.kind).append(">\n<li>")
                    lists.add(Level(item.indent, item.kind))
                } else out.append("</li>\n<li>")
                out.append(entry(item.text, images))
                broke = hardBreak(item.text)
                continue
            }
            if (quoted != null) {
                flush()
                if (lists.isNotEmpty()) close()
                val depth = minOf(quoted.first, DEPTH)
                val same = depth == quote
                while (quote > depth) { out.append("</blockquote>\n"); quote-- }
                while (quote < depth) { out.append("<blockquote>"); quote++ }
                if (same) out.append(joint()) else if (out.endsWith("</blockquote>\n")) broke = false
                out.append(inline(unbroken(quoted.second), images))
                broke = hardBreak(quoted.second)
                continue
            }
            if (lists.isNotEmpty()) {
                if (afterBlank && inItem) {
                    while (lists.size > 1 && indent < lists.last().indent + 2) pop()
                    out.append('\n'); para.add(line); continue
                }
                if (chars > 0) {
                    if (para.isNotEmpty()) para.add(line)
                    else { out.append(joint()).append(inline(unbroken(line), images)); broke = hardBreak(line) }
                    continue
                }
                flush()
            }
            if (lists.isNotEmpty() || quote > 0) close()
            para.add(line)
        }
        flush(); close()
        return out.toString()
    }

    /** Najbliższe wystąpienie [c] od rosnącej pozycji; łącznie liniowo (bez ponownego przeszukiwania). */
    private class Next(private val s: String, private val c: String) {
        private var at = -2
        fun from(i: Int): Int {
            if (at == -2 || at in 0 until i) at = s.indexOf(c, i)
            return at
        }
    }

    /** Gotowy HTML odłożony na bok przed dalszym formatowaniem; [plain] – wariant wewnątrz innego linku. */
    private class Kept(val html: String, val plain: String = html)

    private class Ref(val url: String, val end: Int)

    /** `(adres)` lub `(adres "tytuł")` od pozycji [at]; [quotes] – zapis cudzysłowów (surowy albo po escapowaniu). */
    private fun target(s: String, at: Int, quotes: Array<String>): Ref? {
        if (at >= s.length || s[at] != '(') return null
        var p = at + 1
        val max = minOf(s.length, p + URL_MAX)
        while (p < max && s[p] != ')' && !s[p].isWhitespace()) p++
        if (p == at + 1 || p >= s.length) return null
        val url = s.substring(at + 1, p)
        if (s[p] == ')') return Ref(url, p + 1)
        fun spaces() { val end = minOf(s.length, p + URL_MAX); while (p < end && s[p].isWhitespace()) p++ }   // limit: tysiące `[a](b` przed długą przerwą
        spaces()
        val quote = quotes.firstOrNull { s.startsWith(it, p) }
        if (quote != null) {
            var k = p + quote.length
            val stop = minOf(s.length, k + 500)
            while (k < stop && !s.startsWith(quote, k)) k++
            if (k >= stop) return null
            p = k + quote.length
            spaces()
        }
        return if (p < s.length && s[p] == ')') Ref(url, p + 1) else null
    }

    private const val PUNCT = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

    private fun unslash(s: String) = buildString(s.length) {
        var k = 0
        while (k < s.length) {
            if (s[k] == '\\' && k + 1 < s.length && s[k + 1] in PUNCT) k++
            append(s[k++])
        }
    }

    /** Ścieżka obrazu względem pliku: bez schematu, wyjścia w górę i znaków sterujących, także po dekodowaniu %xx. */
    private fun safePath(src: String): Boolean {
        var path = src
        repeat(4) {
            if (path.isEmpty() || path.startsWith("/") || "//" in path || '\\' in path || ':' in path ||
                path.any { it.isISOControl() } || path.split('/', '?', '#').any { it == ".." }) return false
            val decoded = Regex("%([0-9a-fA-F]{2})").replace(path) { it.groupValues[1].toInt(16).toChar().toString() }
            if (decoded == path) return true
            path = decoded
        }
        return false
    }

    private fun image(alt: String, src: String, images: Boolean): Kept {
        val text = escape(alt)
        if (WEB_URL.matches(src)) {
            val label = text.ifEmpty { escape(src) }
            return Kept("<a href=\"" + escape(src) + "\">" + label + "</a>", label)
        }
        return Kept(if (images && safePath(src)) "<img src=\"" + escape(src) + "\" alt=\"" + text + "\">" else text)
    }

    /**
     * Tekst w linii: najpierw to, czego dalej nie wolno ruszać (\x, `kod`, komentarze, <adres>, obrazy), potem
     * escapowanie, linki, gołe adresy, pogrubienie, kursywa, przekreślenie. „\n” w wejściu to twarde łamanie.
     */
    internal fun inline(s: String, images: Boolean = false): String {
        val kept = ArrayList<Kept>()
        fun keep(k: Kept): String { kept.add(k); return "\u0000" + (kept.size - 1) + "\u0000" }
        val raw = if ('\u0000' in s) s.replace("\u0000", "") else s
        val pre = StringBuilder(raw.length)
        val bracket = Next(raw, "]")
        val comment = Next(raw, "-->")
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length && raw[i + 1] in PUNCT) {
                pre.append(keep(Kept(escape(raw[i + 1].toString())))); i += 2; continue
            }
            if (c == '`') {
                val end = raw.indexOf('`', i + 1)
                if (end > i + 1) {
                    pre.append(keep(Kept("<code>" + escape(raw.substring(i + 1, end).replace('\n', ' ')) + "</code>"))); i = end + 1; continue
                }
            }
            if (c == '<') {
                if (raw.startsWith("<!--", i)) {
                    val end = comment.from(i + 4)
                    if (end >= 0) { i = end + 3; continue }
                } else if (raw.startsWith("<http://", i) || raw.startsWith("<https://", i)) {
                    var p = i + 1
                    val max = minOf(raw.length, p + URL_MAX)
                    while (p < max && raw[p] != '>' && raw[p] != '<' && !raw[p].isWhitespace()) p++
                    val url = raw.substring(i + 1, p)
                    if (p < raw.length && raw[p] == '>' && WEB_URL.matches(url)) {
                        val e = escape(url)
                        pre.append(keep(Kept("<a href=\"$e\">$e</a>", e))); i = p + 1; continue
                    }
                }
            }
            if (c == '!' && i + 1 < raw.length && raw[i + 1] == '[') {
                val end = bracket.from(i + 2)
                val ref = if (end >= 0) target(raw, end + 1, arrayOf("\"", "'")) else null
                if (ref != null) {
                    pre.append(keep(image(unslash(raw.substring(i + 2, end)), unslash(ref.url), images))); i = ref.end; continue
                }
            }
            pre.append(c); i++
        }

        var t = links(escape(pre.toString()), kept, ::keep)
        t = emphasis(t, arrayOf("**", "__"), "strong")
        t = emphasis(t, arrayOf("*"), "em", single = true)
        t = emphasis(t, arrayOf("~~"), "del")
        t = t.replace("\n", "<br>\n")
        return restore(t, kept, false)
    }

    /** Wstawia odłożone fragmenty; zagnieżdżeń nie ma (obraz i kod nie zawierają znaczników). */
    private fun restore(t: String, kept: List<Kept>, inLink: Boolean): String {
        if ('\u0000' !in t) return t
        val out = StringBuilder(t.length)
        var i = 0
        while (i < t.length) {
            if (t[i] != '\u0000') { out.append(t[i++]); continue }
            val end = t.indexOf('\u0000', i + 1)
            val k = kept[t.substring(i + 1, end).toInt()]
            out.append(if (inLink) k.plain else k.html)
            i = end + 1
        }
        return out.toString()
    }

    private fun links(t: String, kept: List<Kept>, keep: (Kept) -> String): String {
        val out = StringBuilder(t.length)
        val bracket = Next(t, "]")
        var from = 0      // początek tekstu poza linkami, jeszcze bez autolinków
        var i = 0
        while (i < t.length) {
            if (t[i] == '[') {
                val end = bracket.from(i + 1)
                val ref = if (end > i + 1) target(t, end + 1, arrayOf("&quot;", "&#39;")) else null
                if (ref != null) {
                    autolink(t.substring(from, i), out, keep)
                    val label = t.substring(i + 1, end)
                    if (SAFE_URL.matches(ref.url)) {
                        // etykieta: obraz z sieci nie może zostać linkiem w linku
                        out.append(keep(Kept("<a href=\"" + ref.url + "\">", "")))
                        var k = 0
                        while (k < label.length) {
                            if (label[k] != '\u0000') { out.append(label[k++]); continue }
                            val close = label.indexOf('\u0000', k + 1)
                            if (close < 0) break
                            val old = kept[label.substring(k + 1, close).toInt()]
                            out.append(keep(Kept(old.plain))); k = close + 1
                        }
                        out.append(keep(Kept("</a>", "")))
                    } else out.append(label)
                    i = ref.end; from = i
                    continue
                }
            }
            i++
        }
        autolink(t.substring(from), out, keep)
        return out.toString()
    }

    /** Gołe adresy http(s) w już escapowanym tekście. */
    private fun autolink(t: String, out: StringBuilder, keep: (Kept) -> String) {
        var from = 0
        var i = t.indexOf("http")
        while (i >= 0) {
            val scheme = if (t.startsWith("http://", i)) 7 else if (t.startsWith("https://", i)) 8 else 0
            if (scheme == 0 || i > 0 && t[i - 1].isLetterOrDigit()) { i = t.indexOf("http", i + 4); continue }
            var end = i + scheme
            while (end < t.length && !t[end].isWhitespace() && t[end] != '\u0000' &&
                !(t[end] == '&' && (t.startsWith("&lt;", end) || t.startsWith("&gt;", end) || t.startsWith("&quot;", end) || t.startsWith("&#39;", end)))) end++
            // końcowa interpunkcja i niesparowany „)” należą do zdania, nie do adresu
            var open = 0
            for (k in i until end) if (t[k] == '(') open++ else if (t[k] == ')') open--
            while (end > i + scheme) {
                val c = t[end - 1]
                if (c == ')' && open < 0) open++
                else if (c !in ".,:;!?*_~" || c == ';' && t.startsWith("&amp;", end - 5)) break
                end--
            }
            if (end > i + scheme) {
                val url = t.substring(i, end)
                out.append(t, from, i).append(keep(Kept("<a href=\"$url\">$url</a>", url)))
                from = end
            }
            i = t.indexOf("http", end)
        }
        out.append(t, from, t.length)
    }

    /**
     * `**x**`, `*x*`, `~~x~~` jednym przebiegiem (regex z leniwym „.*?” jest tu kwadratowy). Treść nie zaczyna się ani nie
     * kończy spacją; [single] – pojedyncza gwiazdka nie może stykać się z literą, cyfrą ani drugą gwiazdką.
     */
    private fun emphasis(t: String, marks: Array<String>, tag: String, single: Boolean = false): String {
        if (marks.none { it in t }) return t
        fun word(k: Int) = k >= 0 && k < t.length && (t[k] == '*' || t[k] == '_' || t[k].isLetterOrDigit())
        val d = marks[0].length
        val closers = marks.map { m ->
            val list = ArrayList<Int>()
            var k = t.indexOf(m, 1)
            while (k >= 0) {
                if (!t[k - 1].isWhitespace() && !(single && word(k + d))) list.add(k)
                k = t.indexOf(m, k + 1)
            }
            list
        }
        val next = IntArray(marks.size)
        val out = StringBuilder(t.length)
        var i = 0
        while (i < t.length) {
            var end = -1
            for ((n, m) in marks.withIndex()) {
                if (!t.startsWith(m, i) || i + d >= t.length || t[i + d].isWhitespace() || single && word(i - 1)) continue
                val list = closers[n]
                var k = next[n]
                while (k < list.size && list[k] < i + d + 2) k++
                next[n] = k
                // najbliższe zamknięcie z treścią ≥ 2 znaków, w razie braku – jednoznakowa
                end = if (k < list.size) list[k]
                else if (t.startsWith(m, i + d + 1) && !(single && word(i + 2 * d + 1))) i + d + 1 else -1
            }
            if (end < 0) { out.append(t[i++]); continue }
            out.append('<').append(tag).append('>').append(t, i + d, end).append("</").append(tag).append('>')
            i = end + d
        }
        return out.toString()
    }

    /** Kotwica nagłówka jak na GitHubie: małe litery, bez znaków przestankowych, spacje → „-”. */
    @JvmStatic
    fun slug(text: String): String =
        text.lowercase().replace(Regex("[`*_\\[\\]()]"), "").replace(Regex("[^\\p{L}\\p{N} -]"), "").trim().replace(' ', '-')

    @JvmStatic
    fun escape(s: String): String = buildString(s.length + 16) {
        for (c in s) when (c) {
            '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;"); '\'' -> append("&#39;")
            else -> append(c)
        }
    }

    /** Tekst do jednej–kilku linii podglądu: bez znaczników Markdown. */
    @JvmStatic
    fun plain(markdown: String): String = markdown.lines().asSequence()
        .map { it.replace(HEADING, "$2").replace(BULLET, "• $1").replace(QUOTE, "$1") }
        .filter { it.isNotBlank() && !RULE.matches(it) && !FENCE.containsMatchIn(it) }
        .map { LINK.replace(it, "$1").replace("**", "").replace("`", "") }
        .joinToString("\n")

    /** Cała strona: kolory okna aplikacji ([colors]: tło, tekst, tekst drugorzędny, akcent), bez skryptów (CSP). */
    @JvmStatic
    @JvmOverloads
    fun page(markdown: String, colors: IntArray, images: Boolean = false): String {
        fun css(c: Int) = String.format("#%06x", c and 0xffffff)
        val (bg, fg, dim, accent) = colors.toList()
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; " + (if (images) "img-src 'self'; " else "") + "style-src 'unsafe-inline'\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>" +
            "body{background:${css(bg)};color:${css(fg)};font:15px/1.5 sans-serif;margin:8px 24px 16px;overflow-wrap:anywhere}" +
            "a{color:${css(accent)}}h1{font-size:1.3em}h2{font-size:1.15em}h3,h4,h5,h6{font-size:1em}h1,h2,h3{margin:.9em 0 .4em}" +
            "code{font-family:monospace;font-size:.92em;background:rgba(127,127,127,.18);padding:0 .25em;border-radius:4px}" +
            "pre{background:rgba(127,127,127,.12);padding:8px;border-radius:8px;overflow:auto}pre code{background:none;padding:0}" +
            "blockquote{margin:0;padding-left:12px;border-left:3px solid ${css(dim)};color:${css(dim)}}" +
            "hr{border:0;border-top:1px solid ${css(dim)}}ul,ol{padding-left:1.4em}li{margin:.2em 0}" +
            "li>input{margin:0 .3em 0 0}img{max-width:100%}.t{overflow-x:auto}table{border-collapse:collapse;overflow-wrap:normal}" +
            "th,td{border:1px solid ${css(dim)};padding:3px 8px}" +
            "</style></head><body>" + toHtml(markdown, images) + "</body></html>"
    }
}
