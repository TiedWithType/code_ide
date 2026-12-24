// Rozszerzenia: format motywów i snippetów bez nagłówka, readonly, warstwy snippetów. Uruchamianie: run_host_tests.sh (wołane z HostTests.main).
package com.code.ide.compat

import com.code.ide.emmet.SnippetData
import com.code.ide.emmet.SnippetLayers
import com.code.ide.theme.ThemeJson
import java.util.Random

private const val T = SnippetData.KIND_TEXT
private const val EM = SnippetData.KIND_EMMET

fun extensionData() {
    themeFormat()
    snippetFormat()
    snippetReadonly()
    layersView()
    layersSplit()
    layersMove()
    layersUndo()
    snippetLimits()
    layersRandom()
}

private fun themeFormat() {
    val base = """"background":"#000000","colors":{"NULL":"#FFFFFF"}"""
    check("PLG-T: obcy format i nowsza wersja ignorowane", ThemeJson.parse("""{"format":"x","version":99,$base}""") != null)
    fun flags(s: String) = ThemeJson.parse("{$s$base}")?.let { it.canEdit to it.canCopy }
    eq("THEME-FLAGS: odczyt", listOf("\"canEdit\":true,", "\"canCopy\":false,", "\"canEdit\":\"true\",", "\"readonly\":true,", "\"readonly\":true,\"canCopy\":true,").map(::flags),
        listOf(true to null, null to false, null to null, false to false, false to true))
    val plain = ThemeJson.parse("{$base}")!!
    eq("THEME-FLAGS: domyślnie bez flag", plain.canEdit to plain.canCopy, null to null)
    for (export in listOf(false, true)) {
        val s = ThemeJson.toJson(plain, export)
        check("PLG-T: zapis bez nagłówka i flag ($export)", "format" !in s && "version" !in s && "canEdit" !in s && "canCopy" !in s) { s }
        val ro = ThemeJson.toJson(ThemeJson.Data("R", -1, 0, plain.colors, canEdit = false, canCopy = true), export)
        eq("THEME-FLAGS: round-trip ($export)", ThemeJson.parse(ro)?.let { it.canEdit to it.canCopy }, false to true)
    }
}

private fun snippetFormat() {
    // bez version/format: wystarczy obiekt „snippets”, języki jak w v3
    val p = SnippetData.parse("""{"groups":{"java":["G"]},"snippets":{"java":{"a":{"body":"x","group":"G"}},"html":{"b":"div"}}}""")
    eq("PLG-S: bez nagłówka", listOf(p.skipped, p.data["java", "a"]?.kind, p.data["html", "b"]?.kind, p.data.groupNames("java")), listOf(0, T, EM, listOf("G")))
    eq("PLG-S: nagłówek ignorowany", SnippetData.parse("""{"format":"x","version":99,"snippets":{"java":{"a":"x"}}}""").data.count(), 1)
    // płaskie stare zapisy
    eq("PLG-S: konfiguracja Emmet", SnippetData.parse("""{"html":{"snippets":{"card":"article"}}}""").data["html", "card"]?.body, "article")
    eq("PLG-S: płaska mapa", SnippetData.parse("""{"html":{"card":"article"}}""").data["html", "card"]?.body, "article")
    // rodzaj z folderu rozszerzenia wygrywa
    val src = """{"format":"code-blocks","snippets":{"html":{"a":{"body":"x","kind":"text"}},"java":{"b":"y"}}}"""
    eq("PLG-S: dawny format bloków", SnippetData.parse(src).data["html", "a"]?.kind, T)
    val asEmmet = SnippetData.parse(src, EM)
    eq("PLG-S: kind=emmet", listOf(asEmmet.data["html", "a"]?.kind, asEmmet.data["java", "b"], asEmmet.skipped), listOf(EM, null, 1))
    eq("PLG-S: kind=text", SnippetData.parse("""{"html":{"a":"x"}}""", T).data["html", "a"]?.kind, T)
    // dane z 2.x (v2 i v3 z nagłówkami)
    for (v in listOf(2, 3)) {
        val old = SnippetData.fromStored("""{"format":"code-ide-emmet-snippets","version":$v,"groups":{"css":["Pusta"]},
            "snippets":{"css":{"bx":{"body":"b","group":"G"}},"html":{"h":{"body":"<x>","kind":"text"}}}}""")
        eq("PLG-S: dane 2.x v$v", listOf(old["css", "bx"]?.group, old["html", "h"]?.kind, old.groupNames("css")), listOf("G", T, listOf("G", "Pusta")))
        val s = old.toJson()
        check("PLG-S: zapis bez nagłówka", "format" !in s && "version" !in s && "readonly" !in s) { s }
        eq("PLG-S: round-trip", SnippetData.fromStored(s).toJson(), s)
    }
    eq("PLG-S: round-trip pustych", SnippetData.fromStored(SnippetData().toJson()).count(), 0)
    val many = """{"snippets":{"java":{""" + (0..300).joinToString(",") { "\"k$it\":\"x\"" } + "}}}"
    try { SnippetData.parse(many); check("PLG-S: limit 300", false) } catch (e: SnippetData.FormatException) { eq("PLG-S: limit 300", e.message, "import_fail_many") }
}

