package com.code.ide.extension

import com.code.ide.util.Config
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Wpis `tools` manifestu: skrypty, które formatują albo sprawdzają tekst (umowa: android/tools/src/tool.ts, uruchamia je [com.code.ide.tools.ToolHost]).
 * [run] – skrypty uruchamia program z rozszerzenia Bun, na polecenie aplikacji ([com.code.ide.tools.GitTool]). [program] zamiast skryptów – plik do pobrania ([com.code.ide.tools.Programs]) i [scripts], które go uruchamiają ([com.code.ide.tools.Bun]). [json] – cały wpis, do zapisu manifestu bez zmian.
 */
class ExtensionTool(val name: String, private val source: String?, /** składnie, które formatuje */ val format: Set<String>, /** składnie, które sprawdza */ val check: Set<String>,
                    /** czyta ustawienia projektu: najbliższy plik `.<nazwa>rc` */ val project: Boolean, private val libraries: List<Library>, val settings: List<Setting>, val json: JSONObject,
                    val program: Program? = null, /** opisy błędów programu: język → reguła, kod albo treść → tłumaczenie */ val messages: Map<String, Map<String, String>> = emptyMap(),
                    /** puste przy programie = manifest sprzed 4.5, program nie ruszy */ val scripts: List<String> = emptyList(), val run: Boolean = false) {
    /** Działa z uprawnieniami aplikacji, więc tylko z podpisu Code IDE. */
    val native get() = program != null || run

    /** [languages] puste = potrzebny zawsze. */
    class Library(val source: String, val languages: Set<String>)

    /** Plik wykonywalny i jego wymagania ([cpu] – `Features` w /proc/cpuinfo). ZIP z jednym plikiem: [size] i [sha256] dotyczą ZIP-a, [unpacked] – programu. */
    class Program(val version: String, val url: String, val size: Long, val unpacked: Long, val sha256: String, val abi: String, val cpu: Set<String>)

    /** Napis w językach interfejsu. */
    class Text(private val texts: Map<String, String>) {
        operator fun get(language: String): String = texts[language] ?: texts["en"] ?: texts.values.first()
    }

    enum class Type { SWITCH, CHOICE, LIST }

    /** Ustawienie na ekranie Narzędzia; wartość: Boolean, id z [values] albo lista id. */
    class Setting(val key: String, val type: Type, val name: Text, val summary: Text?, val values: List<Pair<String, Text>>, val default: Any) {
        /** [value], jeśli pasuje do manifestu (po aktualizacji mogło zniknąć), inaczej domyślna; lista – w kolejności manifestu. */
        fun valid(value: Any?): Any = when (type) {
            Type.SWITCH -> value as? Boolean ?: default
            Type.CHOICE -> values.firstOrNull { it.first == value }?.first ?: default
            Type.LIST -> (value as? Collection<*>)?.let { on -> values.map { it.first }.filter { it in on } } ?: default
        }
    }

    /** Pliki w folderze tools, bez powtórzeń. */
    val files: List<String> = (libraries.map { it.source } + listOfNotNull(source) + scripts).distinct()

    /** Pliki dla składni [language] w kolejności ładowania: biblioteki, potem [source]. */
    fun files(language: String): List<String> = (libraries.filter { it.languages.isEmpty() || language in it.languages }.map { it.source } + listOfNotNull(source)).distinct()

    /** Nazwa pliku ustawień projektu; null – narzędzie ich nie czyta. */
    val projectFile: String? get() = if (project) "." + name.lowercase(Locale.ROOT) + "rc" else null

    companion object {
        const val MAX_TOOLS = 4
        private const val MAX_LIBRARIES = 30
        private const val MAX_SETTINGS = 20
        private const val MAX_VALUES = 200
        private const val MAX_TEXT = 80
        private const val MAX_SUMMARY = 200
        private const val MAX_MESSAGES = 500
        private val ID = Regex("[A-Za-z0-9][A-Za-z0-9_.+/@-]{0,59}")
        /** Tworzy nazwę pliku ustawień, więc bez ukośników i odstępów. */
        private val NAME = Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,39}")
        /** Programy tylko z wydań właściciela aplikacji: obce rozszerzenie nie podstawi własnego pliku wykonywalnego. */
        private val PROGRAM_URL = Regex(Regex.escape(Config.PROGRAMS) + "[A-Za-z0-9_.-]+/releases/download/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")
        /** Trafiają do folderu programów obok `bin`, `home` i sum SHA-256, więc zawsze z rozszerzeniem. */
        private val SCRIPT = Regex("[a-z][a-z0-9_-]{0,39}\\.(js|sh)")
        private const val MAX_SCRIPTS = 5
        private val SHA256 = Regex("[0-9a-f]{64}")
        const val MAX_PROGRAM = 512L shl 20
        /** Ten sam błąd co reszta manifestu. */
        private fun bad(): Nothing = throw ExtensionError("manifest_bad", detail = "tools")

        private fun <T> list(o: JSONObject, key: String, max: Int, item: (Any?) -> T): List<T> {
            if (o.isNull(key)) return emptyList()
            val a = o.opt(key) as? JSONArray ?: bad()
            if (a.length() > max) bad()
            return (0 until a.length()).map { item(a.opt(it)) }
        }

        private fun id(v: Any?): String = (v as? String)?.takeIf(ID::matches) ?: bad()
        private fun languages(o: JSONObject, key: String) = list(o, key, MAX_VALUES, ::id).mapTo(LinkedHashSet()) { it.lowercase(Locale.ROOT) }
        private fun flag(o: JSONObject, key: String) = !o.isNull(key) && (o.opt(key) as? Boolean ?: bad())

        private fun text(v: Any?, max: Int): Text {
            fun one(s: Any?) = ExtensionManifest.visible(s as? String ?: bad()).also { if (it.isEmpty() || it.length > max) bad() }
            if (v !is JSONObject) return Text(mapOf("en" to one(v)))
            return Text(v.keys().asSequence().associateWith { one(v.opt(it)) }.ifEmpty { bad() })
        }

        private fun setting(o: JSONObject): Setting {
            val type = Type.values().firstOrNull { it.name.lowercase(Locale.ROOT) == o.opt("type") } ?: bad()
            val values = list(o, "values", MAX_VALUES) { v -> (v as? JSONObject ?: bad()).let { id(it.opt("id")) to text(it.opt("name"), MAX_TEXT) } }
            val ids = values.map { it.first }
            if (ids.toSet().size != ids.size || ids.isEmpty() != (type == Type.SWITCH)) bad()
            val default: Any = when (type) {
                Type.SWITCH -> o.opt("default") as? Boolean ?: bad()
                Type.CHOICE -> id(o.opt("default")).also { if (it !in ids) bad() }
                Type.LIST -> list(o, "default", MAX_VALUES, ::id).toSet().let { on -> if (ids.containsAll(on)) ids.filter { it in on } else bad() }
            }
            return Setting(id(o.opt("key")), type, text(o.opt("name"), MAX_TEXT), if (o.isNull("summary")) null else text(o.opt("summary"), MAX_SUMMARY), values, default)
        }

        private fun program(o: JSONObject): Program {
            fun size(key: String) = ((o.opt(key) as? Number)?.toLong() ?: 0).also { if (it !in 1..MAX_PROGRAM) bad() }
            return Program(id(o.opt("version")), (o.opt("url") as? String)?.takeIf { PROGRAM_URL.matches(it) && ".." !in it } ?: bad(), size("size"), size("unpacked"),
                (o.opt("sha256") as? String)?.takeIf(SHA256::matches) ?: bad(), id(o.opt("abi")), list(o, "cpu", MAX_SETTINGS, ::id).toSet())
        }

        private fun messages(o: JSONObject): Map<String, Map<String, String>> {
            if (o.isNull("messages")) return emptyMap()
            fun entries(v: Any?, max: Int) = (v as? JSONObject ?: bad()).let { m -> if (m.length() > max) bad(); m.keys().asSequence().associateWith { m.opt(it) } }
            return entries(o.opt("messages"), 20).mapValues { (_, texts) ->
                entries(texts, MAX_MESSAGES).mapValues { (_, t) -> (t as? String)?.takeIf { it.isNotBlank() && it.length <= MAX_SUMMARY } ?: bad() }
            }
        }

        /** [file] sprawdza nazwę pliku. Rzuca [ExtensionError]. */
        fun parse(o: JSONObject, file: (String) -> String): ExtensionTool {
            val name = (o.opt("name") as? String)?.takeIf(NAME::matches) ?: bad()
            fun source(e: JSONObject) = file(e.opt("source") as? String ?: bad())
            val format = languages(o, "format"); val check = languages(o, "check")
            val program = if (o.isNull("program")) null else program(o.opt("program") as? JSONObject ?: bad())
            val run = !o.isNull("run")
            if (run && (o.opt("run") != "bun" || program != null || format.isNotEmpty() || check.isNotEmpty() || !o.isNull("messages") || !o.isNull("settings"))) bad()
            if (if (program == null && !run) format.isEmpty() && check.isEmpty() else !o.isNull("source") || !o.isNull("libraries") || !o.isNull("project")) bad()
            if (program == null && (!o.isNull("messages") || !run && !o.isNull("scripts"))) bad()
            val settings = list(o, "settings", MAX_SETTINGS) { setting(it as? JSONObject ?: bad()) }
            if (settings.distinctBy { it.key }.size != settings.size) bad()
            // program z tym ustawieniem uruchamia konfigurację otwartego projektu: włącza je tylko użytkownik
            if (program != null && settings.any { it.key == "project" && it.default != false }) bad()
            return ExtensionTool(name, if (program == null && !run) source(o) else null, format, check, flag(o, "project"),
                list(o, "libraries", MAX_LIBRARIES) { e -> (e as? JSONObject ?: bad()).let { Library(source(it), languages(it, "for")) } }, settings, o, program, messages(o),
                list(o, "scripts", MAX_SCRIPTS) { (it as? String)?.takeIf(SCRIPT::matches) ?: bad() }, run)
        }
    }
}
