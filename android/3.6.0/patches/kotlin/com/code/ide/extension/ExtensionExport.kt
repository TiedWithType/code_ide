package com.code.ide.extension

import com.code.ide.emmet.SnippetData
import com.code.ide.theme.ThemeFonts
import com.code.ide.theme.ThemeJson
import com.code.ide.util.GoogleFonts
import java.io.File
import java.io.InputStream
import java.text.Normalizer
import java.util.Locale

/** Eksport własnych elementów jako rozszerzenie: manifest z nazwami plików i ich treść. Bez `Context` (testy hosta). */
object ExtensionExport {
    /** Limity pól jak w [ExtensionManifest] (zgodność sprawdza test hosta). */
    const val MAX_NAME = 80
    const val MAX_VERSION = 20
    const val MAX_DESCRIPTION = 500
    private const val MAX_LABEL = 80
    private const val MAX_SLUG = 40

    /** Wybrane elementy; [snippets] i [blocks] – dane, z których trafiają wpisy tylko jednego rodzaju (null = nie eksportuj). */
    class Items(
        val themes: List<ThemeJson.Data> = emptyList(),
        val snippets: SnippetData? = null,
        val blocks: SnippetData? = null,
    )

    /** [missing] – etykiety czcionek motywów, których nie ma skąd wziąć (pominięte). */
    class Built(val manifest: ExtensionManifest, val files: Map<String, () -> InputStream>, val missing: Set<String>)

    /** Oczyszczone pola; niepoprawne = [ExtensionError] `manifest_bad` z nazwą pola w `detail`. */
    fun header(name: String, author: String, version: String, description: String): ExtensionManifest = ExtensionManifest.parse(
        ExtensionManifest(utf8(name), utf8(author), utf8(version), utf8(description), true, true, emptyMap(), emptyMap(), emptyMap(), mapOf("x.json" to "x.json"), emptyMap()).toJson())

    /**
     * Źródło czcionki z pola `fonts` motywu, w kolejności szukania jak w `FontUtils`: nazwa wbudowana (String), [GoogleFonts.Spec],
     * plik albo null. [extension] – `extension:<id>/<klucz>` albo sama nazwa → `google:…`, plik lub null.
     */
    fun fontSource(entry: String, builtin: Collection<String>, extension: (String) -> Any?): Any? {
        if (GoogleFonts.remote(entry)) return GoogleFonts.parse(entry)
        if (entry in builtin) return entry
        when (val s = extension(entry)) {
            is String -> return GoogleFonts.parse(s)
            is File -> return s.takeIf { it.isFile }
        }
        val base = entry.substringBeforeLast('.')
        return builtin.firstOrNull { it.equals(base, ignoreCase = true) }
    }

