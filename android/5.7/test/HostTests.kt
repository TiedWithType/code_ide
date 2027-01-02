// Testy hosta (JVM, bez urządzenia) czystej logiki Kotlin (bieżące wydanie).
// Uruchamianie: android/<wersja>/test/run_host_tests.sh
package com.code.ide.test

import com.code.ide.util.replaceText
import com.code.ide.document.LargeFileGuard
import com.code.ide.editor.EditorKeyFeatures
import com.code.ide.editor.EmmetBridge
import com.code.ide.editor.ExtraKeys
import com.code.ide.editor.LineActions
import com.code.ide.editor.LineComments
import com.code.ide.editor.PairRules
import com.code.ide.editor.TagPairs
import com.code.ide.extension.ExtensionSort
import com.code.ide.files.FileShare
import com.code.ide.settings.ShortcutEditor
import com.code.ide.snippets.CodeBlocks
import com.code.ide.snippets.EmmetEngine
import com.code.ide.snippets.SnippetData
import com.code.ide.syntax.LongLines
import com.code.ide.text.ChunkedCharSequence
import com.code.ide.text.FieldRanges
import com.code.ide.text.LineIndex
import com.code.ide.text.PieceTable
import com.code.ide.text.PieceTableEditable
import com.code.ide.text.WordCount
import com.code.ide.text.text
import com.code.ide.ui.KeyRow
import com.code.ide.util.B64
import org.json.JSONObject

private var failures = 0
private var checks = 0

internal fun check(name: String, ok: Boolean, detail: () -> String = { "" }) {
    checks++
    if (!ok) { failures++; println("FAIL $name ${detail()}") }
}

internal fun <T> eq(name: String, actual: T, expected: T) =
    check(name, actual == expected) { "\n  oczekiwano: $expected\n  jest:       $actual" }

private fun r(a: IntArray) = "${a[0]}..${a[1]}"

/** Import skrótów Emmet i bloków kodu nie kasuje drugiego rodzaju (SNIP-MERGE). */
/** TFONT1: wybór czcionki motywu (kolejność, „Przywróć domyślną”), etykiety. */
fun themeFonts() {
    val F = com.code.ide.theme.ThemeFonts
    val list = listOf("google:IBM Plex Mono:500", "Fira.ttf", "DM Mono")
    eq("TFONT1: wybór przestawia na początek", F.choose(list, "Fira.ttf") { false }, listOf("Fira.ttf", "google:IBM Plex Mono:500", "DM Mono"))
    val def = F.choose(list, null) { false }
    check("TFONT1: domyślna zachowuje czcionki motywu", F.usesEditorFont(def) && F.entries(def) == list)
    eq("TFONT1: powrót z domyślnej", F.choose(def, "DM Mono") { false }, listOf("DM Mono", "google:IBM Plex Mono:500", "Fira.ttf"))
    eq("TFONT1: czcionka spoza listy na początek", F.choose(listOf("DM Mono"), "extension:p/My") { false }, listOf("extension:p/My", "DM Mono"))
    // czcionka ogólnodostępna: wybór nie dopisuje jej do czcionek motywu
    val pub = listOf("extension:f/DM Mono", "extension:f/Space Mono")
    fun shared(e: String) = F.shared(e, pub) { n -> listOf("DM Mono", "Space Mono", "Priv").firstOrNull { it.equals(n, ignoreCase = true) }?.let { "extension:f/$it" } }
    eq("TFONT2: ogólnodostępne po odwołaniu i nazwie", listOf("extension:f/DM Mono", "dm mono").map(::shared), listOf("extension:f/DM Mono", "extension:f/DM Mono"))
    eq("TFONT2: czcionki motywu", listOf("google:DM Mono", "Priv", "Fira.ttf", "extension:p/DM Mono", "Fira").map(::shared), listOf(null, null, null, null, null))
    fun pick(f: List<String>, e: String?) = F.choose(f, e) { shared(it) != null }
    val dm = pick(emptyList(), "extension:f/DM Mono")
    eq("TFONT2: kolejny wybór zastępuje poprzedni", pick(dm, "extension:f/Space Mono"), listOf("extension:f/Space Mono"))
    eq("TFONT2: domyślna bez czcionek motywu = pusta lista", pick(dm, null), emptyList<String>())
    eq("TFONT2: czcionki motywu zostają", pick(pick(listOf("google:Lora"), "extension:f/DM Mono"), null), listOf(F.EDITOR, "google:Lora"))
    eq("TFONT1: etykiety", list.map { F.label(it) }, listOf("IBM Plex Mono 500", "Fira", "DM Mono"))
    val j = org.json.JSONObject().put("fonts", org.json.JSONArray(listOf(F.EDITOR) + (1..8).map { "f$it" }))
    eq("TFONT1: JSON ze znacznikiem + 8 czcionek", com.code.ide.theme.ThemeJson.fonts(j).size, 9)
}

fun snippetMergeKinds() {
    val D = com.code.ide.snippets.SnippetData
    fun SD() = com.code.ide.snippets.SnippetData()
    fun base() = SD().apply { put("html", "card", "article", "g1", D.KIND_EMMET); put("html", "tpl", "<x>", "g2", D.KIND_TEXT); put("kotlin", "main", "fun main()", "", D.KIND_TEXT); addGroup("html", "g2") }
    fun other() = SD().apply { put("html", "card", "X", "", D.KIND_TEXT); put("css", "a", "b", "", D.KIND_TEXT); addGroup("css", "p") }
    val keep = base().also { it.merge(other(), D.MERGE_KEEP) }
    eq("SNIP-MERGE: zajęty skrót zostaje", listOf(keep["html", "card"]?.body, keep["css", "a"]?.body, keep.groupNames("css"), keep.count()), listOf("article", "b", listOf("p"), 4))
    eq("SNIP-MERGE: nadpisanie", base().also { it.merge(other(), D.MERGE_OVERWRITE) }["html", "card"]?.let { it.body + it.kind }, "Xtext")
    // FMT2: eksport per rodzaj nie miesza rodzajów; nagłówków nie ma (stare są ignorowane przy imporcie)
    val mixed = base()
    val je = mixed.toJson(D.KIND_EMMET); val jb = mixed.toJson(D.KIND_TEXT)
    check("FMT2: eksport emmet", je.contains("\"card\"") && !je.contains("\"tpl\"") && !je.contains("main"))
    check("FMT2: eksport bloków", jb.contains("\"tpl\"") && jb.contains("main") && !jb.contains("\"card\""))
    val pb = com.code.ide.snippets.SnippetData.parse(jb).data
    check("FMT2: import code-blocks", pb["html", "tpl"]?.kind == D.KIND_TEXT && pb["kotlin", "main"] != null && pb["html", "card"] == null)
    val pe = com.code.ide.snippets.SnippetData.parse(je).data
    check("FMT2: import emmet-snippets", pe["html", "card"]?.kind == D.KIND_EMMET && pe["html", "tpl"] == null)
    val legacy = com.code.ide.snippets.SnippetData.parse(mixed.toJson()).data
    check("FMT2: pełny eksport", legacy["html", "card"] != null && legacy["html", "tpl"] != null)
    check("FMT2: lint samej zmiennej", com.code.ide.snippets.BlockSyntax.lint("<tag-name>{x}", "<tag-name>", D.KIND_EMMET, "html").any { it.key == "lint_key_only_var" } &&
        com.code.ide.snippets.BlockSyntax.lint("<tag-name>{x}", "wc:<tag-name>", D.KIND_EMMET, "html").none { it.key == "lint_key_only_var" })
}

fun snippetData() {
    // v1: płaska mapa silnika Emmet (tylko tryby Emmet)
    val v1 = SnippetData.parse("""{"html":{"card":"div.card"},"java":{"x":"y"}}""")
    eq("v1 html", v1.data["html", "card"]?.body, "div.card")
    eq("v1 java odrzucone", v1.data["java", "x"], null)
    eq("v1 pominięte", v1.skipped, 1)
    // v2: grupy; języki jak w v3 (nagłówek nie ma znaczenia)
    val v2 = SnippetData.parse("""{"format":"code-ide-emmet-snippets","version":2,"groups":{"css":["Moje"]},
        "snippets":{"css":{"bx":{"body":"box-sizing: border-box;","group":"Moje"}},"kotlin":{"f":{"body":"fun"}}}}""")
    eq("v2 css", v2.data["css", "bx"]?.group, "Moje")
    eq("v2 kotlin jako blok", v2.data["kotlin", "f"]?.kind, SnippetData.KIND_TEXT)
    val find = SnippetData().apply {
        put("html", "card", "<article>\n\t\$0", "Układ", SnippetData.KIND_EMMET, true); put("css", "pad", "padding: 1px", "", SnippetData.KIND_EMMET)
        put("html", "card-block", "<div>", "Układ", SnippetData.KIND_TEXT)
    }
    fun found(kind: String, q: String) = find.matching(kind, q).snippets.flatMap { (m, e) -> e.keys.map { "$m:$it" } }.sorted()
    eq("SNIP-SEARCH: skrót, tylko własny rodzaj", listOf(found(SnippetData.KIND_EMMET, "CARD"), found(SnippetData.KIND_TEXT, "card")), listOf(listOf("html:card"), listOf("html:card-block")))
    eq("SNIP-SEARCH: treść, grupa, język, wszystkie słowa", listOf("article", "ukŁad", "css 1px", " html  układ ", "css układ").map { found(SnippetData.KIND_EMMET, it).size }, listOf(1, 1, 1, 1, 0))
    eq("SNIP-SEARCH: nazwa języka z okna składni", find.matching(SnippetData.KIND_EMMET, "arkusz") { if (it == "css") "Arkusz CSS" else it }.count(), 1)
    eq("SNIP-SEARCH: wynik zachowuje wpis", find.matching(SnippetData.KIND_EMMET, "card")["html", "card"]?.let { listOf(it.body, it.group, it.readonly) }, listOf("<article>\n\t\$0", "Układ", true))
    eq("v2 grupy", v2.data.groupNames("css").contains("Moje"), true)
    // v3: dowolne języki, rodzaj, „*”
    val v3 = SnippetData.parse("""{"format":"code-ide-emmet-snippets","version":3,"snippets":{
        "java":{"psvm":{"body":"public static void main(String[] args) {\n\t${'$'}0\n}"}},
        "*":{"todo":{"body":"// TODO ${'$'}{1:opis}"}},
        "html":{"hdr":{"body":"<header>${'$'}0</header>","kind":"text"},"c":"div.c"},
        "Bad Lang":{"x":"y"}}}""")
    eq("v3 java", v3.data["java", "psvm"]?.kind, SnippetData.KIND_TEXT)
    eq("v3 *", v3.data["*", "todo"]?.kind, SnippetData.KIND_TEXT)
    eq("v3 html text", v3.data["html", "hdr"]?.kind, SnippetData.KIND_TEXT)
    eq("v3 html emmet", v3.data["html", "c"]?.kind, SnippetData.KIND_EMMET)
    eq("v3 zły język pominięty", v3.skipped, 1)
    // emmet w nie-Emmet języku = błąd
    val bad = SnippetData.parse("""{"version":3,"snippets":{"java":{"a":{"body":"x","kind":"emmet"}}}}""")
    eq("emmet w java odrzucony", bad.data.count(), 0)
    // silnik dostaje tylko emmet z trybów Emmet
    val engine = v3.data.toEngine()
    eq("silnik bez text", engine.optJSONObject("html")?.has("hdr"), false)
    eq("silnik emmet", engine.optJSONObject("html")?.optString("c"), "div.c")
    eq("silnik bez java", engine.has("java"), false)
    // round-trip v3
    val again = SnippetData.parse(v3.data.toJson()).data
    eq("round-trip liczba", again.count(), v3.data.count())
    eq("round-trip treść", again["java", "psvm"]?.body, v3.data["java", "psvm"]?.body)
    eq("round-trip rodzaj", again["html", "hdr"]?.kind, SnippetData.KIND_TEXT)
    check("toJson bez nagłówka", JSONObject(v3.data.toJson()).keys().asSequence().toSet() == setOf("groups", "snippets"))
    // BOM, CRLF
    val bom = SnippetData.parse("\uFEFF{\"html\":{\"a\":\"b\\r\\nc\"}}")
    eq("BOM+CRLF", bom.data["html", "a"]?.body, "b\nc")
    // limity
    eq("limit treści emmet", SnippetData.validateBody("x".repeat(4097)), "err_body_long")
    eq("limit treści bloku ok", SnippetData.validateBody("x".repeat(4097), SnippetData.KIND_TEXT), null)
    eq("limit bloku", SnippetData.validateBody("x".repeat(16385), SnippetData.KIND_TEXT), "err_body_long_text")
    eq("skrót ze spacją", SnippetData.validateShortcut("a b"), "err_space")
    try { SnippetData.parse("[1]"); check("tablica odrzucona", false) } catch (e: SnippetData.FormatException) { eq("tablica", e.message, "import_fail_json") }
    // bloki dla języków: konkretny przed „*”
    val d = SnippetData()
    d.put("*", "t", "ALL", null)
    d.put("java", "t", "JAVA", null)
    d.put("html", "h", "<b/>", null, SnippetData.KIND_TEXT)
    eq("textBlocks kolejność", d.textBlocks(CodeBlocks.languages("java"))["t"]?.body, "JAVA")
    eq("textBlocks *", d.textBlocks(CodeBlocks.languages("python"))["t"]?.body, "ALL")
    eq("bloki: TS używa JS", CodeBlocks.languages("typescript"), listOf("typescript", "javascript", "*"))
    eq("bloki: TSX", CodeBlocks.languages("tsx"), listOf("tsx", "jsx", "typescript", "javascript", "*"))
    check("Emmet w JS/TS: rozwijanie tak, podpowiedzi nie", com.code.ide.snippets.EmmetEngine.supported("javascript") && com.code.ide.snippets.EmmetEngine.supported("TypeScript") && !com.code.ide.snippets.EmmetEngine.suggests("javascript") && com.code.ide.snippets.EmmetEngine.suggests("jsx"))
    eq("textBlocks php->html", d.textBlocks(CodeBlocks.languages("php")).containsKey("h"), true)
    eq("languages bloki", d.languages(SnippetData.KIND_TEXT), listOf("*", "html", "java"))
    eq("languages emmet", d.languages(SnippetData.KIND_EMMET), emptyList<String>())
}

fun codeBlocks() {
    check("uszkodzone snippety: null zamiast pustych, brak danych = puste", SnippetData.stored("{\"snip") == null && SnippetData.stored(null)?.count() == 0)
    eq("languages tsx", CodeBlocks.languages("TSX"), listOf("tsx", "jsx", "typescript", "javascript", "*"))
    eq("languages pusty", CodeBlocks.languages(null), listOf("*"))
    val keys = setOf("psvm", "fun", "!", "sout")
    fun find(t: String, a: Int, b: Int, k: Set<String>) = CodeBlocks.match(t, a, b, k)?.let { it.start to it.key }
    eq("find koniec", find("  psvm", 6, 6, keys), 2 to "psvm")
    eq("find granica słowa", find("xpsvm", 5, 5, keys), null)
    eq("find znak niealfanum.", find("a!", 2, 2, keys), 1 to "!")
    eq("find zaznaczenie", find("fun x", 0, 3, keys), 0 to "fun")
    eq("find zaznaczenie obce", find("fun x", 0, 4, keys), null)
    eq("find po kropce", find("System.sout", 11, 11, keys), 7 to "sout")
    eq("prefix", CodeBlocks.prefix("abc ps", 6), "ps")

    var x = CodeBlocks.render("fun \${1:name}(\${2}) {\n\t\${0}\n}", "    ", "  ")
    eq("render tekst", x.text, "fun name() {\n      \n    }")
    eq("render pola", x.fields.map(::r), listOf("4..8", "9..9", "19..19"))
    eq("render zaznaczenie", r(x.select), "4..8")
    x = CodeBlocks.render("cena: \\$5 \${1:a\\}b}", "", "\t")
    eq("render ucieczki", x.text, "cena: $5 a}b")
    x = CodeBlocks.render("a\$1b\$1c", "", "\t")
    eq("render powtórzone pole (jedno pole + kursor końcowy)", x.fields.map(::r), listOf("1..1", "3..3"))
    x = CodeBlocks.render("bez pól", "", "\t")
    eq("render bez pól", x.fields.size, 0)
    eq("render kursor na końcu", r(x.select), "7..7")
    x = CodeBlocks.render("\${1:x", "", "\t")
    eq("render niedomknięte", x.text, "\${1:x")
    x = CodeBlocks.render("a\${1:p\nq}", "  ", "\t")
    eq("render wcięcie w polu", x.text, "ap\n  q")

    // dwukropek w skrócie i zmienne dynamiczne
    eq("prefix z dwukropkiem", CodeBlocks.prefix("x nazwa:su", 10), "nazwa:su")
    eq("prefix sam dwukropek", CodeBlocks.prefix("x nazwa:", 8), "nazwa:")
    val dk = setOf("nazwa:sub", "log:\${msg}", "g:\${a}x\${b}", "psvm")
    fun sg(t: String) = CodeBlocks.suggest(t, t.length, dk)?.let { (st, l) -> "$st " + l.joinToString { it.key + "=" + (it.values?.joinToString("|") ?: "?") } }
    eq("suggest po dwukropku", sg("  nazwa:"), "2 nazwa:sub=")
    eq("suggest część po dwukropku", sg("nazwa:s"), "0 nazwa:sub=")
    eq("suggest zmienna – pola", sg("log:"), "0 log:\${msg}=null")
    eq("suggest zmienna – wartość", sg("f(log:start"), "2 log:\${msg}=start")
    eq("suggest dwie zmienne", sg("g:3x4"), "0 g:\${a}x\${b}=3|4")
    eq("suggest brak", sg("zzz"), null)
    eq("match zmienna", CodeBlocks.match("  log:a-b", 9, 9, dk)?.let { it.start.toString() + it.key + it.values }, "2log:\${msg}[a-b]")
    eq("find zwykły nadal", find("  psvm", 6, 6, dk), 2 to "psvm")
    eq("bind wartości", CodeBlocks.bind("console.log(\"\${msg}\")\$0 \${HOME}", listOf("msg"), listOf("start")), "console.log(\"start\")\$0 \${HOME}")
    eq("bind pola", CodeBlocks.bind("f(\${msg}, \${1:x})\$0", listOf("msg"), null), "f(\${1:msg}, \${2:x})\$0")
    val blocks = mapOf("log:\${msg}" to SnippetData.Entry("console.log(\"\${msg}\");", "", SnippetData.KIND_TEXT))
    val m = CodeBlocks.match("  log:ok", 8, 8, blocks.keys)!!
    eq("render po bind", CodeBlocks.render(CodeBlocks.bind(blocks[m.key]!!.body, listOf("msg"), m.values), "", "\t").text, "console.log(\"ok\");")
    // zmienne w nawiasach ostrych
    val ak = setOf("log<msg>", "list:<T>")
    eq("ostre: wartość", CodeBlocks.match("  logstart", 10, 10, ak)?.let { it.key + it.values }, "log<msg>[start]")
    eq("ostre: bind", CodeBlocks.bind("List<<T>> x = <T>;", listOf("T"), listOf("Int")), "List<Int> x = Int;")
    eq("ostre: bind pola", CodeBlocks.bind("f(<msg>, \${1:x})", listOf("msg"), null), "f(\${1:msg}, \${2:x})")
    eq("ostre: niezadeklarowane zostaje", CodeBlocks.bind("<div><msg>", listOf("msg"), listOf("a")), "<div>a")
    eq("etykieta", CodeBlocks.label("load:\${as}") + " " + CodeBlocks.label("g<a>x<b>"), "load:<as> g<a>x<b>")
    eq("po kropce nie ma skrótów", CodeBlocks.suggest("console.lis", 11, ak), null)
    eq("ostre: podpowiedź pola", CodeBlocks.suggest("list:", 5, ak)?.second?.map { it.key + "=" + it.values }, listOf("list:<T>=[null]"))
    blockVariants()
}

/** Skróty złożone (`module:<name>.<ts>`): pełne, niepełne, wartości z kropką, zmienne powtórzone. */
fun blockVariants() {
    val bodies = mapOf(
        "module:<name>.<ts>" to "export module <name> /* <ts> */ {\$0}",
        "g:<a>x<b>" to "grid(<a>, <b>)",
        "eq:<a>=<a>" to "<a> == <a>",
        "imp:<pkg>" to "import <pkg>;",
        "log:<msg>" to "log(\"<msg>\", \${1:lvl})",
        "f<a>()" to "fun <a>() {}",
        "h:<x>" to "one <x>", "h:<x>.<y>" to "two <x> <y>",
        "js:<x.>.<e>" to "<x> + <e>", "d:<x=main.kt>" to "file <x>",
        "psvm" to "main")
    val blocks = bodies.mapValues { SnippetData.Entry(it.value, "", SnippetData.KIND_TEXT) }
    // jak CodeBlocks.expand (bez LineText – TextUtils to zaślepka na JVM)
    fun ex(t: String) = CodeBlocks.match(t, t.length, t.length, blocks.keys)?.let { m ->
        val body = CodeBlocks.pattern(m.key)?.let { CodeBlocks.bind(blocks[m.key]!!.body, it, m.values) } ?: blocks[m.key]!!.body
        CodeBlocks.render(body, "", "\t")
    }?.let { e ->
        e.text + (" " + e.fields.map { e.text.substring(it[0], it[1]) }.filter { it.isNotEmpty() }.joinToString(",")).trimEnd()
    }
    fun sg(t: String) = CodeBlocks.suggest(t, t.length, blocks.keys)?.second
        ?.joinToString { it.key + "=" + (it.values?.joinToString("|") { v -> v ?: "?" } ?: "?") }
    val v = "VAR "
    eq(v + "pełny", ex("module:foo.ts"), "export module foo /* ts */ {}")
    eq(v + "bez drugiej zmiennej", ex("module:foo"), "export module foo /* ts */ {} ts")
    eq(v + "z kropką bez wartości", ex("module:foo."), "export module foo /* ts */ {} ts")
    eq(v + "sam początek", ex("module:"), "export module name /* ts */ {} name,ts")
    eq(v + "kropka w wartości", ex("module:a.b.c"), "export module a /* b.c */ {}")
    eq(v + "myślnik i dwukropek", ex("module:my-app.d:ts"), "export module my-app /* d:ts */ {}")
    eq(v + "pakiet z kropkami", ex("imp:java.util.List"), "import java.util.List;")
    eq(v + "dwie zmienne pełne", ex("g:3x4"), "grid(3, 4)")
    eq(v + "dwie zmienne – pierwsza", ex("g:3"), "grid(3, b) b")
    eq(v + "dwie zmienne – separator", ex("g:3x"), "grid(3, b) b")
    eq(v + "powtórzona pełna", ex("eq:x=x"), "x == x")
    eq(v + "powtórzona niepełna", ex("eq:x"), "x == x")
    eq(v + "powtórzona sprzeczna", ex("eq:x=y"), null)
    eq(v + "własne pole po zmiennej", ex("log:"), "log(\"msg\", lvl) msg,lvl")
    eq(v + "własne pole, wartość", ex("log:ok"), "log(\"ok\", lvl) lvl")
    eq(v + "literał na końcu", ex("fgo()"), "fun go() {}")
    eq(v + "bez separatora – tylko pełny", ex("fgo"), null)
    eq(v + "niepełny początek – brak", ex("modu"), null)
    eq(v + "zły znak – brak", ex("module:a/b"), null)
    eq(v + "zwykły skrót", ex("x psvm"), "main")
    // SNIP-VARS: nazwa pliku, wartość domyślna, pierwszeństwo bardziej szczegółowego skrótu (jak android/emmet/test.mjs)
    eq(v + "plik: nazwa i rozszerzenie", ex("h:main.js"), "two main js")
    eq(v + "plik: bez rozszerzenia", ex("h:main") + " / " + ex("h:"), "one main / one x x")
    eq(v + "plik: <x.> bierze kropki, reszta nie", ex("js:jquery.min.js"), "jquery.min + js")
    eq(v + "wartość domyślna", ex("d:") + " / " + ex("d:a.kt"), "file main.kt main.kt / file a.kt")
    eq(v + "podpowiedź: najpierw szczegółowy", sg("h:main.js"), "h:<x>.<y>=main|js, h:<x>=main.js")
    eq(v + "etykieta bez znaków", CodeBlocks.label("js:<x.=main.js>.<e>"), "js:<x>.<e>")
    fun ok(key: String, text: String, markup: Boolean) = CodeBlocks.example(CodeBlocks.pattern(key, !markup)!!, text, markup)
    eq(v + "przykład HTML: kropka to klasa", listOf(ok("a:<x>", "a:main.js", true), ok("a:<x.>", "a:main.js", true), ok("a:<x>.<y>", "a:main.js", true), ok("a:<x>", "b:main", true)),
        listOf(listOf("main"), listOf("main.js"), listOf("main", "js"), null))
    eq(v + "przykład bloku", listOf(ok("a:<x>", "a:main.js", false), ok("a:<x>-<y>", "a:1", false), ok("a:<x>", "a:b/c", false)), listOf(listOf("main.js"), listOf("1", null), null))
    val lint = { k: String -> com.code.ide.snippets.BlockSyntax.lint("<x>", k, SnippetData.KIND_EMMET, "html").map { it.key } }
    eq(v + "ostrzeżenia o skrócie", listOf("a:<x.=b.js>", "a:<x.>.<y!>", "<x.>").map(lint), listOf(emptyList(), listOf("lint_key_var"), listOf("lint_key_only_var")))
    val hostile = List(300) { "k:<a><b><a><b><c><a>=$it" }.toSet()
    val t0 = System.nanoTime()
    CodeBlocks.match("k:" + "a".repeat(60), 62, 62, hostile); CodeBlocks.suggest("k:" + "a".repeat(60), 62, hostile)
    check(v + "300 złośliwych skrótów w czasie", System.nanoTime() - t0 < 2_000_000_000) { "${(System.nanoTime() - t0) / 1_000_000} ms" }
    eq(v + "podpowiedź niepełna", sg("module:foo"), "module:<name>.<ts>=foo|?")
    eq(v + "podpowiedź pełna", sg("module:foo.ts"), "module:<name>.<ts>=foo|ts")
    eq(v + "podpowiedź początku", sg("mod"), "module:<name>.<ts>=?")
}

/** Treść pliku rozszerzenia bez różnic, które usuwa paczka sign.py: JSON w jednej postaci, XML bez komentarzy i wcięć (CDATA bez zmian). */
/** Zdarzenia parsera XML w kolejności – tryb po kompilacji i powrocie do XML ma mieć te same (odstępy między znacznikami się nie liczą). */
private fun events(f: java.io.File): String {
    val out = StringBuilder(); val text = StringBuilder()
    fun flush() { if (text.isNotBlank()) out.append("T").append(text).append('\u0001'); text.setLength(0) }
    javax.xml.parsers.SAXParserFactory.newInstance().newSAXParser().parse(f, object : org.xml.sax.helpers.DefaultHandler() {
        override fun startElement(u: String?, l: String?, q: String, a: org.xml.sax.Attributes) {
            flush(); out.append("<").append(q); for (i in 0 until a.length) out.append('\u0002').append(a.getQName(i)).append('=').append(a.getValue(i)); out.append('\u0001')
        }
        override fun endElement(u: String?, l: String?, q: String) { flush(); out.append(">") }
        override fun characters(c: CharArray, s: Int, n: Int) { text.append(c, s, n) }
        override fun resolveEntity(p: String?, s: String?) = org.xml.sax.InputSource(java.io.StringReader(""))
    })
    return out.toString()
}

private fun small(f: java.io.File): String {
    val t = f.readText()
    if (f.extension == "json") return org.json.JSONTokener(t).nextValue().toString()
    if (f.extension != "xml") return t
    val x = Regex("""(<!\[CDATA\[.*?]]>)|(<!--.*?-->)|(>\s*\n\s*(?=<))""", RegexOption.DOT_MATCHES_ALL)
    fun MatchResult.part(i: Int) = groups[i] != null
    return x.replace(x.replace(t) { if (it.part(2)) "" else it.value }) { if (it.part(3)) ">" else it.value }.trim()
}

/** extensions/: każde rozszerzenie i szablon przechodzi walidację importu po złożeniu z plików jak w aplikacji, podpisany files.json zgadza się z config.json i manifestami. */
fun repoExtensions() {
    val root = listOf("../../extensions", "extensions").map { java.io.File(it) }.firstOrNull { it.isDirectory }
        ?: return println("extensions: pominięte (brak katalogu)")
    val builtin = Regex("<MODE NAME=\"([^\"]+)\"").findAll(java.io.File(root, "../assets/syntax/modes/catalog").readText())
        .map { it.groupValues[1].lowercase() }.toSet()   // nazwy jak w ModeProvider, nie nazwy plików
    val env = com.code.ide.extension.ExtensionEnv(builtin, { emptyMap() }, emptySet(), { true }, { { null } })
    val PC = com.code.ide.extension.ExtensionCatalog
    val base = PC.DEFAULT.substringBeforeLast('/')
    val cert = com.code.ide.extension.ExtensionCert.parse(java.io.File(root, "code_ide.crt").readBytes()) as com.code.ide.extension.ExtensionCert
    eq("extensions: certyfikat = wbudowany odcisk", cert.fingerprint, com.code.ide.extension.ExtensionCert.OFFICIAL)
    val config = java.io.File(root, "files.json").readBytes(); val signature = java.io.File(root, "files.json.sig").readBytes()
    check("extensions: podpis files.json", cert.signed(config, signature))
    check("extensions: podpis zmienionego files.json", !cert.signed(config + 10, signature) && !cert.signed(config, signature.copyOf(383)) && !cert.signed(config, ByteArray(384)))
    check("extensions: bez klucza prywatnego", root.walk().none { it.isFile && it.length() < 100000 && "PRIVATE KEY-----" in it.readText(Charsets.ISO_8859_1) })
    val catalog = PC.parse(config.toString(Charsets.UTF_8), PC.DEFAULT)!!
    eq("extensions: files.json bez pominiętych", catalog.skipped, 0)
    fun by(author: String) = com.code.ide.extension.ExtensionCatalog.Entry("X", author, "", "", emptySet(), "", "").official
    check("extensions: autor Code IDE rozpoznany mimo wielkości liter", catalog.entries.all { it.official } && by(" code IDE") && !by("Jan"))
    check("SIGN-SERIAL: numer w files.json", catalog.serial > 1_700_000_000)
    eq("SIGN-SERIAL: brak albo zły numer = 0", listOf("", "\"serial\": \"9\", ", "\"serial\": 7, ").map { PC.parse("{$it\"extensions\": []}", PC.DEFAULT)!!.serial }, listOf(0L, 0L, 7L))
    eq("EXT-SIZE: rozmiar pack.bin i programów", catalog.entries.map { it.size }, catalog.entries.map {
        val d = java.io.File(root, it.url.removePrefix("$base/"))
        java.io.File(d, "pack.bin").length() + com.code.ide.extension.ExtensionManifest.parse(java.io.File(d, "manifest.json").readText()).tools.values.sumOf { t -> t.program?.size ?: 0 }
    })
    run {
        val items = listOf(ExtensionSort.Fields("beta", "Zed", 1, 10), ExtensionSort.Fields("Łódź", "anna", 2, 30), ExtensionSort.Fields("Alfa", "Zed", 3, 20), ExtensionSort.Fields("Mak", "Anna", 0, 30))
        fun order(s: ExtensionSort) = s.sort(items) { it }.map { it.name }
        val before = java.util.Locale.getDefault(); java.util.Locale.setDefault(java.util.Locale.forLanguageTag("pl"))
        try {
            eq("EXT-SORT: nazwa", order(ExtensionSort.NAME), listOf("Alfa", "beta", "Łódź", "Mak"))
            eq("EXT-SORT: autor", order(ExtensionSort.AUTHOR), listOf("Łódź", "Mak", "Alfa", "beta"))
            eq("EXT-SORT: ostatnio dodane i rozmiar", order(ExtensionSort.ADDED) + order(ExtensionSort.SIZE), listOf("Alfa", "Łódź", "beta", "Mak", "Łódź", "Mak", "Alfa", "beta"))
        } finally { java.util.Locale.setDefault(before) }
        eq("EXT-SORT: nieznany wybór = nazwa", listOf(null, "size", "author").map { ExtensionSort.of(it, ExtensionSort.INSTALLED) }, listOf(ExtensionSort.NAME, ExtensionSort.NAME, ExtensionSort.AUTHOR))
        val types = listOf(setOf("fonts", "themes"), emptySet(), setOf("blocks"), setOf("snippets"), setOf("syntax"))
        eq("EXT-CATEGORY: kolejność, bloki ze snippetami, kilka rodzajów i brak rodzaju", ExtensionSort.categories(types.indices.toList()) { types[it] }, listOf("syntax" to listOf(4), "themes" to listOf(0), "snippets" to listOf(2, 3), "" to listOf(1)))
    }
    val hand = org.json.JSONObject(java.io.File(root, "config.json").readText())
    eq("extensions: files.json = config.json", listOf(catalog.name, catalog.description, catalog.signature), listOf("name", "description", "signature").map { hand.getString(it) })
    val listed = catalog.entries.associateBy { it.url.removePrefix("$base/") }
    val dirs = root.walk().filter { java.io.File(it, "manifest.json").isFile }.sorted().toList()
    eq("extensions: files.json = katalogi (bez szablonu)", listed.keys, dirs.map { it.relativeTo(root).invariantSeparatorsPath }.filter { it != "template" }.toSet())
    for (dir in dirs) {
        val path = dir.relativeTo(root).invariantSeparatorsPath; val n = "extensions/$path"
        val out = kotlin.io.path.createTempDirectory("extensions").toFile()
        try {
            val c = com.code.ide.extension.ExtensionArchive.unpack(listed[path]?.entries { url, _ -> java.io.File(root, java.net.URI(url).path.substringAfter("/extensions/")).readBytes() }
                ?: java.io.ByteArrayOutputStream().also { zip -> com.code.ide.extension.ExtensionArchive.write(zip, com.code.ide.extension.ExtensionManifest.parse(java.io.File(dir, "manifest.json").readText())) { java.io.File(dir, it).inputStream() } }
                    .let { com.code.ide.extension.ExtensionArchive.zip(it.toByteArray().inputStream()) }, java.io.File(out, "p"), env)
            check("$n: bez błędnych elementów", c.problems.isEmpty()) { c.problems.mapValues { it.value.key }.toString() }
            eq("$n: brakujące składnie", c.requires, emptySet<String>())
            fun tree(f: java.io.File) = f.walk().filter { it.isFile && it.name != "pack.bin" && it.name != "LICENSE" }.associate { it.relativeTo(f).invariantSeparatorsPath to if (it.extension == "xml") events(it) else small(it) }
            // składnia w paczce jest skompilowana (sign.py pomija wartości domyślne): źródło w tej samej postaci, z apply.py --decompile-modes
            val lean = System.getProperty("modes.py")?.let { p -> java.io.File(dir, "syntax").listFiles().orEmpty().map { java.io.File(p, it.name) }.filter { it.isFile }.associate { "syntax/${it.name}" to events(it) } }.orEmpty()
            check("$n: każdy plik w manifeście", tree(java.io.File(out, "p")).filterKeys { it != "manifest.json" } == (tree(dir) + (if (path in listed) lean else emptyMap())).filterKeys { it != "manifest.json" })
            listed[path]?.let { e ->
                eq("$n: files.json = manifest", listOf(e.id, e.version, e.description, e.needs.map { it.id }), c.manifest.run { listOf(id, version, description, needs.map { it.id }) })
                eq("$n: rodzaje", e.types, c.counts.filterValues { it > 0 }.keys)
            }
        } catch (e: com.code.ide.extension.ExtensionError) {
            check("$n: import", false) { "${e.key} ${e.file} ${e.detail}" }
        } finally { out.deleteRecursively() }
        for (f in java.io.File(dir, "blocks").listFiles().orEmpty()) blockBodies("$n/${f.name}", SnippetData.parse(f.readText(), SnippetData.KIND_TEXT).data)
        for (f in java.io.File(dir, "themes").listFiles().orEmpty()) {
            val t = f.readText(); val J = com.code.ide.theme.ThemeJson; val m = J.parse(t)
            check("$n/${f.name}: nazwa, autor, wszystkie tokeny", m?.name != null && m.author != null && (0 until J.SLOTS).all { t.contains("\"" + J.tokenName(it) + "\"") })
        }
    }
    // pole tylko dla rozszerzeń z APK: ani dokumentacja, ani rozszerzenia repozytorium go nie podają
    for (f in root.walk().filter { it.isFile && it.extension in setOf("md", "json") }) check("extensions/${f.name}: bez pól wewnętrznych", !f.readText().let { t -> listOf("integrated", "canRemove", "canDisable", "canEdit", "canCopy").any { it in t } })
}

