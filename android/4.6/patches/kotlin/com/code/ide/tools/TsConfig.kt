package com.code.ide.tools

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File

/**
 * Pliki projektu według tsconfig.json albo jsconfig.json: `include`, `files`, `exclude` i `references` z dziedziczeniem (`extends`).
 * Resztę ustawień czyta sam Bun; tu chodzi tylko o to, które deklaracje `.d.ts` widzi projekt i które ustawienia dotyczą pliku.
 */
internal class TsConfig private constructor(val file: File, private val json: JSONObject, private val parents: List<TsConfig>) {
    /** Własna lista [key] albo odziedziczona, jako ścieżki bezwzględne; null = nigdzie jej nie ma. */
    private fun list(key: String): List<String>? {
        val own = json.optJSONArray(key) ?: return parents.asReversed().firstNotNullOfOrNull { it.list(key) }
        return (0 until own.length()).mapNotNull { own.opt(it) as? String }.map(::absolute)
    }

    private fun absolute(p: String): String = File(p.replace("\${configDir}", file.parent.orEmpty())).let { if (it.isAbsolute) it else File(file.parentFile, p) }
        .toPath().normalize().toString()

    private val include: List<String> get() = list("include") ?: if (list("files") == null) listOf(file.parent + "/**/*") else emptyList()

    val exclude: List<String> get() = list("exclude") ?: (listOf("node_modules", "bower_components", "jspm_packages") + listOfNotNull(outDir())).map(::absolute)

    private fun outDir(): String? = (json.optJSONObject("compilerOptions")?.opt("outDir") as? String)?.takeIf { it.isNotEmpty() }

    /** Wzorce `.d.ts`, które projekt widzi bez importu: same deklaracje z `include` i `files`. */
    fun declarations(): List<String> = (include.mapNotNull(::declaration) + list("files").orEmpty().filter { it.endsWith(DTS) }).distinct()

    private fun declaration(p: String): String? {
        val dir = p.substringBeforeLast('/'); val name = p.substringAfterLast('/')
        return when {
            name.endsWith(DTS) -> p
            name == "**" -> "$p/*$DTS"
            '*' in name || '?' in name -> if (name.endsWith("*") || SOURCE.containsMatchIn(name)) "$dir/*$DTS" else null
            SOURCE.containsMatchIn(name) || name.endsWith(".json") -> null
            else -> "$p/**/*$DTS"   // folder
        }
    }

    /** Czy [path] należy do projektu. */
    fun covers(path: String): Boolean = path in list("files").orEmpty() || include.any { matches(it, path) } && exclude.none { matches(it, path) }

    /** Projekty z `references`; puste, gdy ustawienia mają własne pliki (wtedy one są ważniejsze). */
    fun references(): List<File> {
        val all = json.optJSONArray("references") ?: return emptyList()
        if (json.optJSONArray("files")?.length() != 0 || json.has("include")) return emptyList()
        return (0 until all.length()).mapNotNull { all.optJSONObject(it)?.opt("path") as? String }.map { File(absolute(it)) }
            .map { if (it.isDirectory) File(it, "tsconfig.json") else it }.filter { it.isFile }
    }

    companion object {
        private const val DTS = ".d.ts"
        private const val MAX_FILE = 256 * 1024L
        private const val MAX_EXTENDS = 5
        private val SOURCE = Regex("\\.[cm]?[jt]sx?$")

        fun read(file: File, depth: Int = 0): TsConfig? {
            val json = try { if (file.length() > MAX_FILE) null else JSONObject(plain(file.readText())) } catch (e: java.io.IOException) { null } catch (e: JSONException) { null } ?: return null
            val from = when (val e = json.opt("extends")) { is String -> listOf(e); is JSONArray -> (0 until e.length()).mapNotNull { e.opt(it) as? String }; else -> emptyList() }
            val parents = if (depth >= MAX_EXTENDS) emptyList() else from.filter { it.startsWith(".") || it.startsWith("/") }.mapNotNull { p ->
                val f = if (p.startsWith("/")) File(p) else File(file.parentFile, p)
                listOf(f, File(f.path + ".json")).firstOrNull { it.isFile }?.let { read(it, depth + 1) }
            }
            return TsConfig(file.absoluteFile, json, parents)
        }

        /** Ustawienia dla pliku [path]: [config], a gdy tylko wskazuje inne projekty – ten, do którego plik należy. */
        fun of(config: File, path: File): File = read(config)?.references()?.firstOrNull { read(it)?.covers(path.path) == true } ?: config

        /** Wzorzec ze ścieżki tsconfig: `*`, `?`, `**`; sam folder obejmuje wszystko w środku. */
        fun matches(glob: String, path: String): Boolean {
            val re = StringBuilder(); var i = 0
            while (i < glob.length) when {
                glob.startsWith("**/", i) -> { re.append("(?:.*/)?"); i += 3 }
                glob.startsWith("**", i) -> { re.append(".*"); i += 2 }
                glob[i] == '*' -> { re.append("[^/]*"); i++ }
                glob[i] == '?' -> { re.append("[^/]"); i++ }
                else -> { re.append(Regex.escape(glob[i].toString())); i++ }
            }
            return Regex("$re(?:/.*)?").matches(path)
        }

        /** JSON bez komentarzy i przecinków przed nawiasem zamykającym; teksty zostają. */
        fun plain(text: String): String {
            val out = StringBuilder(text.length); var i = if (text.startsWith("\uFEFF")) 1 else 0
            while (i < text.length) {
                val c = text[i]
                when {
                    c == '"' -> {
                        val from = i++
                        while (i < text.length && text[i] != '"') i += if (text[i] == '\\') 2 else 1
                        i = minOf(i + 1, text.length)
                        out.append(text, from, i)
                    }
                    text.startsWith("//", i) -> i = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                    text.startsWith("/*", i) -> i = text.indexOf("*/", i + 2).let { if (it < 0) text.length else it + 2 }
                    else -> {
                        if (c == '}' || c == ']') {
                            val last = out.indexOfLast { !it.isWhitespace() }
                            if (last >= 0 && out[last] == ',') out.setLength(last)
                        }
                        out.append(c); i++
                    }
                }
            }
            return out.toString()
        }
    }
}
