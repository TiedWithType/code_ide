package com.code.ide.tools

import android.content.Context
import android.system.OsConstants
import com.code.ide.files.AppSpace
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Sprawdzanie i formatowanie Bunem; zapytanie i odpowiedź jak w skryptach narzędzi (android/tools/src/tool.ts).
 * `lint` i `fmt` dostają tekst przez stdin. `check` czyta tylko pliki, więc niezapisany tekst trafia do kopii w pamięci podręcznej aplikacji
 * ([types]), a importy prowadzą do prawdziwego projektu; w folderze użytkownika nic nie powstaje.
 * Konfiguracja ESLint i Prettiera projektu może uruchamiać kod, dlatego czytana jest dopiero po włączeniu ustawienia `project`.
 */
object BunTool {
    /** Metoda [run]: problemy całego folderu `path` ([ProjectCheck]). */
    const val PROJECT = "project"
    /** Metoda [run]: tekst po bezpiecznych poprawkach reguł ([Problem.Fix.safe]); odpowiedź jak z `format`. */
    const val FIX = "fix"

    /** Uruchamia Buna: argumenty, folder, wejście. */
    internal fun interface Exec { fun run(args: List<String>, dir: File, input: String?): Bun.Result }

    private class Work(val done: (ToolHost.Answer) -> Unit) : ToolHost.Job, Runnable {
        private val processes = ArrayList<Process>()
        val id = System.nanoTime().toString()
        @Volatile var why = ""
            private set

        @Synchronized fun add(p: Process) { processes.add(p); if (why.isNotEmpty()) p.destroyForcibly() }
        @Synchronized private fun stop(reason: String) {
            if (why.isNotEmpty()) return
            why = reason
            processes.forEach { it.destroyForcibly() }
            threads.execute(::end)
        }
        /** Także procesy zostawione przez konfigurację projektu: trzymałyby wyjście, a z nim to sprawdzanie. */
        fun end() = Bun.signal(id, OsConstants.SIGKILL)
        /** Limit czasu. */
        override fun run() = stop("timeout")
        override fun cancel() = stop("cancelled")
    }

    private val threads = Executors.newCachedThreadPool { Thread(it, "bun-tool").apply { isDaemon = true } }
    private val number = AtomicInteger()

    fun run(context: Context, t: ToolsEngine.Tool, method: String, limit: Long, request: () -> JSONObject, done: (ToolHost.Answer) -> Unit): ToolHost.Job {
        val c = context.applicationContext
        val work = Work(done)
        Ui.main.postDelayed(work, limit)
        threads.execute {
            val folder = File(c.cacheDir, "bun-check")
            val n = number.incrementAndGet()
            if (n == 1) AppSpace.delete(folder)   // po zabitej aplikacji; w kopii są dowiązania do node_modules projektu
            val dir = File(folder, n.toString())
            val value = try {
                dir.mkdirs()
                val program = t.tool.program ?: throw IOException()
                val exec = Exec { args, at, input ->
                    if (work.why.isNotEmpty()) throw IOException(work.why)
                    Bun.finish(Bun.start(c, Programs.file(c, program), args, at, merge = false, env = mapOf(Bun.MARK to work.id)).also(work::add), input)
                }
                val r = request()
                if (path(r)?.startsWith(c.cacheDir) == true) r.remove("path")   // kopia pliku z innej aplikacji: bez projektu obok
                val messages = t.tool.messages[r.optString("lang")].orEmpty()
                when (method) {
                    "format" -> format(r, dir, messages, exec)
                    PROJECT -> ProjectCheck.run(r, dir, messages, exec)
                    FIX -> fix(r, dir, exec)
                    else -> check(r, dir, messages, exec)
                }
            } catch (e: Refused) { JSONObject().put("error", e.message)
            } catch (e: Exception) { if (work.why.isEmpty()) AppLog.w("CodeIDE", "BunTool", e); null } finally { work.end(); AppSpace.delete(dir) }
            Ui.main.post {
                Ui.main.removeCallbacks(work)
                done(if (value == null || work.why.isNotEmpty()) ToolHost.Answer(null, work.why.ifEmpty { "script" }) else ToolHost.Answer(value))
            }
        }
        return work
    }

    private val SCRIPT = ToolsEngine.SCRIPTS.keys
    private val EXTENSIONS = ToolsEngine.SCRIPTS + mapOf("markdown" to "md", "css-plus" to "pcss")

    /** Nazwa, po której Bun rozpozna składnię; prawdziwa tylko wtedy, gdy zmienia wynik. */
    private fun fileName(r: JSONObject): String {
        val name = r.optString("name"); val language = r.optString("language")
        if (language == "json" && name in setOf("package.json", "package-lock.json", "composer.json")) return name
        val end = if (language in SCRIPT) Regex("(\\.d)?\\.[cm]?[jt]s$").find(name)?.value?.takeIf { (it.endsWith("ts")) == (language == "typescript") && language in setOf("javascript", "typescript") } else null
        return "file" + (end ?: "." + (EXTENSIONS[language] ?: language))
    }

