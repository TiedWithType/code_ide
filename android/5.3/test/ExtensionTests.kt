// Rozszerzenia: manifest, archiwum ZIP, walidacja, zależności. Uruchamianie: run_host_tests.sh (wołane z HostTests.main).
package com.code.ide.test

import com.code.ide.extension.ExtensionArchive
import com.code.ide.extension.ExtensionCheck
import com.code.ide.extension.ExtensionContent
import com.code.ide.extension.ExtensionEnv
import com.code.ide.extension.ExtensionError
import com.code.ide.extension.ExtensionGraph
import com.code.ide.extension.ExtensionManifest
import com.code.ide.text.Minified
import com.code.ide.text.text
import com.code.ide.tools.Bun
import com.code.ide.tools.BunRun
import com.code.ide.tools.BunTool
import com.code.ide.tools.Formatted
import com.code.ide.tools.PackageScripts
import com.code.ide.tools.Problem
import com.code.ide.tools.Programs
import com.code.ide.tools.Terminal
import com.code.ide.tools.ToolsEngine
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private val THEME = """{"name":"Demo","background":"#000000","fonts":["Fira Code","DM Mono","@editor"],"colors":{"NULL":"#FFFFFF"}}"""
private val MODE = """<?xml version="1.0"?><!DOCTYPE MODE SYSTEM "xmode.dtd"><MODE><RULES><SEQ TYPE="OPERATOR">+</SEQ></RULES></MODE>"""
private fun delegating(vararg to: String) = "<MODE><RULES>" +
    to.joinToString("") { """<SPAN DELEGATE="$it"><BEGIN>a</BEGIN><END>b</END></SPAN>""" } + "</RULES></MODE>"
private val SNIPPETS = """{"format":"code-ide-emmet-snippets","version":3,"snippets":{"html":{"card":{"body":"article.card"},"nav":{"body":"nav>ul"}}}}"""
private val BLOCKS = """{"format":"code-blocks","version":3,"snippets":{"kotlin":{"main":{"body":"fun main() {}","kind":"text"}}}}"""

private val SAMPLE = """{
 "author": "TiedWithType", "version": "0.1", "name": "Demo extension", "description": "example extension for tests",
 "themes": [ { "name": "Demo Theme", "source": "demo_theme.json" } ],
 "fonts": [ { "name": "Fira Code", "source": "fira code.ttf" }, { "name": "DM Mono", "source": "@google/ DM Mono :400" } ],
 "syntax": [ { "name": "Manifest", "source": "manifest.xml" } ],
 "snippets": [ { "name": "Moje", "source": "custom_snippets.json" } ], "blocks": [ { "source": "custom_blocks.json" } ]
}"""

private fun demoFiles() = linkedMapOf(
    "manifest.json" to SAMPLE, "themes/demo_theme.json" to THEME, "fonts/fira code.ttf" to "FONT", "syntax/manifest.xml" to MODE,
    "snippets/custom_snippets.json" to SNIPPETS, "blocks/custom_blocks.json" to BLOCKS,
)

private fun zipBytes(entries: List<Pair<String, ByteArray>>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { z -> for ((n, b) in entries) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    return out.toByteArray()
}

private fun zip(files: Map<String, String>) = zipBytes(files.map { it.key to it.value.toByteArray() })

private fun env(others: Map<String, String> = emptyMap(), reserved: Set<String> = emptySet(), modeOk: (File) -> String? = { null }) =
    ExtensionEnv(setOf("html", "css", "xml"), { others }, reserved, { it.readText().startsWith("FONT") }, { modeOk })

/** Katalog roboczy z jednym podkatalogiem docelowym; [work] pozwala sprawdzić, że obok nic nie powstało. */
private class Box {
    val work: File = kotlin.io.path.createTempDirectory("extension").toFile()
    val dir = File(work, "p")
    fun unpack(bytes: ByteArray, e: ExtensionEnv = env()): ExtensionContent = ExtensionArchive.unpack(ExtensionArchive.zip(ByteArrayInputStream(bytes)), dir, e)
    fun tree() = dir.walkTopDown().filter { it.isFile }.map { it.relativeTo(dir).invariantSeparatorsPath }.toSortedSet()
}

private fun ok(name: String, bytes: ByteArray, e: ExtensionEnv = env(), then: (ExtensionContent, Box) -> Unit = { _, _ -> }) {
    val box = Box()
    try {
        then(box.unpack(bytes, e), box)
        check(name, true)
    } catch (x: ExtensionError) {
        check(name, false) { "${x.key} ${x.file} ${x.detail}" }
    } finally { box.work.deleteRecursively() }
}

private fun fails(name: String, key: String, bytes: ByteArray, e: ExtensionEnv = env(), file: String? = null, detail: String? = null) {
    val box = Box()
    val x = try { box.unpack(bytes, e); null } catch (x: ExtensionError) { x }
    eq(name, x?.key, key)
    if (file != null) eq("$name: plik", x?.file, file)
    if (detail != null) eq("$name: szczegół", x?.detail, detail)
    check("$name: nic nie zostaje", !box.dir.exists() && box.work.list()!!.isEmpty()) { box.work.walkTopDown().joinToString() }
    box.work.deleteRecursively()
}

/** Instaluje się bez błędnych elementów: klucz → powód. */
private fun skips(name: String, bytes: ByteArray, vararg bad: Pair<String, String>, e: ExtensionEnv = env(), then: (ExtensionContent) -> Unit = {}) =
    ok(name, bytes, e) { c, _ -> eq("$name: pominięte", c.problems.mapValues { it.value.key }, bad.toMap()); then(c) }

/** Zmiana jednego pliku przykładu (null = usunięcie). */
private fun demo(vararg change: Pair<String, String?>): ByteArray {
    val f = demoFiles()
    for ((k, v) in change) if (v == null) f.remove(k) else f[k] = v
    return zip(f)
}

private fun manifest(extra: String, head: String = """"name":"n","author":"a","version":1""") = "{$head,$extra}"
private fun only(extra: String, vararg files: Pair<String, String>) = zip(linkedMapOf("manifest.json" to manifest(extra), *files))

private fun manifestError(json: String): String? =
    try { ExtensionManifest.parse(json); null } catch (x: ExtensionError) { "${x.key}:${x.detail}" }

/** TOOL-HOST: wpis `tools` – pliki dla składni w kolejności ładowania, ustawienia, błędy manifestu i brakujący skrypt. */
private const val TOOL = """{"name":"Demo","source":"a.js","format":["CSS","html"],"check":["css"],"project":true,
    "libraries":[{"source":"base.js"},{"source":"html.js","for":["html"]}],"settings":[
    {"key":"on","type":"switch","name":"On","default":true},{"key":"w","type":"choice","name":{"en":"Width","pl":"Długość"},"default":"80","values":[{"id":"80","name":"80"},{"id":"100","name":"100"}]},
    {"key":"r","type":"list","name":"Rules","default":["b"],"values":[{"id":"a","name":"A"},{"id":"b","name":"B"}]}]}"""

private fun toolTests() {
    val t = ExtensionManifest.parse(manifest(""""tools":[$TOOL]""")).tools.getValue("Demo")
    eq("tools: pliki według składni", listOf(t.files, t.files("css"), t.files("html")), listOf(listOf("base.js", "html.js", "a.js"), listOf("base.js", "a.js"), listOf("base.js", "html.js", "a.js")))
    eq("tools: składnie i plik projektu", Triple(t.format, t.check, t.projectFile), Triple(setOf("css", "html"), setOf("css"), ".demorc"))
    eq("tools: napis w języku interfejsu", listOf("pl", "de").map { t.settings[1].name[it] }, listOf("Długość", "Width"))
    eq("tools: wartości spoza manifestu – domyślne", listOf(t.settings[0].valid("x"), t.settings[1].valid("90"), t.settings[1].valid("100"), t.settings[2].valid(listOf("z", "b", "a"))), listOf(true, "80", "100", listOf("a", "b")))
    for ((what, bad) in mapOf("bez składni" to TOOL.replace("format", "x").replace("check", "y"), "zła nazwa" to TOOL.replace("Demo", "../x"), "domyślna spoza listy" to TOOL.replace("[\"b\"]", "[\"q\"]"),
        "dwa razy ten sam klucz" to TOOL.replace("\"w\"", "\"on\""), "nieznany typ" to TOOL.replace("switch", "text")))
        eq("tools: $what", manifestError(manifest(""""tools":[$bad]""")), "manifest_bad:tools")
    val files = arrayOf("tools/a.js" to "tool={}", "tools/base.js" to "", "tools/html.js" to "")
    var first = ""
    ok("tools: instalacja", only(""""tools":[$TOOL]""", *files)) { c, b ->
        eq("tools: licznik i pliki", c.counts["tools"] to b.tree().filter { it.startsWith("tools/") }, 1 to listOf("tools/a.js", "tools/base.js", "tools/html.js")); first = c.hashes.getValue("Demo")
    }
    ok("tools: inna treść biblioteki", only(""""tools":[$TOOL]""", files[0], "tools/base.js" to "x", files[2])) { c, _ -> check("tools: inny skrót treści", first.length == 64 && c.hashes["Demo"] != first) }
    fails("tools: brak skryptu", "file_missing", only(""""tools":[$TOOL]""", *files.drop(1).toTypedArray()), file = "tools/a.js")
    fails("tools: tylko pliki .js", "file_type", only(""""tools":[${TOOL.replace("a.js", "a.html")}]""", *files))
    programTests()
    bunTests()
    problemTests()
}

private val BUN = """{"name":"Bun","program":{"version":"1.5.1","url":"https://github.com/TiedWithType/bun/releases/download/v1/bun.zip","size":74119122,"unpacked":147861016,"sha256":"${"a1".repeat(32)}","abi":"arm64-v8a","cpu":["atomics"]},"scripts":["run.sh"]}"""

/** BUN-RUN: wpis z programem do pobrania zamiast skryptów, zgoda na jego adres i sumę, cechy procesora, sprzątanie. */
private fun programTests() {
    val entry = BUN
    val t = ExtensionManifest.parse(manifest(""""tools":[$entry]""")).tools.getValue("Bun")
    eq("program: manifest", listOf(t.program!!.version, t.program!!.size, t.program!!.unpacked, t.program!!.cpu, t.files, t.format), listOf("1.5.1", 74119122L, 147861016L, setOf("atomics"), listOf("run.sh"), emptySet<String>()))
    for ((what, bad) in mapOf("obcy adres" to entry.replace("TiedWithType", "other"), "bez https" to entry.replace("https:", "http:"), "wyjście z adresu" to entry.replace("/v1/", "/../"), "suma" to entry.replace("a1a1", "A1a1"),
        "rozmiar" to entry.replace("74119122", "0"), "bez rozmiaru po rozpakowaniu" to entry.replace("unpacked", "x"), "razem ze skryptem" to entry.replace("\"program\"", "\"source\":\"a.js\",\"program\""), "skrypt poza folderem" to entry.replace("run.sh", "../x.js"), "bez skryptów" to entry.replace("\"run.sh\"", ""),
        "skrypt jak plik programu" to entry.replace("run.sh", "bin"), "skrypty bez programu" to """{"name":"T","source":"a.js","check":["css"],"scripts":["x.js"]}"""))
        eq("program: $what", manifestError(manifest(""""tools":[$bad]""")), "manifest_bad:tools")
    fun setting(default: String, more: String = "\"type\":\"switch\"") = manifestError(manifest(""""tools":[${entry.dropLast(1)},"settings":[{"key":"project","name":"P",$more,"default":$default}]}]"""))
    eq("program: konfigurację projektu włącza tylko użytkownik", listOf(setting("true"), setting("\"true\"", "\"type\":\"choice\",\"values\":[{\"id\":\"true\",\"name\":\"T\"}]"), setting("false")), listOf("manifest_bad:tools", "manifest_bad:tools", null))
    val hashes = ArrayList<String>()
    for (e in listOf(entry, entry.replace("a1a1", "b1a1"), entry.replace("v1", "v2"))) ok("program: instalacja", only(""""tools":[$e]""", "tools/run.sh" to "x")) { c, _ -> hashes += c.hashes.getValue("Bun") }
    eq("program: zgoda dotyczy adresu i sumy", hashes.toSet().size, 3)
    fun cpu(vararg features: String) = Programs.hasFeatures(features.joinToString("\n\n") { "processor : 0\nFeatures\t: $it\nCPU part : 0x1" }, setOf("atomics"))
    eq("program: procesor", listOf(cpu("fp asimd atomics fphp"), cpu("fp atomics", "fp asimd"), cpu("fp atomicsx"), Programs.hasFeatures("model name : x", setOf("atomics"))), listOf(true, false, false, true))
    val a = "0123456789abcdef"; val b = "fedcba9876543210"; val names = listOf(a, "$b.part", "$b.new", "bin", "home", "preload.js", ".trash-1")
    eq("program: sprzątanie", listOf(setOf(a), setOf(b), emptySet()).map { Programs.unused(names, it) }, listOf(listOf("$b.part", "$b.new"), listOf(a), names.dropLast(1)))
    val dir = java.nio.file.Files.createTempDirectory("program").toFile()
    try {
        val zip = java.io.File(dir, "a.zip"); val out = java.io.File(dir, "bun")
        java.util.zip.ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("bin/")); z.putNextEntry(java.util.zip.ZipEntry("bin/bun")); z.write(ByteArray(100_000) { it.toByte() })
        }
        fun unpack(size: Long, f: java.io.File = zip) = try { Programs.unpack(f, out, size) { false }; out.length() } catch (e: java.util.zip.ZipException) { "zip" }
        eq("program: rozpakowanie", listOf(unpack(100_000), unpack(99_999), unpack(100_001), unpack(1, out)), listOf(100_000L, "zip", "zip", "zip"))
    } finally { dir.deleteRecursively() }
}

