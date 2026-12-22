// Przycisk „Podgląd”: rodzaj dokumentu, obrazy z folderu, strona SVG; usuwanie grupy z wpisami. Uruchamianie: run_host_tests.sh (wołane z HostTests.main).
package com.code.ide.compat

import com.code.ide.emmet.SnippetData
import com.code.ide.preview.ContentPreview
import com.code.ide.preview.ContentPreview.Kind
import java.io.File
import java.nio.file.Files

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
    check("strona SVG: tylko <img>, bez skryptów", "default-src 'none'; img-src 'self'" in page && "<script" !in page && "alt=\"Zły &quot;kod&quot; &lt;b>\"" in page) { page }

    // usunięcie grupy: tylko wpisy danego rodzaju, grupa zostaje dla drugiego; „Cofnij” = kopia sprzed zmiany
    val d = SnippetData()
    d.addGroup("html", "Karty")
    d.put("html", "a", "div", "Karty", SnippetData.KIND_EMMET)
    d.put("html", "b", "p", "Karty", SnippetData.KIND_EMMET)
    d.put("html", "c", "<p>", "Karty", SnippetData.KIND_TEXT)
    d.put("html", "z", "ul", "", SnippetData.KIND_EMMET)
    val before = d.copy()
    d.deleteGroup("html", "Karty", true, SnippetData.KIND_EMMET)
    eq("usunięcie grupy: snippety znikają, blok i reszta zostają", d.snippets["html"]!!.keys.toList(), listOf("c", "z"))
    check("usunięcie grupy: grupa zostaje dla bloków", "Karty" in d.groupNames("html", SnippetData.KIND_TEXT)) { "brak" }
    eq("usunięcie grupy: kopia do „Cofnij” nietknięta", before.snippets["html"]!!.size, 4)
    d.deleteGroup("html", "Karty", true, SnippetData.KIND_TEXT)
    check("usunięcie grupy: ostatni rodzaj usuwa grupę", "Karty" !in d.groupNames("html", SnippetData.KIND_TEXT)) { "została" }
}
