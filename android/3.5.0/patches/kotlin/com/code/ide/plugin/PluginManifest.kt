package com.code.ide.plugin

import com.code.ide.util.GoogleFonts
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.security.MessageDigest
import java.util.Locale

/** Powód odrzucenia pluginu: [key] tekstu, [file] którego dotyczy, [detail] (pole, limit, nazwa). */
class PluginError(val key: String, val file: String = "", val detail: String = "") : java.io.IOException(key)

/** manifest.json pluginu; w mapach etykieta → goła nazwa pliku (bez folderu) albo wpis `google:`/`nerdfonts:`. */
class PluginManifest(
    val name: String,
    val author: String,
    val version: String,
    val description: String,
    /** false tylko w pluginach z APK: bez przycisku usuwania / bez przełącznika (zawsze włączony) */
    val canDelete: Boolean,
    val canDisable: Boolean,
    val themes: Map<String, String>,
    val fonts: Map<String, String>,
    val syntax: Map<String, String>,
    val snippets: List<String>,
    val blocks: List<String>,
) {
    val id: String get() = idOf(author, name)

    fun files(): List<String> = (themes.values.map { "themes/$it" } + fonts.values.filterNot(GoogleFonts::remote).map { "fonts/$it" } +
        syntax.values.map { "syntax/$it" } + snippets.map { "snippets/$it" } + blocks.map { "blocks/$it" }).distinct()

    val empty: Boolean get() = themes.isEmpty() && fonts.isEmpty() && syntax.isEmpty() && snippets.isEmpty() && blocks.isEmpty()

    /** Bez elementów [skip]: `<pole>/<etykieta albo nazwa pliku>`. */
    fun without(skip: Set<String>): PluginManifest {
        if (skip.isEmpty()) return this
        fun map(field: String, m: Map<String, String>) = m.filterKeys { "$field/$it" !in skip }
        return PluginManifest(name, author, version, description, canDelete, canDisable, map("themes", themes), map("fonts", fonts), map("syntax", syntax),
            snippets.filter { "snippets/$it" !in skip }, blocks.filter { "blocks/$it" !in skip })
    }

    fun toJson(): String {
        val o = JSONObject().put("name", name).put("author", author).put("version", version)
        if (description.isNotEmpty()) o.put("description", description)
        if (!canDelete) o.put("canDelete", false)
        if (!canDisable) o.put("canDisable", false)
        for ((key, map) in listOf("themes" to themes, "fonts" to fonts, "syntax" to syntax))
            if (map.isNotEmpty()) o.put(key, JSONObject().apply { map.forEach { put(it.key, it.value) } })
        for ((key, list) in listOf("snippets" to snippets, "blocks" to blocks))
            if (list.isNotEmpty()) o.put(key, JSONArray(list))
        return o.toString(2)
    }

    companion object {
        internal const val MAX_NAME = 80
        internal const val MAX_VERSION = 20
        internal const val MAX_DESCRIPTION = 500
        private const val MAX_LABEL = 80
        private const val MAX_FILE_NAME = 100

        /** Sterujące, niewidoczne (też kierunkowe, zerowej szerokości) i podziały linii: pozwalałyby podszyć się pod inną nazwę na liście. */
        internal val HIDDEN = Regex("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]")
        private val SPACES = Regex("[\\s\\p{Z}]+")

        /** Tożsamość = autor + nazwa. Skrót, bo slug gubi znaki spoza łacinki i nie rozdziela autora od nazwy. */
        fun idOf(author: String, name: String): String {
            val a = author.trim().lowercase(Locale.ROOT)
            val n = name.trim().lowercase(Locale.ROOT)
            val slug = "$a $n".replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).trimEnd('-')
            val hash = MessageDigest.getInstance("SHA-256").digest("$a\u0000$n".toByteArray())
            return slug.ifEmpty { "plugin" } + "-" + hash.take(4).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        }

        /** Jedna linia bez niewidocznych znaków i podwójnych spacji. */
        internal fun visible(s: String) = s.replace(SPACES, " ").replace(HIDDEN, "").replace(SPACES, " ").trim()

        private fun clean(value: Any?, field: String, max: Int, required: Boolean = true): String {
            if (value !is String) throw PluginError("manifest_bad", detail = field)
            val s = visible(value)
            if (s.length > max || required && s.isEmpty()) throw PluginError("manifest_bad", detail = field)
            return s
        }

        private fun fileName(value: String, folder: String, vararg extensions: String): String {
            val n = value.removePrefix("$folder/")
            if (n.isEmpty() || n.length > MAX_FILE_NAME || n.startsWith(".") || ".." in n || n.any { it == '/' || it == '\\' } || HIDDEN.containsMatchIn(n))
                throw PluginError("name_bad", value)
            if (n.substringAfterLast('.', "").lowercase(Locale.ROOT) !in extensions) throw PluginError("file_type", "$folder/$n")
            return n
        }

        private fun map(o: JSONObject, field: String, file: (String) -> String): Map<String, String> {
            if (o.isNull(field)) return emptyMap()
            val m = o.opt(field) as? JSONObject ?: throw PluginError("manifest_bad", detail = field)
            val out = LinkedHashMap<String, String>()
            for (key in m.keys()) {
                val label = clean(key, field, MAX_LABEL)
                val value = m.opt(key) as? String ?: throw PluginError("manifest_bad", detail = field)
                if (out.put(label, file(value)) != null) throw PluginError("manifest_bad", detail = field)
            }
            return out
        }

        private fun list(o: JSONObject, field: String): List<String> {
            if (o.isNull(field)) return emptyList()
            val a = o.opt(field) as? JSONArray ?: throw PluginError("manifest_bad", detail = field)
            val out = (0 until a.length()).map { fileName(a.opt(it) as? String ?: throw PluginError("manifest_bad", detail = field), field, "json") }
            if (out.size != out.toSet().size) throw PluginError("manifest_bad", detail = field)
            return out
        }

        /** [trusted] = plugin z APK; tylko jego `canDelete` i `canDisable` są czytane (obcy nie może zablokować swojego usunięcia ani wyłączenia). */
        fun parse(text: String, trusted: Boolean = false): PluginManifest {
            val o = try {
                JSONTokener(text.removePrefix("\uFEFF")).nextValue() as? JSONObject
            } catch (e: JSONException) {
                null
            } catch (e: StackOverflowError) {
                null
            } ?: throw PluginError("manifest_bad", detail = "json")
            val name = clean(o.opt("name"), "name", MAX_NAME)
            val author = clean(o.opt("author"), "author", MAX_NAME)
            val v = o.opt("version")
            val version = clean(if (v is Number) v.toString() else v, "version", MAX_VERSION)
            val description = if (o.isNull("description")) "" else clean(o.opt("description"), "description", MAX_DESCRIPTION, required = false)
            fun allowed(field: String) = !trusted || o.isNull(field) || o.opt(field) as? Boolean ?: throw PluginError("manifest_bad", detail = field)
            val m = PluginManifest(
                name, author, version, description, allowed("canDelete"), allowed("canDisable"),
                map(o, "themes") { fileName(it, "themes", "json") },
                map(o, "fonts") {
                    if (GoogleFonts.remote(it.trim())) it.trim() else fileName(it, "fonts", "ttf", "otf", "ttc")   // wpis sprawdza PluginArchive.check
                },
                map(o, "syntax") { fileName(it, "syntax", "xml") },
                list(o, "snippets"), list(o, "blocks"),
            )
            if (m.empty) throw PluginError("manifest_empty")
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
