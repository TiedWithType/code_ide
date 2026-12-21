package com.code.ide.update

/**
 * REL1: mały konwerter Markdown → HTML dla opisu wydania (podzbiór GitHub: nagłówki z kotwicami, akapity, listy, cytaty,
 * linie poziome, bloki ``` i `kod`, **pogrubienie**, *kursywa*, [linki](https://…) i (#kotwica)). Cały tekst jest
 * escapowany; HTML z opisu nie przechodzi. Linki tylko https:, http: i #kotwica – inne zostają zwykłym tekstem.
 */
object Markdown {
    private val HEADING = Regex("^(#{1,6})\\s+(.*?)\\s*#*\\s*$")
    private val RULE = Regex("^\\s{0,3}([-*_])(\\s*\\1){2,}\\s*$")
    private val BULLET = Regex("^\\s{0,3}[-*+]\\s+(.*)$")
    private val NUMBER = Regex("^\\s{0,3}\\d{1,9}[.)]\\s+(.*)$")
    private val QUOTE = Regex("^\\s{0,3}>\\s?(.*)$")
    private val FENCE = Regex("^\\s{0,3}(```|~~~)")
    private val CODE = Regex("`([^`\\n]+)`")
    private val LINK = Regex("\\[([^\\]\\n]+)\\]\\(([^)\\s]+)\\)")
    private val SAFE_URL = Regex("^(https?://[^\\s\"'<>]+|#[\\w-]+)$")
    private val BOLD = Regex("\\*\\*(\\S(?:.*?\\S)?)\\*\\*|__(\\S(?:.*?\\S)?)__")
    private val ITALIC = Regex("(?<![*\\w])\\*(\\S(?:.*?\\S)?)\\*(?![*\\w])")

    @JvmStatic
    fun toHtml(markdown: String): String {
        val lines = markdown.replace("\r", "").replace("\u0000", "").split('\n')
        val out = StringBuilder()
        val para = ArrayList<String>()
        var list: String? = null
        var quote = false
        fun flush() {
            if (para.isNotEmpty()) out.append("<p>").append(inline(para.joinToString(" ") { it.trim() })).append("</p>\n")
            para.clear()
        }
        fun close() {
            list?.let { out.append("</li></").append(it).append(">\n") }
            list = null
            if (quote) out.append("</blockquote>\n")
            quote = false
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i++]
            if (FENCE.containsMatchIn(line)) {
                flush(); close()
                val mark = FENCE.find(line)!!.groupValues[1]
                val code = StringBuilder()
                while (i < lines.size && !lines[i].trimStart().startsWith(mark)) code.append(lines[i++]).append('\n')
                i++
                out.append("<pre><code>").append(escape(code.toString().trimEnd('\n'))).append("</code></pre>\n")
                continue
            }
            if (line.isBlank()) { flush(); close(); continue }
            val heading = HEADING.find(line)
            if (heading != null) {
                flush(); close()
                val n = heading.groupValues[1].length
                val text = heading.groupValues[2]
                out.append("<h").append(n).append(" id=\"").append(slug(text)).append("\">").append(inline(text))
                    .append("</h").append(n).append(">\n")
                continue
            }
            if (RULE.matches(line)) { flush(); close(); out.append("<hr>\n"); continue }
            val bullet = BULLET.find(line)
            val number = if (bullet == null) NUMBER.find(line) else null
            if (bullet != null || number != null) {
                flush()
                if (quote) close()
                val kind = if (bullet != null) "ul" else "ol"
                if (list != kind) { close(); out.append('<').append(kind).append(">\n<li>"); list = kind } else out.append("</li>\n<li>")
                out.append(inline((bullet ?: number)!!.groupValues[1]))
                continue
            }
            val q = QUOTE.find(line)
            if (q != null) {
                flush()
                if (list != null) close()
                if (!quote) { out.append("<blockquote>"); quote = true } else out.append(' ')
                out.append(inline(q.groupValues[1]))
                continue
            }
            if (list != null && line.startsWith(" ")) { out.append(' ').append(inline(line.trim())); continue }
            if (list != null || quote) close()
            para.add(line)
        }
        flush(); close()
        return out.toString()
    }

    /** Tekst w linii: najpierw `kod` (bez dalszego formatowania), potem escapowanie, linki, pogrubienie, kursywa. */
    internal fun inline(s: String): String {
        val codes = ArrayList<String>()
        var t = CODE.replace(s) { codes.add(it.groupValues[1]); "\u0000" + (codes.size - 1) + "\u0000" }
        t = escape(t)
        t = LINK.replace(t) { m ->
            val url = m.groupValues[2]
            if (SAFE_URL.matches(url)) "<a href=\"" + url + "\">" + m.groupValues[1] + "</a>" else m.groupValues[1]
        }
        t = BOLD.replace(t) { "<strong>" + it.groupValues[1].ifEmpty { it.groupValues[2] } + "</strong>" }
        t = ITALIC.replace(t) { "<em>" + it.groupValues[1] + "</em>" }
        return Regex("\u0000(\\d+)\u0000").replace(t) { "<code>" + escape(codes[it.groupValues[1].toInt()]) + "</code>" }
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
    fun page(markdown: String, colors: IntArray): String {
        fun css(c: Int) = String.format("#%06x", c and 0xffffff)
        val (bg, fg, dim, accent) = colors.toList()
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline'\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>" +
            "body{background:${css(bg)};color:${css(fg)};font:15px/1.5 sans-serif;margin:8px 24px 16px;overflow-wrap:anywhere}" +
            "a{color:${css(accent)}}h1{font-size:1.3em}h2{font-size:1.15em}h3,h4,h5,h6{font-size:1em}h1,h2,h3{margin:.9em 0 .4em}" +
            "code{font-family:monospace;font-size:.92em;background:rgba(127,127,127,.18);padding:0 .25em;border-radius:4px}" +
            "pre{background:rgba(127,127,127,.12);padding:8px;border-radius:8px;overflow:auto}pre code{background:none;padding:0}" +
            "blockquote{margin:0;padding-left:12px;border-left:3px solid ${css(dim)};color:${css(dim)}}" +
            "hr{border:0;border-top:1px solid ${css(dim)}}ul,ol{padding-left:1.4em}li{margin:.2em 0}" +
            "</style></head><body>" + toHtml(markdown) + "</body></html>"
    }
}