    // --- ustawienia projektu -------------------------------------------------------------------------------------

    internal val LINT_CONFIG = Regex("eslint\\.config\\.[cm]?[jt]s|\\.eslintrc(\\..+)?|\\.oxlintrc\\.jsonc?|oxlint\\.config\\.ts")
    private val FMT_CONFIG = Regex("prettier\\.config\\.[cm]?[jt]s|\\.prettierrc(\\..+)?|\\.oxfmtrc\\.jsonc?|\\.editorconfig")
    private const val MAX_PARENTS = 20

    internal fun parents(file: File) = generateSequence(file.absoluteFile.parentFile) { it.parentFile }.take(MAX_PARENTS)

    /** Plik, którego ustawień projektu użyć: włączone ustawienie i konfiguracja w folderze pliku albo wyżej. */
    private fun project(r: JSONObject, config: Regex, key: String, file: File? = path(r)): File? {
        if (file == null || r.optJSONObject("settings")?.optBoolean("project") != true) return null
        return file.takeIf { parents(it).any { d -> d.list().orEmpty().any(config::matches) || File(d, "package.json").let { p -> p.isFile && p.length() < 1 shl 20 && "\"$key\"" in p.readText() } } }
    }

    private fun path(r: JSONObject): File? = (r.opt("path") as? String)?.let(::File)

    // --- formatowanie --------------------------------------------------------------------------------------------

    /** Część tych plików formatuje sam Bun; w innych zaznaczone linie idą jako osobny tekst. */
    private val RANGES = SCRIPT + setOf("json", "jsonc", "json5", "graphql")
    private val FMT_ERROR = Regex("error: (.*)\\n\\s+at .*:(\\d+):(\\d+)\\s*$")

    /** Wybory stylu inne niż domyślne w Bunie. */
    private val STYLE = mapOf("semi" to mapOf("needed" to "--no-semi"), "quotes" to mapOf("single" to "--single-quote"), "commas" to mapOf("es5" to "--trailing-comma=es5", "none" to "--trailing-comma=none"),
        "parens" to mapOf("avoid" to "--arrow-parens=avoid"), "spacing" to mapOf("off" to "--no-bracket-spacing"))

    internal fun format(r: JSONObject, dir: File, messages: Map<String, String>, exec: Exec): JSONObject {
        val text = r.getString("text"); val start = r.optInt("start"); val end = r.optInt("end")
        if (start >= end) return fmt(r, text, dir, messages, exec)
        if (r.optString("language") in RANGES) return fmt(r, text, dir, messages, exec, listOf("--range-start=$start", "--range-end=$end"))
        return lines(r, text, start, end) { fmt(r, it, dir, messages, exec) }
    }

    private fun fmt(r: JSONObject, text: String, dir: File, messages: Map<String, String>, exec: Exec, more: List<String> = emptyList()): JSONObject {
        val project = project(r, FMT_CONFIG, "prettier")
        val settings = r.optJSONObject("settings") ?: JSONObject()
        val own = if (project != null) emptyList() else {
            val unit = when (val i = settings.optString("indent")) { "tab" -> "\t"; "2", "4" -> " ".repeat(i.toInt()); else -> r.optString("indent") }
            listOf("--no-config", "--no-editorconfig", "--print-width=" + (settings.optString("width").toIntOrNull()?.takeIf { it > 0 } ?: 80)) +
                (if (unit.startsWith("\t")) listOf("--use-tabs", "--tab-width=" + r.optInt("tabSize", 4)) else listOf("--tab-width=" + unit.length.coerceAtLeast(1))) +
                STYLE.mapNotNull { (key, args) -> args[settings.optString(key)] }
        }
        val eol = if (project != null) emptyList() else listOf("--end-of-line=auto")
        val out = exec.run(listOf("fmt", "--no-script", "--stdin-filepath=" + (project?.path ?: fileName(r))) + own + eol + more, project?.parentFile ?: dir, text)
        if (out.code == 0) return JSONObject().put("text", out.output)
        val e = FMT_ERROR.find(out.error.trimEnd())
        val error = JSONObject()
        if (e != null) error.put("code", "syntax").put("message", translate(messages, null, e.groupValues[1])).put("start", offset(text, e.groupValues[2].toInt(), e.groupValues[3].toInt() - 1))
        else error.put("code", "other").put("message", reason(out) ?: throw IOException("fmt ${out.code}"))
        return JSONObject().put("error", error)
    }

    /** Bun odmówił z powodu [message] (konfiguracja projektu): treść dla użytkownika. */
    internal class Refused(message: String) : IOException(message)

    internal fun reason(r: Bun.Result): String? {
        val rows = (r.error + "\n" + r.output).lines().dropWhile { !it.startsWith("error: ") }
        val first = rows.firstOrNull()?.substring(7)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (!first.endsWith(":")) return first
        return (listOf(first) + rows.drop(1).map { it.trim() }.takeWhile { it.isNotEmpty() }.take(2)).joinToString(" ").replace(Regex("(?<![\\w.:/])/\\S*/"), "")   // same nazwy plików
    }