/** SIZE-STR: assets/texts – nazwy i napisy w tej samej kolejności, puste i wielowierszowe bez zmian, różna liczba = błąd. */
private fun texts() {
    val m = com.code.ide.ui.Texts.parse("a\u0000b\u0000c".toByteArray(), "Zażółć\u0000w1\nw2\u0000%1\$s".toByteArray())
    check("napisy: treść", m == mapOf("a" to "Zażółć", "b" to "w1\nw2", "c" to "%1\$s")) { "$m" }
    fun form(n: Int, text: String) = com.code.ide.ui.Texts.plurals(text, arrayOf<Any>("x", n))
    eq("EXT-COUNT: odmiana", listOf(0, 1, 2, 4, 5, 11, 12, 14, 21, 22, 25, 101, 112, 122).joinToString("") { form(it, "%2\$d {a|b|c}").takeLast(1) }, "cabbcccccbcccb")
    eq("EXT-COUNT: EN, kilka nawiasów, zwykłe klamry", listOf(form(1, "%2\$d {a|b} {is|are}"), form(5, "%2\$d {a|b} {is|are}"), form(1, "{x} \${1:a}|")), listOf("%2\$d a is", "%2\$d b are", "{x} \${1:a}|"))
    check("napisy: różna liczba", runCatching { com.code.ide.ui.Texts.parse("a\u0000b".toByteArray(), "x".toByteArray()) }.isFailure)
}

/** RES-SLIM: icons.bin z apply.py – każda ikona się odczytuje, ma sensowny rozmiar i mieści się w siatce 240 (z zapasem na punkty sterujące). */
private fun icons() {
    val all = java.io.File(System.getProperty("icons.bin") ?: return).inputStream().use(com.code.ide.ui.Icons::decode)
    val names = java.io.File(System.getProperty("syntax.examples") ?: return, "../../icons.psv").readLines().filter { it.isNotEmpty() && it[0] != '#' }.map { it.substringBefore('|') }
    eq("ikony: jak w icons.psv", all.keys.toList(), names)
    val bar = com.code.ide.editor.EditorToolbar
    eq("ikony: przyciski nad edytorem", (bar.FILE_ROW + bar.EDIT_ROW).map { it.second } - all.keys, emptyList<String>())
    eq("ikony: jeden rozmiar", all.filterValues { it.width != 24f || it.height != 24f || it.stroke != 16f }.keys, setOf("dropdown"))
    eq("ikony: poza siatką", all.filterValues { s -> s.width !in 5f..32f || s.height !in 5f..32f || s.ops.isEmpty() || s.ops[0].toInt() != 2 || s.points.any { it !in 0f..240f } }.keys, emptySet<String>())
    eq("ikony: liczba punktów = polecenia", all.filterValues { s -> s.ops.sumOf { (when (it.toInt()) { 2, 3 -> 2; 6 -> 6; 8 -> 4; else -> 0 }).toInt() } != s.points.size }.keys, emptySet<String>())
}

/** Repozytoria rozszerzeń: adresy wpisywane przez użytkownika, ścieżki, błędne wpisy, wersje i wyszukiwanie. */
fun extensionCatalog() {
    val PC = com.code.ide.extension.ExtensionCatalog
    val raw = "https://raw.githubusercontent.com"
    fun ok(text: String, want: String?) = eq("repozytorium: adres $text", PC.address(text), want)
    // AUD 3.3.0: `..` w gałęzi albo ścieżce (także %2e) nie może prowadzić do innego repozytorium niż pokazane
    for (x in listOf("https://github.com/a/b/tree/../../../../evil/repo", "https://github.com/a/b/tree/x/%2E%2e/%2e./y",
        "https://example.com/a/%2e%2e/config.json", "https://example.com/a/.%2E/config.json", "https://example.com/./config.json")) ok(x, null)
    ok("https://example.com/v1..2/config.json".replace("..", "."), "https://example.com/v1.2/config.json")
    ok(" TiedWithType/code_ide ", PC.DEFAULT)
    ok("https://github.com/TiedWithType/code_ide/", PC.DEFAULT)
    ok("https://www.github.com/a/b.git", "$raw/a/b/HEAD/extensions/config.json")
    ok("https://github.com/a/b/tree/claude/x-1", "$raw/a/b/refs/heads/claude/x-1/extensions/config.json")
    ok("https://github.com/a/b/tree/dev/extensions", "$raw/a/b/refs/heads/dev/extensions/config.json")
    ok("HTTPS://Example.com:8443/My/config.json", "https://example.com:8443/My/config.json")
    for (bad in listOf("", "a", "http://example.com/config.json", "https://u:p@example.com/config.json", "https://example.com/", "https://example.com/config.json?x=1",
        "https://example.com/config.json#x", "https://github.com/a", "https://github.com/a/b/blob/main/config.json", "a/..", "a/b/c", "javascript:x.json", "file:///x/config.json", "https:///config.json",
        "https://example.com/a/../config.json", "https://github.com/a/..")) ok(bad, null)
    eq("repozytorium: etykieta", listOf(PC.DEFAULT, "$raw/a/b/refs/heads/x/y/extensions/config.json", "https://e.pl/c.json").map { PC.label(it) },
        listOf("TiedWithType/code_ide", "a/b · x/y", "e.pl/c.json"))
    val at = "https://e.pl/extensions/config.json"
    eq("repozytorium: ścieżka", listOf("a/Moje rozszerzenie.zip", "x.ZIP", "../x.zip", "/x.zip", "a//x.zip", "https://z.pl/x.zip", "x.zip?y", "a/.", "a\\x.zip", "a/%2e%2e/x.zip", "a/\u202Ex.zip").map { PC.resolve(at, it) },
        listOf("https://e.pl/extensions/a/Moje%20rozszerzenie.zip", "https://e.pl/extensions/x.ZIP") + List(7) { null } + listOf("https://e.pl/extensions/a/%252e%252e/x.zip", null))
    for (t in listOf("", "[]", "{}", "{\"extensions\":{}}", "x", "[".repeat(100000))) check("repozytorium: nie spis ${t.take(12)}", PC.parse(t, at) == null)
    eq("repozytorium: adres certyfikatu", PC.certificate(PC.DEFAULT), "$raw/TiedWithType/code_ide/HEAD/extensions/code_ide.crt")
    eq("repozytorium: adres spisu", PC.list("https://e.pl/x/config.json"), "https://e.pl/x/files.json")
    val h = "0a".repeat(32); val sha = "\"pack\":\"$h\""; val manifest = "{\"name\":\"A\",\"author\":\"Ola\",\"version\":\"1\"}".toByteArray(); val body = "{}".toByteArray()
    fun sum(b: ByteArray) = com.code.ide.util.Https.sha256(b)
    for (bad in listOf("", ",\"pack\":7", ",\"pack\":\"\"", ",\"pack\":\"${h.uppercase()}\"", ",\"pack\":\"${h.drop(2)}\"", ",\"files\":{\"manifest.json\":\"$h\"}"))
        eq("repozytorium: wpis bez poprawnej sumy paczki $bad", PC.parse("{\"extensions\":[{\"name\":\"A\",\"author\":\"B\",\"path\":\"a\"$bad}]}", at)!!.run { entries.size to skipped }, 0 to 1)
    val c = PC.parse("""{"name":"Test","description":" Opis ","signature":"Ola\u202E","extensions":[
        {"name":"Alfa","author":"Ola","path":"a","version":1.2,"description":"Motywy ciemne","types":["themes","fonts","xyz"],$sha},
        {"name":"alfa","author":"OLA","path":"b",$sha},{"name":"Beta","path":"b",$sha},{"name":"Gamma","author":"Ola","path":"../g",$sha},7,null,
        {"name":"Delta","author":"Ola","path":"d","types":"themes",$sha}]}""", at)!!
    eq("repozytorium: wpisy", c.entries.map { it.name }, listOf("Alfa", "Delta"))
    fun needs(r: String) = PC.parse("""{"extensions":[{"name":"A","author":"Ola","path":"a","requires":$r,$sha}]}""", at)!!.entries.map { e -> e.needs.map { it.name to it.author } }
    eq("EXT-ID: zależności w spisie", needs("""[{"name":"B"},{"name":"Emmet","author":"Code IDE"}]"""), listOf(listOf("B" to "Ola", "Emmet" to "Code IDE")))
    eq("EXT-ID: zły wpis zależności", listOf("7", "[7]", "[{}]", """[{"name":"a","author":"OLA"}]""").map { needs(it).size }, listOf(0, 0, 0, 0))
    // EXT-MINAPP
    fun oldest(v: String) = PC.parse("""{"extensions":[{"name":"A","author":"Ola","path":"a","minApp":$v,$sha}]}""", at)!!.entries.map { it.minApp }
    eq("EXT-MINAPP: pole w spisie", listOf("\"4.7\"", "null", "4.7", "\"4.7-x\"", "\"\"").map(::oldest), listOf(listOf("4.7"), listOf(""), emptyList(), emptyList(), emptyList()))
    eq("EXT-MINAPP: porównanie", listOf("" to "4.7", "4.7" to "4.7", "4.7.0" to "4.7", "4.10" to "4.7", "4.6.1" to "4.7", "5" to "4.7").map { (min, app) -> com.code.ide.extension.ExtensionManifest.tooOld(min, app) }, listOf(false, false, false, true, false, true))
    // SYNTAX-HINT: spis z apply.py --offers
    val offers = com.code.ide.extension.SyntaxOffer.parse(ProcessBuilder("python3", java.io.File(System.getProperty("syntax.examples"), "../../../android/${com.code.ide.util.Config.VERSION}/patches/apply.py").path, "--offers").start().inputStream.bufferedReader().readText())
    eq("SYNTAX-HINT: rozszerzenie dla pliku", listOf("a.py", "SETUP.PY", "Makefile", "a.rb", "a.kt", "bez_nazwy.zzz").map { f -> offers.firstOrNull { it.fits(f) }?.name }, listOf("Base Syntax", "Base Syntax", "Base Syntax", "Base Syntax", "Base Syntax", null))
    eq("SYNTAX-HINT: przycisk", offers.first().let { o -> listOf(null to false, "0.1" to true, "0.1" to false, o.version to true, "99" to true).map { (v, on) -> com.code.ide.extension.SyntaxOffer.action(o, v, on) } },
        listOf("part_get", "extensions_update", "extensions_title", null, null))
    eq("repozytorium: pominięte", c.skipped, 5)
    eq("repozytorium: opis i podpis", listOf(c.description, c.signature), listOf("Opis", "Ola"))
    val (a, d) = c.entries
    eq("repozytorium: pola", listOf(a.version, a.types, a.url, d.version, d.types), listOf("1.2", setOf("themes", "fonts"), "https://e.pl/extensions/a", "", emptySet<String>()))
    eq("repozytorium: aktualizacja", listOf(null, "1.1", "1.2", "1.10").map { a.updates(it) } + d.updates("0.1"), listOf(false, true, false, false, false))
    eq("repozytorium: szukanie", listOf("", "ola", "CIEMNE alfa", "test", "beta").map { a.matches(it, c.name) }, listOf(true, true, true, true, false))
    // PLUG-MIN: paczka z sign.py
    fun packed(sum: String, data: ByteArray): Any {
        val e = PC.parse("{\"extensions\":[{\"name\":\"A\",\"author\":\"Ola\",\"path\":\"g/a\",\"pack\":\"$sum\"}]}", at)!!.entries.singleOrNull() ?: return "pominięty"
        val got = ArrayList<Pair<String, String>>()
        return try { e.entries { url, _ -> check("paczka: adres", url == "https://e.pl/extensions/g/a/pack.bin"); data }.forEach { name, b -> got.add(name to b.reader().readText()) }; got } catch (x: com.code.ide.extension.ExtensionError) { x.key }
    }
    fun deflated(b: ByteArray) = java.io.ByteArrayOutputStream().also { o -> java.util.zip.DeflaterOutputStream(o).use { it.write(b) } }.toByteArray()
    /** Paczka jak z sign.py; [skew] psuje przesunięcia, [length] – podana długość zamiast prawdziwej. */
    fun bin(vararg files: Pair<String, ByteArray>, skew: Int = 0, length: Int? = null) = java.io.ByteArrayOutputStream().also { o ->
        val d = java.io.DataOutputStream(o); d.writeBytes("CIDP"); d.writeByte(1); d.writeShort(files.size); var at = skew
        for ((n, b) in files) { val e = n.toByteArray(); d.writeShort(e.size); d.write(e); d.writeInt(at); d.writeInt(length ?: b.size); at += b.size }
        for ((_, b) in files) d.write(b)
    }.toByteArray()
    fun trip(b: ByteArray) = deflated(b).let { packed(sum(it), it) }
    val good = deflated(bin("manifest.json" to manifest))
    eq("paczka: zgodna, podmieniona, zła suma", listOf(packed(sum(good), good), packed(sum(good), good + 1), packed("x", good)), listOf(listOf("manifest.json" to String(manifest)), "checksum", "pominięty"))
    val n = 41; val word = byteArrayOf(3, n.toByte())   // 3 = `<X>…</X>` dla każdego słowa
    fun mode(vararg parts: ByteArray) = "CIDM\u0003".toByteArray() + parts.fold(ByteArray(0)) { a, b -> a + b }
    eq("paczka: skompilowana składnia wraca do XML, zwykła bez zmian", trip(bin("syntax/a.xml" to mode(word, "a<\nb".toByteArray(), ByteArray(2)), "syntax/b.xml" to "<MODE/>".toByteArray())),
        listOf("syntax/a.xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<NAME>a&lt;</NAME><NAME>b</NAME>", "syntax/b.xml" to "<MODE/>"))
    val big = com.code.ide.syntax.CustomModes.MAX_BYTES
    eq("paczka: uszkodzona albo złośliwa", listOf(bin("a" to body, skew = 1), bin("a" to body, length = -1), bin("a" to body, length = 1000), bin("a" to body, length = Int.MAX_VALUE), bin("a" to body, "a" to body), bin("n".repeat(2000) to body),
        bin(*Array(501) { "f$it" to body }), bin("a" to body).copyOf(9), "PK".toByteArray(), bin("syntax/a.xml" to mode(byteArrayOf(2, 0))), bin("syntax/a.xml" to mode(byteArrayOf(1, 99))),
        bin("syntax/a.xml" to mode(word, ByteArray(big / 2) { 10 }, ByteArray(2))), bin("syntax/a.xml" to ByteArray(big + 1))).map(::trip) + packed(sum(manifest), manifest),
        listOf("pack_bad", "pack_bad", "pack_bad", "limit", "zip_duplicate", "pack_bad", "pack_bad", "pack_bad", "pack_bad", "pack_bad", "pack_bad", "pack_bad", "limit", "pack_bad"))
    // CONTEXT-PACK: paczka z extensions/pack.c; prawdziwe paczki sprawdza RepoExtensions
    val dense = java.util.Base64.getDecoder().decode("Q0lEQwEBAAAAigAAAF8oE2Ugz4k4T4rrPxh/IXcReI81mLm2V2yBhAALjCitxgD/x7Eyb8Nz2HOskMvK3W4Oqks/BggG1gGS1jXBowQ6SzRLpaLJGm3pDTnE4vdGT7N5SFo4rI5uyJhfGETOu+LnDJ0=")
    fun changed(at: Int, v: Int) = dense.clone().also { it[at] = v.toByte() }
    eq("paczka: pack.c", packed(sum(dense), dense), listOf("manifest.json" to """{"name":"A","author":"Ola","themes":[{"name":"One","source":"one.json"},{"name":"Two","source":"two.json"}]}"""))
    // wersja, liczba bloków, rozmiary, CRC, treść, ucięta, za długa, sam nagłówek
    eq("paczka: pack.c uszkodzona albo złośliwa", listOf(changed(4, 2), changed(5, 0), changed(5, 255), changed(6, 127), changed(6, 128), changed(9, 1), changed(10, 127), changed(10, 255), changed(13, 1), changed(14, dense[14] + 1), changed(40, dense[40] + 1),
        dense.copyOf(dense.size - 1), dense + 1, dense.copyOf(10), dense.copyOf(5)).map { packed(sum(it), it) }, List(15) { "pack_bad" })
    eq("repozytorium: nazwa z adresu", PC.parse("{\"extensions\":[]}", at)!!.name, "e.pl/extensions/config.json")
}

/** PLUG-SIGN: code_ide.crt – jeden wzorcowy certyfikat (z repo) i wszystkie odstępstwa od reguł; złe certyfikaty robi openssl. */
fun extensionCert() {
    val PC = com.code.ide.extension.ExtensionCert
    val file = listOf("../../extensions", "extensions").map { java.io.File(it, "code_ide.crt") }.firstOrNull { it.isFile } ?: return println("certyfikat: pominięte (brak pliku)")
    val good = file.readText(); val bad = "catalog_err_cert_bad"
    fun parse(text: String, year: Int = 2030) = PC.parse(text.toByteArray(Charsets.ISO_8859_1), java.util.GregorianCalendar(year, 0, 1).time)
    fun refused(name: String, text: String, year: Int = 2030, why: String = bad) = parse(text, year).let { r -> check("certyfikat: $name", r == why) { "$r" } }
    val c = parse(good) as? com.code.ide.extension.ExtensionCert
    check("certyfikat: poprawny", c != null)
    check("certyfikat: CRLF i bez końcowego znaku nowej linii", parse(good.replace("\n", "\r\n")) !is String && parse(good.trimEnd()) !is String)
    eq("certyfikat: odcisk do porównania", c!!.display().replace("\n", ":").replace(":", "").lowercase(), c.fingerprint)
    refused("po terminie", good, 2052, "catalog_err_cert_date"); refused("przed terminem", good, 2026, "catalog_err_cert_date")
    val lines = good.trimEnd().lines()
    refused("pusty", ""); refused("tekst przed", "x\n$good"); refused("tekst po", good + "x"); refused("dwa certyfikaty", good + good)
    refused("BOM", "\u00EF\u00BB\u00BF$good"); refused("ucięty", (lines.dropLast(3) + lines.last()).joinToString("\n"))
    refused("spacja w linii", good.replaceFirst("\nMII", "\n MII")); refused("za duży", good + "\n".repeat(9000))
    refused("inny typ PEM", good.replace("CERTIFICATE", "PUBLIC KEY")); refused("json", "{\"extensions\":[]}")
    val der = java.util.Base64.getDecoder().decode(lines.drop(1).dropLast(1).joinToString(""))
    fun pem(b: ByteArray) = "-----BEGIN CERTIFICATE-----\n" + java.util.Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(b) + "\n-----END CERTIFICATE-----\n"
    check("certyfikat: pem() testu = plik", pem(der) == good)
    refused("bajty za certyfikatem", pem(der + 0)); refused("zmieniony podpis", pem(der.clone().also { it[it.size - 1] = (it.last() + 1).toByte() }))
    refused("zmieniona treść", pem(der.clone().also { it[60] = (it[60] + 1).toByte() }))
    val dir = kotlin.io.path.createTempDirectory("cert").toFile()
    try {
        fun make(cn: String, vararg key: String, hash: String = "-sha256"): String? = try {
            val p = ProcessBuilder(listOf("openssl", "req", "-x509") + key + listOf(hash, "-days", "9000", "-nodes", "-subj", cn, "-keyout", java.io.File(dir, "k").path)).redirectError(java.io.File(dir, "e")).start()
            p.inputStream.bufferedReader().readText().takeIf { p.waitFor() == 0 }
        } catch (e: java.io.IOException) { null }
        val rsa = arrayOf("-newkey", "rsa:3072"); val name = "/O=X/CN=Ola"   // nazwa dowolna
        val own = make(name, *rsa) ?: return println("certyfikat: złe certyfikaty pominięte (brak openssl)")
        val other = parse(own) as? com.code.ide.extension.ExtensionCert
        check("certyfikat: inny autor, inny odcisk", other != null && other.fingerprint != c.fingerprint) { "${parse(own)}" }
        val root = file.parentFile
        check("certyfikat: podpis cudzym kluczem", !other!!.signed(java.io.File(root, "files.json").readBytes(), java.io.File(root, "files.json.sig").readBytes()))
        for ((n, text) in listOf("RSA 2048" to make(name, "-newkey", "rsa:2048"), "klucz EC" to make(name, "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:P-256"),
            "SHA-512" to make(name, *rsa, hash = "-sha512"))) {
            check("certyfikat: openssl $n", text != null); refused(n, text ?: "")
        }
    } finally { dir.deleteRecursively() }
}

/** Składnie wyjęte z APK (3.2.0, 3.4.0): każda w jednym miejscu, z nazwą pliku = nazwą trybu i wzorcem plików. */
fun syntaxExtensions() {
    val root = listOf("../../", "").map { java.io.File(it + "extensions/syntax") }.firstOrNull { it.isDirectory } ?: return
    val catalog = java.io.File(root, "../../assets/syntax/modes/catalog").readText()
    val taken = Regex("NAME=\"([^\"]+)\"").findAll(catalog).map { it.groupValues[1].lowercase() }.toHashSet()
    for ((dir, count) in listOf("base-syntax" to 184, "extra-syntax" to 24)) {
        val files = java.io.File(root, "$dir/syntax").listFiles()!!.sortedBy { it.name }
        eq("$dir: liczba trybów", files.size, count)
        eq("$dir: nazwa trybu = nazwa pliku (także c#)", files.map { com.code.ide.syntax.CustomModes.nameFrom(it.name) + ".xml" }, files.map { it.name })
        eq("$dir: bez powtórek z APK i drugiego rozszerzenia", files.map { it.name.removeSuffix(".xml") }.filterNot(taken::add), emptyList<String>())
        if (dir == "extra-syntax") eq("$dir: bez wzorca plików", files.filter { com.code.ide.syntax.CustomModes.validate(it.readBytes()).props["filenameGlob"].isNullOrEmpty() }.map { it.name }, listOf("clips.xml", "transactsql.xml"))
    }
    fun line(name: String) = LineComments.parseMode(java.io.File(root, "extra-syntax/syntax/$name.xml").readText()).first.let { listOf(it.line, it.start) }
    eq("extra-syntax/plsql: komentarze", line("plsql"), listOf("--", "/*"))
    eq("extra-syntax/inform: komentarz linii !, bez /* */", line("inform"), listOf("!", null))   // /* */ jest tylko w komentarzu XML
}

/** 3.2.0: Ctrl+/ bierze plik trybu z ModeProvider (od 2.0.0 wzorzec na katalog nie pasował do trybów z LABEL). */
fun commentModes() {
    val MP = com.code.ide.syntax.ModeProvider.instance
    val root = java.io.File(System.getProperty("modes.xml") ?: return)
    val before = MP.names(false) + MP.names(true)
    javax.xml.parsers.SAXParserFactory.newInstance().newSAXParser()
        .parse(org.xml.sax.InputSource(java.io.StringReader(java.io.File(root, "catalog").readText().replace(Regex("<!DOCTYPE[^>]*>"), ""))),
            com.code.ide.syntax.ModeCatalogHandler("modes"))
    fun tokens(n: String) = LineComments.modeTokens(n) { java.io.File(root, it.removePrefix("modes/")).inputStream() }?.second?.let { listOf(it.line, it.start) }
    eq("Ctrl+/: Kotlin", tokens("kotlin"), listOf("//", null))
    eq("Ctrl+/: Python", tokens("PYTHON"), listOf("#", null))
    eq("Ctrl+/: HTML", tokens("html"), listOf(null, "<!--"))
    eq("Ctrl+/: CSS", tokens("css"), listOf(null, "/*"))
    val all = MP.names(false) - before
    val usable = all.count { n -> LineComments.modeTokens(n) { java.io.File(root, it.removePrefix("modes/")).inputStream() }?.first?.usable == true }
    println("  Ctrl+/: $usable z ${all.size} trybów ma znaki komentarza")
    check("Ctrl+/: większość trybów ma znaki komentarza", usable > 130) { "$usable" }
    val extension = java.io.File(System.getProperty("syntax.examples"), "../../../extensions/syntax/extra-syntax/syntax/dotenv.xml").canonicalFile
    MP.addMode(com.code.ide.syntax.Mode("dotenv").apply { setProperty("custom", "1"); setProperty("file", extension.path) })
    eq("Ctrl+/: tryb z rozszerzenia", tokens("dotenv"), listOf("#", null))
    for (n in MP.names(false) + MP.names(true) - before) MP.removeMode(n)
    eq("Ctrl+/: nieznany tryb", tokens("dotenv"), null)
}

/** Każdy blok rozwija się pełny i niepełny. */
private fun blockBodies(name: String, data: SnippetData) {
    val bad = ArrayList<String>()
    var n = 0
    for ((mode, map) in data.snippets) for ((key, e) in map) {
        val pat = CodeBlocks.pattern(key)
        val variants = if (pat == null) listOf<List<String?>?>(emptyList()) else listOf(pat.names.map { "x" + it.length }, null,
            pat.names.mapIndexed { i, s -> if (i == 0) "v" else null })
        for (vals in variants) {
            n++
            val body = if (pat == null) e.body else CodeBlocks.bind(e.body, pat.names, vals)
            val r = CodeBlocks.render(body, "", "\t")
            if (Regex("\\$\\{\\d").containsMatchIn(r.text) || r.fields.any { it[0] < 0 || it[1] > r.text.length || it[0] > it[1] }) bad.add("$mode $key $vals: ${r.text}")
        }
    }
    eq("$name: bloki bez błędów ($n rozwinięć)", bad, emptyList<String>())
}

fun pairRules() {
    fun t(text: String, at: Int, c: Char, syn: String?) = PairRules.type(text, at, at, c, syn)?.let { it.text + "@" + it.from }
    eq("java (", t("", 0, '(', "java"), "()@1")
    eq("java ' po literze", t("a", 1, '\'', "java"), null)
    eq("rust ' (lifetime)", t("&", 1, '\'', "rust"), null)
    eq("rust \"", t("", 0, '"', "rust"), "\"\"@1")
    eq("smali ' wyłączony", t("", 0, '\'', "smali"), null)
    eq("smali komentarz #", t("# a ", 4, '(', "smali"), null)
    eq("python komentarz #", t("x # ", 4, '"', "python"), null)
    eq("java komentarz //", t("// ", 3, '(', "java"), null)
    eq("nushell komentarz #", t("ls # ", 5, '(', "nushell"), null)
    eq("nushell (", t("", 0, '(', "nushell"), "()@1")
    eq("java # to nie komentarz", t("# ", 2, '(', "java"), "()@1")
    eq("przeskok zamykającego", PairRules.type("()", 1, 1, ')', "java")?.text, "")
    eq("otaczanie zaznaczenia", PairRules.type("abc", 0, 3, '[', "kotlin")?.text, "[abc]")
    eq("nieznany język", t("", 0, '(', "brainfuck"), null)
    eq("html tag", PairRules.type("<div", 4, 4, '>', "html")?.text, "></div>")
    eq("html void", PairRules.type("<br", 3, 3, '>', "html"), null)
    eq("backspace pary", PairRules.backspace("()", 1)?.let { "${it.start}-${it.end}" }, "0-2")
    eq("backspace zwykły", PairRules.backspace("(a", 1), null)
}

fun fieldRanges() {
    val f = FieldRanges(); f.add(4, 8); f.add(9, 9); f.add(19, 19)
    check("edit w polu", f.edit(5, 1, 3))           // 4..10
    eq("pole rośnie", f.end(), 10)
    check("następne", f.move(false)); eq("pole 2 przesunięte", f.start(), 11)
    check("edit poza polem odrzucony", !f.edit(0, 1, 0))
    check("ostatnie", f.move(false)); check("brak dalej", !f.move(false))
    eq("pole 3", f.start(), 21)

    // lustra: symulacja edytora na StringBuilder (jak EmmetFields: edycja pola, potem kopiowanie do luster)
    val r = CodeBlocks.render("<\${1:div}>\${2:x}</\$1>\$0", "", "\t")
    eq("render lustro – tekst", r.text, "<div>x</div>")
    eq("render lustro – zakresy", r.mirrors.map { l -> l.map(::r) }, listOf(listOf("8..11"), emptyList(), emptyList()))
    val doc = StringBuilder(r.text)
    val g = FieldRanges()
    for ((i, fr) in r.fields.withIndex()) { g.add(fr[0], fr[1]); r.mirrors[i].forEach { g.mirror(it[0], it[1]) } }
    fun type(at: Int, del: Int, ins: String) {
        check("edycja w polu $ins", g.edit(at, del, ins.length)); doc.replace(at, at + del, ins)
        for ((a, b, t) in g.mirrorEdits(doc)) { doc.replace(a, b, t); g.replaced(a, b, t.length) }
    }
    type(1, 3, "section")                 // zaznaczone „div” zastąpione
    eq("lustro po zamianie", doc.toString(), "<section>x</section>")
    type(8, 0, "s")                       // dopisanie na końcu pola
    eq("lustro po dopisaniu", doc.toString(), "<sections>x</sections>")
    type(1, 8, "")                        // skasowanie całego pola
    eq("lustro po skasowaniu", doc.toString(), "<>x</>")
    type(1, 0, "p")
    check("następne pole", g.move(false)); eq("pole 2 po zmianach", g.start() to g.end(), 3 to 4)
    type(3, 1, "tekst")
    eq("pole bez lustra", doc.toString(), "<p>tekst</p>")
    check("końcowy kursor", g.move(false)); eq("kursor końcowy przesunięty", g.start(), doc.length)
    check("edycja w lustrze odrzucona", !FieldRanges().apply { add(0, 1); mirror(3, 4) }.edit(3, 1, 1))
    eq("render lustro bez tekstu domyślnego", CodeBlocks.render("\$1-\${1:a}", "", "\t").text, "-")
}

fun longLines() {
    val marker = com.code.ide.syntax.TokenMarker().apply { addRuleSet(com.code.ide.syntax.ParserRuleSet("t", "MAIN")) }
    val ctx = com.code.ide.syntax.TokenMarker.LineContext()
    val h = com.code.ide.syntax.DefaultTokenHandler()
    fun seg(n: Int) = com.code.ide.syntax.Segment().apply { set(" ".repeat(n), 0, n) }
    check("zwykła linia kolorowana", LongLines.markTokens(marker, null, h, seg(10)) !== null && h.getTokens() != null)
    h.init()
    check("długa linia pominięta, kontekst bez zmian", LongLines.markTokens(marker, ctx, h, seg(LongLines.MAX + 1)) === ctx && h.getTokens() == null)
}

/** Plik wymiany dużej karty pisany w tle w czasie edycji: stan zawsze ma treść z chwili zapisu stanu. */
private fun spillWhileTyping() {
    val dir = java.nio.file.Files.createTempDirectory("spill").toFile(); val was = PieceTable.spillDir
    PieceTable.spillDir = dir
    try {
        val t = PieceTable.of("linia tekstu\n".repeat(120_000))
        fun saved(): String { val b = java.io.ByteArrayOutputStream(); t.save(java.io.DataOutputStream(b)); return PieceTable.restore(java.io.DataInputStream(b.toByteArray().inputStream())).toString() }
        check("duża zmieniona karta czeka na zapis w tle", t.spillPending())
        t.spillNow()
        check("po zapisie w tle nic nie czeka", !t.spillPending())
        eq("stan z pliku zapisanego w tle", saved() == t.toString(), true)
        val spilling = Thread { repeat(6) { t.spillNow() } }.apply { start() }
        var n = 0
        while (spilling.isAlive || n < 50) { t.replace(n * 7, n * 7 + 1, "x$n"); n++; if (n % 40 == 0) eq("stan w trakcie zapisu w tle", saved() == t.toString(), true); Thread.sleep(1) }
        eq("stan po zapisie w tle", saved() == t.toString(), true)
    } finally { PieceTable.spillDir = was; dir.deleteRecursively() }
}

fun largeFiles() {
    fun refused(n: Long) = try { LargeFileGuard.check(null, n); false } catch (e: LargeFileGuard.TooBigException) { true }
    check("10 MB przyjęty", !refused(10L shl 20))
    check("ponad 32 MiB odrzucony", refused((32L shl 20) + 1))
    check("limit w komunikacie ≤ 32 MiB", LargeFileGuard.maxFileSize() in 1..(32L shl 20))
    spillWhileTyping()
    buf3()
}

/** EOL1: odczyt i zapis bez zmian oddaje te same bajty. */
private fun lineBreaks() {
    val B = com.code.ide.document.LineBreaks
    fun read(t: String, cs: String = "UTF-8"): Pair<String, String> {
        val n = com.code.ide.document.LineBreaks(); val bytes = t.toByteArray(charset(cs))
        val s = LargeFileGuard.readSequence(null, bytes.inputStream(), bytes.size.toLong(), cs, true, n)
        return s.toString() to n.dominant()
    }
    fun write(t: CharSequence, breaks: String) = java.io.StringWriter().also { com.code.ide.document.DocumentStreamWriter.write(t, it, breaks) }.toString()
    val long = "x".repeat(8191)
    for (cs in listOf("UTF-8", "UTF-16LE")) for (eol in listOf("\n", "\r\n", "\r"))
        for (t in listOf("a${eol}b", "a$eol$eol", eol, "$long${eol}b$eol", "$long$long$eol", "ż$eol")) {
            val (text, own) = read(t, cs)
            eq("EOL1: zapis = plik ($cs, ${eol.length}, ${t.length})", write(text, own), t)
        }
    eq("EOL1: bez końców linii → LF", listOf(read("abc").second, read("").second), listOf(B.LINUX, B.LINUX))
    eq("EOL1: przeważające", listOf(read("a\r\nb\r\nc\n").second, read("a\r\nb\nc\n").second, read("a\r\nb\n").second, read("a\rb\rc\n").second),
        listOf(B.WINDOWS, B.LINUX, B.LINUX, B.MAC))
}