    /** Manifest i pliki rozszerzenia; [font] – [fontSource] dla wpisu motywu, [builtin] – nazwy czcionek z APK (klucz manifestu ich nie zasłania). */
    fun build(head: ExtensionManifest, items: Items, builtin: Collection<String>, font: (String) -> Any?): Built {
        val files = LinkedHashMap<String, () -> InputStream>()
        val missing = LinkedHashSet<String>()
        fun bytes(path: String, b: ByteArray) { files[path] = { b.inputStream() } }

        val fonts = LinkedHashMap<String, String>()
        val fontKeys = HashMap<String, String>()   // źródło → klucz: ta sama czcionka w kilku motywach trafia do rozszerzenia raz
        val fontNames = Unique(builtin + ThemeFonts.EDITOR)
        val fontFiles = Unique()
        fun addFont(source: Any, label: String): String {
            val id = if (source is GoogleFonts.Spec) source.entry else (source as File).canonicalPath
            return fontKeys.getOrPut(id) {
                fontNames.add(label(label, "font"), MAX_LABEL) { " ($it)" }.also { key ->
                    fonts[key] = if (source !is File) id else {
                        val name = fontFiles.add(slug(label, "font"), MAX_SLUG) { "-$it" } + "." + source.extension.lowercase(Locale.ROOT)
                        files["fonts/$name"] = { source.inputStream() }
                        name
                    }
                }
            }
        }

        val themes = LinkedHashMap<String, String>()
        val themeNames = Unique()
        val themeFiles = Unique()
        for (d in items.themes) {
            val used = d.fonts.mapNotNull { entry ->
                if (entry == ThemeFonts.EDITOR) return@mapNotNull entry
                when (val s = font(entry)) {
                    null -> { missing.add(ThemeFonts.label(entry)); null }
                    is String -> s
                    else -> addFont(s, ThemeFonts.label(entry))
                }
            }.distinct()
            val key = themeNames.add(label(d.name.orEmpty(), "theme"), MAX_LABEL) { " ($it)" }
            val file = themeFiles.add(slug(key, "theme"), MAX_SLUG) { "-$it" } + ".json"
            // `base` to numer motywu na liście tej aplikacji – w rozszerzeniu nic nie znaczy
            bytes("themes/$file", ThemeJson.toJson(ThemeJson.Data(d.name, -1, d.background, d.colors, d.author, used, d.canEdit, d.canCopy), export = true).toByteArray())
            themes[key] = file
        }

        fun snippets(data: SnippetData?, kind: String, folder: String): Map<String, String> {
            if (data == null || data.countKind(kind) == 0) return emptyMap()
            bytes("$folder/$folder.json", data.toJson(kind).toByteArray())
            return mapOf("$folder.json" to "$folder.json")
        }
        val m = ExtensionManifest(head.name, head.author, head.version, head.description, true, true, themes, fonts, emptyMap(),
            snippets(items.snippets, SnippetData.KIND_EMMET, "snippets"), snippets(items.blocks, SnippetData.KIND_TEXT, "blocks"))
        return Built(ExtensionManifest.parse(m.toJson()), files, missing)
    }

    /** Zapisuje [zip] i sprawdza go tak jak import ([ExtensionArchive.unpack]); po błędzie nie zostawia pliku. */
    fun write(built: Built, zip: File, env: ExtensionEnv) {
        val probe = File(zip.path + ".check")
        var done = false
        try {
            zip.outputStream().buffered().use { out -> ExtensionArchive.write(out, built.manifest) { built.files.getValue(it)() } }
            probe.deleteRecursively()
            zip.inputStream().buffered().use { ExtensionArchive.unpack(it, probe, env).problems.values.firstOrNull()?.let { e -> throw e } }
            done = true
        } finally {
            probe.deleteRecursively()
            if (!done) zip.delete()
        }
    }

    // --- nazwy --------------------------------------------------------------------------------------------------

    /** Nazwy bez powtórzeń (wielkość liter bez znaczenia): kolejna dostaje przyrostek i mieści się w limicie. */
    private class Unique(taken: Collection<String> = emptyList()) {
        private val used = taken.mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
        fun add(base: String, max: Int, suffix: (Int) -> String): String {
            var n = 1
            while (true) {
                val tail = if (n == 1) "" else suffix(n)
                val s = cut(base, max - tail.length) + tail
                if (used.add(s.lowercase(Locale.ROOT))) return s
                n++
            }
        }
    }

    /** Skrócenie bez połówki emoji na końcu. */
    private fun cut(s: String, max: Int): String = (if (s.length > max && s[max - 1].isHighSurrogate()) s.take(max - 1) else s.take(max)).trimEnd()

    /** Osierocona połówka pary zastępcza → „?”, jak przy zapisie do pliku (inaczej klucz w manifeście różniłby się od odczytanego). */
    private fun utf8(s: String) = String(s.toByteArray(), Charsets.UTF_8)

    /** Te same znaki usuwa z kluczy [ExtensionManifest.parse]. */
    private fun label(s: String, fallback: String): String =
        cut(ExtensionManifest.visible(utf8(s)), MAX_LABEL).ifEmpty { fallback }

    /** Nazwa pliku tylko z ASCII: przepakowanie ZIP-a w innym systemie nie zmieni jej kodowania. */
    private fun slug(s: String, fallback: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-").trim('-').take(MAX_SLUG).trimEnd('-').ifEmpty { fallback }
}
