// Testy hosta (JVM, bez urządzenia) czystej logiki Kotlin wydania 2026.12.15.
// Uruchamianie: android/2026-12-15/test/run_host_tests.sh
package com.code.ide.compat

import org.json.JSONObject

private var failures = 0
private var checks = 0

private fun check(name: String, ok: Boolean, detail: () -> String = { "" }) {
    checks++
    if (!ok) { failures++; println("FAIL $name ${detail()}") }
}

private fun <T> eq(name: String, actual: T, expected: T) =
    check(name, actual == expected) { "\n  oczekiwano: $expected\n  jest:       $actual" }

private fun r(a: IntArray) = "${a[0]}..${a[1]}"

fun snippetData() {
    // v1: płaska mapa silnika Emmet (tylko tryby Emmet)
    val v1 = SnippetData.parse("""{"html":{"card":"div.card"},"java":{"x":"y"}}""")
    eq("v1 html", v1.data["html", "card"]?.body, "div.card")
    eq("v1 java odrzucone", v1.data["java", "x"], null)
    eq("v1 pominięte", v1.skipped, 1)
    // v2: grupy, tylko tryby Emmet
    val v2 = SnippetData.parse("""{"format":"code-ide-emmet-snippets","version":2,"groups":{"css":["Moje"]},
        "snippets":{"css":{"bx":{"body":"box-sizing: border-box;","group":"Moje"}},"kotlin":{"f":{"body":"fun"}}}}""")
    eq("v2 css", v2.data["css", "bx"]?.group, "Moje")
    eq("v2 kotlin odrzucony", v2.data["kotlin", "f"], null)
    eq("v2 grupy", v2.data.groupNames("css").contains("Moje"), true)
    // v3: dowolne języki, rodzaj, „*”
    val v3 = SnippetData.parse("""{"format":"code-ide-emmet-snippets","version":3,"snippets":{
        "java":{"psvm":{"body":"public static void main(String[] args) {\n\t${'$'}0\n}"}},
        "*":{"todo":{"body":"// TODO ${'$'}{1:opis}"}},
        "html":{"hdr":{"body":"<header>${'$'}0</header>","kind":"text"},"c":"div.c"},
        "Bad Lang":{"x":"y"}}}""")
    eq("v3 java", v3.data["java", "psvm"]?.kind, SnippetData.KIND_TEXT)
    eq("v3 *", v3.data["*", "todo"]?.isText, true)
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
    check("toJson wersja 3", JSONObject(v3.data.toJson()).optInt("version") == 3)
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
    eq("textBlocks php->html", d.textBlocks(CodeBlocks.languages("php")).containsKey("h"), true)
    eq("codeLanguages", d.codeLanguages().toSet(), setOf("*", "java"))
}

fun codeBlocks() {
    eq("languages tsx", CodeBlocks.languages("TSX"), listOf("tsx", "jsx", "*"))
    eq("languages pusty", CodeBlocks.languages(null), listOf("*"))
    val keys = setOf("psvm", "fun", "!", "sout")
    eq("find koniec", CodeBlocks.find("  psvm", 6, 6, keys), 2 to "psvm")
    eq("find granica słowa", CodeBlocks.find("xpsvm", 5, 5, keys), null)
    eq("find znak niealfanum.", CodeBlocks.find("a!", 2, 2, keys), 1 to "!")
    eq("find zaznaczenie", CodeBlocks.find("fun x", 0, 3, keys), 0 to "fun")
    eq("find zaznaczenie obce", CodeBlocks.find("fun x", 0, 4, keys), null)
    eq("find po kropce", CodeBlocks.find("System.sout", 11, 11, keys), 7 to "sout")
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
    eq("suggest zmienna – pola", sg("log:"), "0 log:\${msg}=?")
    eq("suggest zmienna – wartość", sg("f(log:start"), "2 log:\${msg}=start")
    eq("suggest dwie zmienne", sg("g:3x4"), "0 g:\${a}x\${b}=3|4")
    eq("suggest brak", sg("zzz"), null)
    eq("match zmienna", CodeBlocks.match("  log:a-b", 9, 9, dk)?.let { it.start.toString() + it.key + it.values }, "2log:\${msg}[a-b]")
    eq("find zwykły nadal", CodeBlocks.find("  psvm", 6, 6, dk), 2 to "psvm")
    eq("bind wartości", CodeBlocks.bind("console.log(\"\${msg}\")\$0 \${HOME}", listOf("msg"), listOf("start")), "console.log(\"start\")\$0 \${HOME}")
    eq("bind pola", CodeBlocks.bind("f(\${msg}, \${1:x})\$0", listOf("msg"), null), "f(\${1:msg}, \${2:x})\$0")
    val blocks = mapOf("log:\${msg}" to SnippetData.Entry("console.log(\"\${msg}\");", "", SnippetData.KIND_TEXT))
    val m = CodeBlocks.match("  log:ok", 8, 8, blocks.keys)!!
    eq("render po bind", CodeBlocks.render(CodeBlocks.bind(blocks[m.key]!!.body, listOf("msg"), m.values), "", "\t").text, "console.log(\"ok\");")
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
    var calls = 0
    val marker = object : com.aor.droidedit.highlighting.syntax.TokenMarker() {
        override fun markTokens(prev: LineContext?, handler: com.aor.droidedit.highlighting.syntax.TokenHandler?,
                                line: com.aor.droidedit.highlighting.base.Segment?): LineContext? { calls++; return LineContext() }
    }
    val ctx = com.aor.droidedit.highlighting.syntax.TokenMarker.LineContext()
    val h = object : com.aor.droidedit.highlighting.syntax.TokenHandler {}
    fun seg(n: Int) = com.aor.droidedit.highlighting.base.Segment().apply { count = n }
    check("zwykła linia kolorowana", LongLines.markTokens(marker, ctx, h, seg(LongLines.MAX_HIGHLIGHT)) !== ctx && calls == 1)
    check("długa linia pominięta, kontekst bez zmian", LongLines.markTokens(marker, ctx, h, seg(3_300_000)) === ctx && calls == 1)
}