private fun snippetReadonly() {
    val d = SnippetData.parse("""{"snippets":{"java":{"a":{"body":"x","group":"G","readonly":true},"b":{"body":"y","group":"G"},"c":{"body":"z","readonly":1}}}}""").data
    eq("PLG-RO: przy wpisie", listOf("a", "b", "c").map { d["java", it]?.readonly }, listOf(true, false, false))
    val all = SnippetData.parse("""{"readonly":true,"snippets":{"java":{"a":"x","b":{"body":"y","readonly":false}}}}""").data
    eq("PLG-RO: cały plik", listOf(all["java", "a"]?.readonly, all["java", "b"]?.readonly), listOf(true, true))
    val flat = SnippetData.parse("""{"readonly":true,"html":{"a":"x"}}""")
    eq("PLG-RO: cały plik, płaski", listOf(flat.skipped, flat.data["html", "a"]?.readonly), listOf(0, true))
    eq("PLG-RO: zapis", SnippetData.fromStored(d.toJson())["java", "a"]?.readonly, true)
    eq("PLG-RO: copy", d.copy()["java", "a"]?.readonly, true)
    eq("PLG-RO: merge", SnippetData().also { it.merge(d, SnippetData.MERGE_KEEP) }["java", "a"]?.readonly, true)
    val r = d.copy().also { it.renameGroup("java", "G", "H") }
    eq("PLG-RO: rename pomija readonly", listOf(r["java", "a"]?.group, r["java", "a"]?.readonly, r["java", "b"]?.group), listOf("G", true, "H"))
    val named = d.copy().also { it.addGroup("java", "G"); it.renameGroup("java", "G", "H") }
    eq("PLG-RO: rename – stara grupa zostaje przy readonly", named.groupNames("java"), listOf("G", "H"))

    eq("PLG-DEL: licznik", d.countGroup("java", "G", T).toList(), listOf(2, 1))
    eq("PLG-DEL: licznik innego rodzaju", d.countGroup("java", "G", EM).toList(), listOf(0, 0))
    eq("PLG-DEL: licznik bez rodzaju", d.countGroup("java", "G", null).toList(), listOf(2, 1))
    for (delete in listOf(true, false)) {
        val x = d.copy().also { it.addGroup("java", "G") }
        eq("PLG-DEL: liczba usuniętych ($delete)", x.deleteGroup("java", "G", delete, T), if (delete) 1 else 0)
        eq("PLG-DEL: readonly zostaje z grupą ($delete)", listOf(x["java", "a"]?.group, x.groupNames("java"), x["java", "b"]?.group), listOf("G", listOf("G"), if (delete) null else ""))
    }
}

private fun data(vararg e: Pair<String, String>, ro: Boolean = false, group: String = "") =
    SnippetData().apply { for ((k, b) in e) put("java", k, b, group, T, ro) }

private fun layer(id: String, d: SnippetData, vararg replaces: String) = SnippetLayers.Layer(id, "Extension $id", d, replaces.map { "java\n$it" }.toSet())

