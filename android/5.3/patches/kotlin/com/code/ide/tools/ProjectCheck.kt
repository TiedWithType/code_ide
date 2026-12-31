package com.code.ide.tools

import com.code.ide.files.AppStorageFileSystem
import com.code.ide.files.FolderWalk
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reguły i typy wszystkich plików JS i TS projektu Bunem. Reguły czytają dowiązania w folderze roboczym, a typy są sprawdzane spoza projektu, więc bez
 * zgody na ustawienia projektu jego konfiguracja nie zostanie znaleziona ani uruchomiona (dlatego same pliki konfiguracji ESLint są pomijane). Typy sprawdza jedno uruchomienie na każdy tsconfig.json.
 */
internal object ProjectCheck {
    const val MAX = 1000
    private const val MAX_SOURCES = 5000
    private const val MAX_SIZE = 256 * 1024L   // większe to złożone paczki, nie źródła
    private const val BATCH = 1 shl 20         // odpowiedź zawiera treść plików
    private const val BATCH_FILES = 400
    private const val MAX_CONFIGS = 20
    private val NAME = Regex("\\.([cm]?[jt]s|[jt]sx)$")
    private val MINIFIED = Regex("[.-]min\\.[cm]?js$")

    private class Source(val file: File, val path: String) {
        val ts = !path.endsWith("js") && !path.endsWith(".jsx")
        val text by lazy { file.readText().removePrefix("\uFEFF") }
    }

    /** `problems`: plik względem folderu, wiersz i kolumna od zera; `partial` – typy niepełne (błąd składni albo nieudane sprawdzenie). */
    fun run(r: JSONObject, dir: File, messages: Map<String, String>, exec: BunTool.Exec): JSONObject {
        val root = File(r.getString("path")).canonicalFile
        val work = dir.canonicalFile
        val configs = ArrayList<File>(); val sources = ArrayList<Source>()
        val whole = scan(root, configs, sources, r.optBoolean("storage"))
        val wanted = r.optJSONObject("settings")?.optString("types") ?: ""
        val types = if (wanted == "off") null else FutureTask(Callable { types(root, configs, sources, wanted != "ts", r.optJSONObject("settings"), work, exec) }).also { Thread(it, "bun-types").start() }
        val lint = try { lint(r, root, sources, work, messages, exec) } catch (e: Exception) { try { types?.get() } catch (_: Exception) { }; throw e }
        val typed = try { types?.get() } catch (e: java.util.concurrent.ExecutionException) { if (e.cause is IOException) Typed(emptyMap(), true, false) else throw e }

        val problems = JSONArray(); var more = !whole
        for (s in sources) {
            val errors = typed?.errors?.get(s.path).orEmpty(); val rules = lint[s.path].orEmpty()
            if (errors.isEmpty() && rules.isEmpty()) continue
            val modules = generateSequence(s.file.parentFile) { it.parentFile }.any { File(it, "node_modules").isDirectory }
            for (f in BunTool.merge(rules, BunTool.typeFound(errors, s.text, s.file, !s.ts, modules, messages), typed != null && (s.ts || typed.js)).sortedBy { it.start }) {
                if (problems.length() >= MAX) { more = true; break }
                val (line, column) = place(s.text, f.start)
                problems.put(JSONObject().put("file", s.path).put("line", line).put("column", column).put("severity", if (f.error) "error" else "warning").put("message", f.message).put("rule", f.rule))
            }
        }
        return JSONObject().put("problems", problems).put("files", sources.size).put("partial", typed?.partial == true).put("more", more)
    }

