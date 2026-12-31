package com.code.ide.preview

import com.code.ide.preview.Markdown.css
import com.code.ide.preview.Markdown.escape

/**
 * PREVIEW2: JSON (także JSONC i JSON5) jako drzewo z `<details>`, bez skryptów. Liczby i powtórzone klucze zostają jak w pliku.
 * Czyta cały dokument pętlą (bez rekurencji), ale zapamiętuje najwyżej [NODES] wartości do głębokości [DEPTH].
 */
object JsonTree {
    /** Kolory: tło, tekst, tekst drugorzędny, klucz, napis, liczba, stała (true/false/null). */
    class Colors(val back: Int, val text: Int, val dim: Int, val key: Int, val string: Int, val number: Int, val constant: Int)

    private const val NODES = 20_000
    private const val DEPTH = 100
    private const val TEXT = 2000
    private const val OPEN = 50
    private val NUMBER = Regex("[-+]?(?:0[xX][0-9a-fA-F]+|(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][-+]?[0-9]+)?|Infinity|NaN)")

    /** Wartość; [type] = `{`, `[`, `s` (napis), `n` (liczba), `c` (stała); [total] – liczba elementów razem z niezapamiętanymi. */
    private class Node(val key: String?, val type: Char, val text: String) {
        val items = ArrayList<Node>()
        var total = 0
    }

    private class Bad(val at: Int) : Exception()

    private class Parser(private val s: String) {
        private var i = 0
        private var stored = 0
        var root: Node? = null
            private set

        /** Otwarte kontenery; [Frame.node] = null, gdy kontener nie mieści się w limicie. */
        private class Frame(val node: Node?, val close: Char) { var value = false }

        fun parse() {
            val open = ArrayList<Frame>()
            var done = false
            if (s.startsWith("\uFEFF")) i++
            while (true) {
                space()
                val f = open.lastOrNull()
                if (f == null && done) { if (i < s.length) throw Bad(i) else return }
                if (i >= s.length) throw Bad(i)
                var key: String? = null
                if (f != null) {
                    if (s[i] == f.close) { i++; open.removeAt(open.lastIndex); continue }   // także po przecinku na końcu
                    if (f.value) { if (s[i] != ',') throw Bad(i); i++; f.value = false; continue }
                    if (f.close == '}') {
                        key = if (s[i] == '"' || s[i] == '\'') string() else word().ifEmpty { throw Bad(i) }
                        space()
                        if (i >= s.length || s[i] != ':') throw Bad(i)
                        i++; space()
                        if (i >= s.length) throw Bad(i)
                    }
                }
                val c = s[i]
                val node = when (c) {
                    '{', '[' -> { i++; Node(key, c, "") }
                    '"', '\'' -> Node(key, 's', string())
                    else -> {
                        val at = i
                        val w = word()
                        Node(key, if (w == "true" || w == "false" || w == "null") 'c' else if (NUMBER.matches(w)) 'n' else throw Bad(at), w)
                    }
                }
                val parent = f?.node
                val keep = f == null || parent != null && open.size <= DEPTH && stored < NODES
                if (f == null) { root = node; done = true } else { f.value = true; if (parent != null) parent.total++ }
                if (keep) { stored++; parent?.items?.add(node) }
                if (c == '{' || c == '[') open.add(Frame(if (keep) node else null, if (c == '{') '}' else ']'))
            }
        }

        private fun space() {
            while (i < s.length) {
                if (s[i].isWhitespace() || s[i] == '\uFEFF') i++
                else if (s.startsWith("//", i)) { while (i < s.length && s[i] != '\n') i++ }
                else if (s.startsWith("/*", i)) i = s.indexOf("*/", i + 2).let { if (it < 0) throw Bad(i) else it + 2 }
                else return
            }
        }

        private fun word(): String {
            val from = i
            while (i < s.length && (s[i].isLetterOrDigit() || s[i] in "+-._$")) i++
            return s.substring(from, i)
        }

