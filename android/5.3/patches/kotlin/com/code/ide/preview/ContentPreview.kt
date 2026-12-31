package com.code.ide.preview

import android.content.Context
import com.code.ide.document.Document

/**
 * Podgląd treści (przycisk „Podgląd”): rodzaj dokumentu wynika kolejno z wymuszonej składni, rozszerzenia i treści
 * (tryb zgadnięty przez PredictContext). Inny rodzaj = brak podglądu.
 */
object ContentPreview {
    enum class Kind { HTML, MARKDOWN, SVG, JSON, CSV }

    /** Strona podglądu nie rośnie bez końca: większy dokument dostaje komunikat zamiast zawieszonego WebView. */
    const val MAX_CHARS = 2 * 1024 * 1024
    const val MAX_IMAGE = 20L * 1024 * 1024
    private const val HEAD = 4096

    private val EXT = mapOf("html" to Kind.HTML, "htm" to Kind.HTML, "xhtml" to Kind.HTML, "hta" to Kind.HTML,
        "md" to Kind.MARKDOWN, "markdown" to Kind.MARKDOWN, "mdown" to Kind.MARKDOWN, "mkd" to Kind.MARKDOWN, "svg" to Kind.SVG,
        "json" to Kind.JSON, "jsonc" to Kind.JSON, "json5" to Kind.JSON, "csv" to Kind.CSV, "tsv" to Kind.CSV)

    private val IMAGES = mapOf("png" to "image/png", "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "gif" to "image/gif", "webp" to "image/webp",
        "bmp" to "image/bmp", "ico" to "image/x-icon", "avif" to "image/avif", "svg" to "image/svg+xml")

    /** Rodzaj podglądu karty (wymuszona składnia → rozszerzenie → treść) albo null. */
    fun kind(d: Document, context: Context): Kind? = kind(d.getSyntaxName(context), d.syntaxForced(context), d.getExtension()) { d.getTextSequence() }

    /** [mode] – bieżący tryb składni, [forced] – wybrany przez użytkownika (lista składni albo „zawsze otwieraj”); [text] czytany tylko dla XML. */
    fun kind(mode: String?, forced: Boolean, ext: String?, text: () -> CharSequence): Kind? {
        if (!forced) ext?.let { EXT[it.lowercase()] }?.let { return it }
        return when (mode?.lowercase()) {
            "html" -> Kind.HTML
            "markdown" -> Kind.MARKDOWN
            "json", "jsonc", "json5" -> Kind.JSON
            "csv" -> Kind.CSV
            "xml" -> if (svgRoot(text())) Kind.SVG else null
            else -> null
        }
    }

    /** Czy pierwszy element to `<svg>` (po deklaracji, komentarzach i DOCTYPE z ewentualnym podzbiorem wewnętrznym). */
    fun svgRoot(text: CharSequence): Boolean {
        val s = text.subSequence(0, minOf(text.length, HEAD)).toString().trimStart('\uFEFF')
        var i = 0
        while (true) {
            while (i < s.length && s[i].isWhitespace()) i++
            val end = when {
                s.startsWith("<?", i) -> after(s, "?>", i)
                s.startsWith("<!--", i) -> after(s, "-->", i + 4)
                s.startsWith("<!", i) -> doctypeEnd(s, i)
                else -> return ROOT.matchesAt(s, i)
            }
            if (end < 0) return false
            i = end
        }
    }

    private val ROOT = Regex("""<(?:[A-Za-z_][\w.-]*:)?svg(?=[\s/>])""")

    private fun after(s: String, mark: String, from: Int): Int = s.indexOf(mark, from).let { if (it < 0) -1 else it + mark.length }

    private fun doctypeEnd(s: String, from: Int): Int {
        val close = s.indexOf('>', from)
        val open = s.indexOf('[', from)
        if (open < 0 || close < open) return if (close < 0) -1 else close + 1
        return s.indexOf(']', open).let { if (it < 0) -1 else after(s, ">", it) }
    }

    /** Typ MIME obrazu dozwolonego w podglądzie albo null. */
    fun imageType(name: String): String? = IMAGES[name.substringAfterLast('.', "").lowercase()]

    /** Obraz [path] (zdekodowana ścieżka względna z dokumentu) w folderze [dir]; null, gdy to nie obraz, brak pliku albo wyjście poza folder. */
    fun image(dir: java.io.File?, path: String): java.io.File? {
        if (dir == null || path.isEmpty() || imageType(path) == null) return null
        return try {
            val root = dir.canonicalFile
            val f = java.io.File(root, path).canonicalFile
            if (f.path.startsWith(root.path.trimEnd('/') + "/") && f.isFile && f.length() <= MAX_IMAGE) f else null
        } catch (e: java.io.IOException) { null }
    }

    /** SVG jako obraz (`<img>`): przeglądarka nie uruchamia w nim skryptów ani nie pobiera zasobów; szachownica pokazuje przezroczystość. */
    fun svgPage(src: String, alt: String): String {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; img-src 'self'; style-src 'unsafe-inline'\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>" +
            "html,body{height:100%;margin:0}body{display:flex;align-items:center;justify-content:center;color:#222;font:15px/1.5 sans-serif;" +
            "background:#fff conic-gradient(#e4e4e4 25%,#fff 0 50%,#e4e4e4 0 75%,#fff 0) 0 0/24px 24px}" +
            "img{max-width:100%;max-height:100%;min-width:40%;object-fit:contain}</style></head><body><img src=\"${esc(src)}\" alt=\"${esc(alt)}\"></body></html>"
    }
}