    /** Pliki projektu bez tego, co pomija szukanie, bez folderów z .gitignore i ([storage] = cała pamięć aplikacji) plików wewnętrznych; false = nie wszystkie. */
    private fun scan(root: File, configs: MutableList<File>, sources: MutableList<Source>, storage: Boolean): Boolean {
        val ignored = File(root, ".gitignore").takeIf { it.isFile && it.length() < MAX_SIZE }?.readLines().orEmpty().map { it.trim() }
            .filter { it.isNotEmpty() && it[0] !in "#!" && it.none { c -> c in "*?[" } }
        val anywhere = ignored.filter { '/' !in it.trimEnd('/') }.mapTo(HashSet()) { it.trimEnd('/') }; val exact = ignored.mapTo(HashSet()) { it.trim('/') }
        return FolderWalk.files(root, { f, path -> f.name in anywhere || path in exact || storage && AppStorageFileSystem.hidden(path) }) { f, path ->
            if (f.name == "tsconfig.json" || f.name == "jsconfig.json") configs.add(f)
            if (NAME.containsMatchIn(f.name) && !BunTool.LINT_CONFIG.matches(f.name) && !MINIFIED.containsMatchIn(f.name) && f.length() <= MAX_SIZE) sources.add(Source(f, path))
            sources.size < MAX_SOURCES
        }
    }

    // --- reguły --------------------------------------------------------------------------------------------------

    private fun lint(r: JSONObject, root: File, sources: List<Source>, work: File, messages: Map<String, String>, exec: BunTool.Exec): Map<String, List<BunTool.Found>> {
        val out = HashMap<String, List<BunTool.Found>>()
        val own = BunTool.usesOwnLint(r, root); val picked = BunTool.picked(r)
        var n = 0
        fun check(list: List<Source>, args: List<String>) {
            for (part in batches(list)) {
                val at = if (own) root else File(work, "lint" + n++).also { m -> for (s in part) link(File(m, s.path), s.file) }
                val answer = exec.run(listOf("lint", "--no-script", "-f", "json") + args + "--" + part.map { it.path }, at, null)
                val byPath = part.associateBy { it.path }
                val json = BunTool.answer(answer.output)
                if (json is JSONObject) {
                    fun source(name: String) = byPath[at.resolve(name).toRelativeString(at)]
                    for ((name, found) in BunTool.oxlint(json, messages) { source(it)?.text }) out[source(name)!!.path] = found
                    continue
                }
                val files = json as? JSONArray ?: run {
                    if (own) BunTool.reason(answer)?.let { throw BunTool.Refused(it) }   // zepsuta konfiguracja projektu
                    throw IOException("lint ${answer.code}")
                }
                for (i in 0 until files.length()) {
                    val o = files.getJSONObject(i)
                    val s = byPath[File(o.optString("filePath")).toRelativeString(at)] ?: continue
                    out[s.path] = BunTool.lintResults(o.optJSONArray("messages") ?: continue, s.text, s.ts, if (own) null else picked.toSet(), messages)
                }
            }
        }
        if (own) { check(sources, emptyList()); return out }
        val (ts, js) = sources.partition { it.ts }
        val (scripts, modules) = js.partition { BunTool.isScript(it.text, it.path, if (it.path.endsWith("x")) "jsx" else "javascript") }
        check(ts, BunTool.rules(picked, ts = true, script = false))
        check(scripts, BunTool.rules(picked, ts = false, script = true) + listOf("--parser-options", "sourceType:script"))
        val first = HashMap(out)
        val broken = scripts.filter { s -> out[s.path].orEmpty().any { it.error && it.rule == null } }   // np. await poza funkcją
        check(modules + broken, BunTool.rules(picked, ts = false, script = false))
        for (s in broken) if (out[s.path].orEmpty().any { it.error && it.rule == null }) out[s.path] = first.getValue(s.path)
        return out
    }

    private fun batches(list: List<Source>): List<List<Source>> {
        val out = ArrayList<ArrayList<Source>>(); var size = 0L
        for (s in list) {
            val n = s.file.length()
            if (out.isEmpty() || size + n > BATCH || out.last().size >= BATCH_FILES) { out.add(ArrayList()); size = 0 }
            out.last().add(s); size += n
        }
        return out
    }

