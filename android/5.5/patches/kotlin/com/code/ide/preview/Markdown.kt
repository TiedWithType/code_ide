package com.code.ide.preview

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
    // limity: głębokość zagnieżdżeń, kolumny tabeli i długość adresu/tytułu – bez nich wynik lub czas rośnie kwadratowo
    private const val DEPTH = 20
    private const val COLUMNS = 64
    internal const val URL_MAX = 2000

    /** Element listy: [indent] i [content] w kolumnach (tabulator do wielokrotności 4), [mark] – znak listy albo „.”/„)” po numerze. */
    private class Item(val indent: Int, val content: Int, val mark: Char, val number: Int, val text: String)

    /** Dane całego dokumentu zebrane przed konwersją (odnośniki, przypisy, skróty) i przypisy użyte w tekście. */
    internal class Doc(val images: Boolean, val highlight: ((String, String) -> String?)?) {
        val refs = HashMap<String, String>()
        val notes = HashMap<String, List<String>>()
        val abbr = HashMap<String, String>()
        val used = ArrayList<List<String>>()
        val numbers = HashMap<String, Int>()
        private val anchors = HashMap<String, Int>()

        /** Powtórzony nagłówek dostaje numer jak na GitHubie: `opis`, `opis-1`, `opis-2`. */
        fun anchor(slug: String): String {
            var id = slug
            while (id in anchors) { val n = anchors.getValue(slug) + 1; anchors[slug] = n; id = "$slug-$n" }
            anchors[id] = 0
            return id
        }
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
            out.append('>').append(MarkdownInline.inline(values.getOrElse(k) { "" }, doc.images, doc)).append("</").append(tag).append('>')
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
    private const val ABBRS = 200
    private const val INDENT = 200

    /** Klucz odnośnika z tekstu już escapowanego. */
    internal fun key(escaped: String) = escaped.trim().replace(WHITE, " ").lowercase()
    internal fun rawKey(s: String) = key(escape(MarkdownInline.unslash(s).replace("`", "")))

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
                    if (ref != null) { doc.refs.putIfAbsent(rawKey(ref.groupValues[1]), MarkdownInline.unslash(ref.groupValues[2])); i++; continue }
                }
            }
            free = false
            out.add(line); i++
        }
        doc.abbr.remove("")
        return out
    }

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
        fun text(s: String) = MarkdownInline.inline(s, doc.images, doc)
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
            out.append("<h").append(n).append(" id=\"").append(doc.anchor(slug(s))).append("\">").append(text(s)).append("</h").append(n).append(">\n")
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
            out.append("<dt>").append(MarkdownInline.inline(lines[i].trim(), doc.images, doc)).append("</dt>\n")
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

    /** Dłuższy nagłówek bez zdejmowania linków i kursywy: czas wzorców rośnie z kwadratem długości. */
    private const val ANCHOR_MAX = 300
    private val ANCHOR_LINK = Regex("!?\\[([^\\]]*)](?:\\([^)]*\\)|\\[[^\\]]*])")
    private val ANCHOR_ITALIC = Regex("`[^`]*`|(?<![\\p{L}\\p{N}_])(_{1,2})(?=\\S)(.+?)(?<=\\S)\\1(?![\\p{L}\\p{N}_])")

    /** Kotwica nagłówka jak na GitHubie: małe litery, sam tekst linku, bez znaków przestankowych (poza „_” i „-”), spacje → „-”. */
    fun slug(text: String): String = (if (text.length > ANCHOR_MAX) text else text.replace(ANCHOR_LINK, "$1").replace(ANCHOR_ITALIC) { m -> m.groupValues[2].ifEmpty { m.value } })
        .lowercase(java.util.Locale.ROOT).trim().replace(Regex("[^\\p{L}\\p{M}\\p{N}_ -]"), "").replace(' ', '-')

    fun escape(s: String): String = buildString(s.length + 16) {
        for (c in s) when (c) {
            '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;"); '\'' -> append("&#39;")
            else -> append(c)
        }
    }

    /** Tekst do jednej–kilku linii podglądu: bez znaczników Markdown. */
    fun plain(markdown: String): String = markdown.lines().asSequence()
        .map { it.replace(HEADING, "$2").replace(BULLET, "• $1").replace(QUOTE, "$1") }
        .filter { it.isNotBlank() && !RULE.matches(it) && !FENCE.containsMatchIn(it) }
        .map { LINK.replace(it, "$1").replace("**", "").replace("`", "") }
        .joinToString("\n")

    /**
     * Cała strona, bez skryptów (CSP). [colors]: tło, tekst, tekst drugorzędny, akcent, opcjonalnie tło i tekst bloków kodu
     * (motyw edytora). [highlight] – (język, kod) → gotowy HTML z [escape] albo null.
     */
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

    fun css(color: Int): String = String.format(java.util.Locale.ROOT, "#%06x", color and 0xffffff)
}
