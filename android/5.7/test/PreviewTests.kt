// Przycisk „Podgląd”: rodzaj dokumentu, obrazy z folderu, strona SVG; usuwanie grupy z wpisami. Uruchamianie: run_host_tests.sh (wołane z HostTests.main).
package com.code.ide.test

import com.code.ide.preview.ContentPreview
import com.code.ide.preview.ContentPreview.Kind
import com.code.ide.snippets.SnippetData
import com.code.ide.text.text
import java.io.File
import java.nio.file.Files

private val TEXTS = com.code.ide.preview.PreviewTexts({ a, b -> "<$a z $b" }, { l, c -> "błąd $l:$c" }, "pusto")

fun dataPreview() {
    val colors = com.code.ide.preview.JsonTree.Colors(1, 2, 3, 4, 5, 6, 7)
    fun body(page: String) = page.substringAfter("<body>").substringBefore("</body>")
    fun json(s: String) = body(com.code.ide.preview.JsonTree.page(s, colors, TEXTS))
    check("CSV: tabela przewija się we własnym obszarze", com.code.ide.preview.CsvTable.page("a;b", false, intArrayOf(1, 2, 3), TEXTS)
        .let { ".view{position:fixed;inset:0;overflow:auto" in it && "<body><div class=\"view\">" in it })
    fun csv(s: String, tabs: Boolean = false) = body(com.code.ide.preview.CsvTable.page(s, tabs, intArrayOf(1, 2, 3), TEXTS)).removePrefix("<div class=\"view\">").removeSuffix("</div>")
    fun rows(s: String, tabs: Boolean = false) = com.code.ide.preview.CsvTable.parse(s, tabs).rows
    eq("CSV: same \\r na końcach wierszy", rows("a;b\rc;d\r\ne;f"), rows("a;b\nc;d\ne;f"))
    run {   // audyt 3.1.0: jeden bardzo szeroki wiersz nie dopełnia tysiąca krótkich
        val page = csv("a;b\n" + "x;y\n".repeat(900) + "1;".repeat(2000) + "2")
        check("CSV: dopełnianie krótkich wierszy ograniczone", Regex("<td").findAll(page).count() <= 22_000) { Regex("<td").findAll(page).count().toString() }
    }
    check("JSON5: godzina bez cudzysłowu nie blokuje podglądu", json("[" + "1".repeat(20_000) + "x]").length > 0)
    fun kind(mode: String?, ext: String?, forced: Boolean = false) = ContentPreview.kind(mode, forced, ext) { "" }
    for (e in listOf("json", "jsonc", "json5")) eq("podgląd: $e", kind(null, e), Kind.JSON)
    for (e in listOf("csv", "TSV")) eq("podgląd: $e", kind(null, e), Kind.CSV)
    eq("podgląd: tryb JSON5 bez rozszerzenia", kind("JSON5", null), Kind.JSON)
    eq("podgląd: wymuszony tekst dla .json", kind("text", "json", forced = true), null)

    eq("json: drzewo", json("{\"a<\": [1.50, \"x\\n\\u0105&\", null], \"b\": {}, \"b\": true}"),
        "<details open><summary><i>{3}</i></summary><div class=\"c\">\n<details open><summary><b>a&lt;</b>: <i>[3]</i></summary><div class=\"c\">\n" +
            "<div class=\"v\"><span class=\"x\">0</span>: <span class=\"n\">1.50</span></div>\n" +
            "<div class=\"v\"><span class=\"x\">1</span>: <span class=\"s\">\"x\ną&amp;\"</span></div>\n" +
            "<div class=\"v\"><span class=\"x\">2</span>: <span class=\"k\">null</span></div>\n</div></details>\n" +
            "<div class=\"v\"><b>b</b>: <i>{0}</i></div>\n<div class=\"v\"><b>b</b>: <span class=\"k\">true</span></div>\n</div></details>\n")
    check("json: JSON5 i komentarze", "error" !in json("\uFEFF// a\n{a: 'b', /* c */ \$d: +.5, e: 0xFF, f: [1,],}")) { "błąd" }
    for ((s, at) in listOf("{\n \"a\": 1\n \"b\": 2}" to "3:2", "[1" to "1:3", "{\"a\" 1}" to "1:6", "[1] 2" to "1:5", "[,]" to "1:2", "[nul]" to "1:2",
        "[\"a\n\"]" to "1:4", "\"a" to "1:1", "[\"\\u12\"]" to "1:4", "[1}" to "1:3", "/*" to "1:1", "{:1}" to "1:2", "x" to "1:1"))
        check("json: błąd w $s", "błąd $at<" in json(s)) { json(s).take(200) }
    check("json: część przed błędem widoczna", "<b>a</b>" in json("{\"a\": 1, b}")) { "brak" }
    eq("json: pusty", json(" \n"), "<p class=\"note\">pusto</p>")
    check("json: limit wartości", "&lt;19999 z 300000" in json("[" + "0,".repeat(300_000) + "]")) { "brak" }

    eq("csv: cudzysłowy", rows("a,b\r\n\"x,\"\"y\"\"\nz\",2\r\n\r\n,\n"), listOf(listOf("a", "b"), listOf("x,\"y\"\nz", "2"), listOf("", "")))
    eq("csv: średnik mimo przecinków", rows("a;b\n1,5;2\n1,5;2,5"), listOf(listOf("a", "b"), listOf("1,5", "2"), listOf("1,5", "2,5")))
    eq("csv: tabulator, kreska", rows("a\tb") + rows("a|b\n1|2"), listOf(listOf("a", "b"), listOf("a", "b"), listOf("1", "2")))
    eq("csv: sep=", rows("sep=;\na,a;b"), listOf(listOf("a,a", "b")))
    eq("csv: tsv z przecinkami", rows("a, b\tc, d", tabs = true), listOf(listOf("a, b", "c, d")))
    eq("csv: niezamknięty cudzysłów", rows("a,\"b\nc"), listOf(listOf("a", "b\nc")))
    eq("csv: tabela", csv("n<,v\na,1 000\nb,-2.5%,x"), "<table><thead>\n<tr><th class=\"x\"></th><th>n&lt;</th><th class=\"n\">v</th><th></th></tr>\n</thead><tbody>\n" +
        "<tr><th class=\"x\">1</th><td>a</td><td class=\"n\">1 000</td><td></td></tr>\n<tr><th class=\"x\">2</th><td>b</td><td class=\"n\">-2.5%</td><td>x</td></tr>\n</tbody></table>\n")
    eq("csv: pusty", csv("\n\n"), "<p class=\"note\">pusto</p>")
    check("csv: limit wierszy", "&lt;1000 z 5000<" in csv("a,b\n" + "1,2\n".repeat(5000))) { "brak" }

    val n = 2_000_000
    for ((name, run) in listOf<Pair<String, () -> Any>>("[" to { json("[".repeat(n)) }, "{a:" to { json("{a:".repeat(n / 3)) }, "[[]]" to { json("[".repeat(n / 2) + "]".repeat(n / 2)) },
        "napis" to { json("\"" + "a".repeat(n)) }, "komentarze" to { json("/**/".repeat(n / 4)) }, "cudzysłowy" to { csv("\"".repeat(n)) }, "przecinki" to { csv(",".repeat(n)) },
        "krótkie wiersze" to { csv("a,b\n".repeat(n / 4)) }, "szerokie wiersze" to { csv((",".repeat(500) + "\n").repeat(n / 501)) })) {
        val t = System.nanoTime()
        val size = run().toString().length
        val ms = (System.nanoTime() - t) / 1_000_000
        check("dane odporność „$name”", ms < 3000 && size < 6_000_000) { "$ms ms, $size znaków" }
    }
}