/** BUF3: blokowy odczyt, współdzielenie tekstu Document ↔ PieceTableEditable, LineIndex blokami, plik wymiany. */
fun buf3() {
    fun read(t: String) = LargeFileGuard.readSequence(null, t.toByteArray().inputStream(), t.length.toLong(), "UTF-8", false)
    // CR/CRLF na granicy bloku 8192 znaków
    for (at in intArrayOf(8190, 8191, 8192, 8193)) {
        val t = "a".repeat(at) + "\r\nb\rc\r\r\nd\r"
        eq("BUF3: CR/CRLF → LF na granicy bloku ($at)", read(t).toString(), t.replace("\r\n", "\n").replace('\r', '\n'))
    }
    lineBreaks()
    val rnd = java.util.Random(7)
    val sb = StringBuilder()
    while (sb.length < 1_000_000) { val n = rnd.nextInt(90); repeat(n) { sb.append('a' + rnd.nextInt(26)) }; sb.append(if (rnd.nextInt(9) == 0) "\r\n" else "\n") }
    sb.append("ąę€😀 koniec")
    val big = sb.toString()
    val norm = big.replace("\r\n", "\n")
    var t0 = System.nanoTime()
    val seq = read(big)
    val readMs = (System.nanoTime() - t0) / 1_000_000
    eq("BUF3: ~1 MB odczyt = treść", seq.toString(), norm)
    // Document.text → frozen bez kopii → PieceTableEditable przejmuje
    val pt = PieceTable.of(seq)
    check("BUF3: frozen() po otwarciu = oryginał (bez kopii)", pt.frozen() === seq)
    val pte = PieceTableEditable(pt.frozen())
    eq("BUF3: PieceTableEditable z ChunkedCharSequence = treść", pte.toString(), norm)
    // klawiatura: słowo składane przesuwa się z tekstem, znika razem z nim; wklejka wnosi tylko znacznik składania
    PieceTableEditable("abc def").let { e ->
        val word = Any(); val style = Any(); val flags = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE or android.text.Spanned.SPAN_COMPOSING
        fun at() = "$e ${e.getSpanStart(word)}-${e.getSpanEnd(word)}"
        e.setSpan(word, 4, 7, flags); e.insert(0, "xy"); eq("EDITABLE: wstawienie przed słowem", at(), "xyabc def 6-9")
        e.insert(9, "g"); eq("EDITABLE: tekst za słowem poza nim", at(), "xyabc defg 6-9")
        e.replace(5, 10, ""); eq("EDITABLE: usunięte ze słowem", at(), "xyabc -1--1")
        val typed = PieceTableEditable("słowo"); typed.setSpan(word, 0, 5, flags); typed.setSpan(style, 0, 5, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        e.replace(2, 5, typed); eq("EDITABLE: nowe słowo składane", at() + " " + e.getSpans(0, 9, Any::class.java).size, "xysłowo 2-7 1")
    }
    val exp = norm
    eq("BUF3: oryginał Document nietknięty", pt.toString(), norm)
    pt.replace(0, 3, "Q")
    val fr = pt.frozen()
    eq("BUF3: frozen() po edycji = treść", fr.toString(), "Q" + norm.substring(3))
    eq("BUF3: ChunkedCharSequence.copyOf(PieceTable) = treść", ChunkedCharSequence.copyOf(pt).toString(), pt.toString())
    // LineIndex blokami = po znaku (String jako referencja; ten sam kod dla każdego typu nie-blokowego)
    class Plain(val s: String) : CharSequence { override val length get() = s.length; override fun get(index: Int) = s[index]; override fun subSequence(startIndex: Int, endIndex: Int) = s.subSequence(startIndex, endIndex) }
    t0 = System.nanoTime()
    val a = LineIndex.of(pte)
    val pteMs = (System.nanoTime() - t0) / 1_000_000
    val b = LineIndex.of(Plain(exp))
    eq("BUF3: LineIndex blokami: liczba linii", a.count(), b.count())
    var same = true
    for (i in 0 until a.count()) if (a.start(i) != b.start(i) || a.length(i) != b.length(i) || a.tabs(i) != b.tabs(i)) { same = false; break }
    check("BUF3: LineIndex blokami = po znaku (starty, długości)", same)
    println("  BUF3 host: odczyt 3 MB $readMs ms, LineIndex.of(PieceTableEditable) $pteMs ms, linii ${a.count()}")
    // plik wymiany: ten sam stan = ten sam plik; po edycji nowy; odczyt = treść
    val dir = java.nio.file.Files.createTempDirectory("buf3").toFile()
    val old = PieceTable.spillDir
    PieceTable.spillDir = dir
    try {
        fun ser(p: PieceTable) = java.io.ByteArrayOutputStream().also { p.save(java.io.DataOutputStream(it)) }.toByteArray()
        fun de(b: ByteArray) = PieceTable.restore(java.io.DataInputStream(b.inputStream()))
        val p = PieceTable.of(seq)
        ser(p); ser(p)
        eq("BUF3: niezmieniony tekst – jeden plik wymiany", dir.listFiles()!!.size, 1)
        p.replace(5, 1, "€")
        val bytes = ser(p)
        eq("BUF3: po edycji – nowy plik wymiany", dir.listFiles()!!.size, 2)
        val q = de(bytes)
        eq("BUF3: odczyt z pliku wymiany = treść", q.toString(), p.toString())
        ser(q)
        eq("BUF3: karta po odczycie bez zmian – bez nowego pliku", dir.listFiles()!!.size, 2)
        // AUD-B: sprzątanie – plik bieżącej karty zostaje, stary nieużywany znika, świeży nieużywany zostaje
        eq("AUD-B: świeże pliki nie są usuwane", PieceTable.pruneSpills(listOf(q.spillFile()!!)), 0)
        dir.listFiles()!!.forEach { it.setLastModified(System.currentTimeMillis() - 2 * 3600_000L) }
        java.io.File(dir, "inny.txt").writeText("x"); java.io.File(dir, "inny.txt").setLastModified(0)
        eq("AUD-B: usunięty tylko nieużywany plik wymiany", PieceTable.pruneSpills(listOf(q.spillFile()!!)), 1)
        check("AUD-B: plik karty i obce pliki zostają", java.io.File(q.spillFile()!!).exists() && java.io.File(dir, "inny.txt").exists())
    } finally {
        PieceTable.spillDir = old
        dir.deleteRecursively()
    }
}

fun lineComments() {
    val js = LineComments.Tokens("//", "/*", "*/")
    val css = LineComments.Tokens(null, "/*", "*/")
    val html = LineComments.Tokens(null, "<!--", "-->")
    fun run(t: String, s: Int, e: Int, k: LineComments.Tokens): String {
        val ed = LineComments.toggle(t, s, e, k)!!
        return t.substring(0, ed.start) + ed.text + t.substring(ed.end)
    }
    eq("linia – dodanie", run("a\n  b()\nc", 3, 3, js), "a\n  // b()\nc")
    eq("linia – usunięcie", run("a\n  // b()\nc", 3, 3, js), "a\n  b()\nc")
    eq("bez spacji po //", run("//x", 0, 0, js), "x")
    val t = "if (a) {\n    x();\n\n  y();\n}"
    eq("kilka linii, wspólne wcięcie, pusta bez zmian", run(t, 9, 25, js), "if (a) {\n  //   x();\n\n  // y();\n}")
    eq("i z powrotem", run(run(t, 9, 25, js), 9, 31, js), t)
    eq("mieszane – dodaje wszędzie", run("// a\nb", 0, 6, js), "// // a\n// b")
    eq("zaznaczenie do początku linii nie obejmuje jej", run("a\nb\n", 0, 2, js), "// a\nb\n")
    val c = LineComments.toggle("  abc", 3, 3, js)!!
    eq("kursor przesunięty", c.selStart, 6)
    eq("blok CSS", run("  color: red;", 0, 0, css), "  /* color: red; */")
    eq("blok CSS – usunięcie", run("  /* color: red; */", 0, 0, css), "  color: red;")
    eq("blok HTML kilka linii", run("<p>\n  x\n</p>", 0, 10, html), "<!-- <p>\n  x\n</p> -->")
    eq("blok HTML – usunięcie", run("<!-- <p>\n  x\n</p> -->", 0, 20, html), "<p>\n  x\n</p>")
    check("pusta linia – brak zmiany", LineComments.toggle("a\n\nb", 2, 2, js) == null)

    val php = """<MODE><PROPS><PROPERTY NAME="commentStart" VALUE="/*"/><PROPERTY NAME="lineComment" VALUE="//"/>
        <PROPERTY NAME="commentEnd" VALUE="*/"/></PROPS>
        <RULES IGNORE_CASE="TRUE"><PROPS><PROPERTY NAME="commentStart" VALUE="&lt;!--"/><PROPERTY NAME="commentEnd" VALUE="--&gt;"/>
        <PROPERTY NAME="lineComment" VALUE=""/></PROPS><SPAN/></RULES>
        <RULES SET="TAGS"><PROPS><PROPERTY NAME="lineComment" VALUE="x"/></PROPS></RULES></MODE>"""
    val (mode, main) = LineComments.parseMode(php)
    eq("PHP – właściwości trybu", mode, js)
    eq("PHP – główny zestaw (HTML)", main, html)
    eq("PHP – w <?php", LineComments.at("<p>\n<?php\n\$a;", 13, mode, main), js)
    eq("PHP – po ?>", LineComments.at("<?php ?>\n<p>", 12, mode, main), html)
    val (hm, hmain) = LineComments.parseMode("""<MODE><PROPS><PROPERTY NAME="commentStart" VALUE="&lt;!--"/><PROPERTY NAME="commentEnd" VALUE="--&gt;"/></PROPS><RULES><SPAN/></RULES></MODE>""")
    eq("HTML – w <script>", LineComments.at("<script>\nvar a", 14, hm, hmain).line, "//")
    eq("HTML – w <style>", LineComments.at("<style type=\"x\">\nb{", 19, hm, hmain), css)
    eq("HTML – po </script>", LineComments.at("<script></script>\n<p>", 21, hm, hmain), html)
    eq("tryb bez komentarzy", LineComments.parseMode("<MODE><RULES/></MODE>").second.usable, false)
}

fun tagPairs() {
    fun pair(t: String, at: Int, html: Boolean = true): String? {
        val n = TagPairs.nameAt(t, at, at) ?: return null
        val p = TagPairs.partner(t, n[0], n[1], n[2] == 1, html) ?: return "-"
        return t.substring(p[0], p[1]) + "@" + p[0]
    }
    val t = "<div class=\"a>b\"><div>x</div><br><img/></div>"
    eq("otwierający → zamykający (zagnieżdżenie, > w cudzysłowie)", pair(t, 2), "div@41")
    eq("wewnętrzny div", pair(t, 19), "div@25")
    eq("zamykający → otwierający", pair(t, 42), "div@1")
    eq("wewnętrzny zamykający", pair(t, 27), "div@18")
    eq("pusty element bez pary", pair(t, 31), "-")
    eq("samozamykający bez pary", pair("<a/><a></a>", 1), "-")
    eq("niedokończony tag nie startuje", pair("<p><pa</p>", 5), null)
    eq("zamykający niedokończony", pair("<p></p", 5), null)
    eq("komentarz pominięty", pair("<b><!-- </b> --></b>", 1), "b@18")
    eq("HTML bez rozróżniania wielkości liter", pair("<DIV></div>", 2), "div@7")
    eq("XML z rozróżnianiem", pair("<a><A></A></a>", 1, html = false), "a@12")
    eq("poza nazwą", pair("<p class=x></p>", 9), null)
    eq("tekst bez tagu", pair("a < b", 4), null)
    // sesja jak w TagRename: zaznaczone "div" zastąpione "s", potem dopisane "ection"
    val doc = StringBuilder("<div>x</div>")
    val n = TagPairs.nameAt(doc, 1, 4)!!; val pr = TagPairs.partner(doc, n[0], n[1], false, true)!!
    val r = FieldRanges().apply { add(n[0], n[1]); mirror(pr[0], pr[1]) }
    fun type(at: Int, del: Int, ins: String) {
        check("edycja w nazwie", r.edit(at, del, ins.length)); doc.replace(at, at + del, ins)
        for ((a, b, x) in r.mirrorEdits(doc)) { doc.replace(a, b, x); r.replaced(a, b, x.length) }
    }
    type(1, 3, "s"); type(2, 0, "ection")
    eq("zmiana nazwy pary", doc.toString(), "<section>x</section>")
    type(1, 7, "")
    eq("pusta nazwa – para też pusta", doc.toString(), "<>x</>")
    type(1, 0, "p")
    eq("i znowu wpisana", doc.toString(), "<p>x</p>")
}

fun wordCount() {
    eq("słowa", WordCount.count("ala ma kota", 0, 11), 1 to 3)
    eq("linie", WordCount.count("a\nb\nc", 0, 5), 3 to 3)
    eq("apostrof i myślnik", WordCount.count("don't well-known", 0, 16), 1 to 2)
    eq("zakres", WordCount.count("aa bb cc", 3, 8), 1 to 2)
    eq("pusty", WordCount.count("x", 1, 1), 1 to 0)
    val big = "słowo ".repeat(5000)
    eq("duży tekst (bloki)", WordCount.count(big, 0, big.length - 1).second, 5000)
}

fun lineActions() {
    // porównanie z dyskiem: przywrócenie każdej zmiany po kolei daje treść pliku
    fun diff(old: String, new: String) = com.code.ide.editor.LineDiff(old, new)
    fun changes(old: String, new: String) = diff(old, new).changes.joinToString(" ") { "${it.oldStart}-${it.oldEnd}:${it.newStart}-${it.newEnd}" }
    eq("porównanie: zmiany", listOf(changes("a\nb\nc", "a\nb\nc"), changes("a\nb\nc", "a\nX\nc"), changes("a\nb\nc", "b\nc\nd"), changes("", "a"), changes("a\n", "a"), changes("f {\n}\n", "f {\n}\ng {\n}\n")),
        listOf("", "1-2:1-2", "0-1:0-0 3-3:2-3", "0-1:0-1", "1-2:1-1", "2-2:2-4"))
    val random = java.util.Random(5)
    fun text() = List(random.nextInt(14)) { "abc".take(random.nextInt(4)).takeLast(1) }.joinToString("\n")
    val wrong = (1..3000).mapNotNull {
        val old = text(); var now = text(); val first = diff(old, now)
        for (i in 0..40) { val x = diff(old, now); if (x.changes.isEmpty()) break; val e = x.revert(x.changes[random.nextInt(x.changes.size)]); now = now.replaceRange(e.start, e.end, e.text) }
        val shown = first.rows().filter { r -> r.kind == 0 || r.kind == 2 }.size + first.rows().filter { r -> r.kind == 4 }.sumOf { r -> r.line }
        if (now == old && shown == first.newLines.count()) null else old to now
    }
    eq("porównanie: przywracanie", wrong.take(2), emptyList<Pair<String, String>>())
    eq("porównanie: wiersze zestawienia", diff("1\n2\n3\n4\n5\n6\n7\n8\n9\nx", "1\n2\n3\n4\n5\n6\n7\n8\n9\ny\nz").rows().map { r -> "${r.kind}:${r.line}" }, listOf("4:6", "0:6", "0:7", "0:8", "3:0", "1:9", "2:9", "2:10"))
    eq("porównanie: fragment wiersza", diff("  a = 0.23;\nq", "  a = 0.08;\nzzz").let { x -> x.rows().filter { r -> r.kind == 1 }.map { r -> x.inner(r)?.toList() } }, listOf(listOf(8, 10, 10), null))
    eq("porównanie: duże, prawie różne pliki", diff(List(9000) { "a$it" }.joinToString("\n"), List(9000) { "b$it" }.joinToString("\n")).changes.size, 1)
    fun ap(t: String, e: LineComments.Edit?) = e?.let { t.substring(0, it.start) + it.text + t.substring(it.end) }
    val t = "a\nb\nc"
    eq("w górę", ap(t, LineActions.move(t, 2, 2, true)), "b\na\nc")
    eq("w dół", ap(t, LineActions.move(t, 2, 2, false)), "a\nc\nb")
    eq("pierwsza w górę – brak", LineActions.move(t, 0, 0, true), null)
    eq("ostatnia w dół – brak", LineActions.move(t, 4, 4, false), null)
    eq("usunięte powtórzenia", LineActions.removeDuplicates("a\nb\na\na\n", 0, 0).let { LineActions.removedLines("a\nb\na\na\n", it) }, 2)
    eq("brak powtórzeń", LineActions.removedLines("a\nb", LineActions.removeDuplicates("a\nb", 0, 0)), 0)
    eq("blok na końcu w dół – brak", LineActions.move(t, 2, 5, false)?.let { 0 }, null)
    val u = LineActions.move(t, 2, 4, true)!!    // "b\n" – zaznaczenie do początku linii c obejmuje tylko b
    eq("blok w górę", ap(t, u), "b\na\nc"); eq("zaznaczenie przesunięte", u.selStart to u.selEnd, 0 to 2)
    val d = LineActions.move("x\nab\ny", 3, 3, false)!!
    eq("kursor idzie z linią", d.selStart, 5)
    eq("wielkie", ap("ab cd", LineActions.changeCase("ab Cd", 0, 5)), "AB CD")
    eq("małe", ap("AB CD", LineActions.changeCase("AB CD", 0, 5)), "ab cd")
    eq("tytuł", ap("ab cd", LineActions.changeCase("ab cd", 0, 5)), "Ab Cd")
    eq("polskie znaki", ap("zażółć", LineActions.changeCase("zażółć", 0, 6)), "Zażółć")
    eq("słowo przy kursorze", ap("ala ma_kota x", LineActions.changeCase("ala ma_kota x", 6, 6)), "ala Ma_kota x")
    eq("bez liter – brak", LineActions.changeCase("12 3", 0, 4), null)
    eq("sortuj (bez wielkości liter)", ap("b\nA\nc\na", LineActions.sort("b\nA\nc\na", 0, 7)), "A\na\nb\nc")
    eq("posortowane → malejąco", ap("a\nb\nc", LineActions.sort("a\nb\nc", 0, 5)), "c\nb\na")
    eq("cały dokument, końcowy \\n zostaje", ap("b\na\n", LineActions.sort("b\na\n", 0, 0)), "a\nb\n")
    eq("CRLF zachowane", ap("b\r\na\r\n", LineActions.sort("b\r\na\r\n", 0, 0)), "a\r\nb\r\n")
    eq("zaznaczenie – tylko jego linie", ap("z\nb\na\ny", LineActions.sort("z\nb\na\ny", 2, 5)), "z\na\nb\ny")
    eq("usuń duplikaty", ap("a\nb\na\nc\nb", LineActions.removeDuplicates("a\nb\na\nc\nb", 0, 0)), "a\nb\nc")
    eq("bez duplikatów – brak", LineActions.removeDuplicates("a\nb", 0, 0), null)
    val T = com.code.ide.editor.SaveTidy
    fun tidy(s: String, trim: Boolean = true) = T.edit(s, 0, 0, trim)?.let { ap(s, it) }
    eq("porządki: końce linii i nowa linia", tidy("a  \n\t\nb \tc\t"), "a\n\nb \tc\n")
    eq("porządki: czysty, pusty, same nowe linie – bez zmian", listOf("a\n b\n", "", "\n\n").map { tidy(it) }, listOf(null, null, null))
    eq("porządki: same spacje", listOf(tidy("  "), tidy("a\n  ")), listOf("", "a\n"))
    eq("porządki: Markdown – tylko nowa linia", listOf(tidy("a  \nb  ", false), tidy("a  \n", false)), listOf("a  \nb  \n", null))
    eq("porządki: kursor", T.edit("a  \nbc  \nd", 2, 9, true)?.let { listOf(it.selStart, it.selEnd) }, listOf(1, 5))
    val wide = "x".repeat(8190) + "    \n" + "y".repeat(8190) + " \n"
    eq("porządki: granica bloku", tidy(wide), wide.replace(" ", ""))
    eq("porządki: gdzie spacje są treścią", listOf("markdown" to null, "text" to "MD", "patch" to null, "text" to "tsv", "kotlin" to "kt", null to null).map { T.trims(it.first, it.second) },
        listOf(false, false, false, false, true, true))
    check("tytuł: start po cyfrze nie", LineActions.title("x1y z") == "X1y Z")
}

fun farContext() {
    val far = "x".repeat(70_000)
    val hmain = LineComments.Tokens(null, "<!--", "-->")
    eq("komentarz: <script> ponad 64 Ki wyżej", LineComments.at("<script>\n$far\n", 70_010, hmain, hmain).line, "//")
    val doc = "<div>" + "y".repeat(250_000) + "</div>"
    eq("para tagów ponad 200 KB dalej", TagPairs.partner(doc, 1, 4, false, true)?.toList(), listOf(250_007, 250_010))
}

fun cutOff() {
    fun b(text: String) = EmmetBridge.before(text, text.length)
    eq("bez znaczników", b("abc"), null)
    // EMM-TS: wersja silnika z User-Agent; nieznana (0) nie blokuje Emmet
    fun v(ua: String?) = EmmetEngine.chromium(ua)
    eq("WebView 91", v("Mozilla/5.0 (Linux; Android 12; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/91.0.4472.114 Mobile Safari/537.36"), 91)
    eq("WebView 131", v("Mozilla/5.0 (Linux; Android 15; wv) Version/4.0 Chrome/131.0.0.0 Mobile"), 131)
    eq("WebView bez wersji", listOf(v(null), v(""), v("Chrome/"), v("Chrome/x")), listOf(0, 0, 0, 0))
    val target = Regex("const WEBVIEW = (\\d+);").find(java.io.File(System.getProperty("emmet.build")).readText())?.groupValues?.get(1)
    eq("WEBVIEW z build.mjs = MIN_WEBVIEW", target, EmmetEngine.MIN_WEBVIEW.toString())
    eq("otwarty script", b("<p><script type=\"x\">\nvar a"), "script")
    eq("zamknięty script", b("<SCRIPT>x</Script>\n<p>"), null)
    eq("otwarty style", b("<style>\na{}"), "style")
    eq("otwarty komentarz", b("<p><!-- x <b>"), "comment")
    eq("zamknięty komentarz z <script>", b("<!-- <script> -->\n<p>"), null)
    eq("script przed komentarzem", b("<script>\n<!-- x -->\nvar"), "script")
    eq("<scripts> to nie script", b("<scripts>"), null)
}

/** Czcionki z Google Fonts: wpis google:… i zapytanie dostawcy. */
fun googleFonts() {
    val G = com.code.ide.fonts.GoogleFonts
    eq("FONT2: zapytanie", G.query(G.parse("google:DM Mono")!!), "name=DM Mono&weight=400")
    // GFONT1: wpisy google:<Rodzina>[:<grubość>[:italic]]
    val a = G.parse("google:IBM Plex Mono:500:italic")!!
    check("GFONT1: rodzina/waga/italic", a.family == "IBM Plex Mono" && a.weight == 500 && a.italic)
    val b = G.parse("Google:JetBrains Mono")!!
    check("GFONT1: domyślnie 400", b.weight == 400 && !b.italic && b.fileName == "jetbrains-mono.ttf")
    eq("GFONT1: plik z wagą", a.fileName, "ibm-plex-mono-500i.ttf")
    eq("GFONT1: plik zgodny z FONT2", G.parse("google:DM Mono")!!.fileName, "dm-mono.ttf")
    eq("GFONT1: zapytanie waga+italic", G.query(a), "name=IBM Plex Mono&weight=500&italic=1")
    eq("GFONT1: zapytanie zwykłe", G.query(b), "name=JetBrains Mono&weight=400")
    check("GFONT1: zły wpis", G.parse("Fantasque Sans Mono") == null && G.parse("google:") == null &&
        G.parse("google:A&weight=1") == null && G.parse("google:Mono:450") == null && G.parse("google:Mono:1000") == null &&
        G.parse("google:Mono:400:bold") == null && G.parse("google:Mono:400:italic:x") == null && G.parse("google:x") == null)
    // 3.2.0: czcionki spoza spisu Usług Google Play (np. Geom) prosto z fonts.googleapis.com
    val text = "&text=" + G.cssUrl(b).substringAfter("&text=")   // PLUG-MIN: tylko potrzebne znaki
    val chars = java.net.URLDecoder.decode(text.drop(6), "UTF-8")
    check("PLUG-MIN: znaki czcionki", "aZ09 ąĘż…→≥─█€".all { it in chars } && "Яω№".none { it in chars } && chars.length == chars.toSet().size && G.cssUrl(b).length < 6000) { "${chars.length}" }
    eq("GFONT2: CSS", G.cssUrl(G.parse("google:DM Mono")!!), "https://fonts.googleapis.com/css2?family=DM+Mono:wght@400$text")
    eq("GFONT2: CSS waga+italic", G.cssUrl(a), "https://fonts.googleapis.com/css2?family=IBM+Plex+Mono:ital,wght@1,500$text")
    eq("GFONT2: CSS sama rodzina", G.cssUrl(a, exact = false), "https://fonts.googleapis.com/css2?family=IBM+Plex+Mono")
    fun face(u: String, f: String = "truetype") = "@font-face {\n  font-family: 'Geom';\n  src: url($u) format('$f');\n}"
    val ttf = "https://fonts.gstatic.com/s/geom/v1/X7n_4bw6Cf6j2N-_7PYnX8v0Ggg5rF5z.ttf"
    eq("GFONT2: adres pliku", G.cssFont(face(ttf)), ttf)
    eq("GFONT2: obcy serwer", G.cssFont(face("https://example.com/s/geom.ttf")), null)
    eq("GFONT2: podszyty serwer", G.cssFont(face("https://fonts.gstatic.com.example.com/a.ttf")), null)
    eq("GFONT2: http", G.cssFont(face("http://fonts.gstatic.com/a.ttf")), null)
    eq("GFONT2: woff2 pominięte", G.cssFont(face("https://fonts.gstatic.com/a.woff2", "woff2")), null)
    // NERD-FONTS
    val N = com.code.ide.fonts.NerdFonts
    val all = N.families.flatMap { f -> (100..900 step 100).flatMap { w -> listOf(false, true).mapNotNull { f.path(w, it) } } }.sorted()
    eq("NERD: adresy zgodne z listą plików wydania v3.4.0", all.size to java.security.MessageDigest.getInstance("SHA-256").digest(all.joinToString("\n").toByteArray())
        .joinToString("") { "%02x".format(it) }, 325 to "de03b528b80ca0483755b8f15b2f2e436614574f1878a1192d75d6b40a9767c7")
    val nerd = G.parse("NerdFonts: JetBrains Mono :500:italic")!!
    check("NERD: wpis", nerd.nerd && nerd.family == "JetBrains Mono" && nerd.weight == 500 && nerd.italic && !b.nerd)
    eq("NERD: wpis z powrotem", listOf(nerd, a, b).map { it.entry }, listOf("nerdfonts:JetBrains Mono:500:italic", "google:IBM Plex Mono:500:italic", "google:JetBrains Mono"))
    eq("NERD: podpis i źródło", listOf(nerd.label, nerd.source, a.source), listOf("JetBrains Mono Nerd Font 500 italic", "Nerd Fonts", "Google Fonts"))
    fun file(e: String) = G.parse("nerdfonts:$e")!!.fileName
    eq("NERD: plik wspólny dla nazw rodziny", listOf("Source Code Pro", "SauceCodePro", "sourcecodepro nerd font").map(::file).toSet(), setOf("nerd.saucecodepro.ttf"))
    eq("NERD: nieznana rodzina", file("Nie Ma"), "nerd.nie-ma.ttf")
    eq("NERD: nazwy", listOf("Meslo", "MesloLGS", "Cascadia Code", "Noto Sans Mono", "Overpass Mono", "Hack Nerd Font Mono", "M+1Code", "JetBrains Mono NL", "Nie Ma", "Mono", "Nerd Font").map { N.find(it)?.file },
        listOf("MesloLGM", "MesloLGS", "CaskaydiaCove", "NotoSansM", "OverpassM", "Hack", "M+1Code", "JetBrainsMonoNL", null, null, null))
    eq("NERD: adres", N.url(N.find("M+1Code")!!.path(700, false)!!), "https://raw.githubusercontent.com/ryanoasis/nerd-fonts/v3.4.0/patched-fonts/MPlus/M_Plus_1_code/M%2B1CodeNerdFontMono-Bold.ttf")
    eq("NERD: brak odmiany", listOf(N.find("Hack")!!.path(500, false), N.find("Fira Code")!!.path(400, true)), listOf(null, null))
    check("NERD: zły wpis", listOf("nerdfonts:", "nerdfonts:../x", "nerdfonts:a/b", "nerdfonts:Hack:450", "nerdfonts:Hack:400:bold", "nerdfont:Hack").all { G.parse(it) == null } && G.parse("google:M+1Code") == null)
    check("NERD: rozpoznanie wpisu", G.remote("nerdfonts:?") && G.remote("GOOGLE:X") && !G.remote("custom:a.ttf") && !G.remote("nerdfonts"))
}

/** FILE1: pliki nie-tekstowe nie otwierają się w edytorze (rozszerzenie i zawartość nieznanych typów). */
fun fileRefuse() {
    val K = com.code.ide.files.FileKinds
    val dir = java.nio.file.Files.createTempDirectory("file1").toFile()
    fun mk(n: String, bytes: ByteArray) = java.io.File(dir, n).apply { writeBytes(bytes) }
    check("FILE1: pdf odmowa", K.refusesOpen("raport.pdf", null))
    check("FILE1: zip odmowa", K.refusesOpen("a.ZIP", null))
    check("FILE1: kt zgoda", !K.refusesOpen("Main.kt", null))
    check("FILE1: bez rozszerzenia tekst", !K.refusesOpen("Makefile", null))
    check("FILE1: nieznane + NUL = odmowa", K.refusesOpen("dane.xyz", mk("b.xyz", byteArrayOf(0x41, 0, 0x42)).path))
    check("FILE1: nieznane + tekst = zgoda", !K.refusesOpen("notatka.xyz", mk("t.xyz", "zwykły tekst\n".toByteArray()).path))
    check("FILE1: nieznane bez pliku = zgoda", !K.refusesOpen("x.qqq", java.io.File(dir, "brak").path))
    check("FILE1: nieznane null = zgoda", !K.refusesOpen("x.qqq", null))
    dir.deleteRecursively()
}

/** STOR2: pliki wewnętrzne w files/ ukryte w „Pamięci aplikacji”. */
fun appStorageHidden() {
    val h = com.code.ide.files.AppStorageFileSystem::hidden
    for (p in listOf("tabs.dat", "tabs.dat.bak", "tabs.dat.new", "state", "state/spill_1", "fonts", "fonts/a.ttf", "gfonts", "gfonts/dm-mono.ttf", "0a1b.tmp", "x.remote",
            ".hidden", "themes/.x", "a/.git/config")) check("ukryte: $p", h(p))
    for (p in listOf("", "themes", "themes/1.json", "syntax-custom/catalog.json", "notatki.txt", "dir/x.tmp", "fontsy", "state2"))
        check("widoczne: $p", !h(p))
    // FILE-DEL: usuwanie plików i folderów
    val uf = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as sun.misc.Unsafe
    val ctx = uf.allocateInstance(android.content.ContextWrapper::class.java) as android.content.Context
    val root = java.nio.file.Files.createTempDirectory("files").toFile()
    val outside = java.nio.file.Files.createTempDirectory("out").toFile()
    fun mk(d: java.io.File, p: String) = java.io.File(d, p).apply { parentFile.mkdirs(); writeText("x") }
    fun file(f: java.io.File) = com.code.ide.files.LocalFile(f)
    fun dir(f: java.io.File, name: String? = null) = com.code.ide.files.LocalFolder(f, name)
    val a = mk(root, "kod/a.txt"); val b = mk(root, "kod/sub/.git/b"); val near = mk(root, "kod2/c"); val tabs = mk(root, "tabs.dat"); val keep = mk(outside, "keep")
    java.nio.file.Files.createSymbolicLink(java.io.File(root, "kod/link").toPath(), outside.toPath())
    val app = com.code.ide.files.AppStorageFileSystem(root); val local = com.code.ide.files.LocalFileSystem()
    val kod = dir(java.io.File(root, "kod"))
    check("folder obejmuje plik w podfolderze", local.covers(kod, file(b)) && local.covers(file(a), file(a)))
    check("nie obejmuje sąsiada ani innego systemu plików", !local.covers(kod, file(near)) && !local.covers(file(a), file(b)) && !app.covers(kod, file(b)))
    // FILE-OPS: zmiana nazwy, przenoszenie, kopia – bez nadpisywania i bez wychodzenia z pamięci aplikacji
    fun taken(f: () -> Any?) = try { f(); false } catch (e: java.nio.file.FileAlreadyExistsException) { true }
    fun at(p: String) = java.io.File(root, p)
    val F = com.code.ide.files.FileSystem
    eq("wolna nazwa", listOf("a.txt" to false, "v1.2" to true, ".env" to false).map { (n, d) -> F.freeName(n, d) { it == n } }, listOf("a (1).txt", "v1.2 (1)", ".env (1)"))
    eq("kopia w tym samym folderze", app.transfer(ctx, file(a), kod, false)?.getName(), "a (1).txt")
    eq("kopia folderu z zawartością", app.transfer(ctx, kod, dir(at("kod2")), false)?.getPath(), at("kod2/kod").path)
    check("kopia ma pliki, źródło zostaje", at("kod2/kod/sub/.git/b").exists() && b.exists() && java.nio.file.Files.isSymbolicLink(at("kod2/kod/link").toPath()))
    check("zajęta nazwa: nic nie nadpisane", taken { app.transfer(ctx, kod, dir(at("kod2")), true) } && taken { app.rename(ctx, file(a), "a (1).txt") } && a.exists())
    check("folder nie trafia do siebie", app.transfer(ctx, kod, dir(at("kod/sub")), true) == null && app.transfer(ctx, kod, kod, false) == null)
    check("niedozwolone nazwy i pliki wewnętrzne", listOf("../x", "", "..", "a/b", ".x").all { app.rename(ctx, file(a), it) == null }
        && app.rename(ctx, file(tabs), "x") == null && app.transfer(ctx, file(a), dir(outside), true) == null && a.exists() && tabs.exists())
    eq("zmiana nazwy", app.rename(ctx, file(a), "z.txt")?.getPath(), at("kod/z.txt").path)
    check("przeniesienie tam i z powrotem", app.transfer(ctx, file(at("kod/z.txt")), dir(root), true) != null && !at("kod/z.txt").exists()
        && app.transfer(ctx, file(at("z.txt")), kod, true) != null && app.rename(ctx, file(at("kod/z.txt")), "a.txt") != null && a.readText() == "x")
    // TRASH: przeniesienie, przywrócenie obok zajętej nazwy, termin i odmowa dla plików wewnętrznych
    val T = com.code.ide.files.Trash; val bin = T.folder(app)!!
    val moved = T.move(app, kod, 1000)!!
    check("kosz: folder znika z miejsca i z listy", !at("kod").exists() && moved.folder && java.io.File(moved.item, "a.txt").readText() == "x" && app.getFiles(ctx, dir(root)).none { it.getName() == T.FOLDER })
    at("kod").mkdir()
    eq("kosz: przywrócenie obok zajętej nazwy", T.list(bin, 2000).single().restore()?.path, at("kod (1)").path)
    at("kod").delete(); at("kod (1)").renameTo(at("kod"))
    check("kosz: pusty po przywróceniu", T.list(bin, 2000).isEmpty() && bin.list()!!.isEmpty() && java.nio.file.Files.isSymbolicLink(at("kod/link").toPath()))
    val old = mk(root, "o/stary"); val new = mk(root, "o/nowy"); T.move(app, file(old), 1000); T.move(app, file(new), 1000 + 86_400_000L)
    eq("kosz: po terminie znika tylko stary", T.list(bin, 1001 + 30 * 86_400_000L).map { it.name }, listOf("nowy"))
    check("kosz: usunięcie na zawsze", T.list(bin, 2000).single().delete() && bin.list()!!.isEmpty())
    check("kosz: bez plików wewnętrznych i spoza", listOf(file(tabs), file(keep), dir(root), dir(at("kod"), "..")).all { T.move(app, it) == null } && tabs.exists() && keep.exists())
    for ((n, t) in listOf("..", ".", "x", "7").map { it to """{"path":"/a","time":1}""" } + ("8" to """{"path":"/a"}""") + ("9" to """{"path":"/a/..","time":1}""")) mk(bin, "$n.json").writeText(t)
    check("kosz: podrobiony opis nic nie kasuje", T.list(bin, 1e15.toLong()).isEmpty() && a.exists() && tabs.exists()); bin.listFiles()!!.forEach { it.delete() }
    java.io.File(root, "o").delete()
    // FIND-DIR, QUICK-OPEN
    val W = com.code.ide.files.FolderWalk; val S = com.code.ide.files.FolderSearch
    val tree = java.io.File(root, "tree"); for (p in listOf("b/z.kt", "B2.kt", "a/node_modules/n.js", "a/x.kt", ".git/c")) mk(tree, p)
    java.nio.file.Files.createSymbolicLink(java.io.File(tree, "loop").toPath(), tree.toPath())
    val seen = ArrayList<String>()
    check("pliki folderu", W.walk(ctx, app, dir(tree), { false }) { seen.add(it.path); true }); eq("pliki folderu: kolejność i pominięte", seen, listOf("B2.kt", "a/x.kt", "b/z.kt"))
    check("pliki folderu: przerwanie", !W.walk(ctx, app, dir(tree), { false }) { false })
    val names = listOf("src/app/Main.kt", "src/Domain.kt", "main/x.kt", "src/MyAppInput.kt")
    eq("szybkie otwieranie: kolejność", names.mapNotNull { n -> W.rank(n, "main")?.let { it to n } }.sortedBy { it.first }.map { it.second }, names)
    eq("szybkie otwieranie: ścieżka i skrót", listOf("app/main", "src main", "mai", "zz").map { q -> names.count { W.rank(it, q) != null } }, listOf(1, 2, 4, 0))
    fun hits(text: String, q: String, regex: Boolean = false, max: Int = 9) = S.find(text, com.code.ide.editor.SearchReplace.pattern(q, true, regex), max).map { "${it.line}:${it.column}+${it.length} ${it.text.substring(it.at, it.at + it.length)}" }
    eq("szukanie: wiersze różnych końców linii", hits("a\r\n\r  Ab a\nx", "a"), listOf("0:0+1 a", "2:2+1 A", "2:5+1 a"))
    eq("szukanie: wyrażenie, puste trafienia i limit", listOf(hits("ab\nb", "^b|x*", true), hits("aaaa", "a", max = 2)), listOf(listOf("1:0+1 b"), listOf("0:0+1 a", "0:1+1 a")))
    eq("szukanie: długi wiersz", S.find("x".repeat(500) + "cel" + "y".repeat(500), java.util.regex.Pattern.compile("cel"), 9).single().let { it.text.length to it.text.substring(it.at, it.at + 3) }, 201 to "cel")
    check("szukanie: przerwanie", try { var n = 0; S.find("a\n".repeat(9), java.util.regex.Pattern.compile("a"), 9) { ++n > 3 }; false } catch (e: InterruptedException) { true })
    eq("szukanie: tylko tekst", listOf("a.txt" to "ż", "a.png" to "x", "a.txt" to "\u0000").map { (n, t) -> S.text(n) { t.byteInputStream() } }, listOf("ż", null, null))
    // REPLACE-DIR
    fun rep(text: String, q: String, with: String, regex: Boolean = false, max: Int = 9): Pair<String, List<String?>> {
        val p = com.code.ide.editor.SearchReplace.pattern(q, true, regex)
        return S.replace(text, p, with, max) to S.find(text, p, max).map { S.preview(it, p, with) }
    }
    eq("zamiana: końce linii i limit", rep("a\r\n\r Ab a\nx\n", "a", "\$1", max = 2), "\$1\r\n\r \$1b a\nx\n" to listOf("\$1", "\$1"))
    eq("zamiana: grupy i otoczenie jak w podglądzie", rep("xab ab\nab", "(?<=x)(a)(b)|^ab", "\$2\$1!", true), "xba! ab\n!" to listOf("ba!", "!"))
    eq("zamiana: długi wiersz", rep("y".repeat(3000) + "k1", "k(\\d)", "\$1", true), "y".repeat(3000) + "1" to listOf("1"))
    eq("zamiana: błędna grupa", S.find("ab", java.util.regex.Pattern.compile("a"), 9).map { S.preview(it, java.util.regex.Pattern.compile("a"), "\$3") }, listOf(null))
    // GOTO-DEF: miejsca z engine.js w wierszach i kolumnach, tekst z dysku z innymi końcami linii
    fun at(line: Int, column: Int, new: String) = com.code.ide.files.FolderSearch.Edit(line, column, 2, new)
    val code = "let {ab} = x;\r\nab(ab)\r\n"; val spots = listOf(at(1, 3, "c"), at(0, 5, "c: ab"), at(1, 0, "c"))
    eq("zmiana nazwy: tekst i podgląd", S.edits(code, "ab", spots)!!.let { rows -> S.apply(code, rows) to rows.map { it.text.substring(it.at, it.at + it.length) } }, "let {c: ab} = x;\r\nc(c)\r\n" to listOf("ab", "ab", "ab"))
    eq("zmiana nazwy: inna treść pliku", listOf(at(0, 4, "c"), at(1, 5, "c"), at(9, 0, "c")).map { S.edits(code, "ab", spots + it) } + listOf(S.edits(code, "ab", spots + spots[0])), listOf(null, null, null, null))
    eq("użycia: bez sprawdzania nazwy", S.edits(code, null, listOf(at(0, 4, "").let { com.code.ide.files.FolderSearch.Edit(it.line, it.column, 4) }))!!.map { it.text.substring(it.at, it.at + it.length) to it.new }, listOf("{ab}" to null))
    eq("nazwa pod kursorem", listOf("a.name()" to 6, "this.#x" to 7, "a \$b1" to 2, "1a" to 1, "a + b" to 3).map { (t, i) -> com.code.ide.editor.CodeNav.word(t, i)?.let(t::substring) }, listOf("name", "#x", "\$b1", null, null))
    val R = com.code.ide.files.Replacement
    fun b(x: String) = x.toByteArray()
    check("zamiana: BOM zostaje, obce kodowanie bez zmian", R.changed(b("\uFEFFa")) { it + "b" }.contentEquals(b("\uFEFFab")) && R.changed(byteArrayOf(97, -1)) { "x" } == null && R.changed(b("a")) { it } == null)
    val files = listOf("1", "2", "3", "4").map { mk(tree, "r/$it") }; var broken = ""
    fun engine() = com.code.ide.files.Replacement(java.io.File(root, ".replaced"), { f -> java.io.File(f.getPath()).inputStream() }) { f, new ->
        if (f.getName() == broken) { java.io.File(f.getPath()).writeText("urwane"); throw java.io.IOException() }
        java.io.File(f.getPath()).writeBytes(new)
    }
    fun now() = files.map { it.readText() }
    val back = { o: org.json.JSONObject -> com.code.ide.files.FsJson.decode(o) { null } as? com.code.ide.files.FSFile }
    run {   // 5.4: kopia, której nie da się dokończyć, nie rusza celu
        val from = java.io.File(root, "nowy").apply { writeText("nowa") }; val to = java.io.File(root, "cel").apply { writeText("stara") }
        com.code.ide.files.StorageAccess.copy(from, to); eq("kopia przez plik obok", to.readText() to root.list()!!.none { it.endsWith(".part") }, "nowa" to true)
        check("nieudana kopia zostawia cel", try { com.code.ide.files.StorageAccess.copy(java.io.File(root, "brak"), to); false }
            catch (e: java.io.IOException) { to.readText() == "nowa" && root.list()!!.none { it.endsWith(".part") } })
        from.delete(); to.delete()
    }
    fun report(r: com.code.ide.files.Replacement.Report) = listOf(r.done, r.skipped, r.failed)
    broken = "3"
    eq("zamiana: wynik", report(engine().run(files.map { f -> com.code.ide.files.Replacement.Item(f.name, file(f)) { t -> if (f.name == "2") null else t + "!" } })), listOf(listOf("1", "4"), listOf("2"), listOf("3")))
    eq("zamiana: pliki", now(), listOf("x!", "x", "urwane", "x!"))
    broken = ""; files[3].writeText("później")
    eq("cofnięcie: bez pliku zmienionego później", report(engine().undo(back)), listOf(listOf("1", "3"), listOf("4"), emptyList()))
    eq("cofnięcie: pliki", now(), listOf("x", "x", "x", "później"))
    check("cofnięcie: tylko raz", report(engine().undo(back)).all { it.isEmpty() } && !java.io.File(root, ".replaced").exists())
    // audyt 4.7: urwany zapis (brak dostępu albo zamknięta aplikacja) – „Cofnij” przywraca plik mimo nieznanej treści
    val kept = java.io.File(root, ".replaced"); val f3 = files[2]; var gone = false
    val cut = com.code.ide.files.Replacement(kept, { f -> if (gone) throw java.io.IOException() else java.io.File(f.getPath()).inputStream() }) { f, _ -> java.io.File(f.getPath()).writeText("urw"); gone = true; throw java.io.IOException() }
    eq("urwany zapis: wynik", report(cut.run(listOf(com.code.ide.files.Replacement.Item("3", file(f3)) { it + "!" }))), listOf(emptyList<String>(), emptyList(), listOf("3")))
    engine().run(listOf(com.code.ide.files.Replacement.Item("3", file(f3)) { null }))   // nic do zmiany: poprzednia zamiana zostaje
    check("bez zmian: poprzednie kopie zostają", kept.exists() && !java.io.File(root, ".replaced.new").exists())
    eq("urwany zapis: cofnięcie", report(engine().undo(back)) to f3.readText(), listOf(listOf("3"), emptyList(), emptyList()) to "x")
    engine().run(listOf(com.code.ide.files.Replacement.Item("3", file(f3)) { it + "!" })); java.io.File(kept, "writing").writeText("0");
    f3.writeText("pół"); eq("zamknięta w trakcie: cofnięcie", report(engine().undo(back)) to f3.readText(), listOf(listOf("3"), emptyList(), emptyList()) to "x")
    check("„..” nie jest usuwane", !local.delete(ctx, dir(java.io.File(root, "kod"), "..")) && a.exists())
    check("pamięć aplikacji: bez katalogu głównego, wewnętrznych i spoza", !app.delete(ctx, dir(root)) && !app.delete(ctx, file(tabs)) && !app.delete(ctx, file(keep)))
    // audyt 4.4: dostawca może mieć dwa pliki o tej samej nazwie – karta idzie tylko za swoim
    val saf = com.code.ide.files.SafFileSystem("t"); val top = com.code.ide.files.SafFolder("t", "0", "T", null, null)
    fun sf(id: String, parent: com.code.ide.files.SafFolder) = com.code.ide.files.SafFile("t", id, "a", parent, 0, 0).also { it.fileSystem = saf }
    fun sd(id: String) = com.code.ide.files.SafFolder("t", id, "d", top, null)
    check("SAF: ten sam identyfikator, nie sama nazwa", saf.covers(sf("1", top), sf("1", top)) && !saf.covers(sf("1", top), sf("2", top))
        && saf.covers(sd("3"), sf("4", sd("3"))) && !saf.covers(sd("3"), sf("4", sd("5"))))
    check("brak pliku", local.missing(ctx, file(at("nie ma"))) && !local.missing(ctx, file(b)))
    check("usunięty plik", app.delete(ctx, file(a)) && !a.exists() && b.exists())
    check("usunięty folder z zawartością", app.delete(ctx, kod) && !java.io.File(root, "kod").exists())
    check("sąsiad, plik wewnętrzny i cel dowiązania zostają", near.exists() && tabs.exists() && keep.exists())
    root.deleteRecursively(); outside.deleteRecursively()
}

/** STOR3: czyszczenie pamięci podręcznej – kopie z kart i pobierana aktualizacja zostają. */
fun appSpaceClear() {
    val A = com.code.ide.files.AppSpace
    val root = java.nio.file.Files.createTempDirectory("cache").toFile()
    fun mk(p: String, n: Int) = java.io.File(root, p).apply { parentFile.mkdirs(); writeBytes(ByteArray(n)) }
    val open = mk("uri_docs/aa/open.txt", 10); mk("uri_docs/bb/old.txt", 20); mk("share/1/x", 30); mk("update/Code.IDE.apk", 40); mk("t.tmp", 5)
    val outside = java.nio.file.Files.createTempDirectory("out").toFile().also { java.io.File(it, "keep").writeBytes(ByteArray(7)) }
    java.nio.file.Files.createSymbolicLink(java.io.File(root, "link").toPath(), outside.toPath())
    eq("STOR3: rozmiar bez dowiązań", A.size(root), 105L)
    eq("STOR3: zwolnione (bez kart w procesie – uri_docs zostaje, update w trakcie)", A.clear(root, null, true), 35L)
    check("STOR3: uri_docs nietknięte", java.io.File(root, "uri_docs/bb/old.txt").exists() && open.exists())
    check("STOR3: dowiązanie usunięte, cel nietknięty", !java.io.File(root, "link").exists() && java.io.File(outside, "keep").exists())
    eq("STOR3: zwolnione (karta z open.txt, aktualizacja skończona)", A.clear(root, setOf(open.absolutePath), false), 60L)
    eq("STOR3: zostaje tylko kopia z karty", root.walk().filter { it.isFile }.map { it.relativeTo(root).path }.toList(), listOf("uri_docs/aa/open.txt"))
    root.deleteRecursively(); outside.deleteRecursively()
}

/** REL1: opis wydania Markdown → HTML (escapowanie, bezpieczne linki, kotwice). */
fun markdown() {
    val M = com.code.ide.preview.Markdown
    eq("nagłówek z kotwicą", M.toHtml("## Polski"), "<h2 id=\"polski\">Polski</h2>\n")
    eq("slug jak GitHub", M.slug("Code IDE 2.2.0 “Quill”"), "code-ide-220-quill")
    eq("slug: kod bez kursywy", M.slug("_Nowa_ metoda `__init__`"), "nowa-metoda-__init__")
    eq("slug: podkreślenia i linki jak GitHub", listOf("my_func name", "[Zmiany](a.md) _w_ *5.4*").map(M::slug), listOf("my_func-name", "zmiany-w-54"))
    eq("nagłówki o tej samej nazwie", Regex("id=\"([^\"]+)").findAll(M.toHtml("# A\n\n# A\n\n# A")).map { it.groupValues[1] }.toList(), listOf("a", "a-1", "a-2"))
    eq("akapit z łamaniem", M.toHtml("a\nb"), "<p>a b</p>\n")
    eq("lista", M.toHtml("- **A:** x\n- `b`"), "<ul>\n<li><strong>A:</strong> x</li>\n<li><code>b</code></li></ul>\n")
    eq("lista numerowana", M.toHtml("1. a\n2. b"), "<ol>\n<li>a</li>\n<li>b</li></ol>\n")
    eq("link https", com.code.ide.preview.MarkdownInline.inline("[Polski](#polski) · [x](https://a.b/c?d=1&e=2)"),
        "<a href=\"#polski\">Polski</a> · <a href=\"https://a.b/c?d=1&amp;e=2\">x</a>")
    eq("link javascript: → tekst", com.code.ide.preview.MarkdownInline.inline("[x](javascript:alert(1))"), "x)")
    eq("HTML escapowany", com.code.ide.preview.MarkdownInline.inline("<script>alert('x')</script> & \""), "&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt; &amp; &quot;")
    eq("kod bez formatowania", com.code.ide.preview.MarkdownInline.inline("`<b>**x**</b>`"), "<code>&lt;b&gt;**x**&lt;/b&gt;</code>")
    eq("kursywa, nie snake_case", com.code.ide.preview.MarkdownInline.inline("*a* b_c_d 2*3"), "<em>a</em> b_c_d 2*3")
    eq("blok kodu", M.toHtml("```\n<a>\n  b\n```\npo"), "<pre><code>&lt;a&gt;\n  b</code></pre>\n<p>po</p>\n")
    eq("cytat i linia", M.toHtml("> a\n> b\n\n---"), "<blockquote><p>a b</p>\n</blockquote>\n<hr>\n")
    eq("plain", M.plain("# T\n\n- **a** [l](#x)\n```\n"), "T\n• a l")
    // opis najnowszej wersji: starsze foldery znikają z repo
    val notes = java.io.File(System.getProperty("syntax.examples") ?: "", "../../../android").listFiles { f -> java.io.File(f, "RELEASE_NOTES.md").isFile }!!
        .maxWith(compareBy({ it.name.split('.')[0].toInt() }, { it.name.split('.').getOrElse(1) { "0" }.toInt() }, { it.name.split('.').getOrElse(2) { "0" }.toInt() })).resolve("RELEASE_NOTES.md")
    val html = M.toHtml(notes.readText())
    check("RELEASE_NOTES: kotwice english/polski", "id=\"english\"" in html && "id=\"polski\"" in html && "href=\"#polski\"" in html)
    check("RELEASE_NOTES: bez surowych **", "**" !in html && "<script" !in html)
    check("page: CSP bez skryptów", "default-src 'none'" in M.page("x", intArrayOf(0, 0xffffff, 0x888888, 0x00ff00)))
}

fun safNames() {
    // STOR1: jeden wpis na folder w storage.xml
    val T = com.code.ide.files.SafTrees; fun E(l: String?, n: String?) = com.code.ide.files.SafTrees.Entry(l, n)
    val a = "content://x/tree/a"; val b = "content://x/tree/b"; val gone = "content://x/tree/gone"
    eq("STOR1: usunięte bez zgody", T.stale(setOf("saf:$a", "saf:$gone", "inne"), setOf(a, b)), listOf("saf:$gone"))
    eq("STOR1: JSON w obie strony", T.decode(T.encode(E("a\"b", "ż"))), E("a\"b", "ż"))
    eq("STOR1: pusty wpis", T.encode(E(null, null)), null)
    eq("STOR1: uszkodzony JSON", T.decode("{"), E(null, null))
    val clean = com.code.ide.files.SafTrees::cleanName
    eq("null", clean(null), null)
    eq("puste", clean("   "), null)
    eq("przycięcie", clean("  Termux  "), "Termux")
    eq("jedna linia", clean("a\n\tb"), "a b")
    eq("znaki sterujące", clean("a\u0000b"), "a b")
    val max = com.code.ide.files.SafTrees.MAX_NAME
    eq("limit długości", clean("x".repeat(max + 10))?.length, max)
    eq("bez połowy pary zastępczej", clean("x".repeat(max - 1) + "😀"), "x".repeat(max - 1))
}

fun shortcutEditor() {
    val e = ShortcutEditor
    val none = ShortcutEditor.Combo(false, false, false, -1)
    eq("Alt włącza Ctrl", e.change(none, 'a'), ShortcutEditor.Combo(true, false, true, -1))
    eq("Ctrl wył. zdejmuje Alt", e.change(ShortcutEditor.Combo(true, false, true, 132), 'c'), ShortcutEditor.Combo(false, false, false, 132))
    eq("litera nie zostaje bez Ctrl", e.change(ShortcutEditor.Combo(true, false, false, 29), 'c'), ShortcutEditor.Combo(true, false, false, 29))
    eq("Shift przełącza", e.change(none, 's').shift, true)
    eq("litera dostaje Ctrl", e.change(none, 'k', android.view.KeyEvent.KEYCODE_K), ShortcutEditor.Combo(true, false, false, 39))
    eq("F5 bez Ctrl", e.change(none, 'k', android.view.KeyEvent.KEYCODE_F5).ctrl, false)
    eq("lista: 26+10 liter/cyfr, F1–F12", e.KEYS.count { it.second.length == 1 && it.second[0].isLetterOrDigit() } to e.KEYS.count { it.second.startsWith("F") && it.second.length > 1 }, 36 to 12)
    eq("lista bez powtórzeń kodów", e.KEYS.map { it.first }.toSet().size, e.KEYS.size)
    // dodatkowe klawisze: te same co w res/xml/keyboard*.xml do 3.5.0
    fun texts(keys: List<KeyRow.Key>) = keys.joinToString(" ") { it.text ?: it.action!! }
    eq("klawisze: symbole", texts(ExtraKeys.SYMBOLS), "\t {X} (X) [X] 'X' # ; <X> = |")
    eq("klawisze: akcje z rejestru", ExtraKeys.ACTIONS.filter { it.action !in com.code.ide.editor.EditorActions.ids }.map { it.label }, emptyList<String>())
    eq("klawisze: wiersz stały mieści się w całości", 10 * (KeyRow.keyWidth(1069, 10, 12, false) + 12) <= 1069, true)
    eq("klawisze: wiersz przewijany po 1/10", KeyRow.keyWidth(1080, 18, 12, true), 108)
}

fun b64() {
    for ((plain, enc) in listOf("" to "", "f" to "Zg==", "fo" to "Zm8=", "foo" to "Zm9v", "foobar" to "Zm9vYmFy"))
        eq("encode '$plain'", B64.encodeBytes(plain.toByteArray()), enc)
    val big = ByteArray(300) { (it * 7).toByte() }
    check("bez łamania linii (iharder NO_OPTIONS)", '\n' !in B64.encodeBytes(big))
    check("round trip 300 B", B64.decode(B64.encodeBytes(big)).contentEquals(big))
    check("białe znaki pomijane", B64.decode("Zm9v\nYmFy\r\n").decodeToString() == "foobar")
    val gz = java.io.ByteArrayOutputStream().also { o -> java.util.zip.GZIPOutputStream(o).use { it.write("gzip!".toByteArray()) } }.toByteArray()
    eq("GZIP rozpakowany", B64.decode(B64.encodeBytes(gz)).decodeToString(), "gzip!")
    val fake = byteArrayOf(0x1f, 0x8b.toByte(), 1, 2, 3)
    check("zły GZIP → surowe bajty", B64.decode(B64.encodeBytes(fake)).contentEquals(fake))
    val ser = java.io.ByteArrayOutputStream().also { o -> java.io.ObjectOutputStream(o).use { it.writeObject(arrayListOf("a", "b")) } }.toByteArray()
    check("ObjectOutputStream round trip", java.io.ObjectInputStream(B64.decode(B64.encodeBytes(ser)).inputStream()).readObject() == listOf("a", "b"))
    check("niepoprawne dane → IOException", try { B64.decode("Zm9v="); false } catch (e: java.io.IOException) { true })
}

/** M2: document/fs/util (pure logic). */
fun m2Ports() {
    val add = com.code.ide.text.Change(3, "", "a")
    check("Change: ADD", add.getType().name == "ADD")
    eq("Change: REMOVE", com.code.ide.text.Change(1, "x", "").getType().name, "REMOVE")
    eq("Change: REPLACE", com.code.ide.text.Change(1, "x", "y").getType().name, "REPLACE")
    eq("Change: NONE", com.code.ide.text.Change(1, "", "").getType().name, "NONE")
    val next = com.code.ide.text.Change(4, "", "b")
    check("Change: kolejny znak zgodny", add.compatible(next))
    check("Change: spacja przerywa", !add.compatible(com.code.ide.text.Change(4, "", " ")))
    check("Change: przerwa w pozycji", !add.compatible(com.code.ide.text.Change(9, "", "b")))
    add.add(next); eq("Change: scalone ADD", add.getNewText(), "ab")
    val del = com.code.ide.text.Change(5, "c", "")
    val before = com.code.ide.text.Change(4, "b", "")
    check("Change: backspace zgodny", del.compatible(before))
    del.add(before); eq("Change: scalone REMOVE", "${del.getStart()}:${del.getOldText()}", "4:bc")

    val utf8 = com.code.ide.text.Encoding.utf8()
    eq("Encoding: domyślnie UTF-8 bez BOM", listOf(utf8.getJavaName(), utf8.getHumanName(), utf8.getBom().name).joinToString(), "UTF8, UTF-8, NONE")
    eq("Encoding: nazwa z BOM", com.code.ide.text.Encoding("UTF8", "UTF-8", com.code.ide.text.Encoding.BOM.UTF_8).getHumanName(), "UTF-8 (BOM)")

    val undo = java.util.Vector(listOf(com.code.ide.text.Change(0, "", "aaaa"), com.code.ide.text.Change(4, "", "bb")))
    val redo = java.util.Vector(listOf(com.code.ide.text.Change(0, "cc", "")))
    val big = java.util.Vector(listOf(1, 50, 2, 60, 3).map { com.code.ide.text.Change(0, "", "x".repeat(it)) })
    com.code.ide.text.UndoBudget.trim(big, java.util.Vector(), com.code.ide.text.UndoBudget.limit(big, 5))
    eq("UndoBudget: dwie największe zmiany poza budżetem", big.map { it.getNewText().length }, listOf(50, 2, 60, 3))
    com.code.ide.text.UndoBudget.trim(undo, redo, 5)
    eq("UndoBudget: najstarsze najpierw", "${undo.size}/${redo.size}", "1/1")
    com.code.ide.text.UndoBudget.trim(undo, redo, -1)
    eq("UndoBudget: budżet < 0", undo.size + redo.size, 0)

    val F = com.code.ide.ui.AppText
    eq("bajty: -1", F.humanReadableByteCount(-1, true), "")
    eq("bajty: 999 B", F.humanReadableByteCount(999, true), "999 B")
    eq("bajty: SI", F.humanReadableByteCount(1500, true).replace(',', '.'), "1.5 kB")
    eq("bajty: binarne", F.humanReadableByteCount(1024, false).replace(',', '.'), "1.0 KiB")
    eq("bajty: MB", F.humanReadableByteCount(5_000_000, true).replace(',', '.'), "5.0 MB")

    val dir = kotlin.io.path.createTempDirectory("m2").toFile()
    java.io.File(dir, "b.txt").writeText("12345"); java.io.File(dir, "A.txt").writeText("")
    java.io.File(dir, "zz").mkdir(); java.io.File(dir, "Bdir").mkdir()
    val fs = com.code.ide.files.LocalFileSystem()
    val list = dir.listFiles()!!.map {
        if (it.isDirectory) com.code.ide.files.LocalFolder(it) else com.code.ide.files.LocalFile(it)
    }.toMutableList<com.code.ide.files.FSElement>()
    fs.sortFiles(list)
    eq("sortFiles: foldery, potem pliki, bez wielkości liter", list.map { it.getName() }, listOf("Bdir", "zz", "A.txt", "b.txt"))
    eq("LocalFile: rozmiar", list[3].getSize(), "5 B")
    eq("LocalFolder: nazwa '..'", com.code.ide.files.LocalFolder(dir, "..").getName(), "..")
    val f = fs.createFile(com.code.ide.files.LocalFolder(dir), " n.txt ")!!
    eq("createFile: nazwa przycięta", f.getName(), "n.txt")
    check("getLocalPath: MD5 hex + .tmp", Regex("[0-9a-f]{32}\\.tmp").matches(fs.getLocalPath(f)))
    check("getLocalPath: zależy od ścieżki", fs.getLocalPath(f) != fs.getLocalPath(list[2] as com.code.ide.files.FSFile))
    eq("FSException: powód", com.code.ide.files.FSException("m", com.code.ide.files.FSException.REASON.AUTH).reason.name, "AUTH")
    dir.deleteRecursively()

    // praca w tle: wynik wraca na główny wątek
    val fe = com.code.ide.files.FilesEngine; val main = ArrayList<Runnable>(); val log = ArrayList<String>()
    fe.background = java.util.concurrent.Executor { it.run() }; fe.main = java.util.concurrent.Executor { main.add(it) }
    fe.run("t", { log.add("praca"); 7 }) { log.add("wynik " + it.getOrNull()) }
    eq("FilesEngine.run: wynik dopiero na głównym wątku", log.joinToString(), "praca")
    main.forEach { it.run() }
    eq("FilesEngine.run: wynik", log.joinToString(), "praca, wynik 7")
    val text = java.io.File.createTempFile("stan", ".json")
    text.replaceText("nowy")
    eq("replaceText: treść bez pliku pomocniczego", text.readText() + java.io.File(text.path + ".tmp").exists(), "nowyfalse"); text.delete()
}

fun documentIo() {
    run {
        val D = com.code.ide.document.DocumentIo
        fun u(b: ByteArray) = try {   // CR2: ścisły UTF-8 w jednym czytaniu
            com.code.ide.document.LargeFileGuard.reader(java.io.ByteArrayInputStream(b), "UTF-8", true).readText(); true
        } catch (e: java.nio.charset.CharacterCodingException) { false }
        check("UTF-8: poprawny", u("zażółć gęślą jaźń 😀".toByteArray()))
        check("UTF-8: pusty", u(ByteArray(0)))
        check("UTF-8: Windows-1250 to nie UTF-8", !u("zażółć".toByteArray(charset("windows-1250"))))
        check("UTF-8: ucięty znak na końcu", !u(byteArrayOf(0x61, 0xC5.toByte())))
        val big = ("ą".repeat(40000) + "x").toByteArray()   // znak 2-bajtowy na granicy bufora 64 KiB
        check("UTF-8: granica bufora", u(big))
        eq("strona kodowa pl", D.legacyEncoding("pl").toList(), listOf("Cp1250", "Windows-1250"))
        eq("strona kodowa en", D.legacyEncoding("en")[0], "Cp1252")
        check("UTF8 nie jest blokowane", !D.isLegacy("UTF8") && !D.isLegacy("UnicodeLittleUnmarked") && !D.isLegacy(null))
        check("Cp1250 blokowane", D.isLegacy("Cp1250"))
    }
    val B = com.code.ide.text.Encoding.BOM.values()
    for (b in B) {
        val bytes = com.code.ide.document.DocumentIo.bomBytes(b) + "ab".toByteArray()
        eq("BOM $b – odczyt zapisanego", com.code.ide.document.DocumentIo.detectBom(bytes.copyOf(4), minOf(4, bytes.size)), b)
    }
    eq("UTF-32 BE = 00 00 FE FF", com.code.ide.document.DocumentIo.bomBytes(com.code.ide.text.Encoding.BOM.UTF_32_BE).toList(), listOf<Byte>(0, 0, -2, -1))
    eq("plik 1 bajt bez BOM", com.code.ide.document.DocumentIo.detectBom(byteArrayOf(-2, 0, 0, 0), 1), com.code.ide.text.Encoding.BOM.NONE)
    for (b in B) {
        val names = com.code.ide.document.DocumentIo.encodingFor(b) ?: continue
        val cs = com.code.ide.document.DocumentIo.charsetName(names[0])
        check("kodowanie ${names[0]} obsługiwane ($cs)", java.nio.charset.Charset.isSupported(cs))
        val bom = com.code.ide.document.DocumentIo.bomBytes(b)
        val data = bom + "zażółć\n".toByteArray(charset(cs))
        val back = String(data, bom.size, data.size - bom.size, charset(cs))
        eq("tekst $b w obie strony", back, "zażółć\n")
    }
    check("kodowanie domyślne obsługiwane", java.nio.charset.Charset.isSupported(com.code.ide.document.DocumentIo.charsetName(com.code.ide.text.Encoding.utf8().getJavaName())))
    for (l in listOf("pl", "ru", "el", "en"))
        check("strona kodowa $l obsługiwana", java.nio.charset.Charset.isSupported(com.code.ide.document.DocumentIo.charsetName(com.code.ide.document.DocumentIo.legacyEncoding(l)[0])))
    val dir = java.nio.file.Files.createTempDirectory("docio").toFile()
    val f = java.io.File(dir, "a.txt"); f.writeText("stare")
    com.code.ide.document.DocumentIo.writeAtomically(f) { it.write("nowe".toByteArray()) }
    eq("zapis atomowy", f.readText(), "nowe")
    check("bez pliku tymczasowego", dir.list()!!.toList() == listOf("a.txt"))
    val failed = try { com.code.ide.document.DocumentIo.writeAtomically(f) { it.write("czę".toByteArray()); throw java.io.IOException("dysk pełny") }; false } catch (e: java.io.IOException) { true }
    check("błąd zapisu zgłoszony", failed)
    eq("błąd zapisu zostawia stary plik", f.readText(), "nowe")
    check("błąd zapisu – bez pliku tymczasowego", dir.list()!!.toList() == listOf("a.txt"))
    val link = java.io.File(dir, "l.txt"); java.nio.file.Files.createSymbolicLink(link.toPath(), f.toPath())
    com.code.ide.document.DocumentIo.writeAtomically(link) { it.write("przez link".toByteArray()) }
    check("dowiązanie zostaje dowiązaniem", java.nio.file.Files.isSymbolicLink(link.toPath()))
    eq("zapis przez dowiązanie trafia do pliku", f.readText(), "przez link")
    val sh = java.io.File(dir, "run.sh"); sh.writeText("x"); sh.setExecutable(true)
    com.code.ide.document.DocumentIo.writeAtomically(sh) { it.write("y".toByteArray()) }
    check("zapis atomowy zachowuje bit wykonywalności", sh.canExecute() && sh.readText() == "y")
    dir.deleteRecursively()
}

fun fsJson() {
    val J = com.code.ide.files.FsJson
    val local = com.code.ide.files.LocalFileSystem()
    val saf = com.code.ide.files.SafFileSystem("content://t/tree/primary%3AKod")
    val res: (String) -> com.code.ide.files.FileSystem? = { uid -> when (uid) { "LOCAL" -> local; saf.getUID() -> saf; else -> null } }
    fun view(e: com.code.ide.files.FSElement?): String = if (e == null) "null" else listOf(e.javaClass.simpleName, e.getName(), e.getPath(),
        e.lastModified, e.fileSystem?.getUID(), (e as? com.code.ide.files.FSFile)?.localPath,
        (e as? com.code.ide.files.FSFile)?.isDownloaded, e.getSize()).joinToString("|")
    val lf = com.code.ide.files.LocalFile(java.io.File("/storage/emulated/0/a b/ż.txt")).apply {
        fileSystem = local; localPath = "/data/x/1.tmp"; isDownloaded = true; lastModified = 1765000000000L }
    val root = com.code.ide.files.SafFolder(saf.tree!!, "primary:Kod", "Kod", null, null)
    val sub = com.code.ide.files.SafFolder(saf.tree!!, "primary:Kod/src", "src", root, null)
    val sf = com.code.ide.files.SafFile(saf.tree!!, "primary:Kod/src/a.kt", "a.kt", sub, 1765000001000L, 2048L).apply { fileSystem = saf; localPath = "/data/x/2.tmp" }
    val items = listOf(lf, com.code.ide.files.LocalFolder(java.io.File("/storage/emulated/0"), ".."),
        com.code.ide.files.LocalFolder(java.io.File("/storage/emulated/0/Download")), sub.asParentLink(), sf,
        com.code.ide.files.SafFile(saf.tree!!, null, "nowy.txt", root, 0L, -1L))
    for (e in items) eq("JSON ${e.javaClass.simpleName} ${e.getName()}", view(J.decode(J.encode(e), res)), view(e))
    val back = J.decodeList(J.encodeList(items), res)
    eq("lista JSON", back.map(::view), items.map(::view))
    eq("ścieżka SAF z rodzicami", (back[4] as com.code.ide.files.SafFile).parent?.parent?.getName(), "Kod")
    eq("nieznany typ pominięty", J.encode(com.code.ide.files.RecentFolder(1L)), null)
    eq("uszkodzony wpis pominięty", J.decodeList("""{"format":1,"items":[{"t":"local-file"},{"t":"?"},{"t":"local-file","path":"/a"}]}""", res).map { it.getPath() }, listOf("/a"))
    eq("brak JSON", J.decodeList("nie json", res).size, 0)
}

/** Wartości, które sign.py pomija, bo XModeHandler przyjmuje je bez atrybutu; właściwości, które aplikacja czyta. */
private val MODE_DEFAULTS = setOf("IGNORE_CASE=TRUE", "MATCH_TYPE=RULE", "DEFAULT=NULL", "TYPE=NULL", "NO_WORD_SEP=_") +
    listOf("HIGHLIGHT_DIGITS", "REGEXP", "AT_LINE_START", "AT_WHITESPACE_END", "AT_WORD_START", "NO_LINE_BREAK", "NO_WORD_BREAK").map { "$it=FALSE" }
private val MODE_PROPS = setOf("filenameGlob", "firstlineGlob", "lineComment", "commentStart", "commentEnd")

/** Tryby skompilowane (apply.py, expat): te same zdarzenia SAX co XML bez zbędnych atrybutów, ten sam tekst co dekompilacja Pythonem. */
fun compiledModes() {
    val bin = java.io.File(System.getProperty("modes.bin") ?: return)
    val py = java.io.File(System.getProperty("modes.py")); val xml = java.io.File(System.getProperty("modes.xml"))
    // lean: to, co sign.py zmienia celowo, w jednej postaci (atrybuty A–Z bez domyślnych, słowa kluczowe A–Z)
    class Rec(val lean: Boolean = false) : org.xml.sax.helpers.DefaultHandler() {
        val ev = ArrayList<String>(); private val text = StringBuilder(); private var skip = false
        private fun flush() { if (text.isNotEmpty()) { ev.add("T" + text); text.setLength(0) } }
        override fun startElement(u: String?, l: String?, q: String, a: org.xml.sax.Attributes) {
            flush(); skip = lean && q == "PROPERTY" && a.getValue("NAME") !in MODE_PROPS
            if (!skip) ev.add("S" + q + (0 until a.length).map { "${a.getQName(it)}=${a.getValue(it)}" }
                .let { v -> if (lean) v.filter { it !in MODE_DEFAULTS }.sorted() else v }.joinToString("") { " $it" })
        }
        override fun endElement(u: String?, l: String?, q: String) {
            flush()
            if (skip) { skip = false; return }
            if (lean && q == "PROPS" && ev.last() == "SPROPS") { ev.removeAt(ev.size - 1); return }
            if (lean && q == "KEYWORDS") {
                val words = ev.subList(ev.indexOfLast { it.startsWith("SKEYWORDS") } + 1, ev.size)
                val sorted = words.chunked(3).sortedBy { it.joinToString("\u0001") }.flatten(); words.clear(); ev.addAll(sorted)
            }
            ev.add("E$q")
        }
        override fun characters(c: CharArray, s: Int, n: Int) { text.append(c, s, n) }
        override fun resolveEntity(p: String?, s: String?) = org.xml.sax.InputSource(java.io.StringReader(""))
    }
    fun sax(t: String, lean: Boolean = false) = Rec(lean).also { javax.xml.parsers.SAXParserFactory.newInstance().newSAXParser().parse(org.xml.sax.InputSource(java.io.StringReader(t)), it) }.ev
    var n = 0; var bad = 0
    for (f in bin.listFiles()!!.sortedBy { it.name }) {
        val replayed = Rec().also { com.code.ide.syntax.CompiledXml.replay(f.inputStream(), it) }.ev
        val text = com.code.ide.syntax.CompiledXml.assetText(f.inputStream())
        val orig = java.io.File(xml, f.name).readText()
        val ok = text == java.io.File(py, f.name).readText() &&     // Kotlin = Python
            sax(text) == replayed &&                                  // tekst ↔ zdarzenia
            sax(orig, true) == sax(text, true) &&                     // = źródło bez zbędnych atrybutów
            (f.name in setOf("catalog", "dot.xml") || LineComments.parseMode(orig) == LineComments.parseMode(text))
        if (!ok) { bad++; if (bad < 4) println("  tryb ${f.name} różni się") }
        n++
    }
    eq("tryby skompilowane zgodne ($n)", bad, 0)
    // dot.xml ma atrybuty w apostrofach: regex komentarzy ich nie widział, tekst z dekompilacji ma cudzysłowy
    eq("dot: komentarze /* */ rozpoznane", LineComments.parseMode(com.code.ide.syntax.CompiledXml.assetText(java.io.File(bin, "dot.xml").inputStream())).first.start, "/*")
    check("wszystkie tryby", n > 200)
    val cat = com.code.ide.syntax.CompiledXml.assetText(java.io.File(bin, "catalog").inputStream())
    fun list(t: String) = Regex("<MODE [^>]*>").findAll(t).map { m -> listOf("NAME", "FILE").map { Regex(" $it=\"([^\"]+)\"").find(m.value)?.groupValues?.get(1) } }.toList()
    eq("katalog: NAME/FILE jak w XML", list(cat), list(java.io.File(xml, "catalog").readText().replace(Regex("\\s+"), " ")))
    check("plik XML nie jest rozpoznany jako skompilowany", !com.code.ide.syntax.CompiledXml.isCompiled(java.io.BufferedInputStream(java.io.File(xml, "catalog").inputStream())))
}

fun fileShare() {
    val roots = listOf("shared" to java.io.File("/storage/emulated/0"), "cache" to java.io.File("/data/user/0/com.code.ide/cache"),
        "documents" to java.io.File("/data/user/0/com.code.ide/files"))
    eq("plik w pamięci wspólnej", FileShare.locate(roots, java.io.File("/storage/emulated/0/a b/z.txt")), "shared" to "a b/z.txt")
    eq("cache", FileShare.locate(roots, java.io.File("/data/user/0/com.code.ide/cache/share/x.html")), "cache" to "share/x.html")
    eq("poza katalogami", FileShare.locate(roots, java.io.File("/data/user/0/com.code.ide/databases/x")), null)
    eq("podobny prefiks to nie ten katalog", FileShare.locate(roots, java.io.File("/storage/emulated/01/x")), null)
    eq("URI → plik", FileShare.resolve(roots, listOf("shared", "a b", "z.txt"))?.path, "/storage/emulated/0/a b/z.txt")
    eq("wyjście z katalogu odrzucone", FileShare.resolve(roots, listOf("cache", "..", "files", "x")), null)
    eq("nieznany katalog", FileShare.resolve(roots, listOf("root", "etc")), null)
}

fun editorKeys() {
    val acts = com.code.ide.editor.EditorKeys.ACTIONS
    eq("EditorKeys: klucze unikalne", acts.map { it.key }.toSet().size, acts.size)
    eq("EditorKeys: 45 skrótów (bez *_enc i listy dokumentów; + Symbole, podpowiedzi, Formatuj, Problemy, Uruchom, Szukaj w folderze, Szybkie otwieranie, opis, użycia, definicja, zmiana nazwy, zwijanie)", acts.size, 45)
    check("EditorKeys: skróty schowka zarejestrowane",
        listOf("shortcut_cut", "shortcut_copy", "shortcut_paste", "shortcut_select_all").all { k -> acts.any { it.key == k } })
    check("EditorKeys: F4/F5 zarejestrowane",
        listOf("shortcut_select_next_occurrence", "shortcut_match_bracket").all { k -> acts.any { it.key == k } })
    check("EditorKeys: bez skrótów kodowania", acts.none { it.key.endsWith("_enc") })
    check("EditorKeys: każda akcja w kategorii", acts.all { it.group in com.code.ide.editor.EditorKeys.GROUPS })
    val d = acts.associate { it.key to it.default }
    eq("EditorKeys: domyślne jak 1.0.0", listOf(d["shortcut_save_file"], d["shortcut_prev_tab"], d["shortcut_exit"]),
        listOf("1,0,0,47", "1,1,0,61", "1,1,0,45"))
    eq("EditorKeys: Tab jako tekst bez modyfikatorów to wcięcie", com.code.ide.editor.EditorKeys.tabMeta(false, false), 0)
    val m = com.code.ide.editor.EditorKeys.tabMeta(true, true)
    eq("EditorKeys: Tab jako tekst z Ctrl i Shift", m and 0x1001, 0x1001)
    val bar = com.code.ide.editor.EditorToolbar::onBar
    eq("Karty: do limitu i bez limitu wszystkie", bar(4, 3, -1, 4) + bar(6, 5, -1, 0), listOf(0, 1, 2, 3, 0, 1, 2, 3, 4, 5))
    eq("Karty: wybrana z listy zajmuje ostatnie miejsce", bar(8, 6, 4, 4) + bar(8, 6, 4, 1), listOf(0, 1, 2, 6, 6))
    eq("Karty: po przejściu na wcześniejszą zostaje ostatnio wybrana", bar(8, 1, 6, 4), listOf(0, 1, 2, 6))
    eq("Karty: ostatnio wybrana zamknięta albo wcześniej", bar(6, 0, -1, 4) + bar(6, 0, 2, 4), listOf(0, 1, 2, 3, 0, 1, 2, 3))
    val place = com.code.ide.editor.TabDrag.Companion::place
    val centers = listOf(50f, 150f, 250f, 350f)
    eq("Karty: przeciągana mija sąsiada za jego środkiem", listOf(place(1, 100f, 100, centers), place(1, 49f, 100, centers), place(1, 151f, 100, centers), place(1, 300f, 100, centers), place(3, 0f, 100, centers)), listOf(1, 0, 2, 3, 0))
    eq("Karty: przeciągnięcie nie rusza kart z listy", com.code.ide.editor.TabDrag.move("abcdefgh".toList(), listOf(0, 1, 2, 6), 3, 0).joinToString(""), "gabdefch")
    check("EditorKeys: bez listy dokumentów (M5d)", "shortcut_document_list" !in d)
    eq("Ustawienia: grupy z rejestru", com.code.ide.settings.Preferences.SHORTCUT_GROUPS.sumOf { it.second.size }, 45)
}

fun previewUnmark() {
    val u = com.code.ide.snippets.BlockSyntax.unmark("<a href=\"qzvxnamexzvq.css\">x</a>", listOf(intArrayOf(23, 24)))
    eq("Podgląd: tekst bez znaczników", u.text, "<a href=\"name.css\">x</a>")
    eq("Podgląd: zakres zmiennej", u.vars.map { it.toList() }, listOf(listOf(9, 13)))
    eq("Podgląd: pole przesunięte", u.fields.map { it.toList() }, listOf(listOf(15, 16)))
    eq("Podgląd: pusta wartość i brak znaczników", com.code.ide.snippets.BlockSyntax.unmark("qzvxxzvq-z", emptyList()).text, "-z")
}

fun tabsFile() {
    val T = com.code.ide.document.TabsFile
    val dir = java.nio.file.Files.createTempDirectory("tabs").toFile(); val f = java.io.File(dir, "tabs.dat")
    val fs = com.code.ide.files.LocalFileSystem()
    val file = com.code.ide.files.LocalFile(java.io.File("/sdcard/zażółć.txt")).apply { fileSystem = fs; localPath = "/x/a.tmp"; isDownloaded = true }
    val utf8 = com.code.ide.text.Encoding.utf8()
    val d = com.code.ide.document.Document(file, com.code.ide.text.Encoding("UnicodeLittleUnmarked", "UTF-16LE", com.code.ide.text.Encoding.BOM.UTF_16_LE))
    d.setText("a\u0000😀" + "ż".repeat(50_000) + "\uD83D")   // połówka pary surogatów i tekst dłuższy niż jeden kawałek
    d.replace(0, 1, "bcd"); d.textChanged(0, "", "x"); d.saved(d.savePoint()); d.undo(); d.setSelection(2, 5); d.setScrollPosition(7, 90); d.folds = intArrayOf(3, 8)
    val empty = com.code.ide.document.Document(null, utf8)
    T.write(f, listOf(d, empty), 1)
    fun all(x: com.code.ide.document.Document) = listOf(x.getText(), x.getPath(), x.getFile()?.localPath, x.getFile()?.isDownloaded, x.getFile()?.fileSystem?.getUID(), x.getHumanEncoding(), x.changed(),
        x.getSelectionStart(), x.getSelectionEnd(), x.getScrollPositionX(), x.getScrollPositionY(), x.folds.toList(), x.canUndo(), x.canRedo())
    val back = T.read(f) { fs.takeIf { _ -> it == "LOCAL" } }!!
    eq("tabs.dat: karty i bieżąca karta", back.list.map(::all) to back.current, listOf(d, empty).map(::all) to 1)
    val x = back.list[0]
    x.redo(); d.redo(); eq("tabs.dat: ponowienie do zapisanego stanu", x.getText() to x.changed(), d.getText() to false)
    repeat(2) { x.undo(); d.undo() }; eq("tabs.dat: cofanie", all(x), all(d))
    val good = f.readBytes()
    for ((what, bytes) in mapOf("ucięty" to good.copyOf(good.size - 3), "inna wersja" to good.clone().also { it[4]++ }, "serializacja Javy z 5" to byteArrayOf(-84, -19, 0, 5, 115), "pusty" to ByteArray(0))) {
        f.writeBytes(bytes); check("tabs.dat: $what – pominięty", try { T.read(f) { fs } == null } catch (e: java.io.IOException) { true })
    }
    f.writeBytes(good)
    val broken = com.code.ide.document.Document(null, utf8).also { it.javaClass.getDeclaredField("encodingJavaName").apply { isAccessible = true }.set(it, null) }
    check("tabs.dat: nieudany zapis zostawia poprzedni plik", try { T.write(f, listOf(broken), 0); false } catch (e: Exception) { f.readBytes().contentEquals(good) && dir.list()!!.size == 1 })
    dir.deleteRecursively()
}

fun blockContrast() {
    // SW1: kolor włączonego przełącznika blisko wzorca ze zrzutu ustawień; szary akcent zostaje szary
    val sw = com.code.ide.ui.AppUi.vivid(0xFFC8BDE8.toInt())
    println("  SW1: #c8bde8 -> #%06x; %s".format(sw and 0xFFFFFF, listOf(0xA8C7FA, 0xB5CCBB, 0xFFB4AB, 0xE0C55B).joinToString { "%06x".format(com.code.ide.ui.AppUi.vivid(it) and 0xFFFFFF) }))
    eq("SW1: kolor jak w ustawieniach (±4 na kanał)", listOf(16, 8, 0).all { Math.abs((sw shr it and 0xFF) - (0x7A6AC2 shr it and 0xFF)) <= 4 }, true)
    com.code.ide.ui.AppUi.vivid(0xFFC6C6C6.toInt()).let { eq("SW1: szary akcent", listOf(it shr 16 and 0xFF, it shr 8 and 0xFF).all { v -> Math.abs(v - (it and 0xFF)) <= 1 }, true) }
    val H = com.code.ide.snippets.BlockHighlighter
    val bg = 0xFF1B1B25.toInt(); val accent = 0x40B0B8FF
    eq("Kontrast: czerń/biel", Math.round(H.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt())).toInt(), 21)
    eq("Czytelność: ciemny komentarz na polu dostaje jasną barwę", H.readable(0xFF4A4F6B.toInt(), bg, accent), 0xFFFFFFFF.toInt())
    eq("Czytelność: jasny tekst zostaje", H.readable(0xFFE0E0E0.toInt(), bg, accent), 0xFFE0E0E0.toInt())
}