private fun SnippetData.body(k: String) = this["java", k]?.body

private fun layersView() {
    val own = data("a" to "own", "r" to "own")
    val s = SnippetLayers(own, listOf(layer("1", data("a" to "p1", "b" to "p1", "r" to "p1", "s" to "p1"), "r", "s"),
        layer("2", data("b" to "p2", "r" to "p2", "s" to "p2", "c" to "p2"), "s")))
    val e = s.effective
    eq("PLG-L: scal i zastąp", listOf("a", "b", "c", "r", "s").map { e.body(it) }, listOf("own", "p1", "p2", "p1", "p2"))
    eq("PLG-L: pochodzenie", listOf("a", "b", "r", "s", "brak").map { s.origin("java", it)?.id }, listOf(null, "1", "1", "2", null))
    eq("PLG-L: własne nietknięte", listOf(own.count(), own.body("r")), listOf(2, "own"))
    val inc = data("a" to "", "c" to "", "z" to "")
    eq("PLG-L: konflikty", s.conflicts(inc), setOf("java\na", "java\nc"))
    eq("PLG-L: konflikty przy aktualizacji", s.conflicts(inc, "2"), setOf("java\na"))
    val big = SnippetData().apply { for (i in 0 until 300) put("java", "k$i", "x", "", T) }
    eq("PLG-L: bez limitu na sumie", SnippetLayers(big, listOf(layer("1", data("a" to "x")))).effective.count(), 301)
}

private fun layersSplit() {
    fun make() = SnippetLayers(data("o" to "own"), listOf(
        layer("1", data("a" to "A", "b" to "B", "o" to "hidden", group = "G").apply { addGroup("java", "Pusta") }),
        layer("2", data("ro" to "RO", ro = true)), layer("3", data("a" to "shadow"))))
    fun split(edit: (SnippetData) -> Unit): SnippetLayers.Split { val s = make(); return s.split(s.effective.copy().also(edit)) }

    var r = split { }
    eq("PLG-SP: bez zmian", listOf(r.extensions.keys, r.rejected, r.own.toJson()), listOf(emptySet<String>(), emptySet<String>(), make().own.toJson()))
    r = split { it.put("java", "a", "A2", "H", T) }
    eq("PLG-SP: zmiana trafia do warstwy", listOf(r.extensions.keys, r.extensions["1"]?.body("a"), r.extensions["1"]?.get("java", "a")?.group, r.own.body("a")), listOf(setOf("1"), "A2", "H", null))
    r = split { it.remove("java", "a") }
    eq("PLG-SP: usunięcie odsłania", listOf(r.extensions.keys, r.extensions["1"]?.body("a")), listOf(setOf("1"), null))
    r = split { it.remove("java", "o") }
    eq("PLG-SP: usunięcie własnego nie rusza rozszerzenia", listOf(r.extensions.keys, r.own.count()), listOf(emptySet<String>(), 0))
    r = split { it.put("java", "n", "N", "", T) }
    eq("PLG-SP: nowy klucz do własnych", listOf(r.extensions.keys, r.own.body("n")), listOf(emptySet<String>(), "N"))
    r = split { it.remove("java", "b"); it.put("java", "b2", "B", "G", T) }
    eq("PLG-SP: zmiana skrótu w rozszerzeniu", listOf(r.extensions["1"]?.body("b"), r.extensions["1"]?.body("b2"), r.own.body("b2")), listOf(null, "B", null))
    r = split { it.remove("java", "b"); it.put("java", "b2", "inne", "G", T) }
    eq("PLG-SP: skrót i treść → własne", listOf(r.extensions["1"]?.body("b"), r.extensions["1"]?.body("b2"), r.own.body("b2")), listOf(null, null, "inne"))
    r = split { it.remove("java", "b"); it.put("java", "b2", "B", "G", T); it.put("java", "b3", "B", "G", T) }
    eq("PLG-SP: niejednoznaczna zmiana skrótu → własne", listOf(r.own.body("b2"), r.own.body("b3")), listOf("B", "B"))
    for (edit in listOf<(SnippetData) -> Unit>({ it.put("java", "ro", "x", "", T) }, { it.remove("java", "ro") },
            { it.remove("java", "ro"); it.put("java", "ro2", "RO", "", T, true) })) {
        r = split(edit)
        check("PLG-SP: readonly cofnięte", "java\nro" in r.rejected && r.extensions.isEmpty() && r.own.count() == 1) { "${r.rejected} ${r.own.toJson()}" }
    }
    r = split { it.addGroup("java", "Nowa") }
    eq("PLG-SP: nowa pusta grupa do własnych", listOf(r.extensions.keys, r.own.groupNames("java")), listOf(emptySet<String>(), listOf("Nowa")))
    r = split { it.renameGroup("java", "Pusta", "Pusta2") }
    eq("PLG-SP: zmiana nazwy pustej grupy rozszerzenia", listOf(r.extensions.keys, r.extensions["1"]?.groups?.get("java")?.toList(), r.own.groups["java"]?.toList()), listOf(setOf("1"), emptyList<String>(), listOf("Pusta2")))
    r = split { it.deleteGroup("java", "Pusta", true) }
    eq("PLG-SP: usunięcie pustej grupy rozszerzenia", r.extensions["1"]?.groups?.get("java")?.contains("Pusta"), false)
    r = split { it.renameGroup("java", "G", "H") }
    eq("PLG-SP: zmiana nazwy grupy z wpisami", listOf(r.extensions["1"]?.get("java", "a")?.group, r.extensions["1"]?.get("java", "o")?.group, r.own.groupNames("java")), listOf("H", "G", emptyList<String>()))
    val ro = SnippetLayers(SnippetData(), listOf(layer("1", data("a" to "A", ro = true, group = "G").apply { addGroup("java", "G") })))
    r = ro.split(ro.effective.copy().also { it.renameGroup("java", "G", "H"); it.deleteGroup("java", "G", true) })
    eq("PLG-SP: operacje zbiorcze pomijają readonly", listOf(r.extensions.keys, r.own.count(), r.rejected), listOf(emptySet<String>(), 0, emptySet<String>()))
    r = ro.split(ro.effective.copy().also { it.put("java", "a", "A", "H", T, true); it.groups["java"] = java.util.TreeSet(listOf("H")) })
    eq("PLG-SP: grupa readonly bez pustej kopii", listOf(r.extensions.keys, r.own.groupNames("java"), r.rejected), listOf(emptySet<String>(), emptyList<String>(), setOf("java\na")))
}

