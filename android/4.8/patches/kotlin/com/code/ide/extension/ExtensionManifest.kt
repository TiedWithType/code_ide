package com.code.ide.extension

import com.code.ide.util.Config
import com.code.ide.util.GoogleFonts
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.security.MessageDigest
import java.util.Locale

/** Powód odrzucenia rozszerzenia: [key] tekstu, [file] którego dotyczy, [detail] (pole, limit, nazwa). */
class ExtensionError(val key: String, val file: String = "", val detail: String = "") : java.io.IOException(key)

/**
 * manifest.json rozszerzenia: każde pole elementów to lista `{ "name", "source" }`, a motyw może mieć własną czcionkę `font`. W mapach: nazwa → goła nazwa pliku (bez folderu) albo wpis `google:`/`nerdfonts:`.
 */
class ExtensionManifest(
    val name: String,
    val author: String,
    val version: String,
    val description: String,
    /** false tylko w rozszerzeniach z APK; widoki i magazyn czytają [ExtensionStore.Flags] */
    val canRemove: Boolean,
    val canDisable: Boolean,
    val themes: Map<String, String>,
    val fonts: Map<String, String>,
    val syntax: Map<String, String>,
    /** bez `name` nazwą jest plik */
    val snippets: Map<String, String>,
    val blocks: Map<String, String>,
    /** motyw → nazwa jego czcionki w [fonts] */
    val themeFonts: Map<String, String> = emptyMap(),
    /** nazwy w [fonts], które podał tylko motyw: nie ma ich na listach do wyboru */
    val hidden: Set<String> = emptySet(),
    /** nazwa → narzędzie (formatowanie, sprawdzanie) */
    val tools: Map<String, ExtensionTool> = emptyMap(),
    /** EXT-ID: rozszerzenia, bez których to się nie instaluje i nie działa */
    val needs: List<Need> = emptyList(),
    /** APP-PART: części aplikacji (Emmet, Pomoc), tylko z repozytorium Code IDE */
    val parts: List<AppPart> = emptyList(),
    /** EXT-MINAPP: najstarsza wersja Code IDE, w której działa; pusta = każda */
    val minApp: String = "",
) {
    /** Zależność z pola `requires`: nazwa i autor, z których powstaje [id] – jak w samym rozszerzeniu, więc nie da się podać id niezgodnego z nazwą. */
    class Need(val name: String, val author: String) { val id: String = idOf(author, name) }

    /** Czcionki do wyboru wszędzie. */
    val publicFonts: Map<String, String> get() = fonts - hidden

    val id: String get() = idOf(author, name)

    fun files(): List<String> = (themes.values.map { "themes/$it" } + fonts.values.filterNot(GoogleFonts::remote).map { "fonts/$it" } +
        syntax.values.map { "syntax/$it" } + snippets.values.map { "snippets/$it" } + blocks.values.map { "blocks/$it" } +
        tools.values.flatMap { t -> t.files.map { "tools/$it" } } + parts.flatMap { p -> p.files.map { "parts/$it" } }).distinct()

    val empty: Boolean get() = themes.isEmpty() && fonts.isEmpty() && syntax.isEmpty() && snippets.isEmpty() && blocks.isEmpty() && tools.isEmpty() && parts.isEmpty()

    /** Bez elementów [skip]: `<pole>/<nazwa>`; czcionka motywu znika razem z ostatnim motywem, który jej używa. */
    fun without(skip: Set<String>): ExtensionManifest {
        if (skip.isEmpty()) return this
        fun <T> map(field: String, m: Map<String, T>) = m.filterKeys { "$field/$it" !in skip }
        val themes = map("themes", themes)
        val own = themeFonts.filter { (theme, font) -> theme in themes && "fonts/$font" !in skip }
        val fonts = map("fonts", fonts).filterKeys { it !in hidden || it in own.values }
        return ExtensionManifest(name, author, version, description, canRemove, canDisable, themes, fonts, map("syntax", syntax),
            map("snippets", snippets), map("blocks", blocks), own, hidden intersect fonts.keys, map("tools", tools), needs, parts, minApp)
    }

    fun toJson(): String {
        val o = JSONObject().put("name", name).put("author", author).put("version", version)
        if (description.isNotEmpty()) o.put("description", description)
        if (minApp.isNotEmpty()) o.put("minApp", minApp)
        if (needs.isNotEmpty()) o.put("requires", JSONArray(needs.map { JSONObject().put("name", it.name).put("author", it.author) }))
        if (!canRemove) o.put("canRemove", false)
        if (!canDisable) o.put("canDisable", false)
        for ((key, map) in listOf("themes" to themes, "fonts" to publicFonts, "syntax" to syntax, "snippets" to snippets, "blocks" to blocks))
            if (map.isNotEmpty()) o.put(key, JSONArray().apply {
                for ((label, file) in map) put(JSONObject().apply {
                    if (label != file) put("name", label)
                    put("source", GoogleFonts.source(file))
                    if (key == "themes") themeFonts[label]?.let { put("font", GoogleFonts.source(fonts.getValue(it))) }
                })
            })
        if (tools.isNotEmpty()) o.put("tools", JSONArray(tools.values.map { it.json }))
        if (parts.isNotEmpty()) o.put("parts", JSONArray(parts.map { it.json }))
        return o.toString(2).replace(ESCAPE) { if (it.value == "\\/") "/" else it.value }   // org.json zapisuje „/” jako „\/”
    }

    companion object {
        internal const val MAX_NAME = 80
        internal const val MAX_VERSION = 20
        internal const val MAX_DESCRIPTION = 500
        private const val MAX_NEEDS = 10
        private const val MAX_LABEL = 80
        private const val MAX_FILE_NAME = 100
        private const val MAX_PART_FILES = 50

        /** Sterujące, niewidoczne (też kierunkowe, zerowej szerokości) i podziały linii: pozwalałyby podszyć się pod inną nazwę na liście. */
        internal val HIDDEN = Regex("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]")
        private val APP_VERSION = Regex("[0-9]{1,4}(\\.[0-9]{1,4}){0,2}")
        private val ESCAPE = Regex("\\\\.")
        private val SPACES = Regex("[\\s\\p{Z}]+")

        /** Tożsamość = autor + nazwa. Skrót, bo slug gubi znaki spoza łacinki i nie rozdziela autora od nazwy. */
        fun idOf(author: String, name: String): String {
            val a = author.trim().lowercase(Locale.ROOT)
            val n = name.trim().lowercase(Locale.ROOT)
            val slug = "$a $n".replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).trimEnd('-')
            val hash = MessageDigest.getInstance("SHA-256").digest("$a\u0000$n".toByteArray())
            return slug.ifEmpty { "plugin" }   /* nazwa bez liter łacińskich; część zapisanych odwołań, więc bez zmian */ + "-" + com.code.ide.util.Https.hex(hash.copyOf(4))
        }

        /** Jedna linia bez niewidocznych znaków i podwójnych spacji. */
        internal fun visible(s: String) = s.replace(SPACES, " ").replace(HIDDEN, "").replace(SPACES, " ").trim()

        private fun clean(value: Any?, field: String, max: Int, required: Boolean = true): String {
            if (value !is String) throw ExtensionError("manifest_bad", detail = field)
            val s = visible(value)
            if (s.length > max || required && s.isEmpty()) throw ExtensionError("manifest_bad", detail = field)
            return s
        }

        private fun fileName(value: String, folder: String, vararg extensions: String): String {
            val n = value.removePrefix("$folder/")
            if (n.isEmpty() || n.length > MAX_FILE_NAME || n.startsWith(".") || ".." in n || n.any { it == '/' || it == '\\' } || HIDDEN.containsMatchIn(n))
                throw ExtensionError("name_bad", value)
            if (n.substringAfterLast('.', "").lowercase(Locale.ROOT) !in extensions) throw ExtensionError("file_type", "$folder/$n")
            return n
        }

        private fun bad(field: String): Nothing = throw ExtensionError("manifest_bad", detail = field)

        /** Pole [field]: nazwa → plik; [each] dostaje cały wpis. Brak `name` – tylko, gdy [unnamed]. */
        private fun items(o: JSONObject, field: String, unnamed: Boolean = false, each: (String, JSONObject) -> Unit = { _, _ -> }, file: (String) -> String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            fun add(name: Any?, source: Any?): String {
                val f = file(source as? String ?: bad(field))
                val label = if (name == null && unnamed) f else clean(name, field, MAX_LABEL)
                if (out.put(label, f) != null) bad(field)
                return label
            }
            when (val v = if (o.isNull(field)) null else o.opt(field)) {
                null -> {}
                is JSONArray -> for (i in 0 until v.length()) {
                    val e = v.opt(i) as? JSONObject ?: bad(field)
                    each(add(if (e.isNull("name")) null else e.opt("name"), e.opt("source")), e)
                }
                else -> bad(field)
            }
            if (unnamed && out.size != out.values.toSet().size) bad(field)
            return out
        }

        private fun tools(o: JSONObject): Map<String, ExtensionTool> {
            val a = if (o.isNull("tools")) return emptyMap() else o.opt("tools") as? JSONArray ?: bad("tools")
            if (a.length() > ExtensionTool.MAX_TOOLS) throw ExtensionError("limit", detail = "tools")
            val all = (0 until a.length()).map { i -> ExtensionTool.parse(a.opt(i) as? JSONObject ?: bad("tools")) { fileName(it, "tools", "js") } }
            return all.associateBy { it.name }.also { if (it.size != all.size) bad("tools") }
        }

        private fun parts(o: JSONObject): List<AppPart> {
            val a = if (o.isNull("parts")) return emptyList() else o.opt("parts") as? JSONArray ?: bad("parts")
            return (0 until a.length()).map { i ->
                val e = a.opt(i) as? JSONObject ?: bad("parts")
                val files = e.opt("files") as? JSONArray ?: bad("parts")
                if (files.length() !in 1..MAX_PART_FILES) bad("parts")
                AppPart(clean(e.opt("name"), "parts", MAX_NAME), e.opt("api") as? Int ?: bad("parts"),
                    (0 until files.length()).map { fileName(files.opt(it) as? String ?: bad("parts"), "parts", "js", "html", "css", "woff2", "txt") })
            }.also { if (it.distinctBy { p -> p.name }.size != it.size) bad("parts") }
        }

        /** Pole `minApp` manifestu i wpisu w spisie: `4.7`; brak = pusty. */
        internal fun minApp(o: JSONObject): String =
            if (o.isNull("minApp")) "" else clean(o.opt("minApp"), "minApp", MAX_VERSION).also { if (!APP_VERSION.matches(it)) bad("minApp") }

        /** Ta aplikacja ([app]) jest za stara. */
        internal fun tooOld(minApp: String, app: String = Config.VERSION) = minApp.isNotEmpty() && compareVersions(app, minApp) < 0

        /** Pole `requires` manifestu i wpisu w spisie: lista `{ "name", "author" }`; bez autora – [author] tego rozszerzenia ([name]). */
        internal fun needs(o: JSONObject, name: String, author: String): List<Need> {
            val a = if (o.isNull("requires")) return emptyList() else o.opt("requires") as? JSONArray ?: bad("requires")
            if (a.length() > MAX_NEEDS) bad("requires")
            return (0 until a.length()).map { i ->
                val e = a.opt(i) as? JSONObject ?: bad("requires")
                Need(clean(e.opt("name"), "requires", MAX_NAME), if (e.isNull("author")) author else clean(e.opt("author"), "requires", MAX_NAME))
            }.distinctBy { it.id }.also { if (it.any { n -> n.id == idOf(author, name) }) bad("requires") }
        }

        /** Wpis czcionki sprawdza [ExtensionArchive.check]. */
        private fun font(value: String) = GoogleFonts.entry(value.trim()) ?: fileName(value, "fonts", "ttf", "otf", "ttc")

        /** Nazwa czcionki podanej tylko przez motyw. */
        private fun fontLabel(source: String, taken: Set<String>): String {
            val base = if (GoogleFonts.remote(source)) GoogleFonts.parse(source)?.label ?: visible(source).take(MAX_LABEL) else source.substringBeforeLast('.')
            return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base ($it)" }.first { it !in taken }
        }

        /** [trusted] = rozszerzenie z APK; tylko jego `canRemove` i `canDisable` są czytane (obce nie może zablokować swojego usunięcia ani wyłączenia).
         * [install] – przed instalacją: za stara aplikacja to pierwszy błąd, bo nowszego manifestu może nie rozumieć. */
        fun parse(text: String, trusted: Boolean = false, install: Boolean = false): ExtensionManifest {
            val o = try {
                JSONTokener(text.removePrefix("\uFEFF")).nextValue() as? JSONObject
            } catch (e: JSONException) {
                null
            } catch (e: StackOverflowError) {
                null
            } ?: throw ExtensionError("manifest_bad", detail = "json")
            val minApp = minApp(o)
            if (install && tooOld(minApp)) throw ExtensionError("app", detail = minApp)
            val name = clean(o.opt("name"), "name", MAX_NAME)
            val author = clean(o.opt("author"), "author", MAX_NAME)
            val v = o.opt("version")
            val version = clean(if (v is Number) v.toString() else v, "version", MAX_VERSION)
            val description = if (o.isNull("description")) "" else clean(o.opt("description"), "description", MAX_DESCRIPTION, required = false)
            fun allowed(field: String) = !trusted || o.isNull(field) || o.opt(field) as? Boolean ?: bad(field)
            val fonts = LinkedHashMap(items(o, "fonts", file = ::font))
            val hidden = LinkedHashSet<String>()
            val themeFonts = LinkedHashMap<String, String>()
            val themes = items(o, "themes", each = { theme, e ->
                if (!e.isNull("font")) {
                    val source = font(e.opt("font") as? String ?: bad("themes"))
                    themeFonts[theme] = fonts.entries.firstOrNull { it.value == source }?.key
                        ?: fontLabel(source, fonts.keys).also { fonts[it] = source; hidden.add(it) }
                }
            }) { fileName(it, "themes", "json") }
            val m = ExtensionManifest(
                name, author, version, description, allowed("canRemove"), allowed("canDisable"), themes, fonts,
                items(o, "syntax") { fileName(it, "syntax", "xml") },
                items(o, "snippets", unnamed = true) { fileName(it, "snippets", "json") }, items(o, "blocks", unnamed = true) { fileName(it, "blocks", "json") },
                themeFonts, hidden, tools(o), needs(o, name, author), parts(o), minApp,
            )
            if (m.empty) throw ExtensionError("manifest_empty")
            return m
        }

        /** Liczby w częściach po kropce (brakujące = 0); przy równych wersja z przyrostkiem „-…” jest starsza. */
        fun compareVersions(a: String, b: String): Int {
            val x = a.trim().substringBefore('-').split('.')
            val y = b.trim().substringBefore('-').split('.')
            for (i in 0 until maxOf(x.size, y.size)) {
                val c = natural(x.getOrElse(i) { "0" }, y.getOrElse(i) { "0" })
                if (c != 0) return c
            }
            val s = a.trim().substringAfter('-', "")
            val t = b.trim().substringAfter('-', "")
            return if (s.isEmpty() || t.isEmpty()) t.length.coerceAtMost(1) - s.length.coerceAtMost(1) else natural(s, t)
        }

        /** Ciągi cyfr jak liczby (bez przepełnienia), reszta leksykograficznie. */
        private fun natural(a: String, b: String): Int {
            val part = Regex("[0-9]+|[^0-9]+")
            val x = part.findAll(a).map { it.value }.toList()
            val y = part.findAll(b).map { it.value }.toList()
            for (i in 0 until minOf(x.size, y.size)) {
                var s = x[i]
                var t = y[i]
                if (s[0] in '0'..'9' && t[0] in '0'..'9') {
                    s = s.trimStart('0'); t = t.trimStart('0')
                    if (s.length != t.length) return s.length.compareTo(t.length)
                }
                val c = s.compareTo(t)
                if (c != 0) return c
            }
            return x.size.compareTo(y.size)
        }
    }
}