fun colorAt() {
    val E = com.code.ide.editor.EditCommands
    eq("Kolor: hex pod kursorem", E.colorAt("a{color:#ff8800;}", 12, 12).toList(), listOf(8, 15))
    eq("Kolor: kursor tuż za hexem", E.colorAt("x #abc;", 6, 6).toList(), listOf(2, 6))
    eq("Kolor: rgba()", E.colorAt("c: rgba(1, 2, 3, .5) ", 6, 6).toList(), listOf(3, 20))
    eq("Kolor: hsl()", E.colorAt("hsl(30, 100%, 50%)", 0, 0).toList(), listOf(0, 18))
    eq("Kolor: zaznaczenie ma pierwszeństwo", E.colorAt("abc #fff", 0, 2).toList(), listOf(0, 2))
    eq("Kolor: brak – pusty zakres w kursorze", E.colorAt("width: 10px", 4, 4).toList(), listOf(4, 4))
    eq("Kolor: #1234567 (7 cyfr) to nie kolor", E.colorAt("#1234567", 2, 2).toList(), listOf(2, 2))
    eq("Kolor: id #abc-def to nie kolor", E.colorAt("#abc-def", 1, 1).toList(), listOf(1, 1))
}

fun searchReplace() {
    val SR = com.code.ide.editor.SearchReplace
    eq("Szukaj: dosłownie (kropka nie jest regex)", SR.next("a.b axb", ".", 0, false, false)?.toList(), listOf(1, 2))
    eq("Szukaj: regex", SR.next("a.b axb", "a.b", 1, false, true)?.toList(), listOf(4, 7))
    eq("Szukaj: wielkość liter", SR.next("Foo foo", "foo", 0, true, false)?.toList(), listOf(0, 3))
    eq("Szukaj: polskie litery bez wielkości", SR.next("ZAŻÓŁĆ", "żółć", 0, true, false)?.toList(), listOf(2, 6))
    eq("Szukaj: od pozycji", SR.next("ab ab", "ab", 1, false, false)?.toList(), listOf(3, 5))
    eq("Szukaj: puste trafienia pomijane", SR.next("xaa", "a*", 0, false, true)?.toList(), listOf(1, 3))
    eq("Szukaj: błędny regex = brak", SR.next("abc", "(", 0, false, true), null)
    eq("Szukaj: MULTILINE ^", SR.next("a\nb", "^b", 0, false, true)?.toList(), listOf(2, 3))
    eq("Cały wyraz: pomija część wyrazu", SR.next("foobar foo", "foo", 0, false, false, true)?.toList(), listOf(7, 10))
    eq("Cały wyraz: znaki specjalne dosłownie", SR.next("a.b xa.bx a.b", "a.b", 1, false, false, true)?.toList(), listOf(10, 13))
    eq("Cały wyraz: regex", SR.next("cat concat cats cat", "ca.", 0, false, true, true)?.toList(), listOf(0, 3))
    eq("Cały wyraz: zaznaczenie w środku wyrazu nie jest trafieniem", SR.matchesAt("xfoo foo", 1, 4, "foo", false, false, true), false)
    eq("Cały wyraz: zaznaczenie całego wyrazu jest trafieniem", SR.matchesAt("xfoo foo", 5, 8, "foo", false, false, true), true)
    eq("Poprawny wzorzec", listOf(SR.valid("a.c", true), SR.valid("(", true), SR.valid("(", false)), listOf(true, false, true))
    eq("Locate: zawijanie", SR.locate("ab cd ab", "ab", 3, false, true, false, true)?.toList(), listOf(6, 8))
    eq("Locate: zawijanie od początku", SR.locate("ab cd", "ab", 3, false, true, false, true)?.toList(), listOf(0, 2))
    eq("Locate: bez zawijania", SR.locate("ab cd", "ab", 3, false, true, false, false), null)
    eq("Start: bez zaznaczenia – od początku (pierwsze wystąpienie)", SR.startFor("ab ab", 3, 3, "ab", false, true, false), 0)
    eq("Start: zaznaczenie nie jest trafieniem – od początku", SR.startFor("ab ab", 1, 2, "ab", false, true, false), 0)
    eq("Start: zaznaczone trafienie – dalej", SR.startFor("ab ab", 0, 2, "ab", false, true, false), 2)
    eq("Zamień wszystkie: dosłownie ($ bez grup)", SR.replaceAll("a.b a.b", "a.b", "$1", false, false), "$1 $1")
    eq("Zamień wszystkie: regex z grupą", SR.replaceAll("ab12 cd34", "([a-z]+)(\\d+)", "$2$1", false, true), "12ab 34cd")
    eq("Zamień wszystkie: pusty wzorzec/błędny regex", listOf(SR.replaceAll("a", "", "x", false, true), SR.replaceAll("a", "(", "x", false, true)), listOf(null, null))
    eq("Zamień wszystkie: wielkość liter", SR.replaceAll("Foo foo", "foo", "x", true, false), "x x")
    eq("Licznik trafień", SR.count("aa a", "a+", false, true), 2)
    eq("Zamień jedno: zaznaczenie jest trafieniem", SR.replaceTarget("ab ab", 3, 5, "ab", false, true)?.toList(), listOf(3, 5))
    eq("Zamień jedno: następne od końca zaznaczenia", SR.replaceTarget("ab ab", 0, 1, "ab", false, true)?.toList(), listOf(3, 5))
    eq("Zamień jedno: zawijanie", SR.replaceTarget("ab cd", 4, 5, "ab", false, true)?.toList(), listOf(0, 2))
    eq("Zamień jedno: grupa w zaznaczeniu", SR.replacementFor("x ab12", 2, 6, "([a-z]+)(\\d+)", "$2$1", false, true), "12ab")
    eq("Zamień jedno: wzorzec widzi otoczenie trafienia", SR.replacementFor("foo(bar", 0, 3, "(\\w+)(?=\\()", "$1X", false, true), "fooX")
    eq("Szukaj dalej: ^ tylko na początku linii", SR.locate("ab ab\nab", "^ab", 2, false, true, false, false)?.toList(), listOf(6, 8))
    eq("Zmiana: najmniejszy fragment", SR.diffRange("abcXdef", "abcYYdef").toList(), listOf(3, 4, 5))
}