/** Formularz: przeniesiony wpis zostaje w swojej warstwie także przy jednoczesnej zmianie treści, grupy i języka. */
private fun layersMove() {
    val s = SnippetLayers(data("o" to "own"), listOf(layer("1", data("a" to "A", "o" to "hidden", group = "G")), layer("2", data("ro" to "RO", ro = true))))
    fun move(from: String, mode: String, to: String, body: String, group: String = "") = s.split(
        s.effective.copy().also { it.remove("java", from); it.put(mode, to, body, group, T) }, SnippetLayers.Move("java", from, mode, to))
    var r = move("a", "java", "a2", "inne", "H")
    eq("PLG-MV: skrót, treść i grupa", listOf(r.extensions.keys, r.extensions["1"]?.body("a"), r.extensions["1"]?.body("a2"), r.extensions["1"]?.get("java", "a2")?.group, r.own.count()),
        listOf(setOf("1"), null, "inne", "H", 1))
    r = move("a", "css", "a", "inne")
    eq("PLG-MV: język", listOf(r.extensions["1"]?.body("a"), r.extensions["1"]?.get("css", "a")?.body, r.own.count()), listOf(null, "inne", 1))
    r = move("o", "java", "o2", "own2")
    eq("PLG-MV: własny zostaje własny", listOf(r.extensions.keys, r.own.body("o"), r.own.body("o2")), listOf(emptySet<String>(), null, "own2"))
    r = move("ro", "java", "ro2", "x")
    eq("PLG-MV: readonly", listOf(r.extensions.keys, r.own.count(), r.rejected), listOf(emptySet<String>(), 1, setOf("java\nro", "java\nro2")))
    // rozszerzenie zniknęło, gdy formularz był otwarty: praca użytkownika trafia do własnych, reszta rozszerzenia nie
    r = move("znikniety", "java", "nowy", "x")
    eq("PLG-MV: wpis bez rozszerzenia do własnych", listOf(r.extensions.keys, r.own.body("nowy"), r.own.count()), listOf(emptySet<String>(), "x", 2))
    // własny wpis w grupie znanej z rozszerzenia nie zmienia rozszerzenia
    r = s.split(s.effective.copy().also { it.put("java", "n", "N", "G", T); it.addGroup("java", "G") })
    eq("PLG-MV: wspólna nazwa grupy", listOf(r.extensions.keys, r.own.groupNames("java")), listOf(emptySet<String>(), listOf("G")))
}

