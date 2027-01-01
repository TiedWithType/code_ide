package com.code.ide.tools

import android.content.Context
import com.code.ide.document.Document
import com.code.ide.extension.Extension
import com.code.ide.extension.ExtensionTool
import com.code.ide.extension.ExtensionsEngine
import com.code.ide.util.Prefs
import java.io.File
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Narzędzia z włączonych rozszerzeń: które działają dla składni, ich ustawienia i zapytanie do skryptu (umowa: android/tools/src/tool.ts). */
object ToolsEngine {
    /** Większych plików narzędzia nie dostają (znaki). */
    const val MAX_TEXT = 512 * 1024
    /** Program formatuje większe: 4 MB kodu w poniżej sekundy, bez sprawdzania typów i bez strony ze skryptami. */
    const val MAX_PROGRAM_TEXT = 4 * 1024 * 1024
    const val ON_SAVE = "toolsFormatOnSave"
    const val EXPAND = "expandMinified"
    const val CHECK = "toolsCheck"
    /** Składnie JavaScriptu i TypeScriptu z rozszerzeniem pliku: typy, reguły i „Uruchom”. */
    val SCRIPTS = mapOf("javascript" to "js", "typescript" to "ts", "jsx" to "jsx", "tsx" to "tsx")
    private const val MAX_CONFIG = 64 * 1024
    private const val MAX_PARENTS = 10

    class Tool(val extension: Extension, val tool: ExtensionTool) {
        val name get() = tool.name
        /** Zgoda na obecne skrypty i włączone. */
        val runs get() = extension.runs(tool.name)
        /** Nazwa workera: po zmianie plików albo ponownej instalacji – inna. */
        val key get() = extension.id + "/" + tool.name + "/" + extension.content.hashes[tool.name]
        /** Najdłuższy tekst do sformatowania. */
        /** Bun: sprawdza, formatuje i uruchamia kod. */
        val engine get() = tool.program != null && tool.check.isNotEmpty()
        /** Program bez składni: powłoka terminala. */
        val shell get() = tool.program != null && tool.check.isEmpty()
        val formatLimit get() = if (tool.program != null) MAX_PROGRAM_TEXT else MAX_TEXT
        fun value(s: ExtensionTool.Setting): Any = s.valid(extension.tool(tool.name).values[s.key])
    }

    /** Powłoka terminala z włączonego rozszerzenia; null = systemowa `sh`. */
    fun shell(c: Context): File? = all(c).firstOrNull { it.shell && it.runs }?.let { Programs.file(c, it.tool.program!!) }

    /** Bez narzędzi, których programu albo jego skryptów brakuje: instalację dokańcza się na stronie rozszerzenia. */
    fun all(c: Context): List<Tool> = ExtensionsEngine.active(c).flatMap { e -> e.manifest.tools.values.filter { it.program == null || e.complete && Programs.ready(c, it.program) }.map { Tool(e, it) } }

    fun formatters(c: Context, language: String) = all(c).filter { language in it.tool.format }
    fun checkers(c: Context, language: String) = all(c).filter { it.runs && language in it.tool.check }
    fun checksWhileTyping(c: Context) = Prefs.of(c).getBoolean(CHECK, true)

    /**
     * Czy [wants] (składnie formatowane albo sprawdzane) ma sens dla karty: nie w pustej ani w języku, którego nie zna żadne zainstalowane narzędzie.
     * Bez narzędzi – tak, bo wtedy przycisk podpowiada rozszerzenie; wyłączone narzędzie też się liczy.
     */
    fun suits(c: Context, d: Document, wants: (ExtensionTool) -> Set<String>): Boolean {
        if (d.textLength() == 0) return false
        val all = all(c).map { wants(it.tool) }.filter { it.isNotEmpty() }
        return all.isEmpty() || language(d, c).let { l -> all.any { l in it } }
    }

    fun language(d: Document, c: Context): String = (d.getSyntaxName() ?: "").lowercase(Locale.ROOT)

    /** Ustawienia projektu: najbliższy z plików [name], [name].json, .yaml, .yml w folderze [file] i wyżej; null = brak albo nieczytelny. */
    fun config(file: File?, name: String): Pair<String, String>? {
        var dir = file?.absoluteFile?.parentFile
        repeat(MAX_PARENTS + 1) {
            val d = dir ?: return null
            for (end in listOf("", ".json", ".yaml", ".yml")) {
                val f = File(d, name + end)
                try { if (f.isFile && f.length() <= MAX_CONFIG) return f.name to f.readText() } catch (e: Exception) { return null }
            }
            dir = d.parentFile
        }
        return null
    }

    /** Zapytanie dla [t]; ścieżkę [path] dostaje tylko program, skrypty nie; czyta plik ustawień projektu, więc poza wątkiem interfejsu. [start] = [end] – cały tekst. */
    fun request(t: Tool, text: String, language: String, name: String, path: String?, indent: String, tabSize: Int, start: Int, end: Int): JSONObject {
        val settings = JSONObject()
        for (s in t.tool.settings) settings.put(s.key, t.value(s).let { if (it is Collection<*>) JSONArray(it) else it })
        val config = t.tool.projectFile?.let { config(path?.let(::File), it) }
        return JSONObject().put("path", path.takeIf { t.tool.program != null }).put("text", text).put("language", language).put("name", name).put("indent", indent).put("tabSize", tabSize)
            .put("start", start).put("end", end).put("settings", settings).put("lang", Locale.getDefault().language)
            .put("config", config?.let { JSONObject().put("name", it.first).put("text", it.second) } ?: JSONObject.NULL)
    }
}