    /** Całe linie zaznaczenia bez wspólnego wcięcia, sformatowane przez [format] i wcięte z powrotem. */
    private fun lines(r: JSONObject, text: String, from: Int, to: Int, format: (String) -> JSONObject): JSONObject {
        val no = JSONObject().put("error", JSONObject().put("code", "selection").put("message", ""))
        val start = text.lastIndexOf('\n', from - 1) + 1
        val last = if (to > start && text[to - 1] == '\n') to - 1 else to
        val end = text.indexOf('\n', last).let { if (it < 0) text.length else it }
        val part = text.substring(start, end)
        // zawartość tych znaczników zmieniłaby się razem z wcięciem, a część komponentu nie jest komponentem
        if (r.optString("language") in setOf("vue", "svelte") || Regex("<(pre|textarea|script|style)\\b", RegexOption.IGNORE_CASE).containsMatchIn(part)) return no
        val rows = part.split('\n').filter { it.isNotBlank() }
        if (rows.isEmpty()) return JSONObject().put("text", text)
        val base = rows.map { row -> row.takeWhile { it == ' ' || it == '\t' } }.reduce { a, b -> a.commonPrefixWith(b) }
        val out = format(part.split('\n').joinToString("\n") { if (it.startsWith(base)) it.substring(base.length) else it.trimStart() }).opt("text") as? String ?: return no
        val new = out.trimEnd('\r', '\n').split('\n').joinToString("\n") { if (it.isEmpty() || it == "\r") it else base + it }
        return JSONObject().put("text", text.substring(0, start) + new + (if (part.endsWith("\r")) "\r" else "") + text.substring(end))
    }

    // --- sprawdzanie ---------------------------------------------------------------------------------------------

    internal class Found(val start: Int, val end: Int, val error: Boolean, val message: String, val rule: String?, val fixes: List<Problem.Fix> = emptyList())

    internal fun check(r: JSONObject, dir: File, messages: Map<String, String>, exec: Exec): JSONArray {
        val text = r.getString("text"); val language = r.optString("language")
        if (language !in SCRIPT) {
            val e = fmt(JSONObject(r.toString()).apply { optJSONObject("settings")?.remove("project") }, text, dir, messages, exec).optJSONObject("error") ?: return JSONArray()
            if (!e.has("start")) throw IOException("fmt")
            val (a, b) = word(text, e.getInt("start"))
            return json(listOf(Found(a, b, true, e.getString("message"), null)))
        }
        val js = language == "javascript" || language == "jsx"
        val file = path(r) ?: File("/untitled", fileName(r))   // niezapisany albo z innej aplikacji: typy bez projektu i plików obok
        val wanted = r.optJSONObject("settings")?.optString("types") ?: ""
        val types = if (wanted == "off" || js && wanted == "ts") null
            else threads.submit<List<Found>?> { try { types(text, file, js, dir, messages, exec, r.optJSONObject("settings")) } catch (e: IOException) { null } }
        val lint = try { lint(r, text, language, dir, messages, exec) } catch (e: Exception) { types?.get(); throw e }   // typy czytają [dir], który zaraz zniknie
        val found = types?.get()
        // błąd składni: typy podałyby go drugi raz, a reszta wyników nie ma znaczenia
        return json(if (found == null) lint else merge(lint, found))
    }

    /** Reguły i typy jednego pliku razem; to, co mówią oba, raz. */
    internal fun merge(lint: List<Found>, types: List<Found>, typed: Boolean = true): List<Found> {
        if (lint.any { it.error && it.rule == null }) return lint
        val kept = if (typed) lint.filter { it.rule !in TYPED } else lint
        val errors = kept.filter { it.error }.mapTo(HashSet()) { it.start }; val all = kept.mapTo(HashSet()) { it.start }
        return kept + types.filter { it.start !in if (it.rule in UNUSED) all else errors }
    }

    private fun json(found: List<Found>) = JSONArray().apply {
        for (f in found.take(Problem.MAX)) put(JSONObject().put("start", f.start).put("end", f.end).put("severity", if (f.error) "error" else "warning").put("message", f.message).put("rule", f.rule).put("fixes", JSONArray(f.fixes.map { it.json() })))
    }

    /** Prawie na pewno pomyłka; inne reguły dają ostrzeżenie. */
    private val ERRORS = setOf("constructor-super", "getter-return", "no-const-assign", "no-dupe-args", "no-dupe-class-members", "no-dupe-keys", "no-func-assign", "no-import-assign",
        "no-invalid-regexp", "no-obj-calls", "no-redeclare", "no-setter-return", "no-this-before-super", "no-undef", "no-unsafe-optional-chaining", "use-isnan", "valid-typeof")
    /** To samo dokładniej sprawdzają typy. */
    private val TYPED = setOf("no-undef", "no-redeclare", "no-dupe-class-members")