        /** Napis z rozwiniętymi sekwencjami; do pokazania zostaje [TEXT] znaków. */
        private fun string(): String {
            val quote = s[i]
            val from = i++
            val out = StringBuilder()
            while (i < s.length) {
                var c = s[i]
                if (c == quote) { i++; return if (out.length > TEXT) out.substring(0, TEXT) + "…" else out.toString() }
                if (c == '\n') throw Bad(i)
                if (c == '\\') {
                    c = s.getOrNull(++i) ?: break
                    when (c) {
                        'n' -> c = '\n'; 't' -> c = '\t'; 'r' -> c = '\r'; 'b' -> c = '\b'; 'f' -> c = '\u000C'
                        'u' -> {
                            val hex = if (i + 5 <= s.length) s.substring(i + 1, i + 5) else ""
                            if (hex.length != 4 || !hex.all { Character.digit(it, 16) >= 0 }) throw Bad(i)
                            c = hex.toInt(16).toChar(); i += 4
                        }
                    }
                }
                if (out.length <= TEXT) out.append(c)
                i++
            }
            throw Bad(from)
        }
    }

    fun page(source: String, colors: Colors, texts: PreviewTexts): String {
        val parser = Parser(source)
        val body = StringBuilder()
        if (source.isBlank()) body.append("<p class=\"note\">").append(escape(texts.empty)).append("</p>")
        else try { parser.parse() } catch (e: Bad) {
            val line = source.substring(0, e.at).count { it == '\n' } + 1
            val column = e.at - (source.lastIndexOf('\n', e.at - 1) + 1) + 1
            body.append("<p class=\"error\">").append(escape(texts.error(line, column))).append("</p>")
        }
        parser.root?.let { write(it, null, 0, texts, body) }
        val c = colors
        return PreviewTexts.page("body{background:${css(c.back)};color:${css(c.text)};font:14px/1.6 monospace;margin:12px 16px 32px;overflow-wrap:anywhere}" +
            ".c{margin-left:.45em;padding-left:1em;border-left:1px solid rgba(127,127,127,.35)}.c>*{min-width:14em}.v{white-space:pre-wrap;padding-left:1em;text-indent:-1em}" +
            "summary{padding:.1em 0}i,.x,.note{color:${css(c.dim)};font-style:normal}b{color:${css(c.key)};font-weight:normal}" +
            ".s{color:${css(c.string)}}.n{color:${css(c.number)}}.k{color:${css(c.constant)}}" +
            ".error{font-family:sans-serif;border-left:4px solid #f85149;border-radius:8px;background:rgba(248,81,73,.15);padding:10px 14px;margin:0 0 12px}", body)
    }

    private fun write(n: Node, index: Int?, depth: Int, texts: PreviewTexts, out: StringBuilder) {
        val name = if (n.key != null) "<b>" + escape(n.key) + "</b>: " else if (index != null) "<span class=\"x\">$index</span>: " else ""
        if (n.type != '{' && n.type != '[') {
            out.append("<div class=\"v\">").append(name)
            when (n.type) {
                's' -> out.append("<span class=\"s\">\"").append(escape(n.text)).append("\"</span>")
                'n' -> out.append("<span class=\"n\">").append(n.text).append("</span>")
                else -> out.append("<span class=\"k\">").append(n.text).append("</span>")
            }
            out.append("</div>\n")
            return
        }
        val size = if (n.type == '{') "{${n.total}}" else "[${n.total}]"
        if (n.items.isEmpty()) { out.append("<div class=\"v\">").append(name).append("<i>").append(size).append("</i></div>\n"); return }
        out.append(if (depth == 0 || depth == 1 && n.items.size <= OPEN) "<details open>" else "<details>")
            .append("<summary>").append(name).append("<i>").append(size).append("</i></summary><div class=\"c\">\n")
        for ((k, item) in n.items.withIndex()) write(item, k, depth + 1, texts, out)
        if (n.items.size < n.total) out.append("<div class=\"note\">").append(escape(texts.part(n.items.size, n.total))).append("</div>\n")
        out.append("</div></details>\n")
    }
}