fun editorKeyFeatures() {
    val next = EditorKeyFeatures.nextOccurrence("foo bar foo foo", 0, 3)
    eq("Ctrl+J: następne zaznaczone wystąpienie", next?.toList(), listOf(8, 11))
    val wrapped = EditorKeyFeatures.nextOccurrence("foo bar foo foo", 12, 15)
    eq("Ctrl+J: zawijanie na początek", wrapped?.toList(), listOf(0, 3))
    val word = EditorKeyFeatures.nextOccurrence("foo bar foo", 1, 1)
    eq("Ctrl+J: słowo pod kursorem", word?.toList(), listOf(8, 11))
    val wordEnd = EditorKeyFeatures.nextOccurrence("foo foo", 3, 3)
    eq("Ctrl+J: słowo przed kursorem na granicy", wordEnd?.toList(), listOf(4, 7))
    eq("Ctrl+J: brak drugiego wystąpienia", EditorKeyFeatures.nextOccurrence("only", 1, 1), null)

    val nested = "call({x[0]})"
    eq("Ctrl+M: nawias zagnieżdżony", EditorKeyFeatures.matchingBracket(nested, nested.indexOf('(')), nested.lastIndexOf(')'))
    eq("Ctrl+M: nawias kwadratowy", EditorKeyFeatures.matchingBracket(nested, nested.indexOf('[')), nested.indexOf(']'))
    eq("Ctrl+M: kursor za nawiasem", EditorKeyFeatures.matchingBracket(nested, nested.lastIndexOf(')') + 1), nested.indexOf('('))
    val ignored = "fn(\")\", /* } ] */ { value[0] })"
    eq("Ctrl+M: pomija napisy i komentarze", EditorKeyFeatures.matchingBracket(ignored, ignored.indexOf('(')), ignored.lastIndexOf(')'))
    val triple = "val s = \"\"\" ) } ] \"\"\"; call(x)"
    eq("Ctrl+M: pomija potrójny napis", EditorKeyFeatures.matchingBracket(triple, triple.indexOf('(', triple.indexOf("call"))), triple.lastIndexOf(')'))
    val inString = "val s = \"(not code)\""
    eq("Ctrl+M: nie działa wewnątrz napisu", EditorKeyFeatures.matchingBracket(inString, inString.indexOf('(')), null)
    val html = "<!-- ( --> call(x)"
    eq("Ctrl+M: pomija komentarz HTML", EditorKeyFeatures.matchingBracket(html, html.indexOf('(')), null)
    eq("Ctrl+M: para po komentarzu HTML", EditorKeyFeatures.matchingBracket(html, html.indexOf('(', html.indexOf("-->"))), html.lastIndexOf(')'))

    eq("JSON: limit 4 MiB", EditorKeyFeatures.MAX_JSON_BYTES, 4 shl 20)
    val formatted = EditorKeyFeatures.formatJson("""{"a":1,"b":[true,null]}""")
    eq("JSON: poprawne dane po formatowaniu", JSONObject(formatted).optInt("a"), 1)
    check("JSON: format wielowierszowy", formatted.contains("\n  \"a\""))
    eq("JSON: puste i zagnieżdżone", EditorKeyFeatures.formatJson("""{"a":{},"b":[],"c":[{"d":-1.5e3},"x"]}"""),
        "{\n  \"a\": {},\n  \"b\": [],\n  \"c\": [\n    {\n      \"d\": -1.5e3\n    },\n    \"x\"\n  ]\n}")
    val bom = EditorKeyFeatures.formatJson("\uFEFF{\r\n\"a\":1\r\n}\r\n")
    check("JSON: zachowuje BOM i CRLF", bom.startsWith("\uFEFF") && bom.contains("\r\n") && bom.endsWith("\r\n"))
    val largeNumber = "1234567890123456789012345678901234567890"
    check("JSON: zachowuje precyzję dużych liczb",
        EditorKeyFeatures.formatJson("{\"id\":$largeNumber}").contains(largeNumber))
    for (badJson in listOf("{} trailing", "{/* komentarz */}", """{"a":1,}""", """{'a':1}""")) {
        var invalid = false
        try { EditorKeyFeatures.formatJson(badJson) } catch (_: Exception) { invalid = true }
        check("JSON: odrzuca niepoprawne wejście $badJson", invalid)
    }
}

/** NOTICE-QUEUE: łączenie podobnych komunikatów, kolejność i czasy; [t] = czas w ms. */
private fun noticeQueue() {
    fun m(text: String, action: String? = null, group: String? = null, many: ((Int) -> CharSequence)? = null) = com.code.ide.ui.NoticeQueue.Message(text, null, action, 5000, group, many)
    val q = com.code.ide.ui.NoticeQueue()
    fun closed(n: String) = m(n, group = "z") { "zamknięte: $it" }
    check("kolejka: pierwszy czeka na kartę", !q.add(closed("a"), 0) && q.busy && q.shown == null)
    q.next(0)
    eq("kolejka: sam – cały czas", q.left(0) to q.shown?.shown, 5000L to "a")
    check("kolejka: ta sama grupa w miejscu", q.add(closed("b"), 1000) && q.add(closed("c"), 2000))
    eq("kolejka: licznik i nowy czas", q.shown?.shown to q.left(2000), "zamknięte: 3" to 5000L)
    q.add(m("nowy"), 2000); q.add(m("nowy"), 2100)
    eq("kolejka: gdy inny czeka, widoczny ustępuje", q.left(1200) to q.left(2000), 300L to 0L)
    q.done(); q.next(3000)
    eq("kolejka: ten sam napis raz, bez licznika", Triple(q.shown?.shown, q.busy, q.left(3000)), Triple("nowy", false, 5000L))
    q.done(); q.add(m("usunięto a", "Cofnij", "u"), 0); q.next(0); q.add(m("x"), 0)
    eq("czas: akcja na pliku < zwykły < z przyciskiem < cofnięcie grupy, które nie skraca się, gdy czekają inne", com.code.ide.ui.NoticeQueue().run {
        val plain = com.code.ide.ui.NoticeQueue.Message("Zapisano plik"); val offer = com.code.ide.ui.NoticeQueue.Message("Usunięto", null, "Cofnij")
        add(com.code.ide.ui.NoticeQueue.Message("Usunięto grupę", null, "Cofnij", com.code.ide.ui.NoticeQueue.LONG), 0); next(0); add(plain, 0)
        listOf(com.code.ide.ui.NoticeQueue.SHORT < plain.ms, plain.ms < offer.ms, offer.ms < left(0), left(0) == com.code.ide.ui.NoticeQueue.LONG)
    }, listOf(true, true, true, true))
    eq("kolejka: przycisk dostaje dłużej", com.code.ide.ui.NoticeQueue.SHARED_ACTION > q.left(0) && q.left(0) == 5000L, true)
    q.add(m("usunięto b", "Cofnij", "u"), 4000)
    eq("kolejka: nowe Cofnij – cały czas", q.shown?.shown to q.left(4000), "usunięto b" to 5000L)
    q.done(again = true)
    eq("kolejka: ekran zamknięty – ten sam wraca pierwszy", q.next(5000)?.shown to q.next(5000)?.shown, "usunięto b" to "x")
    q.done(); q.add(m("zapisano"), 0); q.next(0)
    eq("kolejka: pasek czasu", listOf(0L, 2500L, 5000L).map(q::fraction), listOf(1f, 0.5f, 0f))
    q.done(again = true, seen = true); q.next(3000)
    eq("kolejka: po cofnięciu trwa dalej, nie od nowa", Triple(q.resumed, q.left(3000), q.fraction(3000)), Triple(true, 2000L, 0.4f))
    q.done(again = true, seen = true)
    eq("kolejka: końcówka nie przechodzi na następny ekran", q.next(4800)?.shown to q.busy, null to false)
    q.done(); q.add(m("Cofnij?", "Cofnij"), 0); for (i in 1..6) q.add(m("k$i"), 0)
    eq("kolejka: limit, przyciski zostają", generateSequence { q.next(0)?.text }.toList(), listOf("Cofnij?", "k4", "k5", "k6"))
    q.add(m("s", group = "g"), 0); q.drop("g"); check("kolejka: usunięcie grupy", !q.busy)
}

/** Bez argumentu wszystkie; z argumentem tylko wymienione (tools/changed.py: zmienione w tej wersji). */
/** Kierunek zależności: pakiet zna tylko pakiety ze swojej warstwy i z niższych; wyższe dopina CodeProvider. */
fun layers() {
    val layers = listOf("util", "ui", "text syntax", "files document", "theme fonts snippets extension tools help preview update", "browser settings editor").map { it.split(' ') }
    val level = layers.withIndex().flatMap { (i, l) -> l.map { it to i } }.toMap()   // korzeń (CodeActivity) = najwyższa warstwa
    val root = java.io.File(System.getProperty("syntax.examples"), "../../../android/${com.code.ide.util.Config.VERSION}/patches/kotlin/com/code/ide")
    val name = Regex("com\\.code\\.ide\\.(?:([a-z]+)\\.)?[A-Za-z]")
    val dirs = root.listFiles()!!.filter { it.isDirectory }.map { it.name }.toSet()
    eq("warstwy: każdy pakiet ma swoją", dirs, level.keys)
    val up = dirs.flatMap { d -> java.io.File(root, d).walk().filter { it.extension == "kt" }.flatMap { f ->
        f.readLines().filter { l -> !l.startsWith("package") && !l.trimStart().startsWith("*") && !l.trimStart().startsWith("/") && "\"com.code" !in l }
            .flatMap { name.findAll(it).map { m -> m.groupValues[1] } }.toSet().filter { (level[it] ?: layers.lastIndex) > level.getValue(d) }.map { "$d/${f.name} → ${it.ifEmpty { "korzeń" }}" } } }
    eq("warstwy: nic nie sięga w górę", up, emptyList<String>())
}

fun main(args: Array<String>) {
    val all = listOf(
        "ContentPreview" to ::contentPreview, "DataPreview" to ::dataPreview, "MarkdownPreview" to ::markdownPreview,
        "ExtensionCore" to ::extensionCore, "ExtensionStore" to ::extensionStore, "IntegratedExtensions" to ::integratedExtensions,
        "ExtensionData" to ::extensionData, "ExtensionExport" to ::extensionExport, "SnippetData" to ::snippetData,
        "SnippetMerge" to ::snippetMergeKinds, "ThemeFonts" to ::themeFonts, "CodeBlocks" to ::codeBlocks,
        "PairRules" to ::pairRules, "FieldRanges" to ::fieldRanges, "LongLines" to ::longLines,
        "LargeFiles" to ::largeFiles, "LineComments" to ::lineComments, "TagPairs" to ::tagPairs, "CutOff" to ::cutOff,
        "LineActions" to ::lineActions, "FarContext" to ::farContext, "WordCount" to ::wordCount,
        "SafNames" to ::safNames, "AppStorage" to ::appStorageHidden, "AppSpace" to ::appSpaceClear,
        "FileRefuse" to ::fileRefuse, "GoogleFonts" to ::googleFonts, "Markdown" to ::markdown,
        "ShortcutEditor" to ::shortcutEditor, "B64" to ::b64, "M2" to ::m2Ports, "DocumentIo" to ::documentIo,
        "FsJson" to ::fsJson, "CompiledModes" to ::compiledModes,
        "FileShare" to ::fileShare, "EditorKeys" to ::editorKeys, "EditorKeyFeatures" to ::editorKeyFeatures,
        "SearchReplace" to ::searchReplace, "ColorAt" to ::colorAt, "CssColor" to ::cssColor,
        "BlockContrast" to ::blockContrast, "TabsFile" to ::tabsFile, "PreviewUnmark" to ::previewUnmark,
        "FileKinds" to ::fileKinds, "ThemeJson" to ::themeJson, "FontSize" to ::fontSize,
        "EditCommands" to ::editCommands, "IntentOpen" to ::intentOpen,
        "SyntaxPreview" to ::syntaxPreview, "SyntaxPicker" to ::syntaxPicker, "SaveName" to ::saveName,
        "BlockSyntax" to ::blockSyntax, "CustomFonts" to ::customFonts, "BufferCore" to ::bufferCore, "CodeView" to ::codeView,
        "ModePack" to ::modePack, "UpdateInfo" to ::updateInfo, "PredictContext" to ::predictContext,
        "Symbols" to ::symbolsNav1, "CustomModes" to ::customModesSyn2, "TagUndo" to ::tagUndo,
        "PathGuard" to ::pathGuard, "Perf1" to ::perf1, "AudE" to ::audE, "Audit310" to ::audit310,
        "RepoExtensions" to ::repoExtensions, "ExtensionCatalog" to ::extensionCatalog, "ExtensionCert" to ::extensionCert,
        "Texts" to ::texts, "Icons" to ::icons, "NoticeQueue" to ::noticeQueue, "SyntaxExtensions" to ::syntaxExtensions, "CommentModes" to ::commentModes, "Words" to ::words, "Layers" to ::layers)
    val only = args.firstOrNull()?.split(',')
    val run = all.filter { only == null || it.first in only }
    for ((name, t) in run) {
        try { t() } catch (e: Throwable) { failures++; println("BŁĄD $name: $e"); e.printStackTrace() }
    }
    println(if (failures == 0) "TESTY OK: ${run.size} z ${all.size} (reszta bez zmian w tej wersji)" else "FAIL: $failures sprawdzeń w ${run.size} testach")
    if (failures != 0) kotlin.system.exitProcess(1)
}

/** CP1: zapisy koloru w oknie „Kolor”. */
fun cssColor() {
    val C = com.code.ide.util.CssColor
    eq("kolor: liczba poza zakresem = nie kolor", C.parse("hsl(${"9".repeat(400)} 50% 50%)"), null)
    fun hex(s: String) = C.parse(s)?.let { (c, f) -> "%08X/%d".format(c, f) }
    eq("CP1: odczyt", listOf("#fff", "7A6AC2", "#12345678", "#1238", "rgb(255, 0, 128)", "rgba(255 0 128 / 50%)", "hsl(0, 100%, 50%)", "HSLA(480deg, 100%, 50%, .5)", " rgb(300,-5,0) ").map(::hex),
        listOf("FFFFFFFF/0", "FF7A6AC2/0", "78123456/0", "88112233/0", "FFFF0080/1", "80FF0080/1", "FFFF0000/2", "8000FF00/2", "FFFF0000/1"))
    eq("CP1: to nie kolor", listOf("", "#12", "#12345", "red", "rgb(1,2)", "rgb(1,2,3,4,5)", "hsl(a,b,c)", "#ggg", "rgb(1 2 x)").mapNotNull(::hex), emptyList<String>())
    eq("CP1: zapis", (0..2).map { C.format(0x80FF0080.toInt(), it) } + (0..2).map { C.format(0xFF000000.toInt(), it) },
        listOf("#FF008080", "rgba(255, 0, 128, 0.5)", "hsla(330, 100%, 50%, 0.5)", "#000000", "rgb(0, 0, 0)", "hsl(0, 0%, 0%)"))
    check("CP1: HEX i RGB bez strat, każde krycie", (0..255).all { a -> val c = (a shl 24) or (a * 7919 and 0xFFFFFF); (0..1).all { C.parse(C.format(c, it)) == c to it } })
    eq("CP1: kontrast", listOf(C.contrast(0xFF000000.toInt(), -1), C.contrast(-1, -1), C.contrast(0xFF767676.toInt(), -1)).map { "%.2f".format(java.util.Locale.ROOT, it) }, listOf("21.00", "1.00", "4.54"))
}

