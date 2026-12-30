package com.code.ide.update

/**
 * REL1/MD-VIEW: konwerter Markdown → HTML dla opisu wydania i podglądu plików .md. Bloki czytane rekurencyjnie ([blocks]):
 * nagłówki z kotwicami i Setext, akapity, listy (zagnieżdżone, zadań, z numerem startowym), cytaty i ramki `[!NOTE]` / `:::`,
 * tabele, linie, kod (ogrodzony kolorowany przez wywołującego), front matter, listy definicji, przypisy. W tekście: `kod`,
 * pogrubienie, kursywa, przekreślenie, ++wstawienie++, ==wyróżnienie==, ~indeksy~, ^górne^, linki (też `[id]`), obrazy,
 * skróty, :emoji:. Cały tekst jest escapowany; HTML ze źródła nie przechodzi. Linki tylko https:, http: i #kotwica;
 * obrazy tylko ze ścieżek względnych. Zwykły tekst się nie zmienia (bez zamiany `(c)`, cudzysłowów ani `:-)`).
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

    /** Element listy: [indent] i [content] w kolumnach (tabulator do wielokrotności 4), [mark] – znak listy albo „.”/„)” po numerze. */
    private class Item(val indent: Int, val content: Int, val mark: Char, val number: Int, val text: String)

    /** Dane całego dokumentu zebrane przed konwersją (odnośniki, przypisy, skróty) i przypisy użyte w tekście. */
    private class Doc(val images: Boolean, val highlight: ((String, String) -> String?)?) {
        val refs = HashMap<String, String>()
        val notes = HashMap<String, List<String>>()
        val abbr = HashMap<String, String>()
        val used = ArrayList<List<String>>()
        val numbers = HashMap<String, Int>()
        /** Ile jeszcze pustych komórek wolno dopisać do niepełnych wierszy (tysiące krótkich wierszy szerokiej tabeli = setki MB). */
        var padding = 100_000
        val abbrs: Regex? by lazy {
            if (abbr.isEmpty()) null else Regex("(?<![\\p{L}\\p{N}_&\u0000])(?:" +
                abbr.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")(?![\\p{L}\\p{N}_\u0000])")
        }
    }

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

    private fun indent(line: String) = columns(line, leading(line))

    /** Linia bez pierwszych [n] kolumn wcięcia (rozcięty tabulator zostaje jako spacje). */
    private fun strip(line: String, n: Int): String {
        var k = 0
        var col = 0
        while (k < line.length && col < n && isWs(line[k])) { col = if (line[k] == '\t') col + 4 - col % 4 else col + 1; k++ }
        if (k < line.length && line[k] == '\t' && col % 4 != 0) return " ".repeat(col - n + 4 - col % 4) + line.substring(k + 1)
        return if (col > n) " ".repeat(col - n) + line.substring(k) else line.substring(k)
    }

    private fun item(line: String): Item? {
        val start = leading(line)
        var p = start
        if (p >= line.length) return null
        var number = -1
        if (line[p] == '-' || line[p] == '*' || line[p] == '+') p++
        else {
            while (p < line.length && p - start < 9 && line[p] in '0'..'9') p++
            if (p == start || p >= line.length || (line[p] != '.' && line[p] != ')')) return null
            number = line.substring(start, p).toInt(); p++
        }
        val mark = line[p - 1]
        if (p >= line.length || !isWs(line[p])) return null
        val at = columns(line, start) + p - start
        val text = p + leading(line.substring(p))
        // dalej niż 4 spacje od znacznika zaczyna się kod wewnątrz elementu
        val content = columns(line.substring(p), text - p) + at
        return if (content - at > 4) Item(columns(line, start), at + 1, mark, number, strip(line.substring(p), 1))
        else Item(columns(line, start), content, mark, number, line.substring(text))
    }

    /** Otwarcie bloku ``` lub ~~~: znak, długość i język. */
    private class Fence(val mark: Char, val size: Int, val lang: String) {
        fun closes(line: String): Boolean = line.trim().let { t -> t.length >= size && t.all { it == mark } }
    }

    private fun fence(line: String): Fence? {
        val p = leading(line)
        if (p >= line.length || line[p] != '`' && line[p] != '~') return null
        var k = p
        while (k < line.length && line[k] == line[p]) k++
        if (k - p < 3 || line[p] == '`' && line.indexOf('`', k) >= 0) return null
        return Fence(line[p], k - p, line.substring(k).trim().substringBefore(' ').trim('{', '}', '.').take(40))
    }

    /** Definicja z listy definicji: `:   opis` albo `~ opis`. */
    private fun definition(line: String?): Item? {
        if (line == null) return null
        val p = leading(line)
        if (p > 3 || p + 2 >= line.length || line[p] != ':' && line[p] != '~' || !isWs(line[p + 1]) || line.substring(p + 1).isBlank()) return null
        val text = p + 1 + leading(line.substring(p + 1))
        return Item(p, minOf(text, p + 4), line[p], -1, line.substring(text))
    }

    private fun definitionAt(lines: List<String>, i: Int): Int =
        if (definition(lines.getOrNull(i)) != null) i
        else if (lines.getOrNull(i)?.isBlank() == true && definition(lines.getOrNull(i + 1)) != null) i + 1 else -1

    private fun colons(line: String): Int {
        val p = leading(line)
        var k = p
        while (k < line.length && line[k] == ':') k++
        return if (p <= 3 && k - p >= 3) k - p else 0
    }

    /** Linia, która zaczyna nowy blok, więc nie przedłuża akapitu elementu powyżej. */
    private fun starts(line: String): Boolean = indent(line) <= 3 && (heading(line.trimStart()) != null || isRule(line) || fence(line) != null ||
        quoteOf(line) != null || item(line) != null || definition(line) != null || colons(line) > 0)

    /** Czy kolejna linia bez wcięcia może przedłużyć akapit na końcu zebranego bloku. */
    private class Tail {
        private var fence: Fence? = null
        var open = false
            private set
        fun add(line: String) {
            val f = fence
            if (f != null) { if (f.closes(line)) fence = null; open = false; return }
            fence = fence(line)
            open = fence == null && line.isNotBlank() && heading(line.trimStart()) == null && !isRule(line)
        }
    }

    private class Taken(val lines: List<String>, val next: Int)

    /** Treść elementu od linii [from]: wcięta co najmniej o [min] kolumn (bez [content] kolumn) i dalszy ciąg akapitu bez wcięcia. */
    private fun take(lines: List<String>, from: Int, first: String, min: Int, content: Int): Taken {
        val out = arrayListOf(first)
        val tail = Tail().apply { add(first) }
        var i = from
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) {
                var j = i
                while (j < lines.size && lines[j].isBlank()) j++
                if (j == lines.size || indent(lines[j]) < min) break
                while (i < j) { out.add(""); tail.add(""); i++ }
                continue
            }
            val text = if (indent(line) >= min) strip(line, content) else if (tail.open && !starts(line)) line.trimStart() else break
            out.add(text); tail.add(text); i++
        }
        return Taken(out, i)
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

    private fun row(out: StringBuilder, tag: String, values: List<String>, align: List<String>, doc: Doc) {
        out.append("<tr>")
        for ((k, a) in align.withIndex()) {
            if (k >= values.size && --doc.padding < 0) break
            out.append('<').append(tag)
            if (a.isNotEmpty()) out.append(" style=\"text-align:").append(a).append('"')
            out.append('>').append(inline(values.getOrElse(k) { "" }, doc.images, doc)).append("</").append(tag).append('>')
        }
        out.append("</tr>\n")
    }

    private const val NAME = "[^\\[\\]]{1,200}"
    private val REF = Regex("^\\s*\\[($NAME)\\]:\\s*<?(\\S+?)>?(?:\\s+(?:\"[^\"]*\"|'[^']*'|\\([^()]*\\)))?\\s*$")
    private val NOTE = Regex("^\\s*\\[\\^($NAME)\\]:\\s*(.*)$")
    private val ABBR = Regex("^\\s*\\*\\[($NAME)\\]:\\s*(.*)$")
    private val META = Regex("^[\\w][\\w .-]*:(\\s.*)?$")
    private val ALERT = Regex("^\\s*\\[!(\\w{1,20})\\]\\s*$")
    private val WHITE = Regex("\\s+")
    private val TAG = Regex("<[^>]*>")
    private const val ABBRS = 200
    private const val INDENT = 200

    /** Klucz odnośnika z tekstu już escapowanego. */
    private fun key(escaped: String) = escaped.trim().replace(WHITE, " ").lowercase()
    private fun rawKey(s: String) = key(escape(unslash(s).replace("`", "")))

    /** Usuwa komentarze HTML z początku linii (także wielowierszowe) i zbiera definicje do [doc]; zwraca pozostałe linie. */
    private fun prepare(source: List<String>, doc: Doc): List<String> {
        val lines = source.toMutableList()
        val out = ArrayList<String>(lines.size)
        var fence: Fence? = null
        var free = true          // definicja nie przerywa akapitu
        var noCommentEnd = false
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val inside = fence
            if (inside != null) { if (inside.closes(line)) fence = null; out.add(line); i++; continue }
            if (line.isBlank()) { free = true; out.add(line); i++; continue }
            fence = fence(line)
            val chars = leading(line)
            if (fence == null && columns(line, chars) < 4) {
                if (!noCommentEnd && line.startsWith("<!--", chars)) {
                    var row = i
                    var end = lines[row].indexOf("-->", chars + 4)
                    while (end < 0 && ++row < lines.size) end = lines[row].indexOf("-->")
                    if (end >= 0) {
                        val l = lines[row]
                        while (l.startsWith("<!--", end + 3)) end = l.indexOf("-->", end + 7).takeIf { it >= 0 } ?: break   // ciąg komentarzy bez kopiowania reszty linii
                        val rest = l.substring(end + 3).trimStart()
                        i = if (rest.isEmpty()) row + 1 else { lines[row] = rest; row }
                        continue
                    }
                    noCommentEnd = true
                }
                if (free && line.length <= 2 * URL_MAX && (line[chars] == '[' || line[chars] == '*')) {
                    val note = NOTE.find(line)
                    if (note != null) {
                        val t = take(lines, i + 1, note.groupValues[2], 2, 4)
                        doc.notes.putIfAbsent(rawKey(note.groupValues[1]), t.lines)
                        i = t.next; continue
                    }
                    val abbr = ABBR.find(line)
                    if (abbr != null) {
                        if (doc.abbr.size < ABBRS) doc.abbr.putIfAbsent(escape(abbr.groupValues[1].trim()), abbr.groupValues[2].trim())
                        i++; continue
                    }
                    val ref = REF.find(line)
                    if (ref != null) { doc.refs.putIfAbsent(rawKey(ref.groupValues[1]), unslash(ref.groupValues[2])); i++; continue }
                }
            }
            free = false
            out.add(line); i++
        }
        doc.abbr.remove("")
        return out
    }

    @JvmStatic
    @JvmOverloads
    fun toHtml(markdown: String, images: Boolean = false, highlight: ((String, String) -> String?)? = null): String {
        val doc = Doc(images, highlight)
        var lines = markdown.replace("\r", "").replace("\u0000", "").removePrefix("\uFEFF").split('\n')
            .map { l -> leading(l).let { if (it > INDENT) l.substring(it - INDENT) else l } }   // każdy poziom list czyta wcięcie od nowa
        val out = StringBuilder()
        // front matter YAML: pierwsza linia to „klucz:” – samo „---” na początku to zwykła linia pozioma
        if (lines[0].trimEnd() == "---" && lines.size > 1 && META.matches(lines[1].trimEnd())) {
            var end = 1
            while (end < lines.size && lines[end].trimEnd() != "---") end++
            if (end < lines.size) {
                out.append(code(lines.subList(1, end), "yaml", doc))
                lines = lines.subList(end + 1, lines.size)
            }
        }
        out.append(blocks(prepare(lines, doc), 0, false, doc))
        if (doc.used.isNotEmpty()) {
            out.append("<ol class=\"notes\">\n")
            var n = 0
            while (n < doc.used.size) {   // przypis może wskazać kolejny
                val text = blocks(doc.used[n], 1, true, doc).trimEnd('\n')
                n++
                val back = " <a href=\"#fnref-$n\">↩</a>"
                out.append("<li id=\"fn-").append(n).append("\">")
                if (text.endsWith("</p>")) out.append(text, 0, text.length - 4).append(back).append("</p>") else out.append(text).append(back)
                out.append("</li>\n")
            }
            out.append("</ol>\n")
        }
        return out.toString()
    }

    private fun code(lines: List<String>, lang: String, doc: Doc): String {
        val text = lines.joinToString("\n").trimEnd('\n')
        val html = if (lang.isEmpty()) null else doc.highlight?.invoke(lang, text)
        return "<pre><code>" + (html ?: escape(text)) + "</code></pre>\n"
    }

    private fun box(name: String, title: String, body: String): String {
        val kind = when (name.lowercase()) {
            "note", "info" -> "note"; "tip", "success", "hint" -> "tip"; "important" -> "important"
            "warning" -> "warning"; "caution", "danger", "error" -> "caution"; else -> "plain"
        }
        return "<div class=\"box $kind\"><b>" + title.ifEmpty { escape(name.lowercase().replaceFirstChar { it.uppercase() }) } + "</b>\n" + body + "</div>\n"
    }

    /** Bloki z [lines]; [lead] – wnętrze elementu listy, definicji lub przypisu: pierwszy akapit bez `<p>`. */
    private fun blocks(lines: List<String>, depth: Int, lead: Boolean, doc: Doc): String {
        val out = StringBuilder()
        val para = ArrayList<String>()
        var bare = lead
        var noBoxEnd = false
        fun gap() { if (out.isNotEmpty() && out.last() != '\n') out.append('\n') }
        fun text(s: String) = inline(s, doc.images, doc)
        fun flush() {
            if (para.isEmpty()) return
            val joined = StringBuilder()
            for ((k, l) in para.withIndex()) {
                if (k == para.lastIndex) joined.append(l.trim())
                else if (hardBreak(l)) joined.append(unbroken(l)).append('\n')
                else joined.append(l.trim()).append(' ')
            }
            para.clear()
            if (bare) out.append(text(joined.toString())) else { gap(); out.append("<p>").append(text(joined.toString())).append("</p>\n") }
            bare = false
        }
        fun begin() { flush(); gap(); bare = false }
        fun title(n: Int, s: String) {
            out.append("<h").append(n).append(" id=\"").append(slug(s)).append("\">").append(text(s)).append("</h").append(n).append(">\n")
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) { flush(); i++; continue }
            val chars = leading(line)
            val indent = columns(line, chars)

            if (indent >= 4 && para.isEmpty()) {
                begin()
                val body = ArrayList<String>()
                while (i < lines.size && (lines[i].isBlank() || indent(lines[i]) >= 4)) body.add(strip(lines[i++], 4))
                while (body.last().isBlank()) body.removeAt(body.lastIndex)
                out.append(code(body, "", doc))
                continue
            }
            val near = indent <= 3
            val fence = if (near || lead) fence(line) else null
            if (fence != null) {
                begin()
                val body = ArrayList<String>()
                i++
                while (i < lines.size && !fence.closes(lines[i])) body.add(strip(lines[i++], indent))
                i++
                out.append(code(body, fence.lang, doc))
                continue
            }
            if (near) {
                val level = if (para.isEmpty()) 0 else setext(line)
                if (level > 0) {
                    val s = para.joinToString(" ") { unbroken(it) }
                    para.clear(); begin(); title(level, s); i++
                    continue
                }
                val heading = heading(line.substring(chars))
                if (heading != null) { begin(); title(heading.first, heading.second); i++; continue }
                if (isRule(line)) { begin(); out.append("<hr>\n"); i++; continue }

                val colons = colons(line)
                if (colons > 0 && depth < DEPTH && !noBoxEnd) {
                    val info = line.substring(chars + colons).trim().trimEnd(':').trim()
                    if (info.isNotEmpty()) {
                        var end = i + 1
                        while (end < lines.size && !(colons(lines[end]) >= colons && lines[end].trim().all { it == ':' })) end++
                        if (end < lines.size) {
                            begin()
                            val name = info.substringBefore(' ')
                            out.append(box(name, text(info.substring(name.length).trim()), blocks(lines.subList(i + 1, end), depth + 1, false, doc)))
                            i = end + 1
                            continue
                        }
                        noBoxEnd = true
                    }
                }

                val quoted = quoteOf(line)
                if (quoted != null) {
                    if (depth >= DEPTH) { para.add(quoted.second); i++; continue }
                    begin()
                    val body = ArrayList<String>()
                    val tail = Tail()
                    while (i < lines.size) {
                        val l = lines[i]
                        val p = leading(l)
                        val s = if (p <= 3 && p < l.length && l[p] == '>') l.substring(if (p + 1 < l.length && isWs(l[p + 1])) p + 2 else p + 1)
                            else if (tail.open && l.isNotBlank() && !starts(l)) l.trimStart() else break
                        body.add(s); tail.add(s); i++
                    }
                    val alert = ALERT.find(body[0])
                    if (alert != null) out.append(box(alert.groupValues[1], "", blocks(body.subList(1, body.size), depth + 1, false, doc)))
                    else out.append("<blockquote>").append(blocks(body, depth + 1, false, doc)).append("</blockquote>\n")
                    continue
                }

                if ('|' in line && i + 1 < lines.size) {
                    val align = alignments(lines[i + 1])
                    val head = if (align != null) cells(line) else null
                    if (align != null && head != null && head.size == align.size) {
                        begin()
                        i += 2
                        out.append("<div class=\"t\"><table>\n<thead>\n")
                        row(out, "th", head, align, doc)
                        out.append("</thead>\n")
                        var body = false
                        while (i < lines.size && '|' in lines[i] && heading(lines[i]) == null && quoteOf(lines[i]) == null && fence(lines[i]) == null) {
                            if (!body) { out.append("<tbody>\n"); body = true }
                            row(out, "td", cells(lines[i++]), align, doc)
                        }
                        if (body) out.append("</tbody>\n")
                        out.append("</table></div>\n")
                        continue
                    }
                }
            }

            // numer inny niż 1 w środku akapitu to zwykły tekst („… w roku\n2024. Potem”)
            val item = if ((near || lead) && depth < DEPTH) item(line) else null
            if (item != null && (para.isEmpty() || item.text.isNotBlank() && item.number <= 1)) {
                begin()
                i = list(lines, i, item, depth, doc, out)
                continue
            }
            if (near && para.isEmpty() && depth < DEPTH && definition(line) == null && definitionAt(lines, i + 1) >= 0) {
                begin()
                i = definitions(lines, i, depth, doc, out)
                continue
            }
            para.add(line); i++
        }
        flush()
        return out.toString()
    }

    /** Lista od [from]: kolejne elementy z tym samym znakiem; zwraca numer pierwszej linii za listą. */
    private fun list(lines: List<String>, from: Int, first: Item, depth: Int, doc: Doc, out: StringBuilder): Int {
        val kind = if (first.number < 0) "ul" else "ol"
        out.append('<').append(kind)
        if (first.number >= 0 && first.number != 1) out.append(" start=\"").append(first.number).append('"')
        out.append(">\n")
        var i = from
        var it: Item = first
        while (true) {
            val t = take(lines, i + 1, it.text, it.indent + 2, it.content)
            i = t.next
            val s = it.text
            val task = s.length >= 3 && s[0] == '[' && s[2] == ']' && s[1] in " xX" && (s.length == 3 || isWs(s[3]))
            out.append("<li>")
            if (task) out.append("<input type=\"checkbox\" disabled").append(if (s[1] == ' ') "" else " checked").append("> ")
            out.append(blocks(if (task) listOf(s.substring(3).trimStart()) + t.lines.drop(1) else t.lines, depth + 1, true, doc)).append("</li>")
            var j = i
            while (j < lines.size && lines[j].isBlank()) j++
            val next = if (j < lines.size && !isRule(lines[j]) && indent(lines[j]) < first.indent + 4) item(lines[j]) else null
            if (next == null || next.mark != first.mark || next.number < 0 != first.number < 0) break
            out.append('\n')
            it = next; i = j
        }
        out.append("</").append(kind).append(">\n")
        return i
    }

    private fun definitions(lines: List<String>, from: Int, depth: Int, doc: Doc, out: StringBuilder): Int {
        out.append("<dl>\n")
        var i = from
        while (true) {
            out.append("<dt>").append(inline(lines[i].trim(), doc.images, doc)).append("</dt>\n")
            var at = definitionAt(lines, i + 1)
            while (at >= 0) {
                val d = definition(lines[at])!!
                val t = take(lines, at + 1, d.text, d.indent + 2, d.content)
                i = t.next
                out.append("<dd>").append(blocks(t.lines, depth + 1, true, doc)).append("</dd>\n")
                at = definitionAt(lines, i)
            }
            var next = i
            while (next < lines.size && lines[next].isBlank()) next++
            if (next >= lines.size || starts(lines[next]) || indent(lines[next]) > 3 || definitionAt(lines, next + 1) < 0) break
            i = next
        }
        out.append("</dl>\n")
        return i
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
            return Kept("<a class=\"image\" href=\"" + escape(src) + "\">" + label + "</a>", label)
        }
        return Kept(if (images && safePath(src)) "<img src=\"" + escape(src) + "\" alt=\"" + text + "\">" else text)
    }

    /**
     * Tekst w linii: najpierw to, czego dalej nie wolno ruszać (\x, `kod`, komentarze, <adres>, obrazy), potem
     * escapowanie, linki, gołe adresy, skróty, formatowanie. „\n” w wejściu to twarde łamanie.
     */
    internal fun inline(s: String, images: Boolean = false) = inline(s, images, null)

    /** Koniec `]` od [from] z uwzględnieniem par nawiasów, najwyżej [URL_MAX] znaków dalej; -1 = brak. */
    private fun closing(s: String, from: Int): Int {
        var open = 0
        for (k in from until minOf(s.length, from + URL_MAX)) if (s[k] == '[') open++ else if (s[k] == ']' && open-- == 0) return k
        return -1
    }

    /** Pierwszy `]` od [from], najwyżej [URL_MAX] znaków dalej; -1 = brak. */
    private fun bracket(s: String, from: Int): Int {
        for (k in from until minOf(s.length, from + URL_MAX)) if (s[k] == ']') return k
        return -1
    }

    private fun note(n: Int, first: Boolean) =
        Kept("<sup><a href=\"#fn-$n\"" + (if (first) " id=\"fnref-$n\"" else "") + ">$n</a></sup>", "")

    /** Przypis `[^id]` (tylko zdefiniowany) albo `^[treść]` od pozycji [i]: zapis i pozycja za nim. */
    private fun footnote(raw: String, i: Int, doc: Doc): Pair<Kept, Int>? {
        val end = if (raw[i] == '[') bracket(raw, i + 2) else closing(raw, i + 2)
        if (end <= i + 2 || end - i > URL_MAX) return null
        val name = raw.substring(i + 2, end)
        if (raw[i] == '^') { doc.used.add(listOf(name)); return note(doc.used.size, true) to end + 1 }
        val id = rawKey(name)
        val text = doc.notes[id] ?: return null
        val old = doc.numbers[id]
        if (old == null) { doc.used.add(text); doc.numbers[id] = doc.used.size }
        return note(old ?: doc.used.size, old == null) to end + 1
    }

    /** Odnośnik `[tekst][id]`, `[id][]` lub `[id]`, gdy tekst kończy się na [end]: adres i pozycja za nim. */
    private fun reference(s: String, end: Int, doc: Doc?, label: () -> String, keyOf: (String) -> String): Ref? {
        if (doc == null || doc.refs.isEmpty()) return null
        val close = if (end + 1 < s.length && s[end + 1] == '[') s.indexOf(']', end + 2).takeIf { it - end <= 202 } ?: -1 else -1
        val id = if (close > end + 2) s.substring(end + 2, close) else label()
        return doc.refs[keyOf(id)]?.let { Ref(it, if (close > 0) close + 1 else end + 1) }
    }

    private fun inline(s: String, images: Boolean, doc: Doc?): String {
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
            if (doc != null && i + 2 < raw.length && (c == '[' && raw[i + 1] == '^' && doc.notes.isNotEmpty() || c == '^' && raw[i + 1] == '[')) {
                val found = footnote(raw, i, doc)
                if (found != null) { pre.append(keep(found.first)); i = found.second; continue }
            }
            if (c == ':') {
                val end = raw.indexOf(':', i + 1).takeIf { it in i + 2..i + 32 }
                val sign = if (end == null) null else Emoji[raw.substring(i + 1, end)]
                if (sign != null) { pre.append(sign); i = end!! + 1; continue }
            }
            if (c == '!' && i + 1 < raw.length && raw[i + 1] == '[') {
                val end = bracket.from(i + 2)
                val ref = if (end < 0) null else target(raw, end + 1, arrayOf("\"", "'"))
                    ?: if (end - i > 202) null else reference(raw, end, doc, { raw.substring(i + 2, end) }, ::rawKey)
                if (ref != null) {
                    pre.append(keep(image(unslash(raw.substring(i + 2, end)), unslash(ref.url), images))); i = ref.end; continue
                }
            }
            pre.append(c); i++
        }

        var t = links(escape(pre.toString()), kept, doc, ::keep)
        val abbrs = doc?.abbrs
        if (abbrs != null) t = abbrs.replace(t) { m ->
            keep(Kept("<abbr tabindex=\"0\" title=\"" + escape(doc.abbr[m.value] ?: "") + "\">" + m.value + "</abbr>", m.value))
        }
        t = emphasis(t, "strong", "**", "__")
        t = emphasis(t, "em", "*")
        t = emphasis(t, "em", "_")
        t = emphasis(t, "del", "~~")
        t = emphasis(t, "ins", "++")
        t = emphasis(t, "mark", "==")
        t = script(script(t, '~', "sub"), '^', "sup")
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

    private fun links(t: String, kept: List<Kept>, doc: Doc?, keep: (Kept) -> String): String {
        val out = StringBuilder(t.length)
        val bracket = Next(t, "]")
        var from = 0      // początek tekstu poza linkami, jeszcze bez autolinków
        var i = 0
        while (i < t.length) {
            if (t[i] == '[') {
                val end = bracket.from(i + 1)
                val ref = if (end <= i + 1) null else target(t, end + 1, arrayOf("&quot;", "&#39;"))
                    ?: if (end - i > 500) null else reference(t, end, doc, { t.substring(i + 1, end) }) { key(TAG.replace(restore(it, kept, false), "")) }
                        ?.let { Ref(escape(it.url), it.end) }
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
     * Znaczniki parzyste jednym przebiegiem (regex z leniwym „.*?” jest tu kwadratowy). Treść nie zaczyna się ani nie kończy
     * spacją; poza `**` i `~~` znacznik nie może od zewnątrz stykać się z literą, cyfrą, „*” ani „_” (snake_case, C++).
     */
    private fun emphasis(t: String, tag: String, vararg marks: String): String {
        if (marks.none { it in t }) return t
        fun word(k: Int) = k >= 0 && k < t.length && (t[k] == '*' || t[k] == '_' || t[k].isLetterOrDigit())
        fun strict(m: String) = m != "**" && m != "~~"
        val d = marks[0].length
        val closers = marks.map { m ->
            val list = ArrayList<Int>()
            var k = t.indexOf(m, 1)
            while (k >= 0) {
                if (!t[k - 1].isWhitespace() && !(strict(m) && word(k + d))) list.add(k)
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
                if (!t.startsWith(m, i) || i + d >= t.length || t[i + d].isWhitespace() || strict(m) && word(i - 1)) continue
                val list = closers[n]
                var k = next[n]
                while (k < list.size && list[k] <= i + d) k++
                // `***x***`: zamyka ostatnia para z ciągu, żeby wewnętrzny znacznik został w środku
                while (k + 1 < list.size && list[k + 1] == list[k] + 1) k++
                next[n] = k
                end = if (k < list.size) list[k] else -1
            }
            if (end < 0) { out.append(t[i++]); continue }
            out.append('<').append(tag).append('>').append(t, i + d, end).append("</").append(tag).append('>')
            i = end + d
        }
        return out.toString()
    }

    /** `H~2~O`, `19^th^`: treść bez spacji i innych znaczników. */
    private fun script(t: String, mark: Char, tag: String): String {
        if (mark !in t) return t
        val out = StringBuilder(t.length)
        var i = 0
        while (i < t.length) {
            if (t[i] != mark) { out.append(t[i++]); continue }
            var k = i + 1
            while (k < t.length && t[k] != mark && t[k] != '<' && !t[k].isWhitespace()) k++
            if (k > i + 1 && k < t.length && t[k] == mark && t.getOrNull(k + 1) != mark && t.getOrNull(i - 1) != mark) {
                out.append('<').append(tag).append('>').append(t, i + 1, k).append("</").append(tag).append('>')
                i = k + 1
            } else { out.append(t, i, k); i = k }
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

    /**
     * Cała strona, bez skryptów (CSP). [colors]: tło, tekst, tekst drugorzędny, akcent, opcjonalnie tło i tekst bloków kodu
     * (motyw edytora). [highlight] – (język, kod) → gotowy HTML z [escape] albo null.
     */
    @JvmStatic
    @JvmOverloads
    fun page(markdown: String, colors: IntArray, images: Boolean = false, highlight: ((String, String) -> String?)? = null): String {
        val (bg, fg, dim, accent) = colors.map(::css)
        val pre = if (colors.size > 5) "background:${css(colors[4])};color:${css(colors[5])};border:1px solid $LINE" else "background:rgba(127,127,127,.12)"
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; " + (if (images) "img-src 'self'; " else "") + "style-src 'unsafe-inline'\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>" +
            "body{background:$bg;color:$fg;font:15px/1.6 sans-serif;margin:16px 24px 32px;overflow-wrap:anywhere}" +
            "body>:first-child,blockquote>:first-child,.box>b+*{margin-top:0}blockquote>:last-child,.box>:last-child{margin-bottom:0}" +
            "a{color:$accent}p,ul,ol,dl,pre,blockquote,.t,.box{margin:0 0 1em}" +
            "h1,h2,h3,h4,h5,h6{line-height:1.3;margin:1.5rem 0 .75rem}h1{font-size:1.6em}h2{font-size:1.35em}h1,h2{padding-bottom:.25em;border-bottom:1px solid $LINE}" +
            "h3{font-size:1.17em}h4{font-size:1em}h5{font-size:.9em}h6{font-size:.85em;color:$dim}" +
            "code{font-family:monospace;font-size:.9em;background:rgba(127,127,127,.18);padding:.1em .3em;border-radius:4px}" +
            "pre{$pre;padding:12px;border-radius:8px;overflow:auto;line-height:1.45}pre code{background:none;padding:0;overflow-wrap:normal}" +
            "blockquote{padding-left:12px;border-left:3px solid $dim;color:$dim}" +
            "hr{border:0;border-top:1px solid $dim;margin:1.5rem 0}ul,ol{padding-left:1.7em}li{margin:.25em 0}li>ul,li>ol,li>dl{margin:0}" +
            "li>p,li>pre,li>.t,li>blockquote{margin:.5em 0}li>input{margin:0 .3em 0 0}li:has(>input){list-style:none;margin-left:-1.4em}" +
            "img{max-width:100%}.image::before{content:'🖼 '}.t{overflow-x:auto}table{border-collapse:collapse;overflow-wrap:normal}" +
            "th,td{border:1px solid $LINE;padding:6px 10px;text-align:left;vertical-align:top}th{background:rgba(127,127,127,.15)}" +
            "dt{font-weight:bold}dd{margin:.25em 0 .75em 1.5em}dd>p,dd>pre{margin:.5em 0}" +
            "mark{background:$accent;color:$bg;padding:0 .2em;border-radius:3px}sub,sup{line-height:0}" +
            "abbr{text-decoration:underline dotted;outline:0}abbr:focus::after{content:' (' attr(title) ')';color:$dim}" +
            ".box{padding:10px 14px;border-left:4px solid var(--c);border-radius:8px;background:rgba(127,127,127,.12)}.box>b{display:block;color:var(--c);margin-bottom:.25em}" +
            ".plain{--c:$dim}.note{--c:#4493f8}.tip{--c:#3fb950}.important{--c:#ab7df8}.warning{--c:#d29922}.caution{--c:#f85149}" +
            ".notes{border-top:1px solid $LINE;padding-top:1em;margin-top:2rem;font-size:.9em}li:target{background:rgba(127,127,127,.18)}" +
            "</style></head><body>" + toHtml(markdown, images, highlight) + "</body></html>"
    }

    private const val LINE = "rgba(127,127,127,.4)"

    @JvmStatic
    fun css(color: Int): String = String.format("#%06x", color and 0xffffff)
}