    /** Skrypty strony dzielą nazwy, więc nieużywane liczą się tylko wewnątrz funkcji. */
    internal fun isScript(text: String, name: String, language: String) = language == "javascript" && !Regex("\\.[cm]js$", RegexOption.IGNORE_CASE).containsMatchIn(name) &&
        !Regex("^\\s*(import\\b\\s*[\\w\${*'\"]|export\\b)", RegexOption.MULTILINE).containsMatchIn(text) && !Regex("\\bmodule\\.exports\\b|\\bexports\\.\\w|\\brequire\\s*\\(").containsMatchIn(text)

    /** Czy pliki z [folder] sprawdza ESLint projektu (za zgodą w ustawieniach). */
    internal fun usesOwnLint(r: JSONObject, folder: File) = project(r, LINT_CONFIG, "eslintConfig", File(folder, "x")) != null

    internal fun rules(picked: List<String>, ts: Boolean, script: Boolean): List<String> = picked.filter { !ts || it !in TYPED }.flatMap { id ->
        val level = if (id in ERRORS) "error" else "warn"
        val (name, options) = when (id) {
            "no-unused-vars" -> (if (ts) "@typescript-eslint/$id" else id) to """{"vars":"${if (script) "local" else "all"}","args":"after-used","caughtErrors":"none","ignoreRestSiblings":true,"varsIgnorePattern":"^(_|React$)","argsIgnorePattern":"^_"}"""
            "no-redeclare" -> id to """{"builtinGlobals":false}"""
            "no-empty" -> id to """{"allowEmptyCatch":true}"""
            "eqeqeq" -> id to """"always",{"null":"ignore"}"""
            "prefer-const" -> id to """{"destructuring":"all"}"""
            "no-constant-condition" -> id to """{"checkLoops":"allExceptWhileTrue"}"""
            else -> id to ""
        }
        listOf("--rule", "$name: [\"$level\"" + (if (options.isEmpty()) "" else ",$options") + "]")
    }

    internal fun picked(r: JSONObject): List<String> = r.optJSONObject("settings")?.optJSONArray("rules")?.let { a -> (0 until a.length()).map(a::getString) }.orEmpty()

    /** Jeden plik przez stdin; [args] – dodatkowe argumenty, [read] – wynik z odpowiedzi Buna (true = konfiguracja projektu), [bad] – czy jest w nim błąd składni. */
    private fun <T> stdin(r: JSONObject, args: List<String>, dir: File, exec: Exec, read: (Bun.Result, Boolean) -> T, bad: (T) -> Boolean): T {
        val text = r.getString("text"); val language = r.optString("language")
        val project = project(r, LINT_CONFIG, "eslintConfig")
        fun run(script: Boolean): T {
            val own = if (project != null) emptyList() else rules(picked(r), typed(language), script) + if (script) listOf("--parser-options", "sourceType:script") else emptyList()
            return read(exec.run(listOf("lint", "--no-script", "-f", "json") + args + "--stdin" + ("--stdin-filename=" + (project?.path ?: fileName(r))) + own, project?.parentFile ?: dir, text), project != null)
        }
        val script = isScript(text, r.optString("name"), language)
        val first = run(script)
        if (!script || project != null || !bad(first)) return first
        return run(false).takeIf { !bad(it) } ?: first   // np. await poza funkcją
    }

    private fun typed(language: String) = language == "typescript" || language == "tsx"

    private fun lint(r: JSONObject, text: String, language: String, dir: File, messages: Map<String, String>, exec: Exec): List<Found> = stdin(r, emptyList(), dir, exec, { out, own ->
        when (val json = answer(out.output)) {
            is JSONObject -> oxlint(json, messages) { text }.values.flatten()
            is JSONArray -> lintResults(json.optJSONObject(0)?.optJSONArray("messages") ?: throw IOException("lint ${out.code}"), text, typed(language), if (own) null else picked(r).toSet(), messages)
            // zepsuta konfiguracja projektu: powód zamiast ciszy
            else -> listOf(Found(0, 0, false, (if (own) reason(out) else null) ?: throw IOException("lint ${out.code}"), "config"))
        }
    }) { found -> found.any { it.error && it.rule == null } }

    /** Tekst po poprawkach reguł, które nie zmieniają działania; Bun powtarza je, aż nie ma czego poprawić (`var` → `let` → `const`). */
    internal fun fix(r: JSONObject, dir: File, exec: Exec): JSONObject {
        val o = stdin(r, listOf("--fix-dry-run"), dir, exec, { out, _ -> (answer(out.output) as? JSONArray)?.optJSONObject(0) ?: throw IOException("fix ${out.code}") }) { it.optInt("fatalErrorCount") > 0 }
        return JSONObject().put("text", o.opt("output") as? String ?: r.getString("text"))
    }

    /** Wynik `lint -f json`: tablica plików (ESLint) albo obiekt z `diagnostics` (konfiguracja oxlint), czasem z uwagą przed nim; null – coś innego. */
    internal fun answer(output: String): Any? = Regex("^[\\[{]", RegexOption.MULTILINE).find(output)?.let {
        try { org.json.JSONTokener(output.substring(it.range.first)).nextValue() } catch (e: JSONException) { null }
    }