/** BUN-RUN 2: argumenty, wyniki `lint`, `fmt` i `check`, tłumaczenia; odpowiedzi skopiowane z Buna 1.5.1. */
private fun bunTests() {
    val pl = mapOf("no-var" to "Użyj let", "no-undef" to "„$1” nie istnieje", "TS2339" to "Typ „$2” nie ma „$1”", "TS2554" to "Oczekiwano $1, a jest $2", "Unexpected token '$1'" to "Nieoczekiwane „$1”", "Unclosed block" to "Niezamknięty blok")
    val dir = java.nio.file.Files.createTempDirectory("bun").toFile()
    try {
        val project = java.io.File(dir, "p/src").apply { mkdirs() }; val file = java.io.File(project, "a.ts")
        val keep = java.io.File(dir, "p/node_modules/lib/i.js").apply { parentFile!!.mkdirs(); writeText("x") }
        java.io.File(dir, "p/tsconfig.json").writeText("{}"); java.io.File(dir, "p/eslint.config.js").writeText("evil()"); java.io.File(dir, "p/.prettierrc").writeText("{}")
        fun request(text: String, language: String, path: String? = file.path, own: Boolean = false, start: Int = 0, end: Int = 0) = org.json.JSONObject().put("path", path).put("text", text).put("name", "a").put("language", language)
            .put("indent", "\t").put("tabSize", 4).put("start", start).put("end", end).put("settings", org.json.JSONObject().put("types", "all").put("rules", org.json.JSONArray(listOf("no-var", "no-undef"))).put("width", "100").put("indent", "editor").put("project", own))
        var n = 0; var calls = ArrayList<List<String>>()
        java.nio.file.Files.createSymbolicLink(java.io.File(dir, "link").toPath(), java.io.File(dir, "work").apply { mkdirs() }.toPath())
        fun work() = java.io.File(dir, "link/${n++}").apply { mkdirs() }
        fun check(r: org.json.JSONObject, lint: String, types: List<String> = listOf("")): List<String> {
            calls = ArrayList(); var type = 0
            val out = BunTool.check(r, work(), pl) { args, _, _ ->
                synchronized(calls) { calls.add(args) }
                if (args[0] == "check") Bun.Result(if (types[type] == "") 0 else 1, types[type++], 1) else Bun.Result(1, lint, 1)
            }
            return (0 until out.length()).map { out.getJSONObject(it) }.map { "${it.getInt("start")}-${it.getInt("end")} ${it.getString("severity")[0]} ${it.opt("rule")} ${it.getString("message")}" }
        }
        val text = "var a = b;\nc.d();\nf(1);\n"
        val lint = """[{"messages":[{"ruleId":"no-var","severity":1,"message":"Unexpected var.","line":1,"column":1,"endLine":1,"endColumn":11},{"ruleId":"no-undef","severity":2,"message":"'b' is not defined.","line":1,"column":9,"endLine":1,"endColumn":10},
            {"ruleId":"no-empty","severity":2,"message":"x","line":1,"column":1},{"ruleId":null,"severity":1,"message":"File ignored","line":1,"column":1}]}]"""
        val types = "a.ts(2,3): error TS2339: Property 'd' does not exist on type '{ x: string; }'.\nb.ts(1,1): error TS2339: x\na.ts(3,1): error TS2554: Expected 2-3 arguments, but got 1.\na.ts(1,1): error TS2307: Cannot find module './b' or its type.\na.ts(1,1): error TS2580: Cannot find name 'process'.\na.ts(1,1): error TS6133: 'a' is declared but its value is never read.\na.ts(1,9): error TS6133: 'b' is declared but its value is never read.\na.ts(1,5): error TS7006: x\na.ts(3,3): error TS2307: Cannot find module 'react' or its type.\n"
        eq("bun: reguły i typy", check(request(text, "typescript"), lint, listOf(types)), listOf("0-10 w no-var Użyj let", "13-14 e TS2339 Typ „{ x: string; }” nie ma „d”", "18-19 e TS2554 Oczekiwano 2-3, a jest 1", "0-3 e TS2307 Cannot find module './b' or its type.", "8-9 w TS6133 'b' is declared but its value is never read.", "20-21 e TS2307 Cannot find module 'react' or its type."))
        eq("bun: niezapisany plik – typy bez projektu", check(request(text, "typescript", null), lint, listOf("file.ts(2,3): error TS2339: Property 'd' does not exist on type 'X'.\nfile.ts(3,1): error TS2307: Cannot find module './b' or its type.")), listOf("0-10 w no-var Użyj let", "13-14 e TS2339 Typ „X” nie ma „d”"))
        check("bun: niezapisany plik bez tsconfig", org.json.JSONObject(java.io.File(dir, "work/${n - 1}/tsconfig.json").readText()).let { !it.has("extends") && it.getJSONObject("compilerOptions")["moduleDetection"] == "force" })
        check(request(text, "javascript"), lint)
        check("bun: konfiguracja projektu dopiero za zgodą", calls.first { it[0] == "lint" }.let { "--no-script" in it && "--rule" in it && it.none { a -> dir.path in a } }) { "$calls" }
        check(request(text, "javascript", own = true), lint)
        check("bun: konfiguracja projektu za zgodą", calls.first { it[0] == "lint" }.let { "--rule" !in it && "--stdin-filename=${file.path}" in it }) { "$calls" }
        eq("bun: błąd składni bez typów", listOf("typescript" to 6, "javascript" to 7).map { (l, column) -> check(request("a = 1 }", l), """[{"messages":[{"ruleId":null,"fatal":true,"severity":2,"message":"Parsing error: Unexpected token }","line":1,"column":$column}]}]""", listOf(types)) }, List(2) { listOf("6-7 e null Nieoczekiwane „}”") })
        eq("bun: usunięte ustawienie tsconfig", check(request(text, "typescript"), """[{"messages":[]}]""", listOf("tsconfig.json(1,1): error TS5102: Option 'charset' has been removed.\n\nnote: Stopped before type checking", types)).size, 6)
        val config = org.json.JSONObject(java.io.File(dir, "work/${n - 1}/tsconfig.json").readText())
        eq("bun: tsconfig kopii", listOf(config["extends"], config.getJSONObject("compilerOptions").let { it.has("charset") && it.isNull("charset") }, config.getJSONObject("compilerOptions")["noEmit"], config.getJSONArray("files").getString(0)),
            listOf(java.io.File(dir, "p/tsconfig.json").path, true, true, dir.path + "/work/${n - 1}/types" + file.path))
        check(request(text, "typescript"), """[{"messages":[]}]""", listOf(types))
        check("bun: usunięte ustawienie zapamiętane", calls.count { it[0] == "check" } == 1 && "charset" in java.io.File(dir, "work/${n - 1}/tsconfig.json").readText())
        // NULLS: ustawienia rozszerzenia ponad ustawieniami projektu; w JS bez skutków `let a = null`
        fun nulls(language: String, nulls: Boolean, indexed: Boolean) = request("let cur = null, q = f()\n", language).also { it.getJSONObject("settings").put("nulls", nulls).put("indexed", indexed) }.let { r ->
            val found = check(r, """[{"messages":[]}]""", listOf("a.ts(1,5): error TS18047: 'cur' is possibly 'null'.\na.ts(1,17): error TS18047: 'q' is possibly 'null'.\na.ts(1,1): error TS2322: Type 'number' is not assignable to type 'null'.\na.ts(1,1): error TS2345: Argument of type 'string | null' is not assignable to parameter of type 'string'.\n  Type 'null' is not assignable to type 'string'.\na.ts(1,1): error TS2339: Property 'a' does not exist on type 'never'."))
            val o = org.json.JSONObject(java.io.File(dir, "work/${n - 1}/tsconfig.json").readText()).getJSONObject("compilerOptions")
            listOf(found.size, o.opt("strictNullChecks"), o.opt("noUncheckedIndexedAccess"))
        }
        eq("bun: możliwy null", listOf(nulls("javascript", true, false), nulls("javascript", false, true), nulls("typescript", true, false)), listOf(listOf(1, true, null), listOf(1, null, true), listOf(5, null, null)))
        // LINT-FIX, LINT-OX: poprawki reguł i wynik oxlint z miejscami w bajtach
        fun list(a: org.json.JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }
        val same = BunTool.check(request("let żó = 1;\nif (x == 1) f(\\d);", "javascript"), work(), pl + mapOf("no-undef" to "x", "Remove the `\\`." to "Usuń ukośnik")) { args, _, _ -> if (args[0] == "check") Bun.Result(0, "", 1) else Bun.Result(1, """[{"messages":[
            {"ruleId":"no-var","severity":1,"message":"m","line":1,"column":5,"endLine":1,"endColumn":7,"fix":{"range":[0,11],"text":"const żó = 1;"}},{"ruleId":"no-var","severity":1,"message":"m","line":2,"column":7,"fix":{"range":[5,900],"text":""},
            "suggestions":[{"desc":"Use '==='","fix":{"range":[18,20],"text":"==="}},{"desc":"Remove the `\\`.","fix":{"range":[26,27],"text":""}}]}]}]""", 1) }
        eq("bun: poprawki reguł", list(same).map { o -> list(o.getJSONArray("fixes")).map { listOf(it["title"], it["start"], it["end"], it["text"], it["safe"]) } },
            listOf(listOf(listOf("let → const", 0, 11, "const żó = 1;", true)), listOf(listOf("== → ===", 18, 20, "===", false), listOf("Usuń ukośnik", 26, 27, "", false))))
        fun fixed(output: String) = work().let { w -> BunTool.fix(request("var a = 1", "typescript"), w) { args, _, _ -> check("bun: tylko podgląd poprawek", "--fix-dry-run" in args && "--fix" !in args && "--stdin" in args); Bun.Result(1, output, 1) } }.getString("text")
        eq("bun: napraw automatycznie", listOf(fixed("""[{"messages":[],"output":"const a = 1"}]"""), fixed("""[{"messages":[]}]""")), listOf("const a = 1", "var a = 1"))
        val ox = """note: Using .oxlintrc.json. eslint.config.js is ignored.
{ "diagnostics": [{"message": "Unexpected var","code": "eslint(no-var)","severity": "error","filename": "a.js","labels": [{"span": {"offset": 10,"length": 3,"line": 2,"column": 1}}]},
{"message": "'ż' is not defined.","code": "eslint(no-undef)","severity": "warning","filename": "a.js","labels": [{"label": "first","span": {"offset": 5,"length": 2}}]},
{"message": "`x` of 'y'","code": "typescript(no-x)","severity": "warning","filename": "a.js","labels": [{"label": "defined here","span": {"offset": 0,"length": 1}},{"label": "duplicated here","span": {"offset": 14,"length": 2}}]},
{"message": "Unclosed block","severity": "error","filename": "sub/b.js","labels": []},{"message": "File ignored","severity": "warning","filename": "a.js","labels": []}],
 "number_of_files": 1 }"""
        val oxText = "a = \"ż\";\nvar ż;"
        eq("oxlint: jeden plik", check(request(oxText, "javascript", own = true), ox), listOf("9-12 e no-var Użyj let", "5-6 w no-undef „ż” nie istnieje", "13-14 w typescript/no-x `x` of 'y'", "0-1 e null Niezamknięty blok"))
        val broken = Bun.Result(1, "", 1, "error: Cannot use the configuration file /data/x/.oxlintrc.json:\nFailed to load config \"./x.json\" to extend from.\n\nx")
        eq("oxlint: zepsuta konfiguracja", BunTool.reason(broken), "Cannot use the configuration file .oxlintrc.json: Failed to load config \"./x.json\" to extend from.")
        // TYPES-DTS: deklaracje, które widzi projekt, bez samego sprawdzanego pliku
        val T = com.code.ide.tools.TsConfig
        fun put(p: String, t: String) = java.io.File(dir, p).apply { parentFile.mkdirs(); writeText(t) }
        eq("tsconfig: komentarze i przecinki", T.plain("\uFEFF{ // a\n\"b\": \"// c, ]\\\"\", /* , */ \"d\": [1, 2, ], }").replace(Regex("\\s"), ""), "{\"b\":\"//c,]\\\"\",\"d\":[1,2]}")
        put("t/base.json", """{"include":["lib"],"exclude":["gen"]}"""); val web = put("t/web/tsconfig.json", """{"extends":"../base","include":["src","t/**/*","one.ts","*.d.ts","x/*.vue"]}""")
        put("t/tsconfig.json", """{"files":[],"references":[{"path":"web"}]}"""); val t = java.io.File(dir, "t").path
        eq("tsconfig: deklaracje", T.read(web)!!.declarations().map { it.removePrefix("$t/web/") }, listOf("src/**/*.d.ts", "t/**/*.d.ts", "*.d.ts"))
        eq("tsconfig: dziedziczone wykluczenia", T.read(web)!!.exclude, listOf("$t/gen"))
        eq("tsconfig: projekt pliku z references", listOf("web/src/a/b.ts", "web/z.ts").map { T.of(java.io.File(t, "tsconfig.json"), java.io.File(t, it)).path.removePrefix(t) }, listOf("/web/tsconfig.json", "/tsconfig.json"))
        put("t/web/tsconfig.json", """{"files":[],"include":[],"references":[{"path":"./tsconfig.lib.json"}]}"""); put("t/dir.json", """{"include":["${'$'}{configDir}/app"],"compilerOptions":{"paths":{"@/*":["${'$'}{configDir}/app/*"]}}}""")
        val lib = T.read(put("t/web/tsconfig.lib.json", """{"extends":"../dir"}"""))!!
        eq("tsconfig: references pośrednio", T.read(java.io.File(t, "tsconfig.json"))!!.projects().map { it.file }, listOf(lib.file))
        eq("tsconfig: configDir to folder dziedziczącego", lib.include + lib.directed().toString().replace("\\/", "/"), listOf("$t/web/app", """{"paths":{"@/*":["$t/web/app/*"]}}"""))
        java.io.File(dir, "p/tsconfig.json").writeText("""{"include":["src"]}""")
        check(request(text, "typescript"), """[{"messages":[]}]""", listOf(types))
        eq("bun: deklaracje projektu przy jednym pliku", org.json.JSONObject(java.io.File(dir, "work/${n - 1}/tsconfig.json").readText()).let { listOf(it.getJSONArray("include").toList(), file.path in it.getJSONArray("exclude").toList()) },
            listOf(listOf(java.io.File(dir, "p/src/**/*.d.ts").path), true))
        // PROJECT-PROBLEMS: konfiguracja ESLint projektu nie trafia do folderu roboczego, bo Bun by ją uruchomił
        val whole = java.io.File(dir, "all")
        put("all/a.ts", "\r\nlet q = 1\n"); put("all/s.js", "var a = await b"); put("all/m.js", "export {}"); put("all/eslint.config.js", "evil()"); put("all/sub/.eslintrc.cjs", "evil()"); put("all/x.min.js", "1")
        put("all/out/o.js", "1"); put("all/node_modules/n/i.js", "1"); put("all/.gitignore", "/out/\n*.log\n"); val linted = ArrayList<String>()
        fun project(own: Boolean, types: String) = work().let { w ->
            linted.clear(); calls = ArrayList()
            com.code.ide.tools.ProjectCheck.run(request("", "typescript", whole.path, own), w, pl) { args, at, _ ->
                synchronized(calls) { calls.add(args) }
                if (args[0] == "check") Bun.Result(1, if ("a.ts" in java.io.File(args.last()).readText()) types.replace("@", whole.path) else "", 1) else {
                    val names = args.drop(args.indexOf("--") + 1); linted.add(names.joinToString(" ") + if ("sourceType:script" in args) " script" else "")
                    if (at != whole) at.walk().forEach { if (it.name.contains("eslint")) throw AssertionError("$it") }
                    Bun.Result(1, org.json.JSONArray(names.map { org.json.JSONObject().put("filePath", java.io.File(at, it).path).put("messages", org.json.JSONArray(
                        if (it == "s.js" && "sourceType:script" in args) """[{"ruleId":null,"fatal":true,"severity":2,"message":"Parsing error: x","line":1,"column":9}]""" else if (it == "s.js") """[{"ruleId":"no-var","severity":1,"message":"m","line":1,"column":1}]""" else "[]")) }).toString(), 1)
                }
            }
        }
        val one = project(false, "@/a.ts(2,5): error TS2322: Type 'a' is not assignable to type 'b'.\n@/node_modules/n/i.d.ts(1,1): error TS2322: x\n")
        eq("projekt: pliki i sposób sprawdzania", linted, listOf("a.ts", "s.js script", "m.js s.js"))
        eq("projekt: problemy", one.getJSONArray("problems").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.map { listOf(it["file"], it["line"], it["column"], it["severity"], it["rule"]) },
            listOf(listOf("a.ts", 1, 4, "error", "TS2322"), listOf("s.js", 0, 0, "warning", "no-var")))
        eq("projekt: niepełne typy", listOf(one, project(false, "@/a.ts(1,1): error TS1005: x\nnote: Stopped before type checking 1 file.")).map { it["partial"] }, listOf(false, true))
        project(true, ""); eq("projekt: ESLint projektu za zgodą", linted.size to calls.none { "--rule" in it }, 1 to true)
        val oxProject = work().let { w -> com.code.ide.tools.ProjectCheck.run(request("", "typescript", whole.path, true), w, pl) { args, _, _ -> Bun.Result(if (args[0] == "check") 0 else 1, if (args[0] == "check") "" else """{"diagnostics":[
            {"message":"m","code":"eslint(no-var)","severity":"error","filename":"a.ts","labels":[{"span":{"offset":2,"length":3}}]},{"message":"m","code":"eslint(no-var)","severity":"error","filename":"other.ts","labels":[]}]}""", 1) } }
        eq("projekt: oxlint", list(oxProject.getJSONArray("problems")).map { listOf(it["file"], it["line"], it["column"], it["rule"]) }, listOf(listOf("a.ts", 1, 0, "no-var")))
        var finished = false
        val failed = try { BunTool.check(request(text, "typescript"), work(), pl) { args, _, _ -> if (args[0] == "check") { Thread.sleep(200); finished = true }; Bun.Result(1, "", 1) }; false } catch (e: java.io.IOException) { true }
        check("bun: błąd reguł czeka na koniec typów", failed && finished)
        // TS-ENGINE: miejsce nazwy i kilka zmian jako jedna
        val E = com.code.ide.editor.CodeEngine
        eq("silnik: początek nazwy", listOf("a.\$b1|", "a.|", "a|b", "|", "ż_|(").map { t -> t.indexOf('|').let { E.nameStart(t.removeRange(it, it + 1), it) } }, listOf(2, 2, -1, 0, 0))
        fun merge(vararg e: Triple<Int, Int, String>) = E.merge("abcdef", org.json.JSONArray(e.map { org.json.JSONObject().put("start", it.first).put("end", it.second).put("text", it.third) }))?.let { listOf(it.start, it.end, it.text) }
        eq("silnik: łączenie zmian", listOf(merge(Triple(4, 5, ""), Triple(1, 2, "X"), Triple(2, 2, "Y")), merge(), merge(Triple(0, 3, ""), Triple(2, 4, "")), merge(Triple(5, 7, ""))), listOf(listOf(1, 5, "XYcd"), null, null, null))
        com.code.ide.files.AppSpace.delete(java.io.File(dir, "work"))
        check("bun: sprzątanie kopii nie rusza projektu", keep.isFile && !java.io.File(dir, "work").exists() && project.list()!!.isEmpty())
        fun format(r: org.json.JSONObject, code: Int = 0, error: String = ""): String { calls = ArrayList(); return BunTool.format(r, work(), pl) { args, _, input -> calls.add(args); Bun.Result(code, input!!.uppercase() + "\n", 1, error) }.toString() }
        eq("bun: format", format(request("a{}", "css")), """{"text":"A{}\n"}""")
        eq("bun: format – ustawienia aplikacji", calls.single(), listOf("fmt", "--no-script", "--stdin-filepath=file.css", "--no-config", "--no-editorconfig", "--print-width=100", "--use-tabs", "--tab-width=4", "--end-of-line=auto"))
        format(request("a", "typescript").also { it.getJSONObject("settings").put("semi", "needed").put("quotes", "single").put("commas", "none").put("parens", "avoid").put("spacing", "off") })
        eq("bun: format – styl", calls.single().drop(8), listOf("--no-semi", "--single-quote", "--trailing-comma=none", "--arrow-parens=avoid", "--no-bracket-spacing", "--end-of-line=auto"))
        format(request("a", "typescript").also { it.getJSONObject("settings").put("semi", "always").put("quotes", "double").put("commas", "all").put("parens", "always").put("spacing", "on") })
        eq("bun: format – styl domyślny Buna", calls.single().size, 9)
        eq("bun: format zaznaczenia", org.json.JSONObject(format(request("x\n  a\n    b\ny", "css", start = 5, end = 9)))["text"], "x\n  A\n    B\ny")
        eq("bun: format – błąd", org.json.JSONObject(format(request("a {\n", "css"), 2, "error: Unclosed block\n    at file.css:1:3")).getJSONObject("error").let { listOf(it["code"], it["start"], it["message"]) }, listOf("syntax", 2, "Niezamknięty blok"))
        eq("bun: opisy w manifeście", listOf("\"pl\":{\"a\":\"b\"}", "\"pl\":{\"a\":1}", "\"pl\":[]").map { m -> try { com.code.ide.extension.ExtensionTool.parse(org.json.JSONObject(BUN.dropLast(1) + ",\"messages\":{$m}}")) { it }.messages.toString() } catch (e: com.code.ide.extension.ExtensionError) { "bad" } }, listOf("{pl={a=b}}", "bad", "bad"))
        // BUN-RUN 3/4: polecenie, wyjście, skrypty i procesy polecenia
        eq("uruchom: nazwy jako słowa powłoki", listOf("src/żółw.ts", "a b\"\$c.ts", "", "it's").map(BunRun::quote), listOf("src/żółw.ts", "'a b\"\$c.ts'", "''", "'it'\\''s'"))
        // TERM: wyjście z barwami, folder i uzupełnianie nazw
        val out = Terminal.Output(22)
        for (part in listOf("a\u001B[1", ";31mb\u001B]0;t\u0007\u001B[0m\r\n", "\u001B[33m10%\r", "\u001B[92m100%\u001B[39m\n", "\u001B[2J\u0000x")) out.add(part)
        eq("terminal: kody i pasek postępu", out.text(), "ab\n100%\nx" to listOf(Terminal.Output.Run(1, 1, true, false), Terminal.Output.Run(2, -1, false, false), Terminal.Output.Run(3, 2, false, false), Terminal.Output.Run(7, -1, false, false)))
        repeat(50) { out.add("\u001B[2;38;5;4mwiersz\u001B[0m $it\n") }
        out.text()
        eq("terminal: ostatnia część długiego wyjścia", out.text(), "…\nwiersz 48\nwiersz 49\n" to listOf(2, 8, 12, 18).mapIndexed { i, at -> if (i % 2 == 0) Terminal.Output.Run(at, 4, false, true) else Terminal.Output.Run(at, -1, false, false) })
        out.start("$ x\n"); out.add("\u001B[31my")
        eq("terminal: tylko ostatnie polecenie", out.latest(), "$ x\ny")
        out.start("$ z\n")
        eq("terminal: polecenie od nowego wiersza, zwykłą barwą", out.text().let { (t, r) -> t.takeLast(9) to r.last().let { it.color to t.length - it.at } }, "\$ x\ny\n\$ z\n".takeLast(9) to (-1 to 4))
        eq("terminal: barwy z motywu", Terminal.palette(1, 2, listOf(0xDB4B4B, 0x9ECE6A, 0xE0AF68, 0x7AA2F7, 0xBB9AF7, 0x73DACA, 0xEEEEEE)).toList(), listOf(1, 0xDB4B4B, 0x9ECE6A, 0xE0AF68, 0x7AA2F7, 0xBB9AF7, 0x73DACA, 2))
        val terminal = Terminal(java.io.File(dir, "term"))
        for (n in listOf("web/app.ts", "web/app test.ts", "webpack.js", ".env")) java.io.File(terminal.home, n).apply { parentFile!!.mkdirs(); writeText("") }
        eq("terminal: uzupełnianie nazw", listOf("cat webp", "ls w", "ls ", "cat web/app\\ ", "a|web/", "cat x").map { t -> terminal.complete(t)?.let { listOf(it.cut, it.insert, it.names.joinToString()) } },
            listOf(listOf(4, "webpack.js ", ""), listOf(1, "web", ""), listOf(0, "web", ""), listOf(5, "app\\ test.ts ", ""), listOf(0, "app", ""), null))
        eq("terminal: lista plików", terminal.complete("ls web")!!.names, listOf("web/", "webpack.js"))
        fun scripts(t: String) = PackageScripts.find(t).map { check("package.json: miejsce nazwy", t.substring(it.start, it.end) == it.name); "${t.substring(0, it.start).count { c -> c == '\n' }} ${it.name}" }
        eq("package.json: skrypty", scripts("{\n \"a\": {\"scripts\": {\"no\": \"x\"}},\n \"scripts\": {\n  \"dev\": \"echo \\\"{\",\n  \"b:c\":\n   \"x\", \"d\": [\"e\"]\n },\n \"files\": [\"scripts\"], \"x\": {\"y\": \"z\"}\n}"), listOf("3 dev", "4 b:c", "5 d"))
        eq("package.json: niedokończony", scripts("{\"scripts\": {\n\"dev\": \"x\n\"test\": \"y\",\n\"q"), listOf("1 dev"))
        eq("terminal: exit", listOf("exit", "exit 3", "exit;", "exits", "exit x", "echo exit").map(Terminal.EXIT::matches), listOf(true, true, true, false, false, false))
        for (l in listOf("a", "b", "a")) terminal.remember(l)
        eq("terminal: historia bez powtórzeń", terminal.history, listOf("b", "a"))
        val home = java.io.File(dir, "p")
        java.io.File(home, "package.json").writeText("""{"scripts":{"dev":"x","a b":"y"}}""")
        eq("uruchom: folder projektu i skrypty", BunRun.project(project) to BunRun.scripts(home).sorted(), home.absoluteFile to listOf("a b", "dev"))   // org.json na JVM nie trzyma kolejności
        eq("uruchom: polecenia dla pliku", listOf(BunRun.command(file, home), BunRun.command(java.io.File(project, "b c.test.ts"), home), BunRun.command(file, home, "build"), BunRun.command(java.io.File(home, "-x.js"), home), BunRun.command(java.io.File(home, "-x.test.js"), home)), listOf("run src/a.ts", "test './src/b c.test.ts'", "build ./src/a.ts --outdir=dist", "run ./-x.js", "test ./-x.test.js"))
        eq("uruchom: strona HTML", BunRun.command(java.io.File(project, "a b.HTML"), home), "--hot 'src/a b.HTML'")
        eq("uruchom: początek z package.json", listOf("""{"scripts":{"start":"x","dev":"y"},"devDependencies":{"a":"1"}}""" to true, """{"scripts":{"dev":"y"},"devDependencies":{"a":"1"}}""" to false, """{"scripts":{"start":"x"},"dependencies":{}}""" to false, "{}" to true)
            .mapIndexed { i, (json, installed) -> java.io.File(dir, "first$i").let { d -> d.mkdirs(); java.io.File(d, "package.json").writeText(json); if (installed) java.io.File(d, "node_modules").mkdir(); BunRun.first(d) } }, listOf("run dev", "install", "run start", "install"))
        eq("uruchom: adres dopiero z pełnego wiersza", listOf("http://localhost:30", "http://localhost:3000/\n").map { t -> BunRun.lines(t).let(BunRun::pageUrl) }, listOf(null, "http://localhost:3000/"))
        eq("uruchom: adres strony", listOf("url: http://localhost:3000/\nx", "Local: http://0.0.0.0:80", "see https://bun.sh http://127.0.0.1:5/a?b=1)", "https://bun.sh").map(BunRun::pageUrl), listOf("http://localhost:3000/", "http://localhost:80", "http://127.0.0.1:5/a?b=1", null))
        val proc = java.io.File(dir, "proc")
        for ((pid, env) in mapOf("1" to "A=1\u0000RUN=7\u0000", "2" to "RUN=77\u0000", "3" to "XRUN=7\u0000", "self" to "RUN=7\u0000")) java.io.File(proc, pid).apply { mkdirs(); java.io.File(this, "environ").writeText(env) }
        java.io.File(proc, "4").mkdirs()
        eq("uruchom: procesy polecenia", com.code.ide.tools.Bun.marked(proc, "RUN=7"), listOf(1))
    } finally { com.code.ide.files.AppSpace.delete(dir) }
}

