package com.code.ide.plugin

import com.code.ide.emmet.SnippetData
import com.code.ide.syntax.CustomModes
import com.code.ide.theme.ThemeFonts
import com.code.ide.theme.ThemeJson
import com.code.ide.util.CustomFonts
import com.code.ide.util.GoogleFonts
import java.io.File
import java.io.InputStream
import java.text.Normalizer
import java.util.Locale

/** Eksport własnych elementów jako plugin: manifest z nazwami plików i ich treść. Bez `Context` (testy hosta). */
object PluginExport {
    /** Limity pól jak w [PluginManifest] (zgodność sprawdza test hosta). */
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
        val fonts: List<File> = emptyList(),
        val modes: List<Pair<CustomModes.Entry, File>> = emptyList(),
    )

    /** [missing] – etykiety czcionek motywów, których nie ma skąd wziąć (pominięte). */
    class Built(val manifest: PluginManifest, val files: Map<String, () -> InputStream>, val missing: Set<String>)

    /** Oczyszczone pola; niepoprawne = [PluginError] `manifest_bad` z nazwą pola w `detail`. */
    fun header(name: String, author: String, version: String, description: String): PluginManifest = PluginManifest.parse(
        PluginManifest(utf8(name), utf8(author), utf8(version), utf8(description), false, emptyMap(), emptyMap(), emptyMap(), listOf("x.json"), emptyList()).toJson())

    /**
     * Źródło czcionki z pola `fonts` motywu, w kolejności szukania jak w `FontUtils`: nazwa wbudowana (String), [GoogleFonts.Spec],
     * plik albo null. [user] – pliki czcionek użytkownika; [plugin] – `plugin:<id>/<klucz>` albo sama nazwa → `google:…`, plik lub null.
     */
    fun fontSource(entry: String, builtin: Collection<String>, user: List<File>, plugin: (String) -> Any?): Any? {
        if (entry.startsWith(CustomFonts.PREFIX)) return user.firstOrNull { it.name == entry.removePrefix(CustomFonts.PREFIX) }
        if (entry.startsWith(GoogleFonts.PREFIX, ignoreCase = true)) return GoogleFonts.parse(entry)
        if (entry in builtin) return entry
        when (val s = plugin(entry)) {
            is String -> return GoogleFonts.parse(s)
            is File -> return s.takeIf { it.isFile }
        }
        val base = entry.substringBeforeLast('.')
        return user.firstOrNull { it.name.equals(entry, ignoreCase = true) } ?: user.firstOrNull { CustomFonts.label(it.name).equals(base, ignoreCase = true) }
            ?: builtin.firstOrNull { it.equals(base, ignoreCase = true) }
    }

    /** Manifest i pliki pluginu; [font] – [fontSource] dla wpisu motywu, [builtin] – nazwy czcionek z APK (klucz manifestu ich nie zasłania). */
    fun build(head: PluginManifest, items: Items, builtin: Collection<String>, font: (String) -> Any?): Built {
        val files = LinkedHashMap<String, () -> InputStream>()
        val missing = LinkedHashSet<String>()
        fun bytes(path: String, b: ByteArray) { files[path] = { b.inputStream() } }

        val fonts = LinkedHashMap<String, String>()
        val fontKeys = HashMap<String, String>()   // źródło → klucz: ta sama czcionka w kilku motywach trafia do pluginu raz
        val fontNames = Unique(builtin + ThemeFonts.EDITOR)
        val fontFiles = Unique()
        fun addFont(source: Any, label: String): String {
            val id = if (source is GoogleFonts.Spec) google(source) else (source as File).canonicalPath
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
            // `base` to numer motywu na liście tej aplikacji – w pluginie nic nie znaczy
            bytes("themes/$file", ThemeJson.toJson(ThemeJson.Data(d.name, -1, d.background, d.colors, d.author, used, d.readonly), export = true).toByteArray())
            themes[key] = file
        }
        for (f in items.fonts) addFont(f, CustomFonts.label(f.name))

        val syntax = LinkedHashMap<String, String>()
        val modeNames = Unique()
        for ((e, f) in items.modes) {
            val path = "syntax/${e.name}.xml"
            // nazwa trybu wynika z nazwy pliku, a mogą się do niej odwoływać inne tryby – bez cichej zmiany
            if (CustomModes.nameFrom(path) != e.name) throw PluginError("name_bad", path)
            if (f.length() > CustomModes.MAX_BYTES) throw PluginError("limit", path, "syntax_size")
            bytes(path, mode(f.readBytes(), e, path))
            syntax[modeNames.add(label(e.label, e.name), MAX_LABEL) { " ($it)" }] = "${e.name}.xml"
        }

        fun snippets(data: SnippetData?, kind: String, folder: String): List<String> {
            if (data == null || data.countKind(kind) == 0) return emptyList()
            bytes("$folder/$folder.json", data.toJson(kind).toByteArray())
            return listOf("$folder.json")
        }
        val m = PluginManifest(head.name, head.author, head.version, head.description, false, themes, fonts, syntax,
            snippets(items.snippets, SnippetData.KIND_EMMET, "snippets"), snippets(items.blocks, SnippetData.KIND_TEXT, "blocks"))
        return Built(PluginManifest.parse(m.toJson()), files, missing)
    }

    /** Zapisuje [zip] i sprawdza go tak jak import ([PluginArchive.unpack]); po błędzie nie zostawia pliku. */
    fun write(built: Built, zip: File, env: PluginEnv) {
        val probe = File(zip.path + ".check")
        var done = false
        try {
            zip.outputStream().buffered().use { out -> PluginArchive.write(out, built.manifest) { built.files.getValue(it)() } }
            probe.deleteRecursively()
            zip.inputStream().buffered().use { PluginArchive.unpack(it, probe, env) }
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

    /** Te same znaki usuwa z kluczy [PluginManifest.parse]. */
    private val HIDDEN = Regex("[\\u0000-\\u001F\\u007F-\\u009F\\u061C\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")

    private fun label(s: String, fallback: String): String =
        cut(utf8(s).replace(Regex("[\\r\\n\\t]+"), " ").replace(HIDDEN, "").trim(), MAX_LABEL).ifEmpty { fallback }

    /** Nazwa pliku tylko z ASCII: przepakowanie ZIP-a w innym systemie nie zmieni jej kodowania. */
    private fun slug(s: String, fallback: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-").trim('-').take(MAX_SLUG).trimEnd('-').ifEmpty { fallback }

    private fun google(s: GoogleFonts.Spec) =
        GoogleFonts.PREFIX + s.family + (if (s.weight != 400) ":${s.weight}" else "") + (if (s.italic) ":italic" else "")

    // --- wzorce plików w trybie składni -------------------------------------------------------------------------

    /**
     * Wzorce trybu z 2.x są w catalog.json (użytkownik mógł je zmienić albo wyczyścić), a plugin czyta je z PROPS w XML-u:
     * różniące się wartości są wpisywane do pliku, reszta bajtów zostaje bez zmian.
     */
    private fun mode(bytes: ByteArray, e: CustomModes.Entry, path: String): ByteArray {
        val check = CustomModes.validate(bytes)
        if (!check.ok) throw PluginError("mode_bad", path, check.errors.first())
        val changed = mapOf("filenameGlob" to e.glob, "firstlineGlob" to e.firstLine).filter { (k, v) -> check.props[k].orEmpty() != v }
        return if (changed.isEmpty()) bytes else withProps(bytes, changed)
    }

    /** Komentarz, CDATA, instrukcja, DOCTYPE albo znacznik (grupy: ukośnik zamknięcia, nazwa, atrybuty). */
    private val TAG = Regex("""<!--.*?-->|<!\[CDATA\[.*?\]\]>|<\?.*?\?>|<![^>]*+>|<(/?)([^\s/>!?]++)((?:[^>"']++|"[^"]*+"|'[^']*+')*+)>""",
        RegexOption.DOT_MATCHES_ALL)
    private val NAME = Regex("""(?:^|\s)NAME\s*=\s*(?:"([^"]*)"|'([^']*)')""")

    /** Ustawia PROPERTY w poprawnym XML-u [bytes]: istniejące podmienia, brakujące dodaje do PROPS trybu. */
    private fun withProps(bytes: ByteArray, values: Map<String, String>): ByteArray {
        val text = String(bytes, Charsets.ISO_8859_1)   // bajt = znak: kodowanie pliku bez znaczenia, dopisujemy tylko ASCII
        val left = LinkedHashMap(values)
        val edits = ArrayList<Pair<IntRange, String>>()
        var root: MatchResult? = null
        var props: MatchResult? = null
        var rules = false
        fun closed(m: MatchResult) = m.groupValues[3].endsWith("/")
        for (m in TAG.findAll(text)) {
            if (m.groupValues[2].isEmpty() || m.groupValues[1].isNotEmpty()) continue
            when (m.groupValues[2]) {
                "MODE" -> root = root ?: m
                "RULES" -> rules = true
                "PROPS" -> if (!rules) props = props ?: m
                "PROPERTY" -> {
                    val name = NAME.find(m.groupValues[3])?.let { it.groupValues[1] + it.groupValues[2] }
                    val value = values[name] ?: continue
                    left.remove(name)
                    edits.add(m.range to property(name!!, value) + if (closed(m)) "/>" else ">")
                }
            }
        }
        val added = left.filterValues { it.isNotEmpty() }.map { (k, v) -> property(k, v) + "/>" }.joinToString("")
        if (added.isNotEmpty()) {
            val p = props
            val at = p ?: root!!
            val after = at.range.last + 1
            edits.add(when {
                p == null -> (after until after) to "<PROPS>$added</PROPS>"
                closed(p) -> p.range to "<PROPS>$added</PROPS>"
                else -> (after until after) to added
            })
        }
        val out = StringBuilder(text)
        for ((range, s) in edits.sortedByDescending { it.first.first }) out.replace(range.first, range.last + 1, s)
        return out.toString().toByteArray(Charsets.ISO_8859_1)
    }

    /** Początek PROPERTY z wartością w ASCII (inne znaki jako encje liczbowe). */
    private fun property(name: String, value: String): String {
        val v = StringBuilder()
        utf8(value).codePoints().forEach { c ->
            when {
                c < 0x20 && c != '\t'.code && c != '\n'.code && c != '\r'.code -> {}   // niedozwolone w XML
                c < 0x20 || c > 0x7E || c == '"'.code || c == '&'.code || c == '<'.code || c == '>'.code -> v.append("&#").append(c).append(';')
                else -> v.append(c.toChar())
            }
        }
        return "<PROPERTY NAME=\"$name\" VALUE=\"$v\""
    }
}