    /** Miejsce błędu, gdy wpis pokazuje też wcześniejsze; zwykle jest pierwsze. */
    private val SECOND = Regex("duplicated here|redeclared here|re-?assigned here")
    private const val PART_OF_NAME = "[\\p{L}\\p{N}_$]"
    private val NAME = Regex("(?!\\p{N})$PART_OF_NAME+")

    /** Wynik `lint -f json` z konfiguracją oxlint: plik → problemy; miejsca są w bajtach UTF-8. [text] – treść pliku, null = pominąć. */
    internal fun oxlint(json: JSONObject, messages: Map<String, String>, text: (String) -> String?): Map<String, List<Found>> {
        val out = LinkedHashMap<String, ArrayList<Found>>(); val bytes = HashMap<String, ByteArray?>()
        val list = json.optJSONArray("diagnostics") ?: return out
        for (i in 0 until list.length()) {
            val d = list.getJSONObject(i); val name = d.optString("filename")
            val error = d.optString("severity") == "error"
            val rule = (d.opt("code") as? String)?.let { c -> Regex("^(.+)\\((.+)\\)$").find(c)?.destructured?.let { (from, id) -> if (from == "eslint") id else "$from/$id" } ?: c }
            if (rule == null && !error) continue   // plik pominięty przez ustawienia
            val source = text(name) ?: continue; val raw = bytes.getOrPut(name) { source.toByteArray() }!!
            fun at(b: Int) = String(raw, 0, b.coerceIn(0, raw.size)).length.coerceAtMost(source.length)
            val labels = d.optJSONArray("labels")?.let { l -> (0 until l.length()).map(l::getJSONObject) }.orEmpty()
            val span = (labels.firstOrNull { SECOND.containsMatchIn(it.optString("label")) } ?: labels.firstOrNull())?.optJSONObject("span")
            val start = at(span?.optInt("offset") ?: 0)
            val (a, b) = line(source, start, at((span?.optInt("offset") ?: 0) + (span?.optInt("length") ?: 0)))
            out.getOrPut(name) { ArrayList() }.add(Found(a, b, error, oxlintText(messages, rule, d.optString("message"), source.substring(a, b)), rule))
        }
        return out
    }

    /** Opisy oxlint są inne niż w ESLint: tłumaczenie z nazwą tylko wtedy, gdy to nazwa z miejsca błędu [place]. */
    private fun oxlintText(messages: Map<String, String>, rule: String?, text: String, place: String): String {
        if (rule == null) return translate(messages, null, text)
        val found = messages[rule] ?: return text
        val name = place.takeIf { NAME.matches(it) && Regex("(?<!$PART_OF_NAME)" + Regex.escape(it) + "(?!$PART_OF_NAME)").containsMatchIn(text) }
        return if (!HOLE.containsMatchIn(found)) found else if (name == null || "$2" in found) text else found.replace("$1", name)
    }

    /** Zakres do końca pierwszej linii: cała funkcja albo blok nie jest podkreślany; pusty – słowo w tym miejscu. */
    private fun line(text: String, start: Int, end: Int): Pair<Int, Int> {
        val stop = (start until end).firstOrNull { text[it] == '\n' || text[it] == '\r' } ?: end
        return if (stop <= start) word(text, start) else start to stop
    }

    /** Wynik `lint -f json`; [picked] – reguły do pokazania, null = wszystkie (z ustawień projektu). */
    internal fun lintResults(list: JSONArray, text: String, ts: Boolean, picked: Set<String>?, messages: Map<String, String>): List<Found> = (0 until list.length()).mapNotNull { i ->
        val m = list.getJSONObject(i)
        val fatal = m.optBoolean("fatal")
        val rule = (m.opt("ruleId") as? String)?.let { if (picked == null) it else it.removePrefix("@typescript-eslint/") }
        if (!fatal && (rule == null || picked != null && rule !in picked)) return@mapNotNull null
        // parser TypeScript liczy kolumny błędu składni od zera
        val from = offset(text, m.optInt("line", 1), m.optInt("column", 1) - if (fatal && ts) 0 else 1)
        val (start, end) = line(text, from, if (m.isNull("endLine")) from else offset(text, m.optInt("endLine"), m.optInt("endColumn", 1) - 1))
        val message = m.optString("message").removePrefix("Parsing error: ").substringBefore(" Allowed unused ")
        Found(start, end, fatal || m.optInt("severity") == 2, translate(messages, rule?.removePrefix("@typescript-eslint/"), if (fatal) TOKEN.replace(message) { "Unexpected token '${it.groupValues[1]}'" } else message), rule, fixes(m, text, messages))
    }

    private const val MAX_TITLE = 60