fun fileKinds() {
    run {   // DRAWER-AUTO: kiedy szuflada odświeża listę i gdzie zostaje przewinięcie
        var blocked = false; var loads = 0; val later = ArrayDeque<() -> Unit>()
        val g = com.code.ide.files.RefreshGate({ blocked }, { later.add(it) }, { loads++ })
        fun tick() { while (later.isNotEmpty()) later.removeFirst()() }
        repeat(50) { g.request() }
        eq("odświeżanie: wiele zmian, jedno zlecenie", later.size, 1)
        tick(); eq("odświeżanie: wczytane raz", loads, 1)
        g.request(); g.request(); eq("odświeżanie: w trakcie wczytywania czeka", later.size to loads, 0 to 1)
        g.end(); tick(); g.end(); tick(); eq("odświeżanie: po wczytaniu jeszcze raz", loads, 2)
        blocked = true; g.request(); g.now(); tick(); eq("odświeżanie: wstrzymane", loads, 2)
        blocked = false; g.retry(); tick(); g.end(); tick(); eq("odświeżanie: po odblokowaniu", loads, 3)
        g.request(); g.begin(); tick(); eq("odświeżanie: wejście do folderu zastępuje czekające", loads, 3)
        g.end(); tick(); eq("odświeżanie: nic zaległego", loads, 3)
        g.request(); blocked = true; tick(); eq("odświeżanie: dotyk przed upływem zwłoki", loads, 3)
        blocked = false; g.retry(); tick(); eq("odświeżanie: po puszczeniu", loads, 4)
        fun l(vararg n: String) = n.map { com.code.ide.files.LocalFile(java.io.File("/x/$it")) }
        val at = com.code.ide.files.RefreshGate.Companion::place
        eq("przewinięcie: nowy plik wyżej", at(l("b", "c", "d"), l("a", "b", "c", "d"), 1), 2)
        eq("przewinięcie: bez zmian", at(l("a", "b"), l("a", "b", "c"), 1), null)
        eq("przewinięcie: pierwszy widoczny usunięty", at(l("a", "b", "c", "d"), l("a", "d"), 1), null)
        eq("przewinięcie: usunięte wyżej", at(l("a", "b", "c", "d"), l("c", "d"), 2), 0)
        eq("przewinięcie: na górze zostaje na górze", at(l("b"), l("a", "b"), 0), null)
    }
    val K = com.code.ide.files.FileKinds
    // ikony według nazwy: zestaw z rozszerzenia File Icons
    val set = java.io.File(System.getProperty("syntax.examples"), "../../../extensions/app/file-icons/parts/icons.txt")
    val icons = com.code.ide.browser.FileIcons(set.readLines().asSequence())
    eq("ikony: dopasowanie", listOf("index.HTML", "a.test.ts", "x.d.ts", "b.ts", ".gitignore", "package.json", "x.json", "README.md", "co.to", "bez", "js").map { icons.match(it, false) },
        listOf(".html", ".test.ts", ".d.ts", ".ts", ".gitignore", "package.json", ".json", "readme.md", "*", "*", "*"))
    eq("ikony: rozmiar z czcionką", listOf(0.85f, 1f, 1.25f, 2f).map { com.code.ide.ui.IconText.size(18, it, 24) } + com.code.ide.ui.IconText.size(24, 1.75f, 99), listOf(18f, 18f, 22.5f, 24f, 42f))
    eq("ikony: foldery", listOf("node_modules", "src", "index.html", "..").map { icons.match(it, true) }, listOf("node_modules/", "src/", "*/", "*/"))
    eq("ikony: każda da się narysować", set.readLines().filter { !it.startsWith("#") }.flatMap { it.substringBefore('|').split(' ') }
        .filter { p -> icons.layers(p.removeSuffix("/"), p.endsWith("/"))?.all { l -> l.ops.startsWith("m") && l.points.all { it in -10f..170f } } != true }, emptyList<String>())
    val odd = com.code.ide.browser.FileIcons(sequenceOf("# x", ".a|ff0000:10:m1 2 3l4", ".b|ff0000:0:m1 2l3-4zl5 5"))
    eq("ikony: błędny wiersz, brak wiersza, ścieżka", listOf(odd.layers("x.a", false), odd.layers("x.c", false), odd.layers("x.b", false)!![0].run { ops + points.toList() }), listOf(null, null, "mlzl[1.0, 2.0, 4.0, -2.0, 6.0, 7.0]"))
    val T = com.code.ide.files.FileKinds.Kind.TEXT
    val B = com.code.ide.files.FileKinds.Kind.BINARY
    val U = com.code.ide.files.FileKinds.Kind.UNKNOWN
    eq("obraz", K.byName("Zdjęcie.JPG"), B)
    eq("apk", K.byName("app.apk"), B)
    eq("kod", K.byName("Main.kt"), T)
    eq("Makefile bez kropki", K.byName("Makefile"), T)
    eq("nieznane rozszerzenie", K.byName("notes.weird"), U)
    eq("plik ukryty bez rozszerzenia", K.byName(".bashrc"), U)
    eq("sniff: UTF-8 z polskimi", K.sniff("zażółć gęślą jaźń\n\tx".toByteArray()), T)
    eq("sniff: pusty", K.sniff(ByteArray(0)), T)
    eq("sniff: NUL", K.sniff(byteArrayOf(0x7f, 0x45, 0x4c, 0x46, 0, 1)), B)
    eq("sniff: Windows-1250 (błędny UTF-8)", K.sniff("zażółć".toByteArray(charset("windows-1250"))), B)
    eq("sniff: znak ucięty na końcu próbki", K.sniff(byteArrayOf(0x61, 0xC5.toByte())), T)
    eq("sniff: dużo sterujących", K.sniff(ByteArray(40) { if (it % 3 == 0) 1 else 0x41 }), B)
    eq("sniff: ESC (kolory w logu)", K.sniff("\u001b[31mred\u001b[0m\n".toByteArray()), T)
    check("lokalny nieznany bez ścieżki = nie wyszarzony", !K.isBinary("x.weird", null, 0, null))
    check("obraz bez ścieżki = wyszarzony", K.isBinary("a.png", null, 0, null))
}

fun intentOpen() {
    val J = com.code.ide.files.FsJson
    val fs = com.code.ide.files.LocalFileSystem()
    val lf = com.code.ide.files.LocalFile(java.io.File("/storage/emulated/0/x/a.html")).apply { fileSystem = fs }
    val back = J.decode(J.encode(lf)) { fs } as? com.code.ide.files.FSFile
    eq("skrót: plik w JSON", back?.getPath(), "/storage/emulated/0/x/a.html")
}

fun editCommands() {
    val L = com.code.ide.text.LineText
    val E = com.code.ide.editor.EditCommands
    eq("wcięcie bloku", L.indentBlock("a\nb", "\t"), "\ta\n\tb")
    eq("wcięcie bez pustej linii po końcowym \\n", L.indentBlock("a\nb\n", "  "), "  a\n  b\n")
    eq("cofnięcie wcięcia", L.unindentBlock("\ta\n\tb\nc", "\t"), "a\nb\nc")
    val I = com.code.ide.text.Indents
    eq("wcięcie z ustawień: 1 spacja", I.unit(true, 1), " ")
    eq("wcięcie z ustawień: 4 spacje", I.unit(true, 4), "    ")
    eq("wcięcie z ustawień: 0 → 1", I.unit(true, 0), " ")
    eq("wcięcie z ustawień: tab", I.unit(false, 4), "\t")
    val code = "a {\n    b {\n        c\n    }\n}\n"
    eq("wklejanie: 4 → 1", I.convert(code, " "), "a {\n b {\n  c\n }\n}\n")
    eq("wklejanie: 4 → tab", I.convert(code, "\t"), "a {\n\tb {\n\t\tc\n\t}\n}\n")
    eq("wklejanie: tab → 1", I.convert("a {\n\tb\n}", " "), "a {\n b\n}")
    eq("wklejanie: 1 → 1 bez zmian", I.convert("a {\n b {\n  c\n }\n}", " "), "a {\n b {\n  c\n }\n}")
    eq("wklejanie: linia skopiowana od środka", I.convert("b {\n        c\n    }", "  "), "b {\n    c\n  }")
    eq("wklejanie: od środka, szerokość nieznana", I.convert("b {\n  c", " "), "b {\n  c")
    eq("wklejanie: komentarz blokowy", I.convert("a {\n    /**\n     * x\n     */\n    b\n}", "\t"), "a {\n\t/**\n\t * x\n\t */\n\tb\n}")
    eq("wklejanie: jedna linia bez zmian", I.convert("    a", " "), "    a")
    eq("wklejanie: CRLF i puste linie", I.convert("a\r\n  b\r\n\r\n    c\r\n  d\r\n", " "), "a\r\n b\r\n\r\n  c\r\n d\r\n")
    eq("wklejanie: Markdown i Makefile bez zamiany", listOf("markdown", "MAKEFILE", "text").any { I.converts(it, " ") }, false)
    eq("wklejanie: YAML bez tabulatorów", I.converts("yaml", "\t") to I.converts("yaml", " "), false to true)
    for ((n, u) in listOf("spacje" to "  ", "4 spacje" to "    ", "tab" to "\t")) for (unit in listOf(" ", "\t"))
        eq("blok ($n) → ${if (unit == " ") "1 spacja" else "tab"}", com.code.ide.snippets.CodeBlocks.render(
            com.code.ide.snippets.CodeBlocks.tabs("if (\${1:x}) {\n$u\$0\n}", "java", unit), "", unit).text, "if (x) {\n$unit\n}")
    eq("blok: wcięcie w polu", com.code.ide.snippets.CodeBlocks.render("\${1:a\n\tb}", "", " ").text, "a\n b")
    check("JSON: wcięcie z ustawień", com.code.ide.editor.EditorKeyFeatures.formatJson("{\"a\":[1]}", " ") == "{\n \"a\": [\n  1\n ]\n}")
    eq("cofnięcie wcięcia: tylko jeden poziom", L.unindentBlock("\t\ta", "\t"), "\ta")
    eq("początek linii", L.lineStart("ab\ncd", 4), 3)
    eq("początek linii: pierwsza", L.lineStart("ab\ncd", 1), 0)
    eq("linia 1", E.lineOffset("a\nbb\nccc", 1), 0)
    eq("linia 3", E.lineOffset("a\nbb\nccc", 3), 5)
    eq("linia poza zakresem → ostatnia", E.lineOffset("a\nbb\nccc", 9), 5)
    eq("linia 0 → początek", E.lineOffset("a\nb", 0), 0)
    eq("wiersz kursora: początek", E.lineAt("a\nbb\nccc", 0), 1)
    eq("wiersz kursora: po \\n", E.lineAt("a\nbb\nccc", 2), 2)
    eq("liczba wierszy = wiersz końca", E.lineAt("a\nbb\nccc", 8), 3)
    eq("wiersz: pozycja poza tekstem", E.lineAt("a\n", 99), 2)
    eq("odwrotny kolor z alfą 0x80", E.inverseColor(0xff102030.toInt()), 0x80efdfcf.toInt())
}

fun fontSize() {
    val F = com.code.ide.fonts.FontsEngine
    eq("rozmiar dziesiętny", F.sizeSp("14"), 14f)
    eq("rozmiar max 72", F.sizeSp("99"), 72f)
    eq("rozmiar min 4", F.sizeSp("1"), 4f)
    eq("rozmiar niepoprawny = domyślny", F.sizeSp("x"), 14f)
}

fun themeJson() {
    val J = com.code.ide.theme.ThemeJson
    val R = com.code.ide.theme.ThemeRef
    eq("odwołanie: id własnego", listOf("own:7", "app", "extension:own:7/x").map { R.ownId(it) }, listOf("7", null, null))
    val colors = IntArray(J.SLOTS) { (0xFF000000.toInt()) or (it * 0x0A0B0C) }
    // THEME-FLAGS: plik zmieniony ręcznie jest widziany od razu, a błąd JSON (brak przecinka) wskazany, nie pominięty po cichu
    val dir = java.nio.file.Files.createTempDirectory("motywy").toFile()
    try {
        val f = java.io.File(dir, "0.json"); val rest = "\"background\":\"#000000\",\n\"colors\":{\"NULL\":\"#FFFFFF\"}}"
        f.writeText("{$rest"); val before = J.stamp(dir)
        f.writeText("{\n\"allowEdit\": false,\n$rest")
        check("pliki motywów: zmiana widoczna", J.stamp(dir) != before)
        eq("pliki motywów: flagi", J.read(dir).run { themes["0"]?.allowEdit to bad }, false to emptyMap<String, Int>())
        f.writeText("{\n\"allowEdit\": false\n$rest"); java.io.File(dir, "1.json").writeText("{}")
        eq("pliki motywów: błędne", J.read(dir).run { themes.size to bad }, 0 to mapOf("0.json" to 3, "1.json" to 0))
    } finally { dir.deleteRecursively() }
    val d = com.code.ide.theme.ThemeJson.Data("Mój motyw", 3, 0xFF101112.toInt(), colors)
    val back = J.parse(J.toJson(d))
    check("JSON: odczyt zapisu", back != null)
    eq("JSON: nazwa", back!!.name, "Mój motyw")
    eq("JSON: motyw bazowy", back.base, 3)
    eq("JSON: tło", back.background, 0xFF101112.toInt())
    check("JSON: 19 kolorów bez zmian", back.colors.contentEquals(colors)) { back.colors.joinToString { J.hex(it) } }
    val withAuthor = J.parse(J.toJson(com.code.ide.theme.ThemeJson.Data("N", -1, 0, colors, "Jan K."), export = true))!!
    eq("JSON: autor", withAuthor.author, "Jan K.")
    val withFont = J.parse(J.toJson(com.code.ide.theme.ThemeJson.Data("Font", -1, 0, colors, null, listOf("custom:my-font.ttf")), export = true))!!
    eq("JSON: czcionka motywu", withFont.fonts.firstOrNull(), "custom:my-font.ttf")
    val many = J.parse(J.toJson(com.code.ide.theme.ThemeJson.Data("M", -1, 0, colors, null, listOf("DM Mono.ttf", "Other font.ttf")), export = true))!!
    eq("JSON: fonts – lista w kolejności", many.fonts, listOf("DM Mono.ttf", "Other font.ttf"))
    eq("JSON: fonts bez powtórzeń i pustych", J.parse("{\"fonts\":[\"A\",\"\",\"A\",\"B\"],\"background\":\"#000000\",\"colors\":{\"NULL\":\"#FFFFFF\"}}")!!.fonts, listOf("A", "B"))
    check("JSON: zapis jako tablica fonts", J.toJson(many).contains("\"fonts\":[\"DM Mono.ttf\"")) { J.toJson(many) }
    eq("JSON: brak autora", back.author, null)
    eq("JSON: autor przycięty", J.parse("{\"author\":\"  A  \",\"background\":\"#000000\",\"colors\":{\"NULL\":\"#FFFFFF\"}}")!!.author, "A")
    eq("nazwa z pola: puste → brak", com.code.ide.theme.ThemeIO.clean("  "), null)
    eq("nazwa z pola: przycięta", com.code.ide.theme.ThemeIO.clean(" Mój "), "Mój")
    eq("JSON: bez czcionki", J.parse(J.toJson(com.code.ide.theme.ThemeJson.Data("F", -1, 0, colors)))!!.fonts, emptyList<String>())
    eq("JSON: bez nazwy i bazy", J.parse(J.toJson(com.code.ide.theme.ThemeJson.Data(null, -1, 0, colors)))!!.let { it.name to it.base }, null to -1)
    val file = J.toJson(d)
    check("JSON: plik motywu zminifikowany, bez nagłówka", !file.contains('\n') && !file.contains(": ") && !file.contains("format")) { file }
    val exported = J.toJson(d, export = true)
    check("JSON: eksport czytelny, bez nagłówka", exported.contains("\n") && !exported.contains("\"format\"") && !exported.contains("\"version\"")) { exported }
    eq("JSON: eksport czytelny ponownie", J.parse(exported)?.name, "Mój motyw")
    // wbudowany jak z apply.py (m5t3_themes) – brakujący token: grupa z poprzednich wersji, potem NULL
    val partial = J.parse("""{"name":"X","background":"#1A1B26",
        "colors":{"NULL":"#C0CAF5","KEYWORD1":"#BB9AF7","reserved":"#112233"}}""")!!
    eq("JSON: token podany", J.hex(partial.colors[8]), "#BB9AF7")
    eq("JSON: token z grupy (KEYWORD2 → reserved)", J.hex(partial.colors[9]), "#112233")
    eq("JSON: token bez klucza → NULL", J.hex(partial.colors[1]), "#C0CAF5")
    check("JSON: pole format ignorowane", J.parse("""{"format":"x","version":99,"background":"#000000","colors":{"NULL":"#ffffff"}}""") != null)
    eq("JSON: bez NULL", J.parse("""{"format":"code-ide-theme","background":"#000000","colors":{}}"""), null)
    eq("JSON: nie JSON", J.parse("theme.1.background=#000"), null)
    eq("kolor #RRGGBB", J.color("#a0b0c0"), 0xFFA0B0C0.toInt())
    eq("kolor #AARRGGBB", J.color("80a0b0c0"), 0x80A0B0C0.toInt())
    eq("kolor zły", J.color("#12345"), null)
    eq("kolejność plików: id jako tekst", J.order(listOf("2", "10", "0", "1")), listOf("0", "1", "10", "2"))
    eq("następne wolne id", J.nextId(listOf("0", "1", "3")), "2")
}

/** Podgląd motywu: cały tekst, wynik = [id tokenu, od, do]; komentarz blokowy przez kilka linii. */
fun syntaxPreview() {
    val main = com.code.ide.syntax.ParserRuleSet("t", "MAIN")
    main.addRule(com.code.ide.syntax.ParserRule.createSpanRule(0, "/*", 0, "*/", null, com.code.ide.syntax.Token.COMMENT1, com.code.ide.syntax.ParserRule.MATCH_TYPE_RULE, false, false, null))
    main.addRule(com.code.ide.syntax.ParserRule.createSpanRule(0, "\"", 0, "\"", null, com.code.ide.syntax.Token.LITERAL1, com.code.ide.syntax.ParserRule.MATCH_TYPE_RULE, true, false, "\\"))
    val marker = com.code.ide.syntax.TokenMarker().apply { addRuleSet(main) }
    val text = "a /* x\ny */ b \"s\"\nend"
    val got = com.code.ide.syntax.SyntaxPreview.spans(marker, text).map { (id, f, t) -> "$id:" + text.substring(f, t) }
    eq("podgląd: komentarz przez 2 linie i napis", got, listOf("1:/* x", "1:y */", "13:\"s\""))
    eq("podgląd: pusty tekst", com.code.ide.syntax.SyntaxPreview.spans(marker, ""), emptyList<IntArray>())
}

fun syntaxPicker() {
    val P = com.code.ide.syntax.SyntaxPicker
    val c = listOf(".htaccess" to ".htaccess", "c" to "C", "c#" to "C#", "c++" to "C++", "json5" to "JSON5", "typescript" to "TypeScript",
        "assemblyx86" to "Assembly (x86)", "4gl" to "4GL")
    eq("sekcja: litera", P.section("TypeScript"), "T")
    eq("sekcja: wiodąca kropka pominięta", P.section(".htaccess"), "H")
    eq("sekcja: cyfra = #", P.section("4GL"), "#")
    val sorted = c.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second.trimStart('.') })
    eq("nagłówki bez zapytania", P.filter(sorted, "").filter { it.first == null }.map { it.second }, listOf("#", "A", "C", "H", "J", "T"))
    eq("szukanie po etykiecie, bez wielkości liter", P.filter(sorted, "script").map { it.second }, listOf("T", "TypeScript"))
    eq("szukanie po nazwie trybu", P.filter(sorted, "x86").map { it.second }, listOf("A", "Assembly (x86)"))
    eq("C, C#, C++ w jednej sekcji", P.filter(sorted, "c").filter { it.first?.startsWith("c") == true }.size, 3)
    eq("brak wyników", P.filter(sorted, "zzz").size, 0)
    // katalog: każda etykieta unikalna, tryby pomocnicze bez etykiety
    val cat = java.io.File(System.getProperty("modes.xml") ?: return, "catalog").readText()
    val labels = Regex("LABEL=\"([^\"]+)\"").findAll(cat).map { it.groupValues[1] }.toList()
    eq("etykiety unikalne", labels.size, labels.toSet().size)
    check("TypeScript z etykietą", "LABEL=\"TypeScript\"" in cat)
    check("COMMONECMASCRIPT bez etykiety", Regex("NAME=\"COMMONECMASCRIPT\"[^>]*LABEL").find(cat) == null)
}

fun saveName() {
    val M = com.code.ide.syntax.Mode
    eq("html: pierwsze rozszerzenie", M.suggestedName("*.{html,htm,hta}", "bez_nazwy"), "bez_nazwy.html")
    eq("jedno rozszerzenie", M.suggestedName("*.py", "untitled"), "untitled.py")
    eq("R: alternatywa z kropką", M.suggestedName("{*.r,.Rprofile}", "bez_nazwy"), "bez_nazwy.r")
    eq("nginx: pierwsze *.ext", M.suggestedName("{nginx*.conf,*.nginx}", "x"), "x.nginx")
    eq("Makefile: nazwa dosłowna", M.suggestedName("{Makefile,GNUmakefile,makefile}", "x"), "Makefile")
    eq("brak globu → .txt", M.suggestedName(null, "bez_nazwy"), "bez_nazwy.txt")
    eq("zagnieżdżone klamry", M.expand("*.{a,{b,c}}"), listOf("*.a", "*.b", "*.c"))
    // każdy tryb z etykietą w katalogu daje nazwę bez znaków globu
    val cat = java.io.File(System.getProperty("modes.xml") ?: return, "catalog").readText()
    Regex("<MODE ([^>]*LABEL=[^>]*)>").findAll(cat).forEach { m ->
        val g = Regex("FILE_NAME_GLOB=\"([^\"]*)\"").find(m.groupValues[1])?.groupValues?.get(1)
        val n = M.suggestedName(g, "x")
        check("nazwa bez globu: $n ($g)", n.none { it in "*?[]{}," })
    }
    val html = Regex("NAME=\"HTML\"[^>]*FILE_NAME_GLOB=\"([^\"]*)\"").find(cat)?.groupValues?.get(1)
    eq("katalog: html → .html", M.suggestedName(html, "bez_nazwy"), "bez_nazwy.html")
    // SYN2d: .env (KEY="x" wyglądało dla zgadywania jak TOML) – po nazwie Shell script
    val sh = Regex("NAME=\"SHELLSCRIPT\"[^>]*FILE_NAME_GLOB=\"([^\"]*)\"").find(cat)?.groupValues?.get(1)
    val shm = com.code.ide.syntax.Mode("sh-test").apply { setProperty("filenameGlob", sh!!); init() }
    for (f in listOf(".env", ".env.local", ".env.production", "prod.env", ".envrc", "a.sh"))
        check("SYN2d: $f → Shell script", shm.accept(null, f, ""))
    for (f in listOf("env", "a.environment", "envoy.yaml")) check("SYN2d: $f nie jest Shell script", !shm.accept(null, f, ""))
    eq("SYN2d: zapis z trybu sh nadal .sh", M.suggestedName(sh, "x"), "x.sh")
}

fun blockSyntax() {
    val B = com.code.ide.snippets.BlockSyntax
    fun kinds(body: String, vars: List<String> = emptyList()) = B.scan(body, vars).map { it.kind.name }
    eq("pola: $1, ${2}, $0", kinds("a \$1 b \${2} c \$0"), listOf("FIELD", "FIELD", "FINAL"))
    eq("pole z tekstem", kinds("f(\${1:x})"), listOf("OPEN", "CLOSE"))
    eq("tekst pola domyślny", B.scan("f(\${1:abc})").first { it.kind.name == "OPEN" }.text, "abc")
    eq("\\$ dosłowny", kinds("cena \\\$5"), listOf("ESCAPE"))
    eq("brak } → UNCLOSED", kinds("\${1:abc"), listOf("UNCLOSED"))
    eq("zagnieżdżone", kinds("\${1:a \${2:b}}").contains("NESTED"), true)
    eq("numer za długi", kinds("\$12345"), listOf("BAD_INDEX"))
    eq("zmienna zadeklarowana", kinds("log(<msg>) \${msg}", listOf("msg")), listOf("VARIABLE", "VARIABLE"))
    eq("<tag> bez deklaracji to zwykły tekst", kinds("<div>\$1</div>"), listOf("FIELD"))
    // maskowanie: ta sama długość, nowe linie zostają, pola jako identyfikator
    val src = "if (<c>) {\n  \${1:x}\n}"
    val masked = B.mask(src, B.scan(src, listOf("c")))
    eq("maska: długość", masked.length, src.length)
    eq("maska: znaki nowej linii", masked.count { it == '\n' }, 2)
    check("maska: bez < > \$ {", masked.none { it == '<' || it == '>' || it == '\$' }) { masked }
    // linter
    fun lint(body: String, key: String = "k", kind: String = "text", mode: String = "java") = B.lint(body, key, kind, mode).map { it.key }
    eq("lint: czysta treść", lint("for (int \${1:i} = 0;;) {\n\t\$0\n}"), emptyList<String>())
    eq("lint: niezamknięte", lint("\${1:abc"), listOf("lint_unclosed"))
    eq("lint: dwa \$0", lint("\$0 \$0"), listOf("lint_many_final"))
    eq("lint: za długi numer", lint("\$12345"), listOf("lint_index"))
    eq("lint: zagnieżdżenie", lint("\${1:a \${2:b}}").contains("lint_nested"), true)
    eq("lint: lustro z innym tekstem", lint("\${1:a} \${1:b}"), listOf("lint_mirror_text"))
    eq("lint: lustro z tym samym tekstem", lint("\${1:a} \${1:a} \$1"), emptyList<String>())
    eq("lint: nieużyta zmienna", lint("x", "log:<msg>"), listOf("lint_unused_var"))
    eq("lint: użyta zmienna", lint("log(<msg>)", "log:<msg>"), emptyList<String>())
    eq("lint: zepsuta zmienna w skrócie", lint("x", "log:<msg"), listOf("lint_key_var"))
    eq("lint: skrót ze znakiem > bez zmiennej", lint("x", "a>b"), emptyList<String>())
    eq("lint Emmet: pole poza {}", lint("h1>\${1:x}", "k", "emmet", "html"), listOf("warn_fields"))
    eq("lint Emmet: pole w {}", lint("h1{\${1:x}}", "k", "emmet", "html"), emptyList<String>())
    eq("lint Emmet: starsza zmienna \${kind} nie jest polem", lint("link[as=\${kind} href=\$0]", "link:<kind>", "emmet", "html"), emptyList<String>())
    eq("lint Emmet: niezamknięty [", lint("a[href=\$0", "k", "emmet", "html"), listOf("lint_brackets"))
    eq("lint Emmet: nadmiarowy }", lint("a}", "k", "emmet", "html"), listOf("lint_brackets"))
    // silnik nie wywala się na złych numerach pól (wcześniej NumberFormatException)
    val r = com.code.ide.snippets.CodeBlocks.render("a \$99999999999 b \${99999999999:x} c \$1", "", "  ")
    eq("render: za długi numer dosłownie", r.text, "a \$99999999999 b \${99999999999:x} c ")
    eq("render: dobre pole nadal działa", r.fields.size, 2)
    eq("bind: za długi numer bez wyjątku", com.code.ide.snippets.CodeBlocks.bind("\$99999999999 <m>", listOf("m"), null), "\$99999999999 \${1:m}")
}

fun customFonts() {
    val F = com.code.ide.fonts.CustomFonts
    fun head(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }
    eq("kind: TrueType", F.kind(head(0, 1, 0, 0)), "ttf")
    eq("kind: true", F.kind("true".toByteArray()), "ttf")
    eq("kind: OpenType CFF", F.kind("OTTO".toByteArray()), "otf")
    eq("kind: kolekcja", F.kind("ttcf".toByteArray()), "ttc")
    eq("kind: WOFF to nie sfnt", F.kind("wOFF".toByteArray()), null)
    eq("kind: za krótki", F.kind(head(0, 1)), null)
    eq("kind: PNG", F.kind(head(0x89, 0x50, 0x4E, 0x47)), null)
}

/** CODEVIEW: przyrostowy indeks w miejscu, wiersze zawijania i kolory w tle = policzone od nowa, po losowych zmianach i przewijaniu. */
/** Bloki z wcięć, przyklejony nagłówek i zwinięte zakresy. */
fun folds(rnd: java.util.Random) {
    fun blocks(t: String, tags: Boolean = false) = com.code.ide.text.LineIndex.of(t).let { com.code.ide.text.Blocks(t, it, tags) to it.count() }
    fun ends(t: String, tags: Boolean = false) = blocks(t, tags).let { (b, n) -> (0 until n).mapNotNull { l -> b.end(l)?.let { "$l-${it.line}${if (it.closing) "!" else ""}" } }.joinToString(" ") }
    val js = "class A {\n  f(x) {\n    if (x) {\n      a();\n    } else {\n\n      b();\n    }\n  }\n\n  g() {\n    return `\nz lewej\n    `;\n  }\n}\nconst o = {\n  a: [\n    1,\n  ],\n};\nend();"
    eq("Blocks: klamry, else i napis przy lewej krawędzi", ends(js), "0-15! 1-8! 2-3 4-7! 10-14! 12-15! 16-20! 17-19!")
    eq("Blocks: Python", ends("def f():\n    if a:\n        b\n\n    c\n\n\ndef g():\n    pass"), "0-4 1-2 7-8")
    eq("Blocks: HTML", ends("<div>\n\t<p>\n\t\ta\n\t</p>\n\t<br>\n</div>\n<p>"), "0-5! 1-3!")
    eq("Tags: znaczniki na równych wcięciach, skrypt, bez zamknięcia", ends("<!DOCTYPE html>\n<html>\n<head>\n<script>\nif (a<b) { x('</div>') }\n</script>\n</head>\n<BODY>\n<!-- <div> -->\n<p>a\n<div\n class=\"a>b\">\n<img>\n<div><br/></div>\ntekst</div>\n<p>\n  b\n</body>\n</html>", true),
        "1-18! 2-6! 3-5! 7-17! 10-14 15-16")
    eq("Tags: wcięcia jak bez znaczników, PHP pominięte", ends("<div>\n\t<p>\n\t\ta\n\t</p>\n\t<br>\n</div>\n<?php\nif (\$a <b) {\n  c('<ul>');\n}\n?>\n<ul>\n</ul>", true), "0-5! 1-3! 7-9! 11-12!")
    fun all(t: String, min: Int) = blocks(t).first.all(min).let { (a, b) -> a.indices.joinToString(" ") { "${a[it]}-${b[it]}" } }
    eq("Blocks.all: od ilu ukrytych linii", listOf(1, 4, 7, 15).map { all(js, it) }, listOf("0-15 1-8 2-3 4-7 10-14 12-15 16-20 17-19", "0-15 1-8", "0-15", ""))
    for (m in 1..15) blocks(js).let { (b, n) -> eq("Blocks.tall = all, od $m", (0 until n).filter { b.tall(it, m) }, blocks(js).first.all(m).first.toList()) }
    eq("Blocks: nawias w osobnej linii, #if", ends("int f()\n{\n  a;\n#if X\n  b;\n#endif\n}\nint x;"), "1-6! 3-4")
    eq("Blocks: Ruby i shell", ends("def a\n  b\nend\nif x; then\n  y\nfi\nz"), "0-2! 3-5!")
    eq("Blocks: bez zamknięcia, klamra na końcu linii, bez bloku", listOf("f(\n  a\nb\n", "f {\n  a }\ng\n}", "a {}", "").map(::ends), listOf("0-1", "0-1", "", ""))
    fun heads(mode: String, t: String) = blocks(t).let { (b, n) -> (0 until n).map { l -> b.around(l) { com.code.ide.text.Symbols.declares(mode, b.raw(it, 300)) } }.joinToString(" ") }
    eq("Blocks.around: funkcja przed if, potem klasa, poza nimi najbliższy blok", heads("javascript", js), "-1 0 1 1 1 1 1 1 1 0 0 10 10 10 10 0 -1 16 17 17 16 -1")
    eq("Blocks.around: nazwa nad nawiasem", heads("c", "int f()\n{\n  a;\n}\nx;"), "-1 -1 0 0 -1")
    eq("Blocks.around: komentarz nie jest nagłówkiem", heads("javascript", "/**\n * a\n */\nif (x) {\n  /*\n    b\n  */\n}"), "-1 -1 -1 -1 3 3 3 3")
    eq("Blocks.around: dane – najbliższy blok", heads("json", "{\n  \"a\": {\n    \"b\": 1\n  }\n}"), "-1 0 1 1 0")
    var bad = ""
    repeat(300) { round ->
        val f = com.code.ide.editor.Folds(); var n = 40; val kept = java.util.TreeMap<Int, Int>()
        fun check(what: String) {
            val hidden = BooleanArray(n); for ((a, b) in kept) for (i in a + 1..b) hidden[i] = true
            val rows = com.code.ide.editor.LineRows(n) { 1 }; rows.hide(f.ranges())
            val seen = (0 until n).filter { !hidden[it] }
            val ok = (0 until n).all { (f.over(it) >= 0) == hidden[it] } && generateSequence(0) { f.after(it) }.takeWhile { it < n }.toList() == seen &&
                rows.total() == seen.size.toLong() && seen.indices.all { rows.lineAt(it.toLong()) == seen[it] && rows.before(seen[it]) == it.toLong() }
            if (!ok && bad.isEmpty()) bad = "runda $round: $what"
        }
        fun nest(a: Int, b: Int) { if (b - a < 2) return; val s = a + rnd.nextInt(b - a - 1); val e = s + 1 + rnd.nextInt(b - s - 1); if (rnd.nextInt(4) > 0) { f.add(s, e); kept[s] = e }; nest(s + 1, e + 1); nest(e + 1, b) }
        nest(0, n); check("zwinięte")
        repeat(5) {
            val at = rnd.nextInt(n); val old = 1 + rnd.nextInt(minOf(3, n - at)); val new = 1 + rnd.nextInt(3)
            f.edited(at, old, new); val was = kept.toList(); kept.clear()
            for ((a, b) in was) if (at + old <= a) kept[a + new - old] = b + new - old else if (at > b || at == a && old == 1 && new == 1) kept[a] = b
            n += new - old; check("zmiana $at-$old+$new")
        }
    }
    eq("Folds: po zmianach jak policzone od nowa", bad, "")
    // 10 MB: jedna zagnieżdżona struktura, ekran na końcu – najgorszy przypadek przyklejonego nagłówka
    val big = StringBuilder("[\n"); var k = 0
    while (big.length < 10_000_000) big.append("  {\n    \"id\": ").append(k++).append(",\n    \"tags\": [\n      1\n    ]\n  },\n")
    big.append("  0\n]")
    val t0 = System.nanoTime(); val i = com.code.ide.text.LineIndex.of(big); val t1 = System.nanoTime()
    var top = -1; repeat(5) { top = com.code.ide.text.Blocks(big, i).around(i.count() - 2) { false } }
    val head = (System.nanoTime() - t1) / 5_000_000
    println("   zwijanie, 10 MB, ${i.count()} linii: indeks ${(t1 - t0) / 1_000_000} ms, nagłówek $head ms")
    check("Blocks: 10 MB szybko ($head ms)", top == 0 && head < 200)
    val t2 = System.nanoTime(); val f = com.code.ide.editor.Folds(); com.code.ide.text.Blocks(big, i).all(3).let { (a, b) -> f.set(a, b) }
    val rows = com.code.ide.editor.LineRows(i.count()) { 1 }; rows.hide(f.ranges()); val t3 = System.nanoTime()
    f.open(3); f.edited(3, 1, 2); val t4 = System.nanoTime()
    val html = StringBuilder("<html>\n"); while (html.length < 399_000) html.append("<div>\n<p>a\n<a href=\"x\">b</a>\n</div>\n"); html.append("</html>")
    val h = com.code.ide.text.LineIndex.of(html); val t5 = System.nanoTime(); val end = com.code.ide.text.Blocks(html, h, true).end(0)?.line; val t6 = System.nanoTime()
    println("   zwiń wszystko, 10 MB: ${f.starts().size } bloków ${(t3 - t2) / 1_000_000} ms, zmiana ${(t4 - t3) / 1_000_000} ms; znaczniki 400 KB: ${(t6 - t5) / 1_000_000} ms")
    check("Zwiń wszystko: 10 MB szybko", rows.total() == 1L && (t3 - t2) / 1_000_000 < 1500 && end == h.count() - 1 && (t6 - t5) / 1_000_000 < 300)
}