    private fun link(at: File, to: File) { at.parentFile?.mkdirs(); Files.createSymbolicLink(at.toPath(), to.toPath()) }

    // --- typy ----------------------------------------------------------------------------------------------------

    /** [js] – typy sprawdzono także we wszystkich plikach JS, więc reguły o nieznanych nazwach są zbędne. */
    private class Typed(val errors: Map<String, List<BunTool.TypeError>>, val partial: Boolean, val js: Boolean)

    private fun types(root: File, found: List<File>, sources: List<Source>, checkJs: Boolean, settings: JSONObject?, work: File, exec: BunTool.Exec): Typed {
        val out = LinkedHashMap<String, LinkedHashMap<String, BunTool.TypeError>>()
        var partial = false; var n = 0
        fun check(project: File?, settings: (Set<String>) -> JSONObject) {
            val from = project ?: File(root, "tsconfig.json"); val copy = File(work, "types${n++}")
            BunTool.modules(from, copy)   // `types` z tsconfig.json szuka paczek od miejsca ustawień
            val at = File(copy, from.path).apply { parentFile?.mkdirs() }
            val (output, checked) = BunTool.compile(project, at, work, exec, settings) ?: run { partial = true; return }
            if (!checked) partial = true
            for (e in BunTool.typeErrors(output)) out.getOrPut(File(work, "x").toPath().resolveSibling(e.path).normalize().toFile().toRelativeString(root)) { LinkedHashMap() }["${e.line}:${e.column}:${e.code}"] = e   // plik w dwóch projektach: raz
        }
        val configs = configs(root, found, sources)
        for (c in configs) check(c.file) { removed ->
            JSONObject().put("extends", c.file.path).put("compilerOptions", BunTool.options(c.file, false, removed).also { BunTool.nulls(it, false, settings) }).put("files", JSONArray(c.files))
                .put("include", JSONArray(c.include)).put("exclude", JSONArray(c.exclude)).put("references", JSONArray())
        }
        if (configs.isEmpty()) for ((ts, list) in sources.groupBy { it.ts }) {
            if (!ts && !checkJs) continue
            check(null) { removed ->
                val o = BunTool.options(null, !ts, removed)
                if (!ts) o.put("allowJs", true).put("checkJs", true).put("noImplicitAny", false)
                BunTool.nulls(o, !ts, settings)
                JSONObject().put("compilerOptions", o).put("files", JSONArray(list.map { it.file.path })).put("include", JSONArray())
            }
        }
        return Typed(out.mapValues { it.value.values.toList() }, partial, configs.isEmpty() && checkJs)
    }

    /** Projekty do sprawdzenia: z folderu albo wyżej, potem od góry te z podfolderów, które mają pliki spoza poprzednich. */
    private fun configs(root: File, found: List<File>, sources: List<Source>): List<TsConfig> {
        val near = BunTool.settings(File(root, "x"))
        val all = found.groupBy { it.parentFile }.map { (_, l) -> l.maxBy { it.name } }.sortedBy { it.path.count { c -> c == '/' } }   // tsconfig przed jsconfig
        val out = ArrayList<TsConfig>(); var left = sources.map { it.file.path }
        for (c in (listOfNotNull(near) + all).distinct()) {
            val projects = TsConfig.read(c)?.projects() ?: continue
            val rest = left.filter { path -> projects.none { it.covers(path) } }
            if (c == near || rest.size < left.size) out.addAll(projects)
            left = rest
        }
        return out.distinctBy { it.file }.take(MAX_CONFIGS)
    }

    private fun place(text: String, at: Int): Pair<Int, Int> {
        var line = 0; var start = 0; var i = 0
        while (i < at) {
            val c = text[i++]
            if (c == '\n' || c == '\r' && text.getOrNull(i) != '\n') { line++; start = i }
        }
        return line to at - minOf(start, at)
    }
}