/** Wynik `check` i `format`: przycinanie, łączenie, przesuwanie zakresów, kursor po formatowaniu. */
private fun problemTests() {
    fun show(l: List<Problem>) = l.map { "${it.start}-${it.end} ${if (it.error) "E" else "W"} ${it.message}${it.rule?.let { r -> " [$r]" } ?: ""}" }
    val raw = org.json.JSONArray("""[{"start":-5,"end":3,"severity":"error","message":"a\u202Eb\nc"},{"start":90,"end":4,"severity":"warning","message":"x","rule":"no-x"},{"start":1,"end":2},"x",{"start":1,"end":2,"message":" "}]""")
    eq("tools: odpowiedź check", show(Problem.parse(raw, 10)), listOf("0-3 E ab c", "10-10 W x [no-x]"))
    fun p(s: Int, e: Int, error: Boolean = true, rule: String? = null) = Problem(s, e, error, "m", rule)
    val line = { at: Int -> at / 10 }
    eq("tools: błąd składni raz w linii", show(Problem.merge(listOf(listOf(p(12, 13), p(30, 31)), listOf(p(15, 16), p(2, 3, false, "r"), p(40, 41), p(41, 42)), listOf(p(13, 14, true, "r"))), line)),
        listOf("2-3 W m [r]", "12-13 E m", "13-14 E m [r]", "30-31 E m", "40-41 E m", "41-42 E m"))
    eq("tools: ta sama reguła z dwóch narzędzi", show(Problem.merge(listOf(listOf(p(5, 9, false, "r")), listOf(p(5, 6, false, "r"), p(5, 6, false, "q"))), line)), listOf("5-9 W m [r]", "5-6 W m [q]"))
    fun shift(at: Int, before: Int, after: Int) = Problem.shift(listOf(p(10, 15)), at, before, after).map { it.start to it.end }
    eq("tools: zakres po zmianie tekstu", listOf(shift(2, 0, 3), shift(20, 1, 0), shift(12, 0, 2), shift(12, 2, 0), shift(8, 4, 0), shift(10, 5, 0), shift(10, 0, 1), shift(15, 0, 1)),
        listOf(listOf(13 to 18), listOf(10 to 15), listOf(10 to 17), listOf(10 to 13), listOf(), listOf(), listOf(11 to 16), listOf(10 to 15)))
    fun fixes(at: Int, before: Int, after: Int) = Problem.shift(Problem.parse(org.json.JSONArray("""[{"start":10,"end":15,"message":"m","fixes":[{"title":"t","start":10,"end":13,"text":"x","safe":true},{"start":4,"end":3,"text":"x"},{"start":1,"end":99,"text":"x"},{"start":1,"end":2}]}]"""), 40), at, before, after)
        .flatMap { p -> p.fixes.map { listOf(it.title, it.start, it.end, it.text, it.safe) } }
    eq("tools: poprawka po zmianie tekstu", listOf(fixes(2, 0, 3), fixes(20, 1, 0), fixes(12, 0, 1), fixes(13, 0, 1), fixes(10, 0, 1)), listOf(listOf(listOf("t", 13, 16, "x", true)), listOf(listOf("t", 10, 13, "x", true)), listOf(), listOf(), listOf()))
    val some = listOf(p(12, 13, false), p(17, 18), p(33, 34))
    eq("tools: pokazany przy kursorze", listOf(15, 19, 12, 50).map { Problem.shown(some, it, line)?.start }, listOf(17, 17, 12, 17))
    eq("tools: błąd w linii przed ostrzeżeniem", listOf(29, 23, 26).map { Problem.shown(listOf(p(22, 23), p(22, 23, false, "a"), p(25, 26, false, "b")), it, line)?.rule }, listOf(null, null, "b"))
    fun caret(marked: String, new: String) = Formatted.caret(marked.replace("|", ""), new, marked.indexOf('|')).let { new.substring(0, it) + "|" + new.substring(it) }
    val new = "foo(a, b);\nbar();\n"
    eq("tools: kursor po formatowaniu", listOf("fo|o( a,b )", "foo|( a,b )", "foo(| a,b )", "foo( a,|b )", "foo( a,b )|", "|foo( a,b )", "foo( a,b );\n\n|bar( )", "foo( a,b );bar(| )").map { caret(it + if ("bar" in it) "" else "\nbar( )", new) },
        listOf("fo|o(a, b);\nbar();\n", "foo|(a, b);\nbar();\n", "foo(|a, b);\nbar();\n", "foo(a, |b);\nbar();\n", "foo(a, b)|;\nbar();\n", "|foo(a, b);\nbar();\n", "foo(a, b);\n|bar();\n", "foo(a, b);\nbar(|);\n"))
    eq("tools: kursor za zmienionym cudzysłowem i średnikiem", listOf("a=\"x\"|;\nb=(1);\n", "a=\"x\";|\nb=(1);\n", "a=\"x\";\nb=(1);|\n", "a=\"x\";\nb=(1);\n|").map { caret(it, "a = 'x'\nb = 1\n") },
        listOf("a = 'x'|\nb = 1\n", "a = 'x'|\nb = 1\n", "a = 'x'\nb = 1|\n", "a = 'x'\nb = 1\n|"))
    eq("tools: najmniejsza podmiana", listOf("abc" to "abc", "abc" to "abXc", "aa" to "a", "" to "x").map { (a, b) -> Formatted.difference(a, b)?.toList() }, listOf(null, listOf(2, 2, 3), listOf(1, 2, 1), listOf(0, 0, 1)))
    val js = "function f(a){if(a)return a.b;var c=1;g(c)}".repeat(40); val css = ".a{color:red}.b>i{margin:0 1px}".repeat(40)
    val html = "<div class=\"a\"><p>x</p></div>".repeat(40); val json = """{"a":1,"b":[true,null]},""".repeat(40)
    val code = "function f(a) {\n  return a;\n}\n".repeat(60); val data = "const x = \"" + "QUJD".repeat(2000) + "\";\n"
    eq("minified: rozpoznane", listOf(js to "javascript", "/* licencja */\n$js\n//# sourceMappingURL=a.map" to "typescript", css to "css", html to "html", json to "json").map { (t, l) -> Minified.looks(t, l) }, List(5) { true })
    eq("minified: zwykłe", listOf(code to "javascript", js.take(400) to "javascript", data + code to "javascript", "[\"" + "QUJD".repeat(500) + "\"]" to "json", js to "markdown", js to "python",
        "<p>" + "Zdanie, a po nim następne. ".repeat(60) + "</p>" to "html", code.repeat(4) + js to "javascript").map { (t, l) -> Minified.looks(t, l) }, List(8) { false })
    val dir = java.nio.file.Files.createTempDirectory("tools").toFile()
    try {
        val deep = java.io.File(dir, "a/b").apply { mkdirs() }; val file = java.io.File(deep, "x.js")
        eq("tools: brak ustawień projektu", ToolsEngine.config(file, ".demorc"), null)
        java.io.File(dir, ".demorc.yaml").writeText("a: 1"); java.io.File(deep, ".demorc").writeText("x".repeat(70_000))
        eq("tools: najbliższe ustawienia projektu", ToolsEngine.config(file, ".demorc"), ".demorc.yaml" to "a: 1")
    } finally { dir.deleteRecursively() }
}