fun codeView() {
    val S = com.code.ide.syntax.ParserRule.MATCH_TYPE_RULE
    val main = com.code.ide.syntax.ParserRuleSet("t", "MAIN")
    main.addRule(com.code.ide.syntax.ParserRule.createSpanRule(0, "/*", 0, "*/", null, com.code.ide.syntax.Token.COMMENT1, S, false, false, null))
    main.addRule(com.code.ide.syntax.ParserRule.createSpanRule(0, "\"", 0, "\"", null, com.code.ide.syntax.Token.LITERAL1, S, true, false, "\\"))
    val marker = com.code.ide.syntax.TokenMarker().apply { addRuleSet(main) }
    val rnd = java.util.Random(11)
    val parts = listOf("a", "b ", "/*", "*/", "\"", "x\"y", "\n", "\n", "\t", "\n\n")
    fun some(n: Int) = (0 until rnd.nextInt(n)).joinToString("") { parts[rnd.nextInt(parts.size)] }
    fun dump(i: com.code.ide.text.LineIndex) = (0 until i.count()).joinToString { "${i.start(it)}/${i.length(it)}/${i.tabs(it)}/${i.indent(it)}" }
    fun painter(t: CharSequence, i: com.code.ide.text.LineIndex) = com.code.ide.editor.LineColors(marker, t, i, { if (it == 0) null else it }) { _, _ -> }
    var index = ""; var colors = ""; var rows = ""
    repeat(40) { round ->
        val sb = StringBuilder(if (round == 0) "" else (0 until 60).joinToString("") { some(8) })
        val i = com.code.ide.text.LineIndex.of(sb); val c = painter(sb, i)
        val r = com.code.ide.editor.LineRows(i.count()) { 1 + i.length(it) / 3 }
        for (step in 0 until 150) {
            val at = rnd.nextInt(sb.length + 1); val cut = if (rnd.nextInt(3) == 0) rnd.nextInt(minOf(15, sb.length - at + 1)) else 0
            val ins = some(4); val gone = sb.substring(at, at + cut); val had = i.count()
            sb.replace(at, at + cut, ins)
            val change = i.edit(sb, at, gone, ins)
            c.edited(sb, i, change, at - i.start(change.line.coerceAtMost(i.count() - 1)), cut, ins.length)
            val ref = com.code.ide.text.LineIndex.of(sb.toString())
            if (dump(i) != dump(ref)) { index = "runda $round krok $step $at-$cut+[$ins]"; return@repeat }
            r.splice(change.line, change.old, change.new) { 1 + i.length(it) / 3 }
            val all = (0 until i.count()).flatMap { n -> List(1 + i.length(n) / 3) { n } }
            if (had - change.old + change.new != i.count() || r.total() != all.size.toLong() || all.indices.any { r.lineAt(it.toLong()) != all[it] }) rows = "runda $round krok $step"
            val a = rnd.nextInt(i.count()); val b = minOf(i.count() - 1, a + rnd.nextInt(12))
            val shown = (a..b).filter { it == b || rnd.nextInt(4) > 0 }.let { if (a > 0 && rnd.nextBoolean()) listOf(rnd.nextInt(a)) + it else it }   // zwinięte linie i przyklejony nagłówek
            c.show(a, b, shown.toIntArray())
            if (rnd.nextInt(3) == 0) { c.step(); continue }   // zmiana w trakcie liczenia
            var guard = 0; while (c.step()) check(guard++ < 1000)
            val full = painter(sb.toString(), ref); full.show(0, ref.count() - 1); while (full.step()) {}
            for (n in shown) if (!c.tokens(n).contentEquals(full.tokens(n))) { colors = "runda $round krok $step linia $n: ${c.tokens(n)?.toList()} zamiast ${full.tokens(n)?.toList()}"; return@repeat }
        }
    }
    eq("CODEVIEW: LineIndex.edit = zbudowany od nowa", index, "")
    eq("CODEVIEW: LineRows.splice = policzone od nowa", rows, "")
    eq("CODEVIEW: kolory przyrostowe = policzone od nowa", colors, "")
    folds(rnd)
    // pusta ostatnia linia nie ma wpisu w indeksie: pisanie w niej nie zmienia zakresu na ekranie, więc [show] nie jest wołane drugi raz
    for (before in listOf("", "a\n", "a\n\n")) {
        val sb = StringBuilder(before); val i = com.code.ide.text.LineIndex.of(sb); val c = painter(sb, i)
        val line = before.count { it == '\n' }
        c.show(0, line); while (c.step()) {}
        for (ch in "\"x\"") { val at = sb.length; sb.append(ch); val e = i.edit(sb, at, "", ch.toString()); c.edited(sb, i, e, at - i.start(e.line), 0, 1); while (c.step()) {} }
        eq("CODEVIEW: kolor w ostatniej, dotąd pustej linii ${line + 1}", c.tokens(line)?.toList(), listOf(0, 3, com.code.ide.syntax.Token.LITERAL1.toInt()))
    }
}

/** AUD1-10: rdzeń bufora (smali z APK bazy: PieceTable, LineIndex, ChunkedCharSequence) różnicowo względem StringBuilder.
 *  Uruchamiane, gdy run_host_tests.sh dostał BASE_APK (prawdziwe klasy przed stubami); inaczej pominięte. */
fun bufferCore() {
    val rnd = java.util.Random(20261215)
    val alphabet = "ab \n\tżę😀{}"
    fun randomText(n: Int) = buildString { repeat(n) { append(alphabet[rnd.nextInt(alphabet.length)]) } }
    // PieceTable vs StringBuilder: losowe wstawienia i usunięcia, także w środku pary surogatów
    val sb = StringBuilder(randomText(300_000))
    val pt = com.code.ide.text.PieceTable.of(sb.toString())
    val lines = com.code.ide.text.LineIndex.of(sb)
    var ok = true; var linesOk = true; val paste = randomText(70_000)
    for (step in 0 until 400) {
        val start = rnd.nextInt(sb.length + 1)
        // co jakiś czas duże zmiany (osobne bloki): wklejenie, ten sam napis jeszcze raz, usunięcie połowy albo całości
        val len = when { step % 90 == 89 -> sb.length - start; step % 40 == 39 -> (sb.length - start) / 2; else -> minOf(sb.length - start, rnd.nextInt(40)) }
        val ins = if (step % 23 == 22) paste else if (rnd.nextInt(3) == 0) "" else randomText(rnd.nextInt(60))
        val gone = sb.substring(start, start + len)
        sb.replace(start, start + len, ins); pt.replace(start, len, ins)
        lines.edit(sb, start, gone, ins)
        if (step % 9 == 0 || step == 399) {
            ok = ok && pt.length == sb.length && pt.toString() == sb.toString()
            val a = rnd.nextInt(sb.length); val b = minOf(sb.length, a + rnd.nextInt(5000))
            val buf = CharArray(b - a); pt.copy(a, b, buf, 0)
            ok = ok && String(buf) == sb.substring(a, b) && pt.subSequence(a, b).toString() == sb.substring(a, b) && pt[a] == sb[a]
            val ref = com.code.ide.text.LineIndex.of(sb)
            linesOk = linesOk && lines.count() == ref.count() &&
                (0 until ref.count() step 97).all { lines.start(it) == ref.start(it) && lines.length(it) == ref.length(it) && lines.tabs(it) == ref.tabs(it) }
        }
    }
    pt.replace(0, pt.length, paste); check("PieceTable: całość z jednej wstawki bez kopii", pt.toString() === paste && pt.substring(0, paste.length) === paste)
    check("PieceTable = StringBuilder po 400 edycjach (300 Ki znaków)", ok)
    check("LineIndex.edit = LineIndex.of po 400 edycjach", linesOk)
    val tabbed = com.code.ide.text.LineIndex.of("\ta\n\t\tb")
    eq("LineIndex: tabulatory linii", (0..1).map { tabbed.tabs(it) }, listOf(1, 2))
    eq("LineIndex: tabulatory po edycji", tabbed.also { it.edit("\ta\nb\t\n\tc", 3, "\t\tb", "b\t\n\tc") }.let { i -> (0 until i.count()).map { i.tabs(it) } }, listOf(1, 1, 1))
    // krótki tekst: granice linii, koniec pliku, pusty plik; po każdej zmianie wszystkie linie
    val tiny = StringBuilder(); var ti = com.code.ide.text.LineIndex.of(""); var bad = ""
    fun dump(i: com.code.ide.text.LineIndex) = (0 until i.count()).joinToString { "${i.start(it)}/${i.length(it)}/${i.tabs(it)}/${i.indent(it)}" }
    for (step in 0 until 5000) {
        val at = rnd.nextInt(tiny.length + 1); val cut = if (rnd.nextInt(3) == 0) rnd.nextInt(minOf(12, tiny.length - at + 1)) else 0
        val ins = buildString { repeat(rnd.nextInt(4)) { append("x\n\ty"[rnd.nextInt(4)]) } }
        val was = tiny.toString(); tiny.replace(at, at + cut, ins)
        ti.edit(tiny.toString(), at, was.substring(at, at + cut), ins)
        if (dump(ti) != dump(com.code.ide.text.LineIndex.of(tiny.toString()))) { bad = "krok $step: [$was] $at-$cut+[$ins]"; break }
        if (tiny.length > 60) { tiny.setLength(0); ti = com.code.ide.text.LineIndex.of("") }
    }
    eq("LineIndex.edit na granicach linii", bad, "")
    val idx = com.code.ide.text.LineIndex.of("a\nbc\n\nd")
    eq("LineIndex: linie", idx.count(), 4)
    eq("LineIndex: linia offsetu", (0..7).map { idx.lineForOffset(it) }, listOf(0, 0, 1, 1, 1, 2, 3, 3))
    // Chars.get: ta sama treść z PieceTable, SpannableStringBuilder-podobnego GetChars, String i CharSequence
    val src = "0123456789"; val out = CharArray(4)
    for (cs in listOf<CharSequence>(src, StringBuilder(src), com.code.ide.text.PieceTable.of(src), java.nio.CharBuffer.wrap(src))) {
        java.util.Arrays.fill(out, '.'); com.code.ide.text.Chars.get(cs, 3, 6, out, 1)
        eq("Chars.get ${cs.javaClass.simpleName}", String(out), ".345")
    }
    // LargeFileGuard: CR, CRLF i LF → LF, także CRLF rozdzielone na granicy bufora 8192
    fun read(s: String) = LargeFileGuard.readSequence(null, s.toByteArray().inputStream(), s.length.toLong(), "UTF-8", false).toString()
    eq("CRLF → LF", read("a\r\nb\r\n"), "a\nb\n")
    eq("CR → LF", read("a\rb\r"), "a\nb\n")
    eq("CR CR LF", read("a\r\r\nb"), "a\n\nb")
    val edge = "x".repeat(8191) + "\r\n" + "y"
    eq("CRLF na granicy 8192", read(edge), "x".repeat(8191) + "\ny")
    val mixed = (1..5000).joinToString("") { if (it % 3 == 0) "l$it\r\n" else if (it % 3 == 1) "l$it\r" else "l$it\n" }
    eq("mieszane końce linii (duży plik)", read(mixed), mixed.replace("\r\n", "\n").replace('\r', '\n'))
}

/** AUD1-9: modes.bin (apply.py pack_modes) czytany przez ModePack = pliki skompilowane; także skip zwracający 0. */
fun modePack() {
    val pack = java.io.File(System.getProperty("modes.pack") ?: return)
    val bin = java.io.File(System.getProperty("modes.bin"))
    class NoSkip(i: java.io.InputStream) : java.io.FilterInputStream(i) { override fun skip(n: Long) = 0L }
    var bad = 0; var n = 0
    for (f in bin.listFiles()!!) {
        for (noSkip in listOf(false, true)) {
            val s = com.code.ide.syntax.ModePack.open({ if (it == com.code.ide.syntax.ModePack.PACK) pack.inputStream().let { i -> if (noSkip) NoSkip(i) else i } else null }, "modes/${f.name}")
            if (s?.use { it.readBytes() }?.contentEquals(f.readBytes()) != true) bad++
        }
        n++
    }
    check("ModePack: $n trybów = pliki skompilowane", bad == 0 && n > 200) { "różnic: $bad" }
    check("ModePack: brak trybu → null", com.code.ide.syntax.ModePack.open({ if (it == com.code.ide.syntax.ModePack.PACK) pack.inputStream() else null }, "modes/nie-ma.xml") == null)
    val f = bin.listFiles()!!.first { it.name != "catalog" }
    val all = pack.inputStream().use { com.code.ide.syntax.ModePack.readAll(it) }   // tym samym czytnikiem co extensions.bin
    check("ModePack.readAll: wszystkie wpisy = pliki, katalog pierwszy", all.keys.first() == "catalog" && all.size == n &&
        bin.listFiles()!!.all { all[it.name]?.contentEquals(it.readBytes()) == true })
    check("ModePack: bez modes.bin → assets/syntax/modes/…", com.code.ide.syntax.ModePack.open({ if (it == "syntax/modes/${f.name}") f.inputStream() else null }, "modes/${f.name}")?.use { it.readBytes() }?.contentEquals(f.readBytes()) == true)
}

fun updateInfo() {
    val U = com.code.ide.update.UpdateInfo
    eq("kod 2.1.0", U.versionCode("v2.1.0"), 102001000L)
    eq("kod stabilny z v", U.versionCode("v2.2.0"), 102002000L)
    eq("kod: numer bez zer", listOf("4", "4.1", "v4.1.2", "4.0.0").map(U::versionCode), listOf(104000000L, 104001000L, 104001002L, 104000000L))
    eq("tag: zawsze trzy liczby", listOf("4", "4.1", "3.5.0", "4_revision-0123abcd").map { U.tagApiUrl(it).substringAfterLast('/') }, listOf("v4.0.0", "v4.1.0", "v3.5.0", "v4.0.0"))
    eq("numer na ekranie bez zer od 4", listOf("4.0.0", "4.1.0", "4.10.0", "4.0.1", "4", "3.5.0").map(U::short), listOf("4", "4.1", "4.10", "4.0.1", "4", "3.5.0"))
    eq("kod: śmieci", U.versionCode("latest"), null)
    val sha = "ab".repeat(32)
    fun rel(tag: String, body: String, url: String = "https://github.com/TiedWithType/code_ide/releases/download/$tag/Code.IDE.apk",
            size: Long = 900_000, digest: String = "", draft: Boolean = false) =
        org.json.JSONObject().put("tag_name", tag).put("body", body).put("draft", draft)
            .put("assets", org.json.JSONArray().put(org.json.JSONObject().put("name", "Code.IDE.apk")
                .put("browser_download_url", url).put("size", size).put("digest", digest))).toString()
    val st = U.parse(rel("v2.1.0", "Zmiany\r\n- a\n<!-- x -->\nSHA-256: ${sha.uppercase()}", digest = "sha256:$sha"))!!
    eq("stable: nazwa, kod, sha", Triple(st.name, st.code, st.sha256), Triple("2.1.0", 102001000L, sha))
    eq("notatki bez linii technicznych", st.notes, "Zmiany\n- a")
    eq("stable: nazwa niezgodna z kodem", U.parse(rel("v2.1.0", "versionName: 2.2.0", digest = "sha256:$sha")), null)
    eq("szkic odrzucony", U.parse(rel("v2.1.0", "", draft = true, digest = "sha256:$sha")), null)
    eq("obcy adres odrzucony", U.parse(rel("v2.1.0", "", url = "https://example.com/Code.IDE.apk", digest = "sha256:$sha")), null)
    eq("AUD4: zakodowane %2e%2e odrzucone", U.parse(rel("v2.1.0", "", url = "https://github.com/TiedWithType/code_ide/releases/download/%2e%2e/x/Code.IDE.apk", digest = "sha256:$sha")), null)
    eq("AUD4: inny plik w ścieżce odrzucony", U.parse(rel("v2.1.0", "", url = "https://github.com/TiedWithType/code_ide/releases/download/v2.1.0/inny.apk", digest = "sha256:$sha")), null)
    eq("ścieżka z .. odrzucona", U.parse(rel("v2.1.0", "", url = "https://github.com/TiedWithType/code_ide/releases/download/../x/Code.IDE.apk", digest = "sha256:$sha")), null)
    eq("za duży plik odrzucony", U.parse(rel("v2.1.0", "", size = U.MAX_SIZE + 1, digest = "sha256:$sha")), null)
    eq("tag bez wersji i bez versionCode", U.parse(rel("nightly", "", digest = "sha256:$sha")), null)
    eq("AUD3-9: bez SHA-256 brak wydania", U.parse(rel("v2.1.0", "")), null)
    check("hosty pobierania", U.allowedHost("github.com") && U.allowedHost("objects.githubusercontent.com") &&
        U.allowedHost("release-assets.githubusercontent.com") && !U.allowedHost("githubusercontent.com.evil.io") && !U.allowedHost("evilgithub.com") &&
        !U.allowedHost("raw.githubusercontent.com") && !U.allowedHost(null))
    check("newer", U.newer(st, 102000000L) && !U.newer(st, 102001000L))
    // UPD2: ta sama wersja, inny plik (build testowy → wydanie) jest ofertą; ten sam plik, nieczytelny plik i starsze wydanie – nie
    check("UPD2: ten sam kod, inny SHA → oferta", U.offer(st, 102001000L, "cd".repeat(32)))
    check("UPD2: ten sam kod, ten sam SHA (wielkość liter bez znaczenia) → brak", !U.offer(st, 102001000L, sha) && !U.offer(st, 102001000L, sha.uppercase()))
    check("UPD2: ten sam kod, SHA nieznany → brak oferty (fail-safe)", !U.offer(st, 102001000L, null))
    check("UPD2: starsze wydanie niż zainstalowane → brak", !U.offer(st, 102002000L, "cd".repeat(32)))
    check("UPD2: nowsza wersja → oferta bez SHA", U.offer(st, 102000000L, null))
    eq("api stable", U.apiUrl(), "https://api.github.com/repos/TiedWithType/code_ide/releases/latest")
    eq("UPD-FILE: adresy pliku", listOf(U.fileUrl(), U.tagFileUrl("4.1.1_revision-0123abcd")), listOf("latest/download", "download/v4.1.1")
        .map { "https://github.com/TiedWithType/code_ide/releases/$it/update.json" })
    fun read(api: () -> String?, file: () -> String?) = try { U.read("a", "f") { if (it == "a") api() else file() } } catch (e: java.io.IOException) { "! ${e.message}" }
    fun no(m: String): String? = throw java.io.IOException(m)
    eq("UPD-START: plik wydania → bez API", read({ no("niepotrzebne") }) { "plik" }, "plik")
    eq("UPD-START: bez pliku albo bez połączenia z nim → API", listOf(read({ "api" }) { null }, read({ "api" }) { no("sieć") }), listOf("api", "api"))
    eq("UPD-START: brak pliku i 404 API = brak wydania", read({ null }) { null }, null)
    eq("UPD-START: odmowa obu → błąd API", read({ no("HTTP 403") }) { no("sieć") }, "! HTTP 403")
    // prawdziwy plik z apply.py --update-json (to, co CI dołącza do wydania)
    val apk = java.io.File.createTempFile("upd", ".apk").apply { writeText("apk") }
    // najnowsze wydanie w repo – starsze foldery znikają
    val release = java.io.File(System.getProperty("syntax.examples") ?: "", "../../../android").listFiles().orEmpty()
        .filter { Regex("""\d+\.\d+""").matches(it.name) }.maxByOrNull { val (a, b) = it.name.split('.'); a.toInt() * 1000 + b.toInt() }!!
    val (major, minor) = release.name.split('.').map { it.toLong() }
    val md = java.io.File.createTempFile("upd", ".md").apply { writeText("# Zmiany „ż”\n\nversionName: ${release.name}\n") }
    val made = ProcessBuilder("python3", "-I", java.io.File(release, "patches/apply.py").path,
        "--update-json", apk.path, md.path).redirectErrorStream(true).start().inputStream.reader().readText()
    val file = U.parse(made)
    eq("UPD-FILE: update.json → Release", file?.let { listOf(it.name, it.code, it.notes, it.size, it.url.substringAfterLast("download/")) },
        listOf(release.name, 100_000_000 + major * 1_000_000 + minor * 1000, "# Zmiany „ż”", 3L, "v${release.name}.0/Code.IDE.apk"))
    apk.delete(); md.delete()
}

/** TAG2: edycja pary tagów = jedna grupa w historii; undo/redo obejmuje oba tagi naraz, zwykłe zmiany po jednej. */
fun tagUndo() {
    val UG = com.code.ide.text.UndoGroups
    fun doc(t: String) = com.code.ide.document.Document(null, com.code.ide.text.Encoding("UTF8", "x")).also { it.setText(t) }
    doc("").let { d -> val was = d.textVersion(); d.setText("plik"); check("dokument: nowa treść ma inną wersję", d.textVersion() != was) }
    val d = doc("<div></div>")
    val sb = StringBuilder("<div></div>")
    fun edit(start: Int, before: Int, ins: String) { val was = sb.substring(start, start + before); sb.replace(start, start + before, ins); d.textChanged(start, was, ins) }
    UG.current = UG.next()
    edit(4, 0, "x"); edit(11, 0, "x")   // znak w otwierającym i lustro w zamykającym
    edit(5, 0, "y"); edit(13, 0, "y")
    UG.current = 0L
    eq("TAG2: tekst po edycji pary", d.getText(), "<divxy></divxy>")
    val rep = StringBuilder(d.getText())
    val undone = d.undo()
    for (c in undone) rep.replace(c.getStart(), c.getStart() + c.getNewText().length, c.getOldText())
    eq("TAG2: jedno cofnięcie = cztery zmiany obu tagów", undone.size, 4)
    eq("TAG2: po cofnięciu oba tagi jak na początku", rep.toString(), "<div></div>")
    eq("TAG2: bufor dokumentu zgodny z odtworzeniem", d.getText(), rep.toString())
    eq("TAG2: nic więcej do cofnięcia", d.canUndo(), false)
    val redone = d.redo()
    for (c in redone) rep.replace(c.getStart(), c.getStart() + c.getOldText().length, c.getNewText())
    eq("TAG2: jedno ponowienie = cztery zmiany", redone.size, 4)
    eq("TAG2: po ponowieniu oba tagi zmienione", rep.toString(), "<divxy></divxy>")
    eq("TAG2: kursor po undo przy początku edycji", d.getSelectionStart() > 0, true)
    // zwykłe pisanie przed i po grupie nie dołącza do niej; wpisane znaki łączą się jak dotąd
    val e = doc("ab")
    fun ed(start: Int, ins: String) = e.textChanged(start, "", ins)
    ed(2, "c"); ed(3, "d")
    UG.current = UG.next(); ed(0, "<"); UG.current = 0L
    ed(4, "e")
    eq("TAG2: cofnięcie zwykłej zmiany pojedynczo", e.undo().size, 1)
    eq("TAG2: grupa jednoelementowa osobno", e.undo().size, 1)
    eq("TAG2: pisanie łączy się w jeden krok", e.undo().size, 1)
    eq("TAG2: koniec historii", e.canUndo(), false)
    // „*” karty = treść inna niż w pliku, nie „coś się działo”
    val s = doc("ab"); s.saved(s.savePoint())
    val seen = ArrayList<Boolean>()
    fun then(step: () -> Unit) { step(); seen += s.changed() }
    then { s.textChanged(2, "", "c") }; then { s.undo() }; then { s.redo() }
    then { s.saved(s.savePoint()) }; then { s.undo() }; then { s.redo() }
    then { s.textChanged(3, "", "d") }; then { s.undo() }   // znak dopisany po zapisie to osobny krok
    eq("stan zapisany: cofanie i ponawianie", seen.toList(), listOf(true, false, true, false, true, false, true, false))
    seen.clear(); s.saved(s.savePoint()); val during = s.savePoint()
    then { s.textChanged(0, "", "x ") }; then { s.saved(during) }; then { s.undo() }; then { s.detach() }
    eq("stan zapisany: pisanie w trakcie zapisu, plik usunięty", seen.toList(), listOf(true, true, false, true))
    s.saved(s.savePoint()); repeat(101) { s.textChanged(0, "", "y ") }; while (s.canUndo()) s.undo()
    eq("stan zapisany: początek wypadł z historii", s.changed(), true)
}

/** PredictContext: tryb z treści (bez wymuszonej składni i bez trafienia po nazwie). */
fun predictContext() {
    val P = com.code.ide.syntax.PredictContext
    eq("Predict: PHP z funkcjami (nie JavaScript)", P.guess("<?php\nfunction a() { return 1; }\nfunction b() {}\nconst X = 1;\n"), "php")
    eq("Predict: PHP", P.guess("<?php\necho 'x';\n?>\n<div>a</div>"), "php")
    eq("Predict: HTML doctype", P.guess("<!DOCTYPE html>\n<html><body><p>x</p></body></html>"), "html")
    eq("Predict: XML", P.guess("<?xml version=\"1.0\"?>\n<root><item a=\"1\"/></root>"), "xml")
    eq("Predict: JSON", P.guess("{\n  \"name\": \"x\",\n  \"n\": 1\n}"), "json")
    eq("Predict: shebang bash", P.guess("#!/bin/bash\necho hi\nif true; then\n  ls\nfi\n"), "shellscript")
    eq("Predict: Python", P.guess("import os\n\ndef main():\n    print(1)\n\nif __name__ == '__main__':\n    main()\n"), "python")
    eq("Predict: Java", P.guess("package a.b;\n\npublic class X {\n  @Override\n  public String toString() { return \"\"; }\n}"), "java")
    eq("Predict: Kotlin", P.guess("package a.b\n\nfun main() {\n    val x = 1\n}\n"), "kotlin")
    eq("Predict: CSS", P.guess("@media (max-width: 600px) {\n  body {\n    color: red;\n  }\n}"), "css")
    eq("Predict: SQL", P.guess("SELECT id, name FROM users WHERE id = 1;"), "sql")
    eq("Predict: Markdown", P.guess("# Tytuł\n\nTekst z [linkiem](https://x).\n\n## Sekcja\n"), "markdown")
    eq("Predict: diff", P.guess("diff --git a/x b/x\n--- a/x\n+++ b/x\n@@ -1,2 +1,2 @@\n-a\n+b\n"), "diff")
    eq("Predict: zwykły tekst → brak", P.guess("Lista zakupów: mleko, chleb, masło."), null)
    eq("Predict: pusty → brak", P.guess("   \n"), null)
    eq("Predict: tryb spoza katalogu pominięty", P.guess("<?php echo 1;") { it != "php" }, null)
    run {   // cofnięcie rozwiniętego HTML: składnia zgadnięta z treści znika razem z nią
        val MP = com.code.ide.syntax.ModeProvider.instance
        val uf = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as sun.misc.Unsafe
        val ctx = uf.allocateInstance(android.content.ContextWrapper::class.java) as android.content.Context
        val before = MP.getMode("html")
        MP.addMode(com.code.ide.syntax.Mode("html").apply { init(); setTokenMarker(com.code.ide.syntax.TokenMarker()) })
        val d = com.code.ide.document.Document(null, com.code.ide.text.Encoding("UTF8", "x"))
        fun mode(t: String): String? { d.setText(t); d.tokenMarker(ctx); return d.javaClass.getDeclaredField("mMode").apply { isAccessible = true }.get(d)?.toString() }
        val page = "<!DOCTYPE html>\n<html lang=\"en\">\n<head><title>x</title></head>\n<body></body>\n</html>"
        eq("Document: ! → HTML → cofnięte", listOf("!", page, "!", page, page.dropLast(8), "").map(::mode), listOf(null, "html", null, "html", "html", null))
        if (before != null) MP.addMode(before) else MP.removeMode("html")
    }
    run {   // SYN2f: pusta karta użyta ponownie dla otwieranego pliku – stan zgadywania nie może przejść na plik
        val d = com.code.ide.document.Document(null, com.code.ide.text.Encoding("UTF8", "x"))
        fun fld(n: String) = d.javaClass.getDeclaredField(n).apply { isAccessible = true }
        fld("predictedAt").set(d, 40); fld("autoGen").set(d, 3)
        d.setFile(com.code.ide.files.LocalFile(java.io.File("/storage/emulated/0/x/.env")))
        eq("SYN2f: nowy plik → zgadywanie od nowa", fld("predictedAt").get(d), -1)
        eq("SYN2f: nowy plik → bez generacji auto", fld("autoGen").get(d), -1)
        fld("forcedMode").set(d, "html"); fld("predictedAt").set(d, 5)
        d.setFile(com.code.ide.files.LocalFile(java.io.File("/storage/emulated/0/x/a.html")))
        eq("SYN2f: „Zapisz jako” zachowuje ręczny wybór", fld("forcedMode").get(d), "html")
        eq("SYN2f: ręczny wybór – stan bez zmian", fld("predictedAt").get(d), 5)
        d.setFile(com.code.ide.files.LocalFile(java.io.File("/storage/emulated/0/y/a.html")))
        eq("SYN2f: ta sama nazwa – bez resetu", fld("predictedAt").get(d), 5)
        d.resetSyntax(true)
        eq("SYN2f/SYN2e: resetSyntax(true) czyści ręczny wybór", fld("forcedMode").get(d), null)
        eq("SYN2e: resetSyntax → zgadywanie dozwolone", fld("predictable").get(d), true)
    }
    for (re in P.patterns()) {   // ICU (Android) odrzuca nieescapowane } – NoClassDefFoundError PredictContext na telefonie
        var i = 0; var inClass = false; var bad = false
        while (i < re.length) {
            val c = re[i]
            if (c == '\\') { i += 2; continue }
            if (inClass) { if (c == ']') inClass = false }
            else if (c == '[') inClass = true
            else if (c == '{') { val m = Regex("""\{\d+(,\d*)?}""").matchAt(re, i); if (m == null) bad = true else { i += m.value.length; continue } }
            else if (c == '}') bad = true
            i++
        }
        check("Predict: wzorzec zgodny z ICU: $re", !bad)
    }
    eq("Predict: class X {} → JavaScript", P.guess("class MyClass {}"), "javascript")
    eq("Predict: class z konstruktorem → JavaScript", P.guess("class A {\n  constructor(x) { this.x = x; }\n}\n"), "javascript")
    eq("Predict: class z polami typów → TypeScript", P.guess("export class A {\n  private readonly x: number = 1;\n  get(): string { return ''; }\n}\n"), "typescript")
    val more = linkedMapOf(
        "typescript" to "interface Point { x: number; y: number }\ntype Id = string | number;\nexport const make = (p: Point): Id => p.x;\nconst a = 1;\nlet b = 2;\n",
        "javascript" to "const fs = require('fs');\nconst x = 1;\nfunction f(a) { console.log(a); }\nmodule.exports = f;\n",
        "rust" to "use std::io;\n\nfn main() {\n    let mut v = vec![1, 2];\n    println!(\"{:?}\", v);\n}\n",
        "go" to "package main\n\nimport (\n\t\"fmt\"\n)\n\nfunc main() {\n\tx := 1\n\tfmt.Println(x)\n}\n",
        "c#" to "using System;\nnamespace Demo\n{\n    public class P { public int X { get; set; } static void Main() { Console.WriteLine(1); } }\n}\n",
        "swift" to "import Foundation\n\nfunc area(r: Double) -> Double { return r * r }\nvar x = 1\nguard let y = opt else { return }\n",
        "ruby" to "require 'json'\n\nclass Foo < Bar\n  attr_accessor :name\n  def hello\n    puts \"hi\"\n  end\nend\n",
        "lua" to "local M = {}\nlocal function f(t)\n  for k, v in pairs(t) do print(k) end\nend\nreturn M\n",
        "perl" to "#!/usr/bin/perl\nuse strict;\nuse warnings;\nmy \$x = 1;\nprint \"\$x\\n\";\n",
        "r" to "library(ggplot2)\nx <- c(1, 2, 3)\nf <- function(a) {\n  a * 2\n}\n",
        "dart" to "import 'package:flutter/material.dart';\n\nvoid main() {\n  runApp(App());\n}\n",
        "scala" to "import scala.collection.mutable\n\nobject Main extends App {\n  case class P(x: Int)\n  val p = P(1)\n}\n",
        "powershell" to "param(\n  [string]\$Path\n)\nGet-ChildItem \$Path | ForEach-Object { Write-Host \$_ }\nif (\$a -eq 1) { }\n",
        "dockerfile" to "FROM eclipse-temurin:21\nWORKDIR /app\nCOPY . .\nRUN ./gradlew build\nCMD [\"java\", \"-jar\", \"app.jar\"]\n",
        "makefile" to ".PHONY: all clean\n\nall: main.o\n\t\$(CC) \$(CFLAGS) -o app \$^\n\nclean:\n\t\$(RM) *.o\n",
        "toml" to "[package]\nname = \"demo\"\nversion = \"0.1.0\"\n\n[[bin]]\nname = \"demo\"\n",
        "scss" to "\$main: #333;\n@mixin flex { display: flex; }\n.a {\n  color: \$main;\n  &:hover { color: red; }\n}\n",
        "less" to "@main: #333;\n.mixin() { color: red; }\n.a {\n  .mixin();\n  color: @main;\n}\n",
        "graphql" to "query GetUser(\$id: ID!) {\n  user(id: \$id) { name }\n}\n",
        "vue" to "<template>\n  <div class=\"a\">{{ msg }}</div>\n</template>\n\n<script>\nexport default { data() { return { msg: 'x' } } }\n</script>\n",
        "gradle" to "plugins {\n    id 'java'\n}\n\ndependencies {\n    implementation 'a:b:1.0'\n}\n",
        "haskell" to "module Main where\n\nimport Data.List\n\nmain :: IO ()\nmain = print 1\n",
        "elixir" to "defmodule Demo do\n  def hello(name) do\n    IO.puts(name)\n  end\nend\n",
        "clojure" to "(ns demo.core)\n\n(defn hello [x]\n  (println x))\n",
        "batch" to "@echo off\nset NAME=x\ngoto :end\n:end\n",
        "cmake" to "cmake_minimum_required(VERSION 3.20)\nproject(demo)\nadd_executable(demo main.c)\n",
        "latex" to "\\documentclass{article}\n\\usepackage{amsmath}\n\\begin{document}\nx\n\\end{document}\n",
        "protobuf" to "syntax = \"proto3\";\n\nmessage User {\n  string name = 1;\n}\n",
        "smali" to ".class public Lcom/a/B;\n.super Ljava/lang/Object;\n\n.method public constructor <init>()V\n.end method\n",
        "mermaid" to "graph TD\n  A --> B\n",
        "nginx" to "server {\n    listen 80;\n    server_name example.com;\n    location / {\n        proxy_pass http://app;\n    }\n}\n",
    )
    for ((mode, text) in more) eq("Predict: $mode", P.guess(text), mode)
    val big = "x".repeat(10_000) + "<?php"
    eq("Predict: tylko pierwsze 4 KB", P.guess(big), null)
}

