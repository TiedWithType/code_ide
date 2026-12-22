// Podgląd Markdown/SVG (ContentPreview). Uruchamianie: run_host_tests.sh (wołane z HostTests.main).
package com.code.ide.compat

fun markdownPreview() {
    try { markdownBlocks(); markdownImages(); markdownRobust() }
    catch (e: Throwable) { check("MD: wyjątek", false) { e.stackTraceToString().take(2000) } }
}

private val MD = com.code.ide.update.Markdown
private fun h(md: String, images: Boolean = false) = MD.toHtml(md, images)
private fun a(u: String, t: String = u) = "<a href=\"$u\">$t</a>"
private const val BOX = "<input type=\"checkbox\" disabled>"
private const val TICK = "<input type=\"checkbox\" disabled checked>"

private fun markdownBlocks() {
    eq("MD: tabela z wyrównaniem", h("| a | b | c | d |\n|---|:--|:--:|--:|\n| 1 | 2 | 3 | 4 |"),
        "<div class=\"t\"><table>\n<thead>\n<tr><th>a</th><th style=\"text-align:left\">b</th><th style=\"text-align:center\">c</th>" +
            "<th style=\"text-align:right\">d</th></tr>\n</thead>\n<tbody>\n<tr><td>1</td><td style=\"text-align:left\">2</td>" +
            "<td style=\"text-align:center\">3</td><td style=\"text-align:right\">4</td></tr>\n</tbody>\n</table></div>\n")
    eq("MD: tabela – \\|, kod, braki i nadmiar", h("a|b\n-|-\nx\\|y|`p|q`\nz|\n1|2|3\n\npo"),
        "<div class=\"t\"><table>\n<thead>\n<tr><th>a</th><th>b</th></tr>\n</thead>\n<tbody>\n<tr><td>x|y</td><td><code>p|q</code></td></tr>\n" +
            "<tr><td>z</td><td></td></tr>\n<tr><td>1</td><td>2</td></tr>\n</tbody>\n</table></div>\n<p>po</p>\n")
    eq("MD: sam nagłówek tabeli", h("|a|\n|-|"), "<div class=\"t\"><table>\n<thead>\n<tr><th>a</th></tr>\n</thead>\n</table></div>\n")
    check("MD: zła liczba kolumn to nie tabela", "<table" !in h("a|b\n|-|"))

    eq("MD: zadania", h("- [ ] a\n- [x] **b**\n- [y] c"), "<ul>\n<li>$BOX a</li>\n<li>$TICK <strong>b</strong></li>\n<li>[y] c</li></ul>\n")
    eq("MD: zagnieżdżone", h("- a\n  1. b\n  2. c\n     - d\n- e"),
        "<ul>\n<li>a\n<ol>\n<li>b</li>\n<li>c\n<ul>\n<li>d</li></ul>\n</li></ol>\n</li>\n<li>e</li></ul>\n")
    eq("MD: tabulator", h("* a\n\t* b"), "<ul>\n<li>a\n<ul>\n<li>b</li></ul>\n</li></ul>\n")
    eq("MD: blok w liście", h("- a\n\n  ```\n  x\n\n    y\n  ```\n- b"), "<ul>\n<li>a\n<pre><code>x\n\n  y</code></pre>\n</li>\n<li>b</li></ul>\n")
    eq("MD: akapit w elemencie", h("- a\n\n  dalej\n  i dalej\n\nkoniec"), "<ul>\n<li>a\n<p>dalej i dalej</p>\n</li></ul>\n<p>koniec</p>\n")
    eq("MD: cytat zagnieżdżony", h("> a\n>> b\n> c"), "<blockquote>a<blockquote>b</blockquote>\nc</blockquote>\n")

    eq("MD: cytat po głębszym", h(">> a\n> b\n> c"), "<blockquote><blockquote>a</blockquote>\nb c</blockquote>\n")
    eq("MD: jak dawniej", h("- a\n\n- b\n  c\nd\n\n  1. e\n```\n  x\n```"),
        "<ul>\n<li>a</li>\n<li>b c</li></ul>\n<p>d</p>\n<ol>\n<li>e</li></ol>\n<pre><code>  x</code></pre>\n")
    eq("MD: pusta linia między elementami", h("1. a\n\n2. b\n   - c\n\n3. d\n\n- e\n\n* * *"),
        "<ol>\n<li>a</li>\n<li>b\n<ul>\n<li>c</li></ul>\n</li>\n<li>d</li></ol>\n<ul>\n<li>e</li></ul>\n<hr>\n")
    eq("MD: komentarz z dalszym ciągiem", h("<!-- a\n--> <!-- b --> c\nd"), "<p>c d</p>\n")
    eq("MD: przekreślenie", h("~~a b~~ ~c~"), "<p><del>a b</del> ~c~</p>\n")
    eq("MD: setext", h("Ty\ntuł\n===\nDwa\n---\n\n---"), "<h1 id=\"ty-tuł\">Ty tuł</h1>\n<h2 id=\"dwa\">Dwa</h2>\n<hr>\n")
    eq("MD: kod z wcięciem", h("a\n\n    x <\n\n      y\n\nb\n    c"), "<pre><code>x &lt;\n\n  y</code></pre>\n".let { "<p>a</p>\n$it<p>b c</p>\n" })
    eq("MD: łamanie linii", h("a  \nb\\\nc\nd  "), "<p>a<br>\nb<br>\nc d</p>\n")
    eq("MD: łamanie w cytacie i liście", h("> a  \n> b\n\n- c\\\n  d"), "<blockquote>a<br>\nb</blockquote>\n<ul>\n<li>c<br>\nd</li></ul>\n")
    eq("MD: <autolink>", MD.inline("<https://a.pl/x_y_?q=1&r=2>"), a("https://a.pl/x_y_?q=1&amp;r=2"))
    eq("MD: goły adres", MD.inline("(zob. https://a.pl/w_(x)), **http://b.pl/__c__/d**."),
        "(zob. ${a("https://a.pl/w_(x)")}), <strong>${a("http://b.pl/__c__/d")}</strong>.")
    eq("MD: adres w linku i kodzie bez autolinku", MD.inline("[https://a.pl](https://b.pl) `https://c.pl`"),
        "${a("https://b.pl", "https://a.pl")} <code>https://c.pl</code>")
    eq("MD: escapowanie", MD.inline("\\*a\\* \\[b](#c) \\`d\\` \\<e \\q `\\*`"), "*a* [b](#c) `d` &lt;e \\q <code>\\*</code>")
    eq("MD: link z tytułem", MD.inline("[a](https://b.pl \"Ty tuł\") [c](#d 'e')"), "${a("https://b.pl", "a")} ${a("#d", "c")}")
    eq("MD: front matter", h("---\ntitle: <x>\n---\n# A"), "<pre><code>title: &lt;x&gt;</code></pre>\n<h1 id=\"a\">A</h1>\n")
    eq("MD: komentarze", h("<!-- a\n\nb -->\nx <!-- y --> z\n\n<!-- c --> d\n\n`<!-- e -->`"),
        "<p>x  z</p>\n<p>d</p>\n<p><code>&lt;!-- e --&gt;</code></p>\n")
    eq("MD: niezamknięty komentarz", h("<!-- a"), "<p>&lt;!-- a</p>\n")
    eq("MD: HTML w tabeli i zadaniu", h("- [ ] <b>"), "<ul>\n<li>$BOX &lt;b&gt;</li></ul>\n")
}

private fun markdownImages() {
    fun img(md: String) = h(md, images = true).removePrefix("<p>").removeSuffix("</p>\n")
    eq("MD: obraz", img("![A & \"b\"](docs/a&b.png \"T\")"), "<img src=\"docs/a&amp;b.png\" alt=\"A &amp; &quot;b&quot;\">")
    eq("MD: obraz wyłączony", h("![x](a.png)"), "<p>x</p>\n")
    eq("MD: obraz z sieci to link", img("![x](https://a.pl/i.png) ![](http://b.pl/j)"), "${a("https://a.pl/i.png", "x")} ${a("http://b.pl/j")}")
    eq("MD: odznaka w linku", img("[![x](https://a.pl/i.svg)](https://b.pl)"), a("https://b.pl", "x"))
    eq("MD: obraz w linku", img("[![x](i.png)](#c)"), a("#c", "<img src=\"i.png\" alt=\"x\">"))
    for (bad in listOf("/etc/a", "//a.pl/i", "../a", "a/../../b", "a/..", "%2e%2e/a", "a/%2E./b", "%252e%252e/a", "%2fetc", "a\\b", "file:a",
        "data:image/png;base64,AA", "javascript:x", "a%00b", "a\u0001b", "%5c..%5ca", "content://x/y"))
        eq("MD: zła ścieżka $bad", img("![alt]($bad)"), "alt")
    val inj = img("![x](a.png\" onerror=\"alert(1))")
    check("MD: wstrzyknięcie src", "<img" !in inj && "onerror=\"" !in inj) { inj }
    eq("MD: cudzysłów w src", img("![x](a\"b)"), "<img src=\"a&quot;b\" alt=\"x\">")
    for (bad in listOf("[x](javascript:alert(1))", "[x](data:text/html,<script>)", "<javascript:alert(1)>", "[x](JaVaScRiPt:a \"t\")",
        "![x](javascript:alert(1))", "[![x](a.png)](data:x)", "[x](`https://a`)", "<https://a.pl/\"onclick=\"x>")) {
        val r = img(bad)
        check("MD: wstrzyknięcie $bad", "href=\"javascript" !in r.lowercase() && "href=\"data" !in r && "<script" !in r && "onclick=\"" !in r && "href=\"<" !in r) { r }
    }
    val colors = intArrayOf(0, 0xffffff, 0x888888, 0x00ff00)
    val on = MD.page("![x](a.png)", colors, images = true); val off = MD.page("![x](a.png)", colors)
    check("MD: CSP z obrazami", "content=\"default-src 'none'; img-src 'self'; style-src 'unsafe-inline'\"" in on && "<img src=\"a.png\"" in on && "max-width:100%" in on)
    check("MD: CSP bez obrazów", "content=\"default-src 'none'; style-src 'unsafe-inline'\"" in off && "<img" !in off && "script-src" !in on)
}

private fun timed(name: String, md: String, limit: Long = 2000) {
    val t = System.nanoTime()
    try { h(md, images = true) } catch (e: Throwable) { check("MD odporność $name", false) { e.toString().take(200) }; return }
    val ms = (System.nanoTime() - t) / 1_000_000
    check("MD czas $name", ms < limit) { "$ms ms" }
}

private fun markdownRobust() {
    val n = 100_000
    fun rep(s: String) = s.repeat(n / s.length)
    for (s in listOf("*", "_", "[", "`", "|", "~", "]", "(", "<", "!", "\\", "#", "-", ">", " ", "**a ", "__a ", "~~a ", "*a ", "* ", "- ",
        "[a](", "![a](", "[a](b \"", "<https://a", "https://a.pl)", "<!--", "<!---->", "a|`", "- [ ] ")) {
        timed("linia „$s”", rep(s)); timed("w akapicie „$s”", "x " + rep(s) + " y")
    }
    timed("odnośniki przed długą przerwą", "[a](b".repeat(1) + "[".repeat(n) + "](x" + " ".repeat(n * 5) + "y")
    timed("nagłówek ze spacjami", "# " + rep(" #") + "x")
    timed("wiele <!--", "<!--\n".repeat(20_000))
    timed("puste linie w liście", "- a\n" + "\n".repeat(n) + "  b")
    timed("szeroka tabela", rep("|a") + "\n" + rep("|-") + "\n" + "|x|\n".repeat(20_000))
    timed("długa tabela", "|a|b|\n|-|-|\n" + "|x|\n".repeat(20_000))
    timed("1 MB tekstu", "Zwykły tekst akapitu, trochę słów i liczb 123.\n".repeat(22_000))
    timed("1 MB akapitów", "Zwykły tekst akapitu, trochę słów i liczb 123.\n\n".repeat(22_000))
    timed("cytat 5000", ">".repeat(5000) + " a", 2000)
    timed("cytaty rosnące", (1..5000).joinToString("\n") { ">".repeat(it) + "a" }, 5000)
    timed("lista rosnąca", (0 until 5000).joinToString("\n") { "  ".repeat(it) + "- a" }, 5000)
    fun depth(html: String, tag: String) = Regex("</?$tag>").findAll(html).runningFold(0) { d, m -> if (m.value[1] == '/') d - 1 else d + 1 }.max()
    eq("MD: limit cytatu", depth(h(">".repeat(5000) + " a"), "blockquote"), 20)
    eq("MD: limit listy", depth(h((0 until 100).joinToString("\n") { "  ".repeat(it) + "- a" }), "ul"), 20)
}
