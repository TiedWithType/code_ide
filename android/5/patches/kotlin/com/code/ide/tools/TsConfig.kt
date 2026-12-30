package com.code.ide.tools

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File

/**
 * Pliki projektu według tsconfig.json albo jsconfig.json: `include`, `files`, `exclude` i `references` z dziedziczeniem (`extends`).
 * Resztę ustawień czyta sam Bun; tu chodzi tylko o to, które deklaracje `.d.ts` widzi projekt i które ustawienia dotyczą pliku.
 */
internal class TsConfig private constructor(val file: File, private val json: JSONObject, private val parents: List<TsConfig>, /** `${configDir}`: folder ustawień, które dziedziczą. */ private val base: String) {
    /** Własna lista [key] albo odziedziczona, jako ścieżki bezwzględne; null = nigdzie jej nie ma. */
    private fun list(key: String): List<String>? {
        val own = json.optJSONArray(key) ?: return parents.asReversed().firstNotNullOfOrNull { it.list(key) }
        return (0 until own.length()).mapNotNull { own.opt(it) as? String }.map(::absolute)
    }

    private fun absolute(p: String): String = File(p.replace(DIR, base)).let { if (it.isAbsolute) it else File(file.parentFile, p) }
        .toPath().normalize().toString()

    // zawsze jawne: domyślne „wszystkie pliki” liczy się od pliku, który dziedziczy, czyli od kopii ustawień w folderze roboczym
    val include: List<String> by lazy { list("include") ?: if (list("files") == null) listOf(file.parent + "/**/*") else emptyList() }
    val files: List<String> by lazy { list("files").orEmpty() }
    val exclude: List<String> by lazy { list("exclude") ?: (listOf("node_modules", "bower_components", "jspm_packages") + listOfNotNull(outDir())).map(::absolute) }

    private fun outDir(): String? = (json.optJSONObject("compilerOptions")?.opt("outDir") as? String)?.takeIf { it.isNotEmpty() }

    /** Wzorce `.d.ts`, które projekt widzi bez importu: same deklaracje z `include` i `files`. */
    fun declarations(): List<String> = (include.mapNotNull(::declaration) + files.filter { it.endsWith(DTS) }).distinct()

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

    private val inside by lazy { include.map(::pattern) }
    private val outside by lazy { exclude.map(::pattern) }

    /** Czy [path] należy do projektu. */
    fun covers(path: String): Boolean = path in files || inside.any { it.matches(path) } && outside.none { it.matches(path) }

    /** Ustawienia kompilatora z `${configDir}` już zamienionym na folder: w kopii w folderze roboczym znaczyłoby coś innego. */
    fun directed(): JSONObject {
        val out = JSONObject()
        for (p in parents) p.directed().let { o -> for (k in o.keys()) out.put(k, o.get(k)) }
        val own = json.optJSONObject("compilerOptions") ?: return out
        for (k in own.keys()) if (DIR in JSONObject().put("v", own.get(k)).toString()) out.put(k, resolved(own.get(k))) else out.remove(k)
        return out
    }

    private fun resolved(v: Any): Any = when (v) {
        is String -> if (DIR in v) absolute(v) else v
        is JSONArray -> JSONArray((0 until v.length()).map { resolved(v.get(it)) })
        is JSONObject -> JSONObject().also { o -> for (k in v.keys()) o.put(k, resolved(v.get(k))) }
        else -> v
    }

    /** Projekty do sprawdzenia zamiast tego: z `references`, także pośrednio, gdy ustawienia nie mają własnych plików; inaczej on sam. */
    fun projects(depth: Int = 0): List<TsConfig> {
        val all = if (depth >= MAX_EXTENDS) emptyList() else references().mapNotNull { read(it) }
        return if (all.isEmpty()) listOf(this) else all.flatMap { it.projects(depth + 1) }.distinctBy { it.file }
    }

    /** Projekty z `references`; puste, gdy ustawienia mają własne pliki (wtedy one są ważniejsze). */
    fun references(): List<File> {
        val all = json.optJSONArray("references") ?: return emptyList()
        if (include.isNotEmpty() || files.isNotEmpty()) return emptyList()
        return (0 until all.length()).mapNotNull { all.optJSONObject(it)?.opt("path") as? String }.map { File(absolute(it)) }
            .map { if (it.isDirectory) File(it, "tsconfig.json") else it }.filter { it.isFile }
    }

    companion object {
        private const val DTS = ".d.ts"
        private const val DIR = "\${configDir}"
        private const val MAX_FILE = 256 * 1024L
        private const val MAX_EXTENDS = 5
        private val SOURCE = Regex("\\.[cm]?[jt]sx?$")

        fun read(file: File, depth: Int = 0, base: String = file.absoluteFile.parent.orEmpty()): TsConfig? {
            val json = try { if (file.length() > MAX_FILE) null else JSONObject(plain(file.readText())) } catch (e: java.io.IOException) { null } catch (e: JSONException) { null } ?: return null
            val from = when (val e = json.opt("extends")) { is String -> listOf(e); is JSONArray -> (0 until e.length()).mapNotNull { e.opt(it) as? String }; else -> emptyList() }
            val parents = if (depth >= MAX_EXTENDS) emptyList() else from.filter { it.startsWith(".") || it.startsWith("/") }.mapNotNull { p ->
                val f = if (p.startsWith("/")) File(p) else File(file.parentFile, p)
                listOf(f, File(f.path + ".json")).firstOrNull { it.isFile }?.let { read(it, depth + 1, base) }
            }
            return TsConfig(file.absoluteFile, json, parents, base)
        }

        /** Ustawienia dla pliku [path]: [config], a gdy tylko wskazuje inne projekty – ten, do którego plik należy. */
        fun of(config: File, path: File): File = read(config)?.projects()?.firstOrNull { it.covers(path.path) }?.file ?: config

        /** Wzorzec ze ścieżki tsconfig: `*`, `?`, `**`; sam folder obejmuje wszystko w środku. */
        private fun pattern(glob: String): Regex {
            val re = StringBuilder(); var i = 0
            while (i < glob.length) when {
                glob.startsWith("**/", i) -> { re.append("(?:.*/)?"); i += 3 }
                glob.startsWith("**", i) -> { re.append(".*"); i += 2 }
                glob[i] == '*' -> { re.append("[^/]*"); i++ }
                glob[i] == '?' -> { re.append("[^/]"); i++ }
                else -> { re.append(Regex.escape(glob[i].toString())); i++ }
            }
            return Regex("$re(?:/.*)?")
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