/** „Cofnij”: zapis poprzedniej zawartości zmienionych warstw, a nie widoku złożonego (ten przeniósłby wpis rozszerzenia do własnych). */
private fun layersUndo() {
    val s = SnippetLayers(data("x" to "own", "o" to "own"), listOf(layer("1", data("a" to "A", "x" to "P", group = "G").apply { addGroup("java", "G") }, "x"), layer("2", data("a" to "A2", "o" to "O2"))))
    fun apply(at: SnippetLayers, r: SnippetLayers.Split) = SnippetLayers(r.own, at.extensions.map { SnippetLayers.Layer(it.id, it.name, r.extensions[it.id] ?: it.data, it.replaces) })
    fun dump(l: SnippetLayers) = listOf(l.own.toJson()) + l.extensions.map { it.data.toJson() }
    fun check(name: String, edit: (SnippetData) -> Unit, seen: (SnippetLayers) -> List<Any?>, want: List<Any?>) {
        val r = s.split(s.effective.copy().also(edit))
        val after = apply(s, r)
        eq("PLG-UN: $name", seen(after), want)
        eq("PLG-UN: $name – cofnięte", dump(apply(after, s.before(r))), dump(s))
    }
    check("usunięty wpis rozszerzenia odsłania następny", { it.remove("java", "a") }, { listOf(it.effective.body("a"), it.origin("java", "a")?.id) }, listOf("A2", "2"))
    check("usunięty wpis rozszerzenia odsłania własny", { it.remove("java", "x") }, { listOf(it.effective.body("x"), it.origin("java", "x")?.id) }, listOf("own", null))
    check("usunięty własny odsłania rozszerzenie", { it.remove("java", "o") }, { listOf(it.effective.body("o"), it.origin("java", "o")?.id) }, listOf("O2", "2"))
    check("grupa rozszerzenia", { it.deleteGroup("java", "G", true, T) }, { listOf(it.extensions[0].data.count(), it.own.count()) }, listOf(0, 2))
}

private fun snippetLimits() {
    fun many(n: Int) = SnippetData().apply { for (i in 0 until n) put("java", "k$i", "x", "", T) }
    eq("PLG-LIM: liczba", listOf(many(300).limitError(), many(301).limitError()), listOf(null, "err_limit"))
    fun big(n: Int, c: String) = SnippetData().apply { for (i in 0 until n) put("html", "k$i", c.repeat(4096), "", EM) }
    eq("PLG-LIM: rozmiar", listOf(big(60, "x").limitError(), big(64, "x").limitError()), listOf(null, "err_total"))
    // zapis, którego odczyt by nie przyjął (ucieczki w JSON silnika), jest odrzucany od razu
    val quotes = big(40, "\"")
    eq("PLG-LIM: zgodne z odczytem", listOf(quotes.limitError(), SnippetData.fromStored(quotes.toJson()).count()), listOf("err_total", 0))
}

