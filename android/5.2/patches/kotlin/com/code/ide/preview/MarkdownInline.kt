package com.code.ide.preview

/** Treść wiersza Markdown → HTML: wyróżnienia, odnośniki, obrazy, kod i przypisy; bloki – [Markdown]. */
internal object MarkdownInline {
    private val SAFE_URL = Regex("^(https?://[^\\s\"'<>\u0000]+|#[\\w-]+)$")
    private val WEB_URL = Regex("^https?://[^\\s\"'<>]+$")

    private val TAG = Regex("<[^>]*>")
    /** Najbliższe wystąpienie [c] od rosnącej pozycji; łącznie liniowo (bez ponownego przeszukiwania). */
    private class Next(private val s: String, private val c: String) {
        private var at = -2
        fun from(i: Int): Int {
            if (at == -2 || at in 0 until i) at = s.indexOf(c, i)
            return at
        }
    }

    /** Gotowy HTML odłożony na bok przed dalszym formatowaniem; [Markdown.plain] – wariant wewnątrz innego linku. */
    private class Kept(val html: String, val plain: String = html)

    private class Ref(val url: String, val end: Int)

    /** `(adres)` lub `(adres "tytuł")` od pozycji [at]; [quotes] – zapis cudzysłowów (surowy albo po escapowaniu). */
    private fun target(s: String, at: Int, quotes: Array<String>): Ref? {
        if (at >= s.length || s[at] != '(') return null
        var p = at + 1
        val max = minOf(s.length, p + Markdown.URL_MAX)
        while (p < max && s[p] != ')' && !s[p].isWhitespace()) p++
        if (p == at + 1 || p >= s.length) return null
        val url = s.substring(at + 1, p)
        if (s[p] == ')') return Ref(url, p + 1)
        fun spaces() { val end = minOf(s.length, p + Markdown.URL_MAX); while (p < end && s[p].isWhitespace()) p++ }   // limit: tysiące `[a](b` przed długą przerwą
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

    internal fun unslash(s: String) = buildString(s.length) {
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
        val text = Markdown.escape(alt)
        if (WEB_URL.matches(src)) {
            val label = text.ifEmpty { Markdown.escape(src) }
            return Kept("<a class=\"image\" href=\"" + Markdown.escape(src) + "\">" + label + "</a>", label)
        }
        return Kept(if (images && safePath(src)) "<img src=\"" + Markdown.escape(src) + "\" alt=\"" + text + "\">" else text)
    }

    /**
     * Tekst w linii: najpierw to, czego dalej nie wolno ruszać (\x, `kod`, komentarze, <adres>, obrazy), potem
     * escapowanie, linki, gołe adresy, skróty, formatowanie. „\n” w wejściu to twarde łamanie.
     */
    internal fun inline(s: String, images: Boolean = false) = inline(s, images, null)

    /** Koniec `]` od [from] z uwzględnieniem par nawiasów, najwyżej [Markdown.URL_MAX] znaków dalej; -1 = brak. */
    private fun closing(s: String, from: Int): Int {
        var open = 0
        for (k in from until minOf(s.length, from + Markdown.URL_MAX)) if (s[k] == '[') open++ else if (s[k] == ']' && open-- == 0) return k
        return -1
    }

    /** Pierwszy `]` od [from], najwyżej [Markdown.URL_MAX] znaków dalej; -1 = brak. */
    private fun bracket(s: String, from: Int): Int {
        for (k in from until minOf(s.length, from + Markdown.URL_MAX)) if (s[k] == ']') return k
        return -1
    }

    private fun note(n: Int, first: Boolean) =
        Kept("<sup><a href=\"#fn-$n\"" + (if (first) " id=\"fnref-$n\"" else "") + ">$n</a></sup>", "")

    /** Przypis `[^id]` (tylko zdefiniowany) albo `^[treść]` od pozycji [i]: zapis i pozycja za nim. */
    private fun footnote(raw: String, i: Int, doc: Markdown.Doc): Pair<Kept, Int>? {
        val end = if (raw[i] == '[') bracket(raw, i + 2) else closing(raw, i + 2)
        if (end <= i + 2 || end - i > Markdown.URL_MAX) return null
        val name = raw.substring(i + 2, end)
        if (raw[i] == '^') { doc.used.add(listOf(name)); return note(doc.used.size, true) to end + 1 }
        val id = Markdown.rawKey(name)
        val text = doc.notes[id] ?: return null
        val old = doc.numbers[id]
        if (old == null) { doc.used.add(text); doc.numbers[id] = doc.used.size }
        return note(old ?: doc.used.size, old == null) to end + 1
    }

    /** Odnośnik `[tekst][id]`, `[id][]` lub `[id]`, gdy tekst kończy się na [end]: adres i pozycja za nim. */
    private fun reference(s: String, end: Int, doc: Markdown.Doc?, label: () -> String, keyOf: (String) -> String): Ref? {
        if (doc == null || doc.refs.isEmpty()) return null
        val close = if (end + 1 < s.length && s[end + 1] == '[') s.indexOf(']', end + 2).takeIf { it - end <= 202 } ?: -1 else -1
        val id = if (close > end + 2) s.substring(end + 2, close) else label()
        return doc.refs[keyOf(id)]?.let { Ref(it, if (close > 0) close + 1 else end + 1) }
    }

    internal fun inline(s: String, images: Boolean, doc: Markdown.Doc?): String {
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
                pre.append(keep(Kept(Markdown.escape(raw[i + 1].toString())))); i += 2; continue
            }
            if (c == '`') {
                val end = raw.indexOf('`', i + 1)
                if (end > i + 1) {
                    pre.append(keep(Kept("<code>" + Markdown.escape(raw.substring(i + 1, end).replace('\n', ' ')) + "</code>"))); i = end + 1; continue
                }
            }
            if (c == '<') {
                if (raw.startsWith("<!--", i)) {
                    val end = comment.from(i + 4)
                    if (end >= 0) { i = end + 3; continue }
                } else if (raw.startsWith("<http://", i) || raw.startsWith("<https://", i)) {
                    var p = i + 1
                    val max = minOf(raw.length, p + Markdown.URL_MAX)
                    while (p < max && raw[p] != '>' && raw[p] != '<' && !raw[p].isWhitespace()) p++
                    val url = raw.substring(i + 1, p)
                    if (p < raw.length && raw[p] == '>' && WEB_URL.matches(url)) {
                        val e = Markdown.escape(url)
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
                    ?: if (end - i > 202) null else reference(raw, end, doc, { raw.substring(i + 2, end) }, Markdown::rawKey)
                if (ref != null) {
                    pre.append(keep(image(unslash(raw.substring(i + 2, end)), unslash(ref.url), images))); i = ref.end; continue
                }
            }
            pre.append(c); i++
        }

        var t = links(Markdown.escape(pre.toString()), kept, doc, ::keep)
        val abbrs = doc?.abbrs
        if (abbrs != null) t = abbrs.replace(t) { m ->
            keep(Kept("<abbr tabindex=\"0\" title=\"" + Markdown.escape(doc.abbr[m.value] ?: "") + "\">" + m.value + "</abbr>", m.value))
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

    private fun links(t: String, kept: List<Kept>, doc: Markdown.Doc?, keep: (Kept) -> String): String {
        val out = StringBuilder(t.length)
        val bracket = Next(t, "]")
        var from = 0      // początek tekstu poza linkami, jeszcze bez autolinków
        var i = 0
        while (i < t.length) {
            if (t[i] == '[') {
                val end = bracket.from(i + 1)
                val ref = if (end <= i + 1) null else target(t, end + 1, arrayOf("&quot;", "&#39;"))
                    ?: if (end - i > 500) null else reference(t, end, doc, { t.substring(i + 1, end) }) { Markdown.key(TAG.replace(restore(it, kept, false), "")) }
                        ?.let { Ref(Markdown.escape(it.url), it.end) }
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
}