fun contentPreview() {
    fun kind(mode: String?, ext: String?, forced: Boolean = false, text: String = "") = ContentPreview.kind(mode, forced, ext) { text }
    eq("podgląd: html po rozszerzeniu", kind(null, "HTML"), Kind.HTML)
    eq("podgląd: md przed kolorowaniem (brak trybu)", kind(null, "md"), Kind.MARKDOWN)
    eq("podgląd: svg po rozszerzeniu, choć tryb to xml", kind("xml", "svg", text = "x"), Kind.SVG)
    eq("podgląd: txt z treścią Markdown (tryb zgadnięty)", kind("markdown", "txt"), Kind.MARKDOWN)
    eq("podgląd: bez nazwy, treść HTML", kind("html", null), Kind.HTML)
    eq("podgląd: zwykły tekst", kind("text", "txt"), null)
    eq("podgląd: kod", kind("kotlin", "kt"), null)
    eq("podgląd: wymuszona składnia przed rozszerzeniem", kind("css", "md", forced = true), null)
    eq("podgląd: wymuszony Markdown dla .txt", kind("markdown", "txt", forced = true), Kind.MARKDOWN)
    eq("podgląd: wymuszony XML dla .html", kind("xml", "html", forced = true, text = "<html/>"), null)
    var read = false
    ContentPreview.kind("kotlin", false, "kt") { read = true; "" }
    check("podgląd: treść czytana tylko dla XML", !read) { "czytana" }

    eq("svg: deklaracja, komentarz, DOCTYPE", kind("xml", "xml", text = "\uFEFF<?xml version=\"1.0\"?>\n<!-- <a> -->\n<!DOCTYPE svg [<!ENTITY x \"y>\">]>\n<svg xmlns=\"\">"), Kind.SVG)
    eq("svg: z przedrostkiem", kind("xml", null, text = "<svg:svg xmlns:svg=\"\"/>"), Kind.SVG)
    eq("svg: inny korzeń", kind("xml", "xml", text = "<root><svg></svg></root>"), null)
    eq("svg: podobna nazwa", kind("xml", "xml", text = "<svgfoo>"), null)
    for (s in listOf("", "   ", "<?xml", "<!--", "<!DOCTYPE svg", "<!DOCTYPE svg [", "<svg")) check("svg: ucięty początek „$s”", !ContentPreview.svgRoot(s)) { "uznany" }

    val top = Files.createTempDirectory("podglad").toFile()
    try {
        val dir = File(top, "docs").apply { mkdirs() }
        File(dir, "img").mkdirs()
        val png = File(dir, "img/a b.png").apply { writeText("x") }
        File(dir, "tajne.txt").writeText("x")
        File(top, "obok.png").writeText("x")
        File(top, "docs2").mkdirs(); File(top, "docs2/x.png").writeText("x")
        Files.createSymbolicLink(File(dir, "link.png").toPath(), File(top, "obok.png").toPath())
        eq("obraz: podfolder i spacja", ContentPreview.image(dir, "img/a b.png")?.path, png.canonicalPath)
        for (p in listOf("", "../obok.png", "img/../../obok.png", "../docs2/x.png", "link.png", "tajne.txt", "brak.png", "img", File(top, "obok.png").path))
            eq("obraz odrzucony: $p", ContentPreview.image(dir, p), null)
        eq("obraz: dokument bez folderu", ContentPreview.image(null, "img/a b.png"), null)
    } finally { top.deleteRecursively() }

    val page = ContentPreview.svgPage("image.svg", "Zły \"kod\" <b>")
    check("strona SVG: tylko <img>, bez skryptów", "default-src 'none'; img-src 'self'" in page && "<script" !in page && "alt=\"Zły &quot;kod&quot; &lt;b&gt;\"" in page) { page }

    // usunięcie grupy: tylko wpisy danego rodzaju, grupa zostaje dla drugiego; „Cofnij” = kopia sprzed zmiany
    val d = SnippetData()
    d.addGroup("html", "Karty")
    d.put("html", "a", "div", "Karty", SnippetData.KIND_EMMET)
    d.put("html", "b", "p", "Karty", SnippetData.KIND_EMMET)
    d.put("html", "c", "<p>", "Karty", SnippetData.KIND_TEXT)
    d.put("html", "z", "ul", "", SnippetData.KIND_EMMET)
    val before = d.copy()
    eq("grupa domyślna: wpis bez grupy na początku listy", d.sections("html", SnippetData.KIND_EMMET), listOf("", "Karty"))
    val general = d.copy().also { it.renameGroup("html", "", "Listy", SnippetData.KIND_EMMET); it.renameGroup("html", "Karty", "") }
    eq("grupa domyślna: zmiana nazwy w obie strony", listOf(general["html", "z"]?.group, general["html", "a"]?.group, general.groups["html"]?.contains("")), listOf("Listy", "", false))
    d.deleteGroup("html", "Karty", true, SnippetData.KIND_EMMET)
    eq("usunięcie grupy: snippety znikają, blok i reszta zostają", d.snippets["html"]!!.keys.toList(), listOf("c", "z"))
    check("usunięcie grupy: grupa zostaje dla bloków", "Karty" in d.groupNames("html", SnippetData.KIND_TEXT)) { "brak" }
    eq("usunięcie grupy: kopia do „Cofnij” nietknięta", before.snippets["html"]!!.size, 4)
    d.deleteGroup("html", "Karty", true, SnippetData.KIND_TEXT)
    check("usunięcie grupy: ostatni rodzaj usuwa grupę", "Karty" !in d.groupNames("html", SnippetData.KIND_TEXT)) { "została" }
    before.remove("html", "a"); before.remove("html", "b")
    check("ostatni wpis: grupa zostaje, póki ma wpisy", before.groups["html"]?.contains("Karty") == true) { "brak" }
    before.remove("html", "c")
    check("ostatni wpis: pusta grupa znika", before.groups["html"] == null) { "została" }
}