/** NAV1: symbole z wyrażeń per tryb (kolejność w pliku, jedna linia = jeden symbol, komentarze pominięte). */
fun symbolsNav1() {
    val S = com.code.ide.text.Symbols
    fun names(mode: String, text: String) = S.find(mode, text).map { "${it.kind}:${it.name}" }
    eq("Symbols kotlin", names("kotlin", "package a\n\nclass Foo {\n    fun bar(x: Int) = x\n    companion object { }\n}\n// fun hidden()\nfun top() {}\nobject Single\ninterface Api\ntypealias Id = String\n"),
        listOf("class:Foo", "fun:bar", "object:Companion", "fun:top", "object:Single", "interface:Api", "typealias:Id"))
    eq("Symbols python", names("python", "class A:\n    def f(self):\n        pass\nasync def g():\n    pass\n# def no():\n"), listOf("class:A", "def:f", "def:g"))
    eq("Symbols markdown", names("markdown", "# Tytuł\ntext\n## Sekcja ##\n```\n# nie (w bloku też liczy się jako nagłówek – bez parsera)\n```\n"),
        listOf("h1:Tytuł", "h2:Sekcja", "h1:nie (w bloku też liczy się jako nagłówek – bez parsera)"))
    eq("Symbols js", names("javascript", "export class Shape {\n  area() {\n    if (x) {\n    }\n  }\n}\nconst f = (a) => a;\nfunction g() {}\n"),
        listOf("class:Shape", "method:area", "function:f", "function:g"))
    eq("Symbols css", names("css", "body { margin: 0; }\n@media (max-width: 1px) {\n  .a > b { }\n}\n"), listOf("rule:body", "at-rule:@media (max-width: 1px)", "rule:.a > b"))
    eq("Symbols sql", names("sql", "create table if not exists users (id int);\nCREATE OR REPLACE VIEW v AS select 1;\n"), listOf("table:users", "view:v"))
    eq("Symbols java", names("java", "public class A {\n    private static int f(int x) {\n        return x;\n    }\n    if (a) {\n}\n"), listOf("class:A", "method:f"))
    eq("Symbols c", names("c++", "#define N 3\nstruct P {\n};\nint main(int argc, char** argv) {\n  if (x) {\n  }\n  return 0;\n}\n"), listOf("macro:N", "struct:P", "function:main"))
    eq("Symbols go", names("go", "package m\nfunc (s *S) Run() {}\nfunc main() {}\ntype S struct{}\n"), listOf("func:Run", "func:main", "type:S"))
    eq("Symbols yaml", names("yaml", "name: x\nitems:\n  - a\nnested:\n  key: v\n"), listOf("key:name", "key:items", "key:nested"))
    eq("Symbols tryb nieznany (ogólne)", names("nieznany", "function a() {}\nclass B\n"), listOf("function:a", "class:B"))
    eq("Symbols pusty tekst", names("kotlin", ""), emptyList<String>())
    val list = S.find("kotlin", "class A {\n    fun b() {}\n        fun c() {}\n}\n")
    eq("Symbols linie i offsety", list.map { it.line to it.offset }, listOf(0 to 6, 1 to 18, 2 to 37))
    eq("Symbols głębokość", S.depths(list).toList(), listOf(0, 1, 2))
    val big = "fun f() {}\n".repeat(20_000)
    val t = System.nanoTime(); val n = S.find("kotlin", big).size
    check("Symbols: limit ${S.MAX_SYMBOLS} przy 20 000 funkcji", n == S.MAX_SYMBOLS) { "$n" }
    check("Symbols: 220 KB w < 2 s", System.nanoTime() - t < 2_000_000_000L)
    var calls = 0
    check("Symbols: przerwanie", S.find("kotlin", big) { ++calls > 10 }.size < 50)
}

/** SYN2: walidacja xmode, katalog JSON, nazwa z pliku. */
fun customModesSyn2() {
    val C = com.code.ide.syntax.CustomModes
    val good = """<?xml version="1.0"?>
<!DOCTYPE MODE SYSTEM "xmode.dtd">
<MODE><PROPS><PROPERTY NAME="lineComment" VALUE="#"/></PROPS>
<RULES IGNORE_CASE="TRUE"><EOL_SPAN TYPE="COMMENT1">#</EOL_SPAN><SEQ_REGEXP TYPE="DIGIT">\d+</SEQ_REGEXP>
<SPAN_REGEXP TYPE="LITERAL1" DELEGATE="x"><BEGIN>&lt;&lt;(\w+)</BEGIN><END>$1</END></SPAN_REGEXP>
<KEYWORDS><KEYWORD1>if</KEYWORD1></KEYWORDS></RULES></MODE>"""
    val ok = C.validate(good.toByteArray())
    check("SYN2: poprawny tryb", ok.ok) { ok.errors.toString() }
    eq("SYN2: liczba RULES", ok.ruleSets, 1)
    val loop = listOf("A", "B", "C").map { com.code.ide.syntax.ParserRuleSet("m", it) }
    for (i in 0..2) loop[i].addRuleSet(loop[(i + 1) % 3])
    check("IMPORT w kółko przez trzy zestawy", try { loop[0].resolveImports(); true } catch (e: StackOverflowError) { false })
    eq("SYN2: PROPERTY", ok.props["lineComment"], "#")
    // własny tryb z DELEGATE do własnego zestawu reguł (tryb jeszcze nie w katalogu) – błąd delegate-invalid na telefonie
    run {
        val uf = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as sun.misc.Unsafe
        val ctx = uf.allocateInstance(android.content.ContextWrapper::class.java) as android.content.Context
        val errs = ArrayList<String>()
        val h = object : com.code.ide.syntax.XModeHandler("demo", ctx) {
            override fun error(what: String, subst: Any?) { errs.add("$what $subst") }
            override fun getTokenMarker(modeName: String): com.code.ide.syntax.TokenMarker? = null
        }
        val xml = "<MODE><RULES><SPAN TYPE=\"LITERAL1\" DELEGATE=\"STRING\"><BEGIN>\"</BEGIN><END>\"</END></SPAN></RULES><RULES SET=\"STRING\" DEFAULT=\"LITERAL1\"><SEQ TYPE=\"KEYWORD4\">$</SEQ></RULES></MODE>"
        javax.xml.parsers.SAXParserFactory.newInstance().newSAXParser().parse(org.xml.sax.InputSource(java.io.StringReader(xml)), h)
        eq("SYN2: DELEGATE do własnego zestawu reguł", errs, emptyList<String>())
    }
    run {   // dopasowanie trybu własnego po nazwie pliku (glob z formularza importu)
        val MP = com.code.ide.syntax.ModeProvider.instance
        val m = com.code.ide.syntax.Mode("demo"); m.setProperty("label", "Demo"); m.setProperty("filenameGlob", "*.demo"); m.init(); MP.addMode(m)
        eq("SYN2: tryb własny po nazwie pliku", MP.getModeForFile("example.demo", "# komentarz")?.getName(), "demo")
        eq("SYN2: tryb własny po ścieżce", MP.getModeForFile("/storage/x/example.demo", "example.demo", null)?.getName(), "demo")
        val g0 = MP.generation
        MP.removeMode("demo")
        check("SYN2c: usunięcie trybu zmienia generację katalogu", MP.generation != g0)
        val g1 = MP.generation; MP.removeMode("demo")
        eq("SYN2c: usunięcie nieistniejącego bez zmiany", MP.generation, g1)
        MP.addMode(com.code.ide.syntax.Mode("demo2").apply { setProperty("filenameGlob", "*.pcss"); init() })
        check("SYN2c: dodanie trybu zmienia generację", MP.generation != g1)
        eq("SYN2c: *.pcss po imporcie", MP.getModeForFile("a.pcss", "")?.getName(), "demo2")
        MP.removeMode("demo2")
    }
    eq("SYN2: zły regex", C.validate("<MODE><RULES><SEQ_REGEXP TYPE=\"DIGIT\">(</SEQ_REGEXP></RULES></MODE>".toByteArray()).errors.size, 1)
    eq("SYN2: zły regex w BEGIN", C.validate("<MODE><RULES><SPAN_REGEXP><BEGIN>[a</BEGIN><END>x</END></SPAN_REGEXP></RULES></MODE>".toByteArray()).ok, false)
    eq("SYN2: zły DIGIT_RE", C.validate("<MODE><RULES DIGIT_RE=\"(\"></RULES></MODE>".toByteArray()).ok, false)
    eq("SYN2: korzeń inny niż MODE", C.validate("<ACTIONS><RULES/></ACTIONS>".toByteArray()).errors, listOf("root"))
    eq("SYN2: bez RULES", C.validate("<MODE><PROPS/></MODE>".toByteArray()).errors, listOf("no_rules"))
    check("SYN2: nie XML", !C.validate("{\"a\":1}".toByteArray()).ok)
    eq("SYN2: pusty", C.validate(ByteArray(0)).errors, listOf("empty"))
    eq("SYN2: za duży", C.validate(ByteArray(C.MAX_BYTES + 1) { ' '.code.toByte() }).errors, listOf("too_big"))
    check("SYN2: deklaracja encji odrzucona", !C.validate("<!DOCTYPE MODE [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><MODE><RULES><SEQ TYPE=\"NULL\">&x;</SEQ></RULES></MODE>".toByteArray()).ok)
    eq("SYN2: nazwa z pliku", C.nameFrom("/sdcard/My Lang.xml"), "my-lang")
    eq("SYN2: nazwa z pliku bez znaków", C.nameFrom("###.xml"), null)
}

/** SYN5: PathGuard po normalizacji – „..” nie wychodzi poza katalog. */
fun pathGuard() {
    val G = com.code.ide.util.PathGuard
    check("PathGuard: plik w katalogu", G.contains("/data/app/x/a.txt", "/data/app/x"))
    check("PathGuard: .. poza katalog", !G.contains("/data/app/x/../y/a.txt", "/data/app/x"))
    check("PathGuard: prefiks tekstu to nie katalog", !G.contains("/data/app/xy/a.txt", "/data/app/x"))
    check("PathGuard: . i .. wewnątrz", G.contains("/data/app/x/./b/../a.txt", "/data/app/x/"))
}

/** PERF1: regexy na oknie linii (LineRegex) – te same tokeny co bez okna, bez kopiowania reszty linii przy każdej próbie. */
fun perf1() {
    val bin = java.io.File(System.getProperty("modes.bin") ?: return)
    val ex = java.io.File(System.getProperty("syntax.examples") ?: return)
    val uf = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as sun.misc.Unsafe
    val ctx = uf.allocateInstance(android.content.ContextWrapper::class.java) as android.content.Context
    val MP = com.code.ide.syntax.ModeProvider.instance
    val cat = java.io.File(System.getProperty("modes.xml"), "catalog").readText()
    val added = ArrayList<String>(); val byFile = HashMap<String, String>()
    for (m in Regex("""<MODE\s+NAME="([^"]+)"[^>]*?\sFILE="([^"]+)"""").findAll(cat)) {
        val n = m.groupValues[1].lowercase(); byFile.putIfAbsent(m.groupValues[2].removeSuffix(".xml"), n)
        if (MP.getMode(n) == null) { MP.addMode(com.code.ide.syntax.Mode(n).apply { setProperty("file", java.io.File(bin, m.groupValues[2]).absolutePath) }); added.add(n) }
    }
    fun marker(n: String) = (MP.getMode(n) ?: error("brak trybu $n")).getTokenMarker(ctx)!!
    fun tokens(mk: com.code.ide.syntax.TokenMarker, text: String): List<String> {
        val out = ArrayList<String>(); var c: com.code.ide.syntax.TokenMarker.LineContext? = null; val seg = com.code.ide.syntax.Segment()
        for (line in text.split('\n')) {
            val h = com.code.ide.syntax.DefaultTokenHandler(); seg.set(line, 0, line.length); c = mk.markTokens(c, h, seg)
            var t = h.getTokens(); while (t != null) { out.add("${t.id}:${t.offset}:${t.length}"); t = t.next }; out.add("|")
        }
        return out
    }
    run {   // 4.6: Python, Ruby… są w Base Syntax – HTML działa bez nich, a po instalacji koloruje je w <script>
        val html = "<script type=\"text/python\">\nif x: pass\n</script><p style=\"color: red\">a</p>"
        val py = MP.getMode("python")!!; val full = tokens(marker("html"), html)
        MP.removeMode("python"); MP.reload(); val without = tokens(marker("html"), html)
        fun lines(t: List<String>) = t.joinToString(" ").split("|")
        check("HTML bez trybu Python: skrypt bez kolorów, reszta bez zmian", lines(full).let { f -> lines(without).let { w -> f[0] == w[0] && f[1] != w[1] && f[2] == w[2] } }) { "$full / $without" }
        MP.addMode(py); MP.reload(); eq("HTML po instalacji trybu Python", tokens(marker("html"), html), full)
    }
    val sample = com.code.ide.theme.ThemeSample.spans(marker("typescript"))
    eq("podgląd motywu: każdy token widoczny", (1 until com.code.ide.theme.ThemeJson.SLOTS).filter { id -> sample.none { it[0] == id } }, emptyList<Int>())
    check("podgląd motywu: linie mieszczą się na telefonie", com.code.ide.theme.ThemeSample.TEXT.lines().all { it.length <= 36 })
    val R = com.code.ide.syntax.LineRegex
    val ext = mapOf("md" to "markdown", "php" to "php", "tsx" to "tsx")
    var files = 0; var bad = 0
    try {
        for (f in ex.listFiles()!!.sortedBy { it.name }) {
            val mode = (if (f.name.contains('-')) f.name.substringBefore('-') else ext[f.extension] ?: continue).let { byFile[mapOf("cpp" to "c++", "csharp" to "c#")[it] ?: it] ?: it }
            val text = f.readText(); val mk = marker(mode)
            R.CHUNK = Int.MAX_VALUE; val exact = tokens(mk, text)
            R.CHUNK = 64; R.WINDOW = 32; R.BUDGET_MS = 60_000; val windowed = tokens(mk, text)
            files++; if (exact != windowed) { bad++; println("  PERF1: $mode ${f.name} różni się") }
        }
    } finally { R.CHUNK = 2048; R.WINDOW = 1024; R.BUDGET_MS = 100 }
    eq("PERF1: okno 64 znaków = bez okna ($files plików przykładów)", bad, 0)
    check("PERF1: przykłady sprawdzone", files >= 30) { files.toString() }
    // długa linia: wejście regexów ograniczone (dotąd reszta linii przy każdej próbie – O(n²) na Androidzie)
    for ((mode, unit) in listOf("javascript" to "var a=function(b,c){if(b>c){return \"x\"+b}else{d[i]=e.f(i,'y',0x1F,1_000)}};",
                                "java" to "public static int foo(String a, int b) { if (a.length() > b) { return 1; } return b * 2; } ",
                                "json" to "{\"key\":\"value\",\"n\":123.5,\"arr\":[1,2,true,null]},")) {
        val line = unit.repeat(20000 / unit.length + 1).substring(0, 20000); val mk = marker(mode)
        tokens(mk, line); val r = mk.regex
        println("  PERF1 $mode 20k: kopiowane znaki ${r.copied} (dotąd ${r.naive}), ponowienia ${r.retries}")
        check("PERF1: $mode 20k znaków – kopiowane ${r.copied} zamiast ${r.naive}", r.copied <= 4L * line.length + r.retries.toLong() * line.length && r.naive > 50L * r.copied) { "${r.copied}/${r.naive}/${r.retries}" }
    }
    // długie liczby i niezamknięte napisy: bez StackOverflowError (wzorce (?:_?[0-9])* i (?:\\.|[^"])* przepisane)
    for ((mode, line) in listOf("javascript" to "1".repeat(20000), "python" to "1".repeat(20000), "typescript" to "1".repeat(20000),
                                "json" to "\"" + "a".repeat(20000), "toml" to "\"" + "a".repeat(20000), "rust" to "1".repeat(20000))) {
        val ok = try { tokens(marker(mode), line); true } catch (e: StackOverflowError) { false }
        check("PERF1: $mode – długa linia bez StackOverflowError", ok)
    }
    // regexy kwadratowe same w sobie (coffeescript, less): linia > okna ma budżet czasu, potem reszta bez reguł regex
    // less na szybkiej maszynie mieści się w budżecie (0 pominięć) – to, że budżet działa, sprawdza coffeescript (prawie wszystkie próby pominięte)
    for ((mode, unit) in listOf("coffeescript" to "a", "less" to "{a")) {
        val line = unit.repeat(10000 / unit.length); val mk = marker(mode)
        val t0 = System.nanoTime(); tokens(mk, line); val ms = (System.nanoTime() - t0) / 1_000_000
        println("  PERF1 $mode 10k patologiczna: $ms ms, pominięte próby ${mk.regex.skipped}")
        check("PERF1: $mode 10k – budżet czasu linii", ms < 1000 && (mk.regex.skipped > 0 || mode == "less")) { "$ms ms, pominięte ${mk.regex.skipped}" }
    }
    for (n in added) MP.removeMode(n)
}

/** AUD-E: ReDoS własnego trybu, Chars.Reader (okno zamiast toString), anulowanie Symbols. */
fun audE() {
    val C = com.code.ide.syntax.CustomModes
    fun mode(re: String) = "<MODE><RULES><SEQ_REGEXP TYPE=\"DIGIT\">$re</SEQ_REGEXP></RULES></MODE>".toByteArray()
    check("AUD-E: (a+)+b odrzucone (ReDoS)", C.validate(mode("(a+)+b")).errors.any { "slow" in it })
    check("AUD-E: (\\w+\\s?)+$ odrzucone", C.validate(mode("(\\w+\\s?)+$")).errors.any { "slow" in it })
    run {   // FIX4: ścieżki-kandydaci z URI obcego dostawcy (weryfikowane treścią na urządzeniu)
        val g = com.code.ide.files.UriBridge::guessPaths
        val ext = "/storage/emulated/0"
        check("FIX4: Files od Google (file:/// w ścieżce)", "/storage/emulated/0/a/x.txt" in g("/1/file:///storage/emulated/0/a/x.txt", ext))
        check("FIX4: FileProvider root/storage", g("/root/storage/emulated/0/x.txt", ext).first() == "/storage/emulated/0/x.txt")
        check("FIX4: FileProvider external_files", "/storage/emulated/0/Download/x.txt" in g("/external_files/Download/x.txt", ext))
        check("FIX4: bez ../ i bez pustej ścieżki", g("/x/../../data/data/a", ext).none { "/../" in it } && g(null, ext).isEmpty())
        check("FIX4: najwyżej 8 kandydatów", g("/" + (1..30).joinToString("/") { "storage" }, ext).size <= 8)
    }
    check("AUD3-A2b: a*a*a*a*b odrzucone (wielomianowy ReDoS)", C.validate(mode("a*a*a*a*b")).errors.any { "slow" in it })
    check("AUD3-A2b: \\s*\\s*\\s*\\s*x odrzucone", C.validate(mode("\\s*\\s*\\s*\\s*x")).errors.any { "slow" in it })
    check("AUD3-A2b: zwykłe regexy z kwantyfikatorami przyjęte", listOf("[a-z]+\\s*=\\s*\\d+", "\\w+(?:\\.\\w+)*\\(", "a*b*c*d", "0x[0-9a-fA-F]+").all { C.validate(mode(it)).ok })
    run {   // audyt 3.0.0: globy trybu
        fun glob(key: String, v: String) = C.validate("<MODE><PROPS><PROPERTY NAME=\"$key\" VALUE=\"$v\"/></PROPS><RULES><SEQ TYPE=\"OPERATOR\">+</SEQ></RULES></MODE>".toByteArray()).errors
        for (key in listOf("filenameGlob", "firstlineGlob")) {
            check("glob: $key (re)(a+)+b odrzucony", glob(key, "(re)(a+)+b").any { "slow" in it })
            check("glob: $key *a*a*a*a*a*b odrzucony", glob(key, "*a*a*a*a*a*b").any { "slow" in it })
            check("glob: $key niepoprawny odrzucony", glob(key, "(re)(a").any { it.startsWith("regex $key") })
            check("glob: $key za długi odrzucony", glob(key, "a".repeat(1001)).isNotEmpty())
            for (ok in listOf("*.{a,b}", "{.env,.env.*,*.env}", "#!*/*python*", "{*&lt;?php*,#!/*php*}", "(re).*\\.(foo|bar)", ""))
                eq("glob: $key $ok przyjęty", glob(key, ok), emptyList<String>())
        }
        val m = com.code.ide.syntax.Mode("x").apply { setProperty("firstlineGlob", "*ab*"); init() }
        check("glob: wbudowany – cała pierwsza linia", m.acceptFirstLine(" ".repeat(600) + "ab"))
        m.setProperty("custom", "1")
        check("glob: własny – pierwsze 512 znaków", m.acceptFirstLine(" ".repeat(500) + "ab") && !m.acceptFirstLine(" ".repeat(600) + "ab"))
    }
    // odwołanie wsteczne wyłącza w Javie zapamiętywanie pętli – wtedy nawraca wykładniczo jak ICU na Androidzie
    "(ab|ab)+c\\1".let { check("audyt 3.0.0: próby z par znaków – $it", C.slowRegex(java.util.regex.Pattern.compile(it), it)) }
    check("AUD-E: zwykły regex przyjęty", C.validate(mode("[0-9]+(?:_[0-9]+)*")).ok)
    eq("AUD-E: heurystyka zagnieżdżonych kwantyfikatorów", listOf("(a+)+b", "(\\d+,?)*x", "(?:a|b+)+c", "((\\w+)?::)*x", "(\\s+\\w+)+", "(?:_[0-9]+)*", "[(a+)]+", "\\(a+\\)+").map { C.nestedQuantifier(it) },
        listOf(true, true, true, false, false, false, false, false))
    System.getProperty("modes.xml")?.let { dir ->
        val t0 = System.nanoTime(); var n = 0
        val slow = java.io.File(dir).listFiles { f -> f.name.endsWith(".xml") }!!.sortedBy { it.name }.filter { f -> n++; C.validate(f.readBytes()).errors.any { "slow" in it } }.map { it.name }
        for (f in slow) for (m in Regex("<(SEQ_REGEXP|EOL_SPAN_REGEXP|BEGIN)[^>]*>(.*?)</\\1>").findAll(java.io.File(dir, f).readText())) {
            val re = m.groupValues[2].replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
            if (C.nestedQuantifier(re)) println("  AUD-E slow? $f: ${re.take(140)}")
        }
        eq("AUD-E: tryby wbudowane bez fałszywego „slow” ($n)", slow, emptyList<String>())
        println("  AUD-E: próba ReDoS $n trybów: ${(System.nanoTime() - t0) / 1_000_000} ms")
    }
    // Chars.Reader: wyszukiwanie przez granicę bloku 8192 w obie strony
    val text = "x".repeat(8190) + "<script>" + "y".repeat(9000) + "</SCRIPT>" + "z".repeat(100)
    val r = com.code.ide.text.Chars.Reader(StringBuilder(text))
    eq("Reader.indexOf przez granicę bloku", r.indexOf("<script>", 0), text.indexOf("<script>"))
    eq("Reader.lastIndexOf bez rozróżniania wielkości", r.lastIndexOf("</script", text.length, ignoreCase = true), text.lowercase().lastIndexOf("</script"))
    eq("Reader.lastIndexOf do pozycji", r.lastIndexOf("<script", 8195, ignoreCase = true), -1)
    eq("Reader.substring", r.substring(8188, 8200), text.substring(8188, 8200))
    eq("LineComments.at: <script> przez granicę bloku", LineComments.at(text, 17200, LineComments.Tokens(null, "<!--", "-->"), LineComments.Tokens(null, "<!--", "-->")).line, "//")
    val big = "a(" + "b".repeat(20000) + ")c"
    eq("matchingBracket bez toString (20k)", com.code.ide.editor.EditorKeyFeatures.matchingBracket(StringBuilder(big), 1), big.length - 2)
    eq("nextOccurrence bez toString", com.code.ide.editor.EditorKeyFeatures.nextOccurrence(StringBuilder("foo " + "x".repeat(9000) + " foo"), 0, 3)?.toList(), listOf(9005, 9008))
    eq("audyt 2.3.0: tryb w UTF-16 odrzucony (filtr encji)", C.validate("<MODE><RULES/></MODE>".toByteArray(Charsets.UTF_16)).errors, listOf("xml: UTF-8"))
    // IMPORT1: odczyt z limitem we wspólnej FileTransferActivity
    val FT = com.code.ide.files.FileTransferActivity
    eq("IMPORT1: bit CREATE nie koliduje z kodami żądań", listOf(0x7e01, 0x7e02, 0x7e03, 0x7e04, 1, 2).all { it < FT.CREATE }, true)
    eq("Symbols: anulowane przed pierwszą regułą", com.code.ide.text.Symbols.find("java", "class A {}\nclass B {}") { true }.size, 0)
}

/** Audyt 3.1.0: poprawki bez zależności od Androida. */
fun audit310() {
    val I = com.code.ide.text.Indents
    eq("wcięcie bloku: Makefile zawsze tabulator", I.unitFor("Makefile", "  "), "\t")
    eq("wcięcie bloku: YAML bez tabulatora", listOf(I.unitFor("yaml", "\t"), I.unitFor("yaml", " "), I.unitFor("java", "\t")), listOf("  ", " ", "\t"))
    eq("wklejanie: wyrównanie co 7 spacji to nie poziomy", I.convert("SELECT a,\n       b,\n       c\nFROM t", " "), "SELECT a,\n       b,\n       c\nFROM t")

    fun add(at: Int, s: String, g: Long = 0) = com.code.ide.text.Change(at, "", s).apply { setGroup(g) }
    check("cofanie: kolejne litery razem", add(0, "a").compatible(add(1, "b")))
    check("cofanie: różne grupy osobno", !add(0, "a", 1).compatible(add(1, "b", 2)))
    fun del(at: Int, s: String, g: Long) = com.code.ide.text.Change(at, s, "").apply { setGroup(g) }
    check("cofanie: usuwanie z różnych grup osobno", !del(1, "b", 1).compatible(del(0, "a", 2)))

    val C = com.code.ide.syntax.CustomModes
    fun span(end: String) = C.validate("<MODE><RULES><SPAN_REGEXP TYPE=\"LITERAL1\"><BEGIN>&lt;&lt;(\\w+)</BEGIN><END REGEXP=\"TRUE\">$end</END></SPAN_REGEXP></RULES></MODE>".toByteArray())
    check("END REGEXP: zły regex odrzucony", !span("(").ok)
    check("END REGEXP: (a+)+b odrzucone", span("(a+)+b").errors.any { "slow" in it })
    check("END REGEXP: odwołanie \$1 przyjęte", span("\\s*\$1").ok)

    val M = com.code.ide.preview.Markdown
    val t0 = System.nanoTime()
    val wide = M.toHtml("|" + "a|".repeat(64) + "\n|" + "-|".repeat(64) + "\n" + "|x|\n".repeat(50_000))
    check("Markdown: 50 tys. krótkich wierszy tabeli bez milionów pustych komórek", wide.length < 20_000_000) { wide.length.toString() }
    M.toHtml("<!--a-->".repeat(50_000) + "x"); M.toHtml("[^a".repeat(50_000))
    check("Markdown: ciąg komentarzy i [^ liniowo", System.nanoTime() - t0 < 5_000_000_000)

    // tekst karty z pliku wymiany, którego już nie ma
    val dir = java.nio.file.Files.createTempDirectory("spill").toFile(); val old = PieceTable.spillDir
    PieceTable.spillDir = dir
    try {
        fun bytes(p: PieceTable) = java.io.ByteArrayOutputStream().also { p.save(java.io.DataOutputStream(it)) }.toByteArray()
        fun back(b: ByteArray) = PieceTable.restore(java.io.DataInputStream(b.inputStream()))
        val saved = bytes(PieceTable.of("x".repeat(3_000_000)))
        check("stan: treść z pliku wymiany", back(saved).let { !it.lost && it.length == 3_000_000 })
        dir.listFiles()!!.forEach { it.delete() }
        check("stan: brak pliku wymiany = treść utracona", back(saved).lost)
        check("stan: pusta karta nie jest utracona", !back(bytes(PieceTable())).lost)
    } finally { PieceTable.spillDir = old; dir.deleteRecursively() }
}

/** 4.2: słowa z kart, słowa kluczowe składni (także osadzonej) i kolejność podpowiedzi. */
fun words() {
    val W = com.code.ide.syntax.Words
    fun find(t: String, others: List<String> = emptyList(), kw: com.code.ide.syntax.KeywordMap? = null, dash: Boolean = false): com.code.ide.syntax.Words.Found {
        val c = t.indexOf('|'); val s = t.removeRange(c, c + 1)
        return W.find(s, W.start(s, c, dash), c, dash, s, others.map { W.collect(it, dash) }, kw)
    }
    fun names(f: com.code.ide.syntax.Words.Found) = f.items.map { it.word }
    eq("słowa: najbliższe najpierw, bez pisanego i bez powtórzeń", names(find("counterFar x x x x counter count co| cost counter")), listOf("cost", "count", "counter", "counterFar"))
    eq("słowa: zgodna wielkość liter przed inną", names(find("Main main_b Ma ma|")), listOf("main_b", "Main"))
    eq("słowa: inne karty po bieżącej", names(find("alpha al|", listOf("alone alpha also", "alto"))), listOf("alpha", "alone", "also", "alto"))
    eq("słowa: najwyżej 8", find("ab|" + (1..20).joinToString("") { " abc$it" }).items.size, 8)
    eq("słowa: polskie litery i minus w CSS", names(find("zażółć zaż|")) + names(find("btn-primary btn-|", dash = true)), listOf("zażółć", "btn-primary"))
    fun at(t: String) = W.start(t.replace("|", ""), t.indexOf('|'), false)
    eq("zamknięta lista wraca po kropce (wybrane console i dalej „.”)", listOf(W.quiet("consoles", 0, 7, 8), W.quiet("console.", 0, 7, 8)), listOf(true, false))
    eq("zamknięta w środku skrótu nie wraca przy kolejnej literze, wraca po skasowaniu słowa", listOf(W.quiet("ul>li", 0, 4, 5), W.quiet("console.lo", 0, 9, 10), W.quiet("x ", 2, 9, 2)), listOf(true, true, false))
    fun one(own: String, words: String, markup: Boolean) = W.merge(own.split(' '), words.split(' '), markup) { it == "x" }.joinToString(" ")
    eq("jeden pasek: w kodzie nazwy przed snippetami, w znacznikach odwrotnie, cały skrót zawsze pierwszy", listOf(one("a x", "1 2 3 4", false), one("a x", "1 2", true), one("a", "1", false)), listOf("x 1 2 3 a 4", "x a 1 2", "1 a"))
    eq("początek słowa: środek słowa, liczba, po znaku, ciąg za długi", listOf(at("ab|c"), at("0x1f|"), at("a.bc|"), at("x".repeat(200) + "|")), listOf(-1, -1, 2, -1))
    val kw = com.code.ide.syntax.KeywordMap(false).apply { for (k in listOf("for", "foreach", "format", "@media", "do")) add(k, 8) }
    find("form fo|", kw = kw).let { f ->
        eq("słowa kluczowe: po słowach, krótsze najpierw", f.items.map { it.word to it.keyword }, listOf("form" to false, "for" to true, "format" to true, "foreach" to true))
        eq("spacja: „fo” nie jest całym słowem", f.complete, false)
    }
    eq("spacja: całe słowo kluczowe i całe słowo z pliku zostają", listOf(find("for|", kw = kw).complete, find("total tot total|").complete), listOf(true, true))
    find("a @me|", kw = kw).items.single().let { eq("słowo kluczowe ze znakiem", it.word to it.start, "@media" to 2) }
    val sql = com.code.ide.syntax.KeywordMap(true).apply { add("SELECT", 8) }
    eq("bez rozróżniania liter: wielkość jak wpisana", names(find("se|", kw = sql)) + names(find("SE|", kw = sql)) + names(find("Se|", kw = sql)), listOf("select", "SELECT", "SELECT"))
    // prawdziwe tryby aplikacji: język w miejscu kursora
    val dir = java.io.File(System.getProperty("modes.bin") ?: return)
    val uf = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as sun.misc.Unsafe
    val app = uf.allocateInstance(android.content.ContextWrapper::class.java) as android.content.Context
    val all = com.code.ide.syntax.ModeProvider.instance
    val added = Regex("""<MODE\s+NAME="([^"]+)"[^>]*?\sFILE="([^"]+)"""").findAll(java.io.File(System.getProperty("modes.xml"), "catalog").readText())
        .map { it.groupValues[1].lowercase() to it.groupValues[2] }.filter { all.getMode(it.first) == null }.toList()
    for ((n, f) in added) all.addMode(com.code.ide.syntax.Mode(n).apply { setProperty("file", java.io.File(dir, f).absolutePath) })
    fun kws(mode: String, text: String): List<String> {
        val c = text.indexOf('|'); val s = text.removeRange(c, c + 1)
        val marker = all.getMode(mode)!!.getTokenMarker(app)!!
        var ctx: com.code.ide.syntax.TokenMarker.LineContext? = null
        var from = 0
        for (l in s.split('\n')) {
            val seg = com.code.ide.syntax.Segment().also { it.set(s, from, l.length) }
            if (c <= from + l.length) {
                val r = W.rulesAt(marker, ctx, seg, c - from) ?: return emptyList()
                val dash = '-' in r.getNoWordSep()
                return W.find(s, W.start(s, c, dash), c, dash, null, emptyList(), r.getKeywords()).items.map { it.word }
            }
            ctx = marker.markTokens(ctx, com.code.ide.syntax.DefaultTokenHandler(), seg)
            from += l.length + 1
        }
        return emptyList()
    }
    for ((mode, text, want) in listOf(
        listOf("javascript", "whi|", "while"), listOf("javascript", "// whi|", null), listOf("javascript", "x = \"whi|", null), listOf("html", "<script>\nfunc|", "function"),
        listOf("html", "<style>\na { backgr|", "background"), listOf("css", "@med|", "@media"), listOf("java", "impl|", "implements")))
        eq("słowo kluczowe w $mode: $text", kws(mode!!, text!!).firstOrNull(), want)
    for ((n, _) in added) all.removeMode(n)
}