fun jsonFormat() {
    fun fmt(t: String) = StringBuilder().also { b -> JsonFormat.format(t, "  ") { b.append(it) } }.toString()
    eq("obiekt", fmt("{\"b\":1,\"a\":[true,null,-1.5e3]}"),
       "{\n  \"b\": 1,\n  \"a\": [\n    true,\n    null,\n    -1.5e3\n  ]\n}\n")
    eq("puste i napisy z nawiasami", fmt("[{},[ ],\"a,{\\\"}:\"]"), "[\n  {},\n  [],\n  \"a,{\\\"}:\"\n]\n")
    eq("białe znaki w napisie bez zmian", fmt("{ \"k\" : \" x  y \" }"), "{\n  \"k\": \" x  y \"\n}\n")
    check("poprawny", JsonFormat.valid("[{\"a\":\"]\\\"\"}]"))
    check("niesparowane", !JsonFormat.valid("[{]"))
    check("niezamknięty napis", !JsonFormat.valid("[\"abc"))
    check("JavaScript to nie JSON", !JsonFormat.valid("[1,2].map(x=>x)"))
    check("sama liczba", !JsonFormat.valid("12"))
    check("krótkie linie", !JsonFormat.longestLine("a\n".repeat(50_000), LongLines.MAX_HIGHLIGHT))
    check("długa linia", JsonFormat.longestLine("x".repeat(LongLines.MAX_HIGHLIGHT + 1), LongLines.MAX_HIGHLIGHT))
    check("bez długiej linii – bez formatowania", LongLines.formatJson("{\"a\":1}") == null)
    val big = "[" + (0 until 60_000).joinToString(",") { "{\"id\":$it,\"n\":\"x $it\"}" } + "]"
    val t0 = System.nanoTime(); val out = fmt(big); val ms = (System.nanoTime() - t0) / 1_000_000
    check("duży JSON poprawny po formatowaniu", JsonFormat.valid(out) && !JsonFormat.longestLine(out, 100))
    eq("treść bez białych znaków taka sama", out.filter { !it.isWhitespace() }, big.filter { !it.isWhitespace() })
    println("  JsonFormat: ${big.length} znaków w $ms ms")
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

fun main() {
    for ((name, t) in listOf("SnippetData" to ::snippetData, "CodeBlocks" to ::codeBlocks, "PairRules" to ::pairRules,
                             "FieldRanges" to ::fieldRanges, "LongLines" to ::longLines, "JsonFormat" to ::jsonFormat, "WordCount" to ::wordCount)) {
        try { t() } catch (e: Throwable) { failures++; println("BŁĄD $name: $e"); e.printStackTrace() }
    }
    println(if (failures == 0) "WSZYSTKIE TESTY OK ($checks sprawdzeń)" else "FAIL: $failures z $checks")
    if (failures != 0) kotlin.system.exitProcess(1)
}