    /** Poprawki jednego wpisu: `fix` nie zmienia działania kodu, `suggestions` są do wyboru. */
    private fun fixes(m: JSONObject, text: String, messages: Map<String, String>): List<Problem.Fix> {
        val more = m.optJSONArray("suggestions")
        return (listOf(m.optJSONObject("fix") to null) + (0 until (more?.length() ?: 0)).map { i -> more!!.getJSONObject(i).let { it.optJSONObject("fix") to it.optString("desc") } }).mapNotNull { (f, desc) ->
            val range = f?.optJSONArray("range") ?: return@mapNotNull null
            val a = range.optInt(0, -1); val b = range.optInt(1, -1)
            if (a < 0 || b < a || b > text.length) return@mapNotNull null
            val new = f.optString("text")
            Problem.Fix(title(text.substring(a, b), new) ?: desc?.let { translate(messages, null, it) }.orEmpty(), a, b, new, desc == null)
        }
    }

    /** `let → const`: zmienione słowa; null, gdy z czegoś zostaje pustka albo jest tego za dużo. */
    internal fun title(old: String, new: String): String? {
        val (x, y, z) = Formatted.difference(old, new) ?: return null
        fun part(c: Char) = c.isLetterOrDigit() || c == '_' || c == '$'
        var a = x; while (a > 0 && part(old[a - 1])) a--
        var more = 0; while (y + more < old.length && part(old[y + more])) more++
        var from = old.substring(a, y + more); var to = new.substring(a, z + more)
        if (from.isBlank() || to.isBlank()) { from = old; to = new }   // `==` → `===`
        return "${from.trim()} → ${to.trim()}".takeIf { from.isNotBlank() && to.isNotBlank() && it.length <= MAX_TITLE && '\n' !in it && '\r' !in it }
    }

    private val TOKEN = Regex("^Unexpected token ([^'].*)$")

    // --- typy ----------------------------------------------------------------------------------------------------

    /** Brak opisu środowiska (Node, Bun, JSX, jQuery, DOM w ustawieniach) i składnia TypeScriptu w JS, a nie błąd w kodzie. */
    private val ENVIRONMENT = setOf(2580, 2581, 2582, 2584, 2591, 2592, 2593, 2867, 2868, 2874, 2875, 2882, 6142, 7026, 17004)
    private val NODE_NAMES = setOf("exports", "module", "require", "__dirname", "__filename", "define")
    private val MODULE = setOf(2307, 2792, 7016)
    /** Skutek nieznalezionego modułu, a nie brak typu w kodzie. */
    private val IMPLICIT = setOf("TS7006", "TS7031")
    /** Nieużywane (`noUnusedLocals` projektu): ostrzeżenie, a gdy to samo miejsce ma reguła – pominięte. */
    private val UNUSED = setOf("TS6133", "TS6138", "TS6192", "TS6196", "TS6198", "TS6199")
    private val CODE_FILE = Regex("(^|/)[^/.]+$|\\.[cm]?[jt]sx?$")
    /** `Option 'x' has been removed`: takie ustawienie zatrzymuje całe sprawdzanie. */
    private val OPTION = Regex("error TS5\\d\\d\\d: .*?Option '(\\w+)")

    /**
     * Błędy typów [text] zamiast treści [file]. Kopia leży w [dir] pod tą samą ścieżką, a `rootDirs` łączy ją z dyskiem, więc `./x` i `../x` prowadzą do
     * projektu; paczki – przez dowiązania do jego node_modules. null = nie dało się sprawdzić.
     */
    internal fun types(text: String, file: File, js: Boolean, work: File, messages: Map<String, String>, exec: Exec, settings: JSONObject? = null): List<Found>? {
        val folder = file.absoluteFile.parentFile ?: return null
        val dir = work.canonicalFile   // cacheDir to /data/user/0/… (dowiązanie), a Bun podaje nazwy względem prawdziwego folderu
        val copy = File(dir, "types" + folder.path).apply { mkdirs() }
        File(copy, file.name).writeText(text)
        modules(file, File(dir, "types"))
        val project = settings(file)?.let { TsConfig.of(it, file.absoluteFile) }
        val (output, checked) = compile(project, File(dir, "tsconfig.json"), copy, exec) { config(File(copy, file.name), File(dir, "types"), project, js, it, file.absoluteFile).also { c -> nulls(c.getJSONObject("compilerOptions"), js, settings) } } ?: return null
        val found = typeResults(output, text, file, js, parents(file).any { File(it, "node_modules").isDirectory }, messages)
        return if (checked) found else found.takeIf { it.isNotEmpty() }
    }

    /** Ustawienia, których Bun nie zna w danym tsconfig.json: następne sprawdzenie omija je od razu, bez nieudanej próby. */
    private val old = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

    /** Najbliższe ustawienia TypeScriptu dla [file]. */
    internal fun settings(file: File): File? = parents(file).firstNotNullOfOrNull { d -> listOf("tsconfig.json", "jsconfig.json").map { File(d, it) }.firstOrNull { it.isFile } }

    /** Dowiązania do node_modules nad [file] pod tymi samymi ścieżkami w [root]. */
    internal fun modules(file: File, root: File) {
        for (p in parents(file)) File(p, "node_modules").takeIf { it.isDirectory }?.let { m ->
            try { File(root, p.path).mkdirs(); Files.createSymbolicLink(File(root, m.path).toPath(), m.toPath()) } catch (e: IOException) { }
        }
    }