private fun manifestTests() {
    val m = ExtensionManifest.parse(SAMPLE)
    eq("PLUG: przykład – nagłówek", listOf(m.name, m.author, m.version, m.description), listOf("Demo extension", "TiedWithType", "0.1", "example extension for tests"))
    eq("PLUG: przykład – czcionka google jako wpis", m.fonts["DM Mono"], "google: DM Mono :400")
    eq("PLUG: przykład – pliki", m.files().toSet(), setOf("themes/demo_theme.json", "fonts/fira code.ttf", "syntax/manifest.xml",
        "snippets/custom_snippets.json", "blocks/custom_blocks.json"))
    check("PLUG: id bezpieczne", Regex("[a-z0-9][a-z0-9-]*-[0-9a-f]{8}").matches(m.id)) { m.id }
    fun id(a: String, n: String) = ExtensionManifest.parse("""{"name":"$n","author":"$a","version":1,"snippets":[{"source":"a.json"}]}""").id
    eq("PLUG: id bez wielkości liter i spacji", id(" tiedwithtype ", "DEMO EXTENSION"), m.id)
    check("PLUG: id zależy od autora", id("x", "Demo extension") != m.id)
    check("PLUG: id – granica autor/nazwa", id("a b", "c") != id("a", "b c"))
    check("PLUG: id dla nazwy bez łacinki", Regex("[a-z0-9-]+").matches(id("żź", "../..")) && id("ą", "ę") != id("ć", "ł"))

    val round = ExtensionManifest.parse(m.toJson())
    eq("PLUG: toJson round-trip", listOf(round.id, round.version, round.themes, round.fonts, round.syntax, round.snippets, round.blocks),
        listOf(m.id, m.version, m.themes, m.fonts, m.syntax, m.snippets, m.blocks))
    eq("EXT-MANIFEST2: nazwy snippetów", listOf(m.snippets, m.blocks), listOf(mapOf("Moje" to "custom_snippets.json"), mapOf("custom_blocks.json" to "custom_blocks.json")))
    val own = ExtensionManifest.parse(manifest(""""fonts":[{"name":"Moja","source":"@google/Lora"}],"themes":[{"name":"A","source":"a.json","font":"@Google/Fira Code:500"},
        {"name":"B","source":"b.json","font":"@google/Lora"},{"name":"C","source":"c.json","font":"c.ttf"},{"name":"D","source":"d.json","font":"@nerdfonts/Hack"}]"""))
    eq("EXT-MANIFEST2: czcionka motywu ukryta, publiczna użyta ponownie", listOf(own.publicFonts, own.themeFonts, own.fonts - "Moja"), listOf(mapOf("Moja" to "google:Lora"),
        mapOf("A" to "Fira Code 500", "B" to "Moja", "C" to "c", "D" to own.themeFonts["D"]), mapOf("Fira Code 500" to "google:Fira Code:500", "c" to "c.ttf", own.themeFonts["D"] to "nerdfonts:Hack")))
    check("EXT-MANIFEST2: plik czcionki motywu", "fonts/c.ttf" in own.files())
    ExtensionManifest.parse(own.toJson()).let { eq("EXT-MANIFEST2: zapis i odczyt", listOf(it.fonts, it.hidden, it.themeFonts), listOf(own.fonts, own.hidden, own.themeFonts)) }
    check("EXT-MANIFEST2: zapis bez ucieczek", "\"@google/Fira Code:500\"" in own.toJson()) { own.toJson() }
    own.without(setOf("themes/A", "fonts/c", "themes/B")).let { eq("EXT-MANIFEST2: czcionka znika z motywem", listOf(it.fonts.keys, it.themeFonts.keys, it.themes.keys), listOf(setOf("Moja", own.themeFonts["D"]), setOf("D"), setOf("C", "D"))) }
    val min = ExtensionManifest.parse(manifest(""""snippets":[{"source":"a.json"}],"nieznane":{"x":1}""")).toJson()
    check("PLUG: toJson bez pustych pól", listOf("themes", "fonts", "syntax", "blocks", "description", "name\": \"a", "nieznane").none { "\"$it\"" in min } && "\n" in min) { min }
    eq("PLUG: wersja liczbowa", ExtensionManifest.parse(manifest(""""snippets":[{"source":"a.json"}]""", """"name":"n","author":"a","version":0.5""")).version, "0.5")
    eq("PLUG: właściwy folder w nazwie usuwany", ExtensionManifest.parse(manifest(""""themes":[{"name":"T","source":"themes/x.json"}]""")).themes["T"], "x.json")
    val dirty = ExtensionManifest.parse("""{"name":" a\u202Eb\u0007 ","author":"\u2066x\u2069","version":"1","description":"l1\nl2","snippets":[{"source":"a.json"}]}""")
    eq("PLUG: znaki sterujące i kierunkowe", listOf(dirty.name, dirty.author, dirty.description), listOf("ab", "x", "l1 l2"))

    val s = """"snippets":[{"source":"a.json"}]"""
    eq("PLUG: nie JSON", manifestError("[1]"), "manifest_bad:json")
    for ((field, head) in listOf("name" to """"author":"a","version":1""", "name" to """"name":" ","author":"a","version":1""",
        "author" to """"name":"n","version":1""", "version" to """"name":"n","author":"a"""", "version" to """"name":"n","author":"a","version":true""",
        "name" to """"name":5,"author":"a","version":1""", "name" to """"name":"${"x".repeat(81)}","author":"a","version":1""",
        "version" to """"name":"n","author":"a","version":"${"1".repeat(21)}""""))
        eq("PLUG: złe pole $field", manifestError(manifest(s, head)), "manifest_bad:$field")
    eq("PLUG: za długi opis", manifestError(manifest("""$s,"description":"${"x".repeat(501)}"""")), "manifest_bad:description")
    for ((field, extra) in listOf("themes" to """"themes":["a.json"]""", "fonts" to """"fonts":[{"name":"A","source":1}]""", "themes" to """"themes":{"A":"a.json"}""", "snippets" to """"snippets":["a.json"]""", "syntax" to """"syntax":"a.xml"""",
        "snippets" to """"snippets":{"a":"a.json"}""", "blocks" to """"blocks":[1]""", "themes" to """"themes":[{"name":"${"x".repeat(81)}","source":"a.json"}]""",
        "themes" to """"themes":[{"name":" ","source":"a.json"}]""", "themes" to """"themes":[{"name":"A","source":"a.json"},{"name":"A ","source":"b.json"}]""", "snippets" to """"snippets":[{"source":"a.json"},{"source":"a.json"}]""",
        "themes" to """"themes":[{"source":"a.json"}]""", "themes" to """"themes":[{"name":"A"}]""", "themes" to """"themes":[{"name":"A","source":"a.json","font":1}]""",
        "blocks" to """"blocks":[{"name":"A","source":"a.json"},{"name":"B","source":"a.json"}]""", "syntax" to """"syntax":[{"name":"A","source":"a.xml"},{"name":"A","source":"b.xml"}]"""))
        eq("PLUG: zły typ lub wpis $field", manifestError(manifest(extra)), "manifest_bad:$field")
    eq("PLUG: pusty", manifestError(manifest(""""themes":[],"snippets":[]""")), "manifest_empty:")
    for (bad in listOf("../a.json", "a/b.json", "a\\\\b.json", ".a.json", "a..json", "fonts/a.json", "themes/../a.json", "/a.json", "", "a\\u0001.json", "x".repeat(96) + ".json"))
        eq("PLUG: zła nazwa '$bad'", manifestError(manifest(""""themes":[{"name":"T","source":"$bad"}]""")), "name_bad:")
    for (extra in listOf(""""themes":[{"name":"T","source":"a.xml"}]""", """"fonts":[{"name":"F","source":"a.woff"}]""", """"syntax":[{"name":"S","source":"a.json"}]""", """"snippets":[{"source":"a.txt"}]""", """"blocks":[{"source":"a"}]"""))
        eq("PLUG: zły typ pliku $extra", manifestError(manifest(extra)), "file_type:")
    eq("PLUG: czcionka nerdfonts", ExtensionManifest.parse(manifest(""""fonts":[{"name":"F","source":"nerdfonts:Hack:700"}]""")).fonts["F"], "nerdfonts:Hack:700")
    eq("PLUG: błędne wpisy czcionek", ExtensionCheck.badFonts(ExtensionManifest.parse(manifest(""""fonts":[{"name":"A","source":"nerdfonts:a/b"},{"name":"B","source":"google:X:450"},{"name":"C","source":"nerdfonts:Nie Ma"},{"name":"D","source":"nerdfonts:Hack:500"},{"name":"E","source":"nerdfonts:Hack:700"},{"name":"F","source":"google:Nie Ma"},{"name":"G","source":"a.ttf"}]"""))).mapValues { it.value.key },
        mapOf("A" to "font_google", "B" to "font_google", "C" to "font_missing", "D" to "font_variant"))

    val v = ExtensionManifest.Companion::compareVersions
    for ((a, b) in listOf("0.10" to "0.9", "1.0" to "1.0-beta", "1.0-beta" to "0.9", "1.0-beta10" to "1.0-beta9", "1.0-rc" to "1.0-beta",
        "2" to "1.99.99", "1.0.1" to "1.0", "10000000000000000000" to "9999999999999999999"))
        check("PLUG: $a > $b", v(a, b) > 0 && v(b, a) < 0)
    for ((a, b) in listOf("1.0" to "1.0.0", "01.2" to "1.2", "1.0-beta" to "1-beta"))
        eq("PLUG: $a == $b", v(a, b), 0)
}

private fun archiveTests() {
    ok("PLUG: przykład się wczytuje", demo()) { c, box ->
        eq("PLUG: motyw pod nazwą z manifestu", c.themes.keys.toList(), listOf("Demo Theme"))
        eq("PLUG: tryby", c.modes, mapOf("manifest" to "Manifest"))
        eq("PLUG: liczniki", c.counts, mapOf("themes" to 1, "fonts" to 2, "syntax" to 1, "snippets" to 2, "blocks" to 1, "tools" to 0, "parts" to 0))
        eq("PLUG: bez zależności", c.requires, emptySet<String>())
        eq("PLUG: na dysku tylko pliki rozszerzenia", box.tree(), demoFiles().keys.toSortedSet())
        eq("PLUG: check katalogu", ExtensionCheck.check(box.dir, env()).manifest.name, "Demo extension")
        File(box.dir, "fonts/fira code.ttf").delete()
        eq("PLUG: check bez pliku", ExtensionCheck.check(box.dir, env()).problems.mapValues { it.value.key }, mapOf("fonts/Fira Code" to "file_missing"))
        check("PLUG: check nie kasuje katalogu", box.dir.isDirectory)
    }
    // manifest na końcu, folder nadrzędny, śmieci macOS, pliki spoza manifestu, inna wielkość liter
    val nested = linkedMapOf<String, String>()
    nested["demo/"] = ""
    for ((k, v) in demoFiles()) if (k != "manifest.json") nested["demo/" + k.replace("demo_theme", "Demo_Theme")] = v
    nested["demo/themes/extra.json"] = "{}"; nested["demo/readme.txt"] = "x"; nested["__MACOSX/demo/._manifest.json"] = "x"; nested[".DS_Store"] = "x"
    nested["demo/manifest.json"] = SAMPLE
    ok("PLUG: folder nadrzędny, manifest na końcu", zip(nested)) { _, box -> eq("PLUG: tylko pliki z manifestu", box.tree(), demoFiles().keys.toSortedSet()) }
    ok("PLUG: manifest w korzeniu obok folderu", demo("inne/x.txt" to "x"))
    fails("PLUG: dwa foldery najwyższego poziomu", "manifest_missing", zip(nested + ("inny/x" to "y")))
    fails("PLUG: manifest za głęboko", "manifest_missing", zip(mapOf("a/b/manifest.json" to SAMPLE)))
    fails("PLUG: brak manifestu", "manifest_missing", demo("manifest.json" to null))
    fails("PLUG: zły manifest", "manifest_bad", demo("manifest.json" to "{"), detail = "json")
    fails("PLUG: pusty manifest", "manifest_empty", zip(mapOf("manifest.json" to manifest(""""x":1"""))))
    fails("PLUG: ogromny manifest", "limit", demo("manifest.json" to SAMPLE + " ".repeat(ExtensionArchive.MAX_MANIFEST)), detail = "manifest")
    fails("PLUG: głęboko zagnieżdżony manifest", "manifest_bad", demo("manifest.json" to "{\"x\":" + "[".repeat(60000)))
    fails("PLUG: zła nazwa w manifeście", "name_bad", only(""""snippets":[{"source":"../a.json"}]"""))
    fails("PLUG: zły typ pliku", "file_type", only(""""snippets":[{"source":"a.exe"}]"""))
    fails("PLUG: zła czcionka google", "font_google", only(""""fonts":[{"name":"F","source":"google:"}]"""))
    skips("PLUG: brak pliku", demo("syntax/manifest.xml" to null), "syntax/Manifest" to "file_missing")
    skips("PLUG: plik w złym folderze", demo("fonts/fira code.ttf" to null, "themes/fira code.ttf" to "FONT"), "fonts/Fira Code" to "file_missing")
    fails("PLUG: jedyny plik nie istnieje", "file_missing", only(""""snippets":[{"source":"a.json"}]"""), file = "snippets/a.json")
    fails("PLUG: nie ZIP", "zip_bad", "to nie jest zip".toByteArray())
    fails("PLUG: pusty strumień", "zip_bad", ByteArray(0))
    fails("PLUG: ucięty ZIP", "zip_bad", demo().copyOf(120))
    for (p in listOf("../zle.txt", "themes/../../zle.txt", "/abs.txt", "a\\b.txt", "__MACOSX/../x"))
        fails("PLUG: ścieżka $p", "zip_path", demo(p to "x"))
    fails("PLUG: dwa wpisy różne wielkością liter", "zip_duplicate", demo("themes/DEMO_theme.json" to THEME))
    val twice = String(zip(demoFiles() + ("dup1" to "a") + ("dup2" to "b")), Charsets.ISO_8859_1).replace("dup2", "dup1")
    fails("PLUG: dwa wpisy o tej samej nazwie", "zip_duplicate", twice.toByteArray(Charsets.ISO_8859_1))
    fails("PLUG: za dużo wpisów", "limit", zip(demoFiles() + (1..ExtensionArchive.MAX_ENTRIES).associate { "x$it" to "" }), detail = "entries")
    val manyGroups = "{\"snippets\":{},\"groups\":{\"html\":[" + (1..40_000).joinToString { "\"grupa$it\"" } + "]}}"
    fails("PLUG: tysiące grup", "limit", zip(mapOf("manifest.json" to """{"name":"G","author":"Ja","version":"1","snippets":[{"source":"a.json"}]}""", "snippets/a.json" to manyGroups)), detail = "snippets")
    val padded = "{\"snippets\":{\"html\":{\"a\":\"p\"}}}" + " ".repeat(1_000_000)
    fails("PLUG: pliki snippetów razem ponad limit", "limit", zip(mapOf("manifest.json" to """{"name":"G","author":"Ja","version":"1","snippets":[${(1..5).joinToString { "{\"source\":\"$it.json\"}" }}]}""") +
        (1..5).associate { "snippets/$it.json" to padded }), detail = "snippets_total")
    // bomba: mały ZIP, ogromna treść w pliku spoza manifestu
    val bomb = ByteArrayOutputStream()
    ZipOutputStream(bomb).use { z ->
        z.putNextEntry(ZipEntry("themes/bomb.json"))
        val zero = ByteArray(1 shl 20)
        repeat((ExtensionArchive.MAX_UNPACKED shr 20).toInt() + 8) { z.write(zero) }
        z.closeEntry()
    }
    check("PLUG: bomba jest mała", bomb.size() < 1 shl 20)
    fails("PLUG: bomba przerwana", "limit", bomb.toByteArray(), detail = "unpacked")
    val noise = ByteArray(ExtensionArchive.MAX_ZIP.toInt() + 1024).also { java.util.Random(1).nextBytes(it) }
    fails("PLUG: ZIP za duży", "limit", zipBytes(listOf("x" to noise)), detail = "zip")
    val box = Box()
    val broken = object : java.io.InputStream() { override fun read(): Int = throw java.io.IOException("urwane") }
    eq("PLUG: błąd odczytu", try { ExtensionArchive.unpack(ExtensionArchive.zip(broken), box.dir, env()); null } catch (x: ExtensionError) { x.key }, "zip_bad")
    check("PLUG: błąd odczytu – nic nie zostaje", box.work.list()!!.isEmpty())
    box.dir.mkdirs(); File(box.dir, "moje.txt").writeText("x")
    check("PLUG: niepusty katalog nietknięty", try { box.unpack(demo()); false } catch (x: IllegalArgumentException) { File(box.dir, "moje.txt").isFile })
    box.work.deleteRecursively()

    val id = ExtensionManifest.parse(SAMPLE).id
    fails("PLUG: nazwa i autor wbudowanego", "reserved", demo(), env(reserved = setOf(id)))
    for ((what, c) in listOf("U+200B" to "\u200B", "U+FEFF" to "\uFEFF", "U+00AD" to "\u00AD", "U+2060" to "\u2060", "podwójna spacja" to "  ", "U+00A0" to "\u00A0", "U+2028" to "\u2028")) {
        fun m(name: String) = ExtensionManifest.parse("""{"name":"$name","author":"Ja","version":"1","snippets":[{"source":"a.json"}]}""")
        val sep = if (c.isBlank() || c == "\u2028") c else " $c"
        eq("PLUG: $what w nazwie nie tworzy innego rozszerzenia", m("Moje${sep}motywy").let { it.name to it.id }, m("Moje motywy").let { it.name to it.id })
    }
}

private fun contentTests() {
    val theme = "themes/demo_theme.json"
    skips("PLUG: zły motyw", demo(theme to "{}"), "themes/Demo Theme" to "theme_bad")
    fails("PLUG: jedyny motyw zły", "theme_bad", only(""""themes":[{"name":"T","source":"t.json"}]""", "themes/t.json" to "{}"), file = "themes/t.json")
    skips("PLUG: czcionka motywu spoza listy", demo(theme to THEME.replace("\"@editor\"", "\"Obca\"")), "fonts/Obca" to "font_unknown") { check("PLUG: motyw bez obcej czcionki", it.themes.values.single().fonts.let { f -> f.isNotEmpty() && "Obca" !in f }) }
    fun own(font: String) = demo("manifest.json" to SAMPLE.replace("\"demo_theme.json\"", "\"demo_theme.json\", \"font\": \"$font\""))
    skips("EXT-MANIFEST2: własna czcionka motywu pierwsza, poza licznikiem", own("@google/Lora")) { eq("EXT-MANIFEST2: motyw i licznik", listOf(it.themes.values.single().fonts.first(), it.counts["fonts"], it.manifest.hidden), listOf("Lora", 2, setOf("Lora"))) }
    skips("EXT-MANIFEST2: brak czcionki motywu", own("@nerdfonts/Nie Ma"), "fonts/Nie Ma Nerd Font" to "font_missing") { check("EXT-MANIFEST2: motyw zostaje bez niej", "Nie Ma Nerd Font" !in it.themes.values.single().fonts && it.manifest.hidden.isEmpty()) }
    skips("PLUG: czcionka motywu – dokładna nazwa", demo(theme to THEME.replace("Fira Code", "fira code")), "fonts/fira code" to "font_unknown")
    skips("PLUG: zła czcionka", demo("fonts/fira code.ttf" to "nie czcionka"), "fonts/Fira Code" to "font_bad") {
        eq("PLUG: zła czcionka – licznik i lista", it.counts["fonts"] to it.manifest.fonts.keys.toList(), 1 to listOf("DM Mono"))
        check("PLUG: motyw bez złej czcionki", "Fira Code" !in it.themes.values.single().fonts)
    }
    skips("PLUG: zła składnia", demo("syntax/manifest.xml" to "<MODE>"), "syntax/Manifest" to "mode_bad") { eq("PLUG: zła składnia – bez trybu", it.modes, emptyMap<String, String>()) }
    skips("PLUG: encje", demo("syntax/manifest.xml" to "<!DOCTYPE MODE [<!ENTITY a \"b\">]><MODE><RULES/></MODE>"), "syntax/Manifest" to "mode_bad")
    skips("PLUG: silnik odrzuca składnię", demo(), "syntax/Manifest" to "mode_bad", e = env(modeOk = { "token-invalid" }))
    fails("PLUG: jedyna składnia odrzucona", "mode_bad", only(""""syntax":[{"name":"A","source":"a.xml"}]""", "syntax/a.xml" to MODE), env(modeOk = { "token-invalid" }), detail = "token-invalid")
    skips("PLUG: składnia zależna od błędnej", only(""""syntax":[{"name":"A","source":"a.xml"},{"name":"B","source":"b.xml"},{"name":"C","source":"c.xml"}]""", "syntax/a.xml" to "<MODE>", "syntax/b.xml" to delegating("a::MAIN"), "syntax/c.xml" to MODE), "syntax/A" to "mode_bad", "syntax/B" to "mode_bad") {
        eq("PLUG: zostaje niezależna, bez braków", it.modes.keys.toList() to it.requires, listOf("c") to emptySet<String>())
    }
    val syn = "syntax/manifest.xml"
    fun mode(vararg names: String) = only(""""syntax":[${names.joinToString(",") { "{\"name\":\"L $it\",\"source\":\"$it\"}" }}]""",
        *names.map { "syntax/$it" to MODE }.toTypedArray())
    fails("PLUG: nazwa wbudowana", "mode_builtin", mode("HTML.xml"), file = "syntax/HTML.xml")
    fails("PLUG: nazwa zajęta", "mode_taken", demo(), env(mapOf("manifest" to "Inny")), file = syn, detail = "Inny")
    fails("PLUG: nazwa powtórzona", "mode_duplicate", mode("a b.xml", "a-b.xml"))
    fails("PLUG: ten sam plik dwa razy", "mode_duplicate", only(""""syntax":[{"name":"A","source":"a.xml"},{"name":"B","source":"a.xml"}]""", "syntax/a.xml" to MODE))
    fails("PLUG: nazwa trybu z samych znaków", "name_bad", mode("ążź.xml"))
    skips("PLUG: złe snippety", demo("snippets/custom_snippets.json" to "nie json"), "snippets/Moje" to "snippets_bad")
    skips("PLUG: błędny wpis bloków", demo("blocks/custom_blocks.json" to BLOCKS.replace("\"main\"", "\"ma in\"")), "blocks/custom_blocks.json#" to "snippets_bad")

    fun many(n: Int) = """{"snippets":{"html":{${(1..n).joinToString(",") { "\"s$it\":\"x\"" }}}}}"""
    val both = """"snippets":[{"source":"a.json"}],"blocks":[{"source":"b.json"}]"""
    skips("PLUG: snippet w języku bez Emmeta", only(both, "snippets/a.json" to """{"snippets":{"kotlin":{"a":"x"}}}""", "blocks/b.json" to many(1)), "snippets/a.json#" to "snippets_bad")
    ok("PLUG: 300 razem", only(both, "snippets/a.json" to many(150), "blocks/b.json" to many(150)))
    fails("PLUG: ponad 300 razem", "limit", only(both, "snippets/a.json" to many(150), "blocks/b.json" to many(151)), detail = "snippets")
    fails("PLUG: ponad 300 w pliku", "limit", only(both, "snippets/a.json" to many(301), "blocks/b.json" to many(1)), detail = "snippets")
    fails("PLUG: za duży plik snippetów", "limit", only(both, "snippets/a.json" to many(1) + " ".repeat(ExtensionCheck.MAX_SNIPPET_BYTES), "blocks/b.json" to many(1)), detail = "snippets_size")
    fails("PLUG: za duży motyw", "limit", demo(theme to THEME + " ".repeat(ExtensionCheck.MAX_THEME_BYTES)), detail = "theme_size")
    fails("PLUG: za duża czcionka", "limit", demo("fonts/fira code.ttf" to "FONT" + "0".repeat(ExtensionCheck.MAX_FONT_BYTES)), detail = "font_size")
    fails("PLUG: za duża składnia", "limit", demo(syn to MODE + " ".repeat(256 * 1024)), detail = "syntax_size")
    fun numbered(field: String, folder: String, ext: String, n: Int, body: String) = only(
        """"$field":[${(1..n).joinToString(",") { "{\"name\":\"e$it\",\"source\":\"e$it.$ext\"}" }}]""", *(1..n).map { "$folder/e$it.$ext" to body }.toTypedArray())
    val plain = """{"background":"#000000","colors":{"NULL":"#FFFFFF"}}"""
    fails("PLUG: 33 motywy", "limit", numbered("themes", "themes", "json", 33, plain), detail = "themes")
    fails("PLUG: 257 składni", "limit", numbered("syntax", "syntax", "xml", 257, MODE), detail = "syntax")
    fails("PLUG: 11 czcionek", "limit", numbered("fonts", "fonts", "ttf", 11, "FONT"), detail = "fonts")
    ok("PLUG: 10 czcionek", numbered("fonts", "fonts", "ttf", 10, "FONT"))

    // zależności: DELEGATE do trybu spoza rozszerzenia i aplikacji
    val two = """"syntax":[{"name":"A","source":"a.xml"},{"name":"B","source":"b.xml"}]"""
    fun pair(a: String, b: String = MODE) = only(two, "syntax/a.xml" to a, "syntax/b.xml" to b)
    val tried = ArrayList<String>()
    val spy = env(mapOf("obcy" to "P"), modeOk = { tried.add(it.name); null })
    ok("PLUG: zależności lokalne i wbudowane", pair(delegating("MAIN", "a::X", "b::MAIN", "html::MAIN")), spy) { c, _ -> eq("PLUG: brak wymagań", c.requires, emptySet<String>()) }
    eq("PLUG: modeOk dla obu", tried.sorted(), listOf("a.xml", "b.xml"))
    tried.clear()
    ok("PLUG: zależność spełniona przez inne rozszerzenie", pair(delegating("obcy::MAIN")), spy) { c, _ -> eq("PLUG: requires", c.requires, setOf("obcy")) }
    eq("PLUG: modeOk przy spełnionej", tried.sorted(), listOf("a.xml", "b.xml"))
    tried.clear()
    ok("PLUG: brak zależności to nie błąd", pair(delegating("b::MAIN"), delegating("css-plus::MAIN") + "<!-- DELEGATE=\"komentarz::X\" -->"),
        env(modeOk = { tried.add(it.name); "delegate-invalid" })) { c, _ -> eq("PLUG: requires z XML", c.requires, setOf("css-plus")) }
    eq("PLUG: modeOk pominięty także dla zależnego od rodzeństwa", tried, emptyList<String>())
}

private fun writeTests() {
    val source = Box()
    val content = source.unpack(demo())
    val out = ByteArrayOutputStream()
    ExtensionArchive.write(out, content.manifest) { File(source.dir, it).inputStream() }
    ok("PLUG: eksport → import", out.toByteArray()) { c, box ->
        eq("PLUG: round-trip manifest", listOf(c.manifest.id, c.manifest.fonts, c.manifest.files()), listOf(content.manifest.id, content.manifest.fonts, content.manifest.files()))
        eq("PLUG: round-trip pliki", box.tree(), source.tree())
        check("PLUG: round-trip treść", File(box.dir, "themes/demo_theme.json").readText() == THEME)
    }
    source.work.deleteRecursively()
}

private fun graphTests() {
    fun n(id: String, provides: String = "", requires: String = "", enabled: Boolean = true) =
        ExtensionGraph.Node(id, enabled, provides.split(' ').filter { it.isNotEmpty() }.toSet(), requires.split(' ').filter { it.isNotEmpty() }.toSet())
    val chain = listOf(n("a", "x", "y"), n("b", "y", "z"), n("c", "z"), n("d", "", "html"))
    val builtin = setOf("html")
    eq("PLUG: wszystko działa", ExtensionGraph.missing(chain, builtin), emptyMap<String, Set<String>>())
    eq("PLUG: łańcuch do punktu stałego", ExtensionGraph.missing(chain.dropLast(2), builtin), mapOf("a" to setOf("y"), "b" to setOf("z")))
    eq("PLUG: wyłączony dostawca", ExtensionGraph.missing(listOf(n("a", "x", "y"), n("b", "y", enabled = false)), builtin), mapOf("a" to setOf("y")))
    eq("PLUG: wyłączony nie jest zgłaszany", ExtensionGraph.missing(listOf(n("a", "x", "y", enabled = false)), builtin), emptyMap<String, Set<String>>())
    val cycle = listOf(n("a", "x", "y"), n("b", "y", "x"))
    eq("PLUG: cykl z oboma działa", ExtensionGraph.missing(cycle, builtin), emptyMap<String, Set<String>>())
    eq("PLUG: cykl bez jednego", ExtensionGraph.missing(cycle.take(1), builtin), mapOf("a" to setOf("y")))
    eq("PLUG: cykl z brakiem na zewnątrz", ExtensionGraph.missing(listOf(n("a", "x", "y"), n("b", "y", "x q")), builtin), mapOf("a" to setOf("y"), "b" to setOf("x", "q")))
    eq("PLUG: dependents pośrednie", ExtensionGraph.dependents(chain, builtin, "c"), setOf("a", "b"))
    eq("PLUG: dependents bez zależnych", ExtensionGraph.dependents(chain, builtin, "a"), emptySet<String>())
    eq("PLUG: dependents w cyklu", ExtensionGraph.dependents(cycle, builtin, "a"), setOf("b"))
    eq("PLUG: dependents tylko działające", ExtensionGraph.dependents(chain.filter { it.id != "c" }, builtin, "b"), emptySet<String>())
    eq("PLUG: drugi dostawca wystarcza", ExtensionGraph.dependents(listOf(n("a", "", "y"), n("b", "y"), n("c", "y")), builtin, "b"), emptySet<String>())
}

fun extensionCore() {
    manifestTests()
    toolTests()
    archiveTests()
    contentTests()
    writeTests()
    graphTests()
}