/** Losowo: po rozdzieleniu widok złożony = edytowany (poza cofniętymi i odsłoniętymi), przesłonięte wpisy bez zmian. */
private fun layersRandom() {
    val rnd = Random(3000)
    fun <X> pick(vararg x: X) = x[rnd.nextInt(x.size)]
    fun key() = pick("a", "b", "c", "d", "e", "f")
    fun mode() = pick("java", "css")
    fun group() = pick("", "", "g", "h")
    fun body() = pick("x", "y")
    fun random(n: Int) = SnippetData().apply {
        repeat(rnd.nextInt(n)) { put(mode(), key(), body(), group(), T, rnd.nextInt(5) == 0) }
        if (rnd.nextInt(3) == 0) addGroup(mode(), pick("g", "p", "q"))
    }
    fun sig(e: SnippetData.Entry?) = e?.let { listOf(it.body, it.group, it.kind, it.readonly) }
    fun groupSet(d: SnippetData) = d.groups.flatMap { (m, n) -> n.map { "$m\n$it" } }.toSet()
    var bad = 0
    var first = ""
    repeat(500) { round ->
        val s = SnippetLayers(random(6), List(rnd.nextInt(4)) { i ->
            val d = random(8)
            SnippetLayers.Layer("$i", "P$i", d, d.snippets.flatMap { (m, v) -> v.keys.map { "$m\n$it" } }.filter { rnd.nextBoolean() }.toSet())
        })
        val before = s.effective.copy()
        val e = s.effective.copy()
        repeat(1 + rnd.nextInt(4)) {
            val m = mode()
            val have = e.snippets[m]?.keys?.toList().orEmpty()
            val k = if (have.isEmpty()) key() else have[rnd.nextInt(have.size)]
            val x = e[m, k]
            when (rnd.nextInt(7)) {
                0 -> e.put(mode(), key(), body(), group(), T)
                1 -> e.remove(m, k)
                2 -> if (x != null) { e.remove(m, k); e.put(m, pick("r", "s", "t"), x.body, x.group, x.kind, x.readonly) }
                3 -> e.renameGroup(m, pick("g", "h", "p"), pick("h", "n", "q"))
                4 -> e.deleteGroup(m, pick("g", "h", "p"), rnd.nextBoolean())
                5 -> e.addGroup(m, pick("g", "n"))
                else -> if (x != null) e.put(m, k, x.body, group(), x.kind)
            }
        }
        val r = s.split(e)
        val layers = s.extensions.map { SnippetLayers.Layer(it.id, it.name, r.extensions[it.id] ?: it.data, it.replaces) }
        val after = SnippetLayers(r.own, layers).effective
        val errors = ArrayList<String>()
        fun keys(d: SnippetData) = d.snippets.flatMap { (m, v) -> v.keys.map { m to it } }
        val every = LinkedHashSet(keys(e) + keys(after) + keys(before) + keys(s.own) + s.extensions.flatMap { keys(it.data) })
        for ((m, k) in every) {
            val id = "$m\n$k"
            val origin = s.origin(m, k)
            val want = if (id in r.rejected) sig(before[m, k]) else sig(e[m, k])
            val unveiled = id !in r.rejected && e[m, k] == null && before[m, k] != null
            if (!unveiled && sig(after[m, k]) != want) errors.add("widok $m $k")
            // przesłonięte: każda warstwa poza tą, z której pochodził widoczny wpis
            if (before[m, k] != null) {
                if (origin != null && sig(r.own[m, k]) != sig(s.own[m, k])) errors.add("own $m $k")
                for ((i, p) in s.extensions.withIndex()) if (p !== origin && sig(layers[i].data[m, k]) != sig(p.data[m, k])) errors.add("ukryty ${p.id} $m $k")
            }
        }
        if (r.rejected.isEmpty() && groupSet(after) != groupSet(e)) errors.add("grupy ${groupSet(after)} != ${groupSet(e)}")
        for (p in s.extensions) if (p.id in r.extensions && r.extensions[p.id]!!.toJson() == p.data.toJson() && r.extensions[p.id]!!.groups == p.data.groups) errors.add("niezmieniona warstwa ${p.id}")
        if (errors.isNotEmpty() && bad++ == 0) first = "runda $round: $errors"
    }
    eq("PLG-SP: losowo 500 (błędnych)", bad.toString() + first, "0")
}