    /** `check` w folderze [at] według [config] z treścią [settings]; ustawienia [project], których Bun już nie zna, odpadają w kolejnej próbie. */
    internal fun compile(project: File?, config: File, at: File, exec: Exec, settings: (removed: Set<String>) -> JSONObject): Pair<String, Boolean>? {
        val key = project?.let { it.path + " " + it.lastModified() }
        val removed = LinkedHashSet(key?.let(old::get).orEmpty())
        for (attempt in 1..3) {
            config.writeText(settings(removed).toString())
            val out = exec.run(listOf("check", "--no-pretty", "--no-script", "--all", "-p", config.path), at, null)
            if (out.code !in 0..2) return null
            if ("\nnote: Stopped before type checking" !in "\n" + out.output + "\n" + out.error) return out.output to true
            val more = removed.addAll(OPTION.findAll(out.output).map { it.groupValues[1] })
            if (more) key?.let { old[it] = removed - "types" }
            if (!("error TS2688" in out.output && removed.add("types")) && !more) return out.output to false
        }
        return null
    }

    /**
     * Ustawienia sprawdzenia kopii [copy] pliku [file]; z [project] także deklaracje `.d.ts`, które widzi projekt (bez samego [file]: jest nim kopia).
     * [removed] – ustawienia projektu, których Bun już nie zna: wracają do domyślnych.
     */
    internal fun config(copy: File, root: File, project: File?, js: Boolean, removed: Set<String>, file: File): JSONObject {
        val o = options(project, js, removed)
        o.put("rootDirs", JSONArray(listOf("/", root.path)))
        if (js) o.put("allowJs", true).put("checkJs", true).put("strict", false).put("noImplicitAny", false)
        val own = project?.let { TsConfig.read(it) }
        return JSONObject().apply { if (project != null) put("extends", project.path) }.put("compilerOptions", o)
            .put("files", JSONArray(listOf(copy.path))).put("include", JSONArray(own?.declarations().orEmpty()))
            .put("exclude", JSONArray(own?.exclude.orEmpty() + file.path)).put("references", JSONArray())
    }

    /** Ustawienia rozszerzenia o wartościach null i undefined; włączone działają też ponad ustawieniami projektu. */
    internal fun nulls(o: JSONObject, js: Boolean, settings: JSONObject?) {
        if (js && settings?.optBoolean("nulls") == true) o.put("strictNullChecks", true)
        if (settings?.optBoolean("indexed") == true) o.put("noUncheckedIndexedAccess", true)
    }

    /** Ustawienia kompilatora: z [project] tylko to, co przeszkadza w samym sprawdzaniu, bez niego domyślne. */
    internal fun options(project: File?, js: Boolean, removed: Set<String>): JSONObject {
        val o = JSONObject()
        if (project == null) o.put("strict", !js).put("target", "esnext").put("module", "esnext").put("moduleResolution", "bundler").put("jsx", "preserve")
            .put("lib", JSONArray(listOf("esnext", "dom", "dom.iterable"))).put("types", JSONArray(listOf("*"))).put("allowImportingTsExtensions", true).put("resolveJsonModule", true)
            .put("moduleDetection", "force")   // jak przy uruchomieniu: `const name` to nie window.name, a await działa poza funkcją
        project?.let { TsConfig.read(it) }?.directed()?.let { d -> for (key in d.keys()) o.put(key, d.get(key)) }
        for (key in removed) if (key == "types") o.put(key, JSONArray(listOf("*"))) else o.put(key, JSONObject.NULL)
        for (key in listOf("baseUrl", "outDir", "outFile", "declaration", "declarationMap", "emitDeclarationOnly", "tsBuildInfoFile")) o.put(key, JSONObject.NULL)
        return o.put("rootDir", "/").put("noEmit", true).put("composite", false).put("incremental", false).put("skipLibCheck", true)
    }

    /** Jeden błąd z wyniku `check --no-pretty`: linia `plik(1,2): error TS2339: opis`, pod nią wcięte szczegóły; [column] od zera. */
    internal class TypeError(val path: String, val line: Int, val column: Int, val code: Int, val message: String, val detail: String?) {
        val name = PART.find(message)?.groupValues?.get(1).orEmpty().trim('"')
        val rule get() = "TS$code"

        /** Najgłębszy szczegół mówi, co naprawdę nie pasuje. */
        fun text(messages: Map<String, String>): String {
            val first = translate(messages, rule, message)
            val more = detail?.let { translate(messages, null, it) }?.takeIf { messages.isEmpty() || it != detail }
            return listOfNotNull(first, more).joinToString(if (first.endsWith(".")) " " else ". ")
        }

        /** Skutek braku opisu środowiska albo składnia TypeScriptu w JS, a nie błąd w kodzie. */
        fun noise(js: Boolean) = code in ENVIRONMENT || code == 2304 && name in NODE_NAMES || js && (code < 2000 || code in 8000..8999)
    }

    private val TYPE_ERROR = Regex("^(.+?)\\((\\d+),(\\d+)\\): error TS(\\d+): (.*)$")

    internal fun typeErrors(output: String): List<TypeError> {
        val rows = output.lines()
        return rows.mapIndexedNotNull { i, row ->
            val m = TYPE_ERROR.find(row)?.groupValues ?: return@mapIndexedNotNull null
            TypeError(m[1], m[2].toInt(), m[3].toInt() - 1, m[4].toInt(), m[5], rows.subList(i + 1, rows.size).takeWhile { it.startsWith("  ") }.lastOrNull()?.trim())
        }
    }

    private val EMPTY = Regex("^(Type|Argument of type) '(null|undefined)' is not assignable|( type|on type) '(null|undefined|never)'\\.$")
    private val POSSIBLY = setOf(18047, 18048, 18049)

    /**
     * W JS `let a = null` czy `{b: null}` znaczy „wartość będzie później”, a TypeScript widzi wtedy zawsze null: przypisania i sprawdzone już wartości to nie błąd.
     * Zostają miejsca, które używają wartości mogącej być pustą.
     */
    private fun untyped(e: TypeError, text: String) = EMPTY.containsMatchIn(e.detail ?: e.message) ||
        e.code in POSSIBLY && Regex("(\\b(let|var)\\s+|[,(]\\s*)" + Regex.escape(e.name) + "\\s*=\\s*(null|undefined)\\b").containsMatchIn(text)

    /** Bez szumu i skutków nieznalezionych modułów; [all] – błędy jednego pliku [file]. */
    private fun relevant(all: List<TypeError>, text: String, file: File, js: Boolean, modules: Boolean): List<TypeError> {
        val unknown = all.any { it.code in MODULE }
        return all.filter { !it.noise(js) && !(js && untyped(it, text)) && (it.code !in MODULE || missing(it.name, file, modules)) && !(unknown && it.rule in IMPLICIT) }
    }

    /** Błędy typów sprawdzanego pliku. */
    internal fun typeResults(output: String, text: String, file: File, js: Boolean, modules: Boolean, messages: Map<String, String>): List<Found> =
        typeFound(typeErrors(output).filter { it.path == file.name }, text, file, js, modules, messages)

    internal fun typeFound(errors: List<TypeError>, text: String, file: File, js: Boolean, modules: Boolean, messages: Map<String, String>): List<Found> =
        relevant(errors, text, file, js, modules).take(Problem.MAX).map {
            val (start, end) = word(text, offset(text, it.line, it.column))
            Found(start, end, !js && it.rule !in UNUSED, it.text(messages), it.rule)
        }

    /** Czy [name] z importu naprawdę nie istnieje: plik obok niezapisanego, style, obrazy i paczki projektu bez node_modules to nie błąd. */
    private fun missing(name: String, file: File, modules: Boolean): Boolean = when {
        name.startsWith("node:") || name == "bun" || name.startsWith("bun:") -> false
        name.startsWith(".") -> file.parentFile?.isDirectory == true && !File(file.parentFile, name).exists()
        else -> modules && CODE_FILE.containsMatchIn(name)
    }

    // --- wspólne -------------------------------------------------------------------------------------------------

    private val PART = Regex("'([^']*)'|\\b\\d+(?:-\\d+)?\\b")
    private val HOLE = Regex("\\$(\\d)")

    /** Opis z manifestu dla reguły albo kodu [key] lub dla treści z częściami zastąpionymi `$1`, `$2`…; bez niego oryginał. */
    internal fun translate(messages: Map<String, String>, key: String?, text: String): String {
        if (messages.isEmpty()) return text
        val parts = PART.findAll(text).map { m -> m.groups[1]?.value?.trim('"') ?: m.value }.toList()
        var n = 0
        val pattern = PART.replace(text) { m -> ("$" + ++n).let { if (m.value.startsWith("'")) "'$it'" else it } }
        val found = key?.let(messages::get) ?: messages[pattern] ?: return text
        return HOLE.replace(found) { parts.getOrNull(it.groupValues[1].toInt() - 1) ?: "?" }
    }

    /** Miejsce w tekście dla linii od 1 i kolumny od 0 (UTF-16). */
    internal fun offset(text: String, line: Int, column: Int): Int {
        var at = 0
        repeat(line - 1) {
            val end = (at until text.length).firstOrNull { text[it] == '\n' || text[it] == '\r' || text[it] == '\u2028' || text[it] == '\u2029' } ?: return text.length
            at = if (text.startsWith("\r\n", end)) end + 2 else end + 1
        }
        return (at + maxOf(0, column)).coerceAtMost(text.length)
    }

    /** Widoczny zakres błędu znanego tylko z miejsca: słowo, znak, a na końcu linii – znak przed nim. */
    internal fun word(text: String, at: Int): Pair<Int, Int> {
        var start = at.coerceIn(0, text.length)
        fun blank(i: Int) = i == text.length || text[i].isWhitespace()
        if (blank(start)) { while (start > 0 && blank(start)) start--; return start to minOf(text.length, start + 1) }
        var end = start
        while (end < text.length && (text[end].isLetterOrDigit() || text[end] == '_' || text[end] == '$')) end++
        return start to maxOf(end, start + 1)
    }
}
