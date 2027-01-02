// Magazyn rozszerzeń: instalacja, konflikty, aktualizacja, zależności, stan, rozszerzenia zintegrowane. Uruchamianie: run_host_tests.sh (wołane z HostTests.main).
package com.code.ide.test

import com.code.ide.extension.ExtensionContent
import com.code.ide.extension.ExtensionEnv
import com.code.ide.extension.ExtensionError
import com.code.ide.extension.ExtensionManifest
import com.code.ide.extension.ExtensionStore
import com.code.ide.extension.ExtensionsEngine
import com.code.ide.extension.IntegratedExtension
import com.code.ide.snippets.SnippetData
import com.code.ide.snippets.SnippetLayers
import com.code.ide.theme.ThemeJson
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private fun zip(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
    ZipOutputStream(out).use { z -> for ((n, t) in files) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
}.toByteArray()

private fun theme(bg: String = "#101010", edit: Boolean? = null) =
    """{"name":"x","background":"$bg","colors":{"NULL":"#ffffff"}${if (edit != null) ",\"allowEdit\":$edit" else ""}}"""

private fun mode(delegate: String? = null) = "<?xml version=\"1.0\"?>\n<MODE><PROPS/><RULES>" +
    (if (delegate == null) "" else "<SPAN TYPE=\"MARKUP\" DELEGATE=\"$delegate\"><BEGIN>[</BEGIN><END>]</END></SPAN>") +
    "<EOL_SPAN TYPE=\"COMMENT1\">#</EOL_SPAN></RULES></MODE>"

fun extensionStore() {
    val root = Files.createTempDirectory("extensions").toFile()
    try {
        val env = ExtensionEnv(setOf("html", "css"), { emptyMap() }, setOf("zastrzezone"), { true }, { { null } })
        val logged = ArrayList<String>()
        fun open(integrated: List<IntegratedExtension> = emptyList()) = ExtensionStore(root, integrated, env) { what, _ -> logged.add(what) }
        var store = open()
        val own = SnippetData().apply { put("html", "card", "div.moja", "", SnippetData.KIND_EMMET) }
        fun extension(name: String, version: String = "1.0", vararg files: Pair<String, String>, fields: String) =
            zip("manifest.json" to """{"name":"$name","author":"Ja","version":"$version",$fields}""", *files)
        fun install(bytes: ByteArray, replace: Boolean = false, keep: Boolean = false) = store.installer.stage(bytes.inputStream(), own).also { store.installer.commit(it, replace, keep) }.content.manifest.id
        fun clean(what: String) = check("$what: brak pozostałości na dysku", root.list().orEmpty().none { it.startsWith(".") }) { root.list().orEmpty().joinToString() }

        // czcionki bez pliku na serwerze: pominięte także po restarcie i na liście motywu
        val f1 = extension("F", files = arrayOf("themes/t.json" to theme().replaceFirst("{", "{\"fonts\":[\"Zła\",\"Dobra\"],")),
            fields = """"fonts":[{"name":"Dobra","source":"google:DM Mono"},{"name":"Zła","source":"google:Nie Ma"},{"name":"Hack 500","source":"nerdfonts:Hack:500"}],"themes":[{"name":"T","source":"t.json"}]""")
        val f = store.installer.stage(f1.inputStream(), own).also { st ->
            eq("czcionki: błąd znany bez sieci", st.content.problems.keys, setOf("fonts/Hack 500"))
            check("czcionki: zostaje coś do instalacji", st.skipFonts(mapOf("Zła" to ExtensionError("font_missing", detail = "google:Nie Ma"))))
            store.installer.commit(st, false, false)
        }.content.manifest.id
        store = open()
        store.find(f)!!.content.let { eq("czcionki: po restarcie", Triple(it.manifest.fonts.keys.toList(), it.themes.values.single().fonts, it.counts["fonts"]), Triple(listOf("Dobra"), listOf("Dobra"), 1)) }
        store.remove(f)
        store.installer.stage(extension("G", fields = """"fonts":[{"name":"Z","source":"google:Nie Ma"}]""").inputStream(), own).let { check("czcionki: nic nie zostaje", !it.skipFonts(mapOf("Z" to ExtensionError("font_missing")))); it.dir.deleteRecursively() }

        // TOOL-TRUST: skrypty działają po zgodzie na tę treść; podpis Code IDE wystarcza, ale nie włącza tego, co użytkownik wyłączył
        fun tool(js: String) = extension("N", files = arrayOf("tools/a.js" to js), fields = """"tools":[{"name":"T","source":"a.js","check":["css"]}]""")
        fun put(js: String, trusted: Boolean) = store.installer.stage(tool(js).inputStream(), own, trusted).also { store.installer.commit(it, false, false) }.content.manifest.id
        val n = put("1", false)
        fun state() = store.find(n)!!.let { Triple(it.runs("T"), it.approved("T"), it.tool("T").on) }
        eq("narzędzie: z pliku ZIP wyłączone", state(), Triple(false, false, false))
        store.setTool(n, "T", true); store.setToolValue(n, "T", "k", listOf("a", "b")); store = open()
        eq("narzędzie: zgoda i ustawienia po restarcie", state() to store.find(n)!!.tool("T").values, Triple(true, true, true) to mapOf("k" to listOf("a", "b")))
        put("1", false); eq("narzędzie: ta sama treść – bez pytania", state(), Triple(true, true, true))
        put("2", false); eq("narzędzie: zmieniona treść czeka na zgodę", state() to store.find(n)!!.tool("T").values.size, Triple(false, false, true) to 1)
        put("3", true); eq("narzędzie: podpis Code IDE", state(), Triple(true, true, true))
        store.setTool(n, "T", false); put("4", true); eq("narzędzie: wyłączone zostaje wyłączone", state(), Triple(false, true, false))
        store.setTool(n, "T", true); store.setEnabled(n, false); eq("narzędzie: rozszerzenie wyłączone", state().first, false)
        store.remove(n); put("1", true); eq("narzędzie: nowa instalacja z podpisem", state().first, true); store.remove(n)

        // skrypty programu (Bun) mają uprawnienia aplikacji: tylko z podpisem; bez nich na dysku spis proponuje pobranie
        fun program(scripts: String) = extension("P", files = arrayOf("tools/launcher.sh" to "echo", "tools/x.js" to "1"), fields = """"tools":[{"name":"P",$scripts"program":{"version":"1","url":"https://github.com/TiedWithType/a/releases/download/b/c.zip","size":1,"unpacked":1,"sha256":"${"a1".repeat(32)}","abi":"arm64-v8a"}}]""")
        val both = """"scripts":["launcher.sh","x.js"],"""
        fun refused(scripts: String, trusted: Boolean) = try { store.installer.stage(program(scripts).inputStream(), own, trusted).dir.deleteRecursively(); null } catch (e: ExtensionError) { e.key }
        eq("program: tylko z podpisem i ze skryptami", listOf(refused(both, false), refused("", true), refused(both, true)), listOf("program", "manifest_bad", null))
        val bun = store.installer.stage(program(both).inputStream(), own, true).also { store.installer.commit(it, false, false) }.content.manifest.id
        fun program() = store.find(bun)!!.let { e -> listOf(e.scripts(e.manifest.tools.getValue("P")).map { it.readText() }, e.complete, e.newer) }
        eq("program: skrypty z rozszerzenia", program(), listOf(listOf("echo", "1"), true, "1.0"))
        File(root, "$bun/content/tools/x.js").delete(); store = open()
        eq("program: brak skryptu – do pobrania jeszcze raz", program(), listOf(emptyList<String>(), false, "0"))
        store.remove(bun)

        // most Termuksa działa z jego uprawnieniami: też tylko z podpisem
        val bridge = extension("T", files = arrayOf("tools/bridge.sh" to "echo"), fields = """"tools":[{"name":"T","terminal":"termux","scripts":["bridge.sh"]}]""")
        fun bridge(trusted: Boolean) = try { store.installer.stage(bridge.inputStream(), own, trusted).dir.deleteRecursively(); null } catch (e: ExtensionError) { e.key }
        eq("terminal Termuksa: tylko z podpisem", listOf(bridge(false), bridge(true)), listOf("program", null))

        // APP-PART: skrypt działający w aplikacji tylko z podpisem, w całości i w znanej wersji; nowsza część nie zastępuje działającej
        fun appPart(api: Any, files: String = "\"emmet.js\"", v: String = "1") = extension("E", v, files = arrayOf("parts/emmet.js" to "1"), fields = """"parts":[{"name":"emmet","api":$api,"files":[$files]}]""")
        fun put(zip: ByteArray, trusted: Boolean) = try { store.installer.stage(zip.inputStream(), own, trusted).let { store.installer.commit(it, false, false) }; null } catch (e: ExtensionError) { e.key }
        eq("część aplikacji: odrzucone", listOf(put(appPart(1), false), put(appPart(2), true), put(appPart(1, "\"emmet.js\",\"b.js\""), true), put(appPart("\"1\""), true), put(appPart(1, "\"a.sh\""), true), put(appPart(1, ""), true)),
            listOf("program", "part", "file_missing", "manifest_bad", "file_type", "manifest_bad"))
        val e = ExtensionManifest.idOf("Ja", "E")
        fun appPart() = store.find(e)?.let { listOf(it.manifest.version, it.complete, File(it.dir, "parts/emmet.js").readText()) }
        eq("część aplikacji: nowsza nie zastępuje", listOf(put(appPart(1), true), put(appPart(2, v = "2"), true), appPart()), listOf(null, "part", listOf("1", true, "1")))
        store.remove(e)
        eq("część aplikacji: nazwa zajęta dla obcego ZIP-a", listOf("Emmet", "help").map { put(zip("manifest.json" to """{"name":"$it","author":"Code IDE","version":"99","themes":[{"name":"T","source":"t.json"}]}""", "themes/t.json" to theme()), false) }, listOf("reserved", "reserved"))

        // konflikt: Scal / Zastąp, własny wpis wraca po wyłączeniu i usunięciu
            val a1 = extension("A", files = arrayOf("snippets/s.json" to "{\"snippets\":{\"html\":{\"card\":\"article.card\",\"nowy\":\"p\"}}}", "themes/t.json" to theme(edit = true)),
            fields = """"snippets":[{"source":"s.json"}],"themes":[{"name":"Nocny","source":"t.json"}]""")
        val staged = store.installer.stage(a1.inputStream(), own)
        eq("magazyn: konflikt wykryty", staged.conflicts, setOf("html\ncard"))
        check("magazyn: przed potwierdzeniem nic nie zainstalowano", store.list().isEmpty()) { "jest" }
        staged.dir.deleteRecursively(); clean("magazyn: anulowanie")
        fun card() = SnippetLayers(own, store.layers()).effective["html", "card"]?.body
        val a = install(a1)
        eq("magazyn: Scal – własny wygrywa", card(), "div.moja")
        eq("magazyn: Scal – nowy wpis widoczny", SnippetLayers(own, store.layers()).effective["html", "nowy"]?.body, "p")
        check("magazyn: usunięcie", store.remove(a)) { "nie" }; clean("magazyn: usunięcie")
        eq("magazyn: po usunięciu pusto", store.layers().size, 0)
        install(a1, replace = true)
        eq("magazyn: Zastąp – rozszerzenie wygrywa", card(), "article.card")
        store = open()
        eq("magazyn: Zastąp przetrwało restart", card(), "article.card")
        store.setEnabled(a, false)
        eq("magazyn: wyłączony – własny wraca", card(), "div.moja")
        store = open(); eq("magazyn: wyłączenie przetrwało restart", store.find(a)?.active, false)
        store.setEnabled(a, true)

        // uszkodzony state.json: rozszerzenie działa ze stanem domyślnym, plik zostaje jako .bad
        val stateFile = File(File(root, a), "state.json"); val saved = stateFile.readText()
        stateFile.writeText("{ucięty")
        store = open()
        eq("magazyn: uszkodzony stan – rozszerzenie nadal włączone", store.find(a)?.active, true)
        eq("magazyn: uszkodzony stan zachowany jako .bad", File(stateFile.path + ".bad").takeIf { it.isFile }?.readText(), "{ucięty")
        check("magazyn: uszkodzony stan zgłoszony", logged.any { it.startsWith("rozszerzenie: stan") }) { logged.joinToString() }
        logged.clear(); File(stateFile.path + ".bad").delete(); stateFile.writeText(saved); store = open()

        // zmiany użytkownika i aktualizacja
        val p = store.find(a)!!
        eq("magazyn: bez zmian użytkownika", p.changes(), 0)
        store.setSnippets(a, p.snippets.copy().apply { put("html", "nowy", "p.moj", "", SnippetData.KIND_EMMET) })
        store.setTheme(a, "Nocny", ThemeJson.parse(theme(bg = "#222222")))
        eq("magazyn: liczba zmian (wpis i motyw)", store.find(a)?.changes(), 2)
        store = open()
        eq("magazyn: zmiana wpisu zapisana", store.find(a)?.state?.snippets?.get("html", "nowy")?.body, "p.moj")
        eq("magazyn: zmiana motywu zapisana", store.find(a)?.themes()?.get("Nocny")?.background, 0xFF222222.toInt())
        val a2 = extension("A", "1.1", "snippets/s.json" to "{\"snippets\":{\"html\":{\"card\":\"article.v2\",\"nowy\":\"p.v2\",\"extra\":\"b\"}}}", "themes/t.json" to theme(edit = true),
            fields = """"snippets":[{"source":"s.json"}],"themes":[{"name":"Nocny","source":"t.json"}]""")
        store.installer.stage(a2.inputStream(), own).let { s ->
            check("aktualizacja: rozpoznana, zmieniona przez użytkownika, nie starsza", s.previous?.id == a && s.edited && !s.downgrade) { "$s" }
            eq("aktualizacja: własna warstwa nie jest konfliktem", s.conflicts, setOf("html\ncard"))
            store.installer.commit(s, replace = true, keepEdits = true)
        }
        val merged = SnippetLayers(own, store.layers()).effective
        eq("aktualizacja z zachowaniem: zmieniony wpis zostaje, reszta nowa", listOf("card", "nowy", "extra").map { merged["html", it]?.body }, listOf("article.v2", "p.moj", "b"))
        eq("aktualizacja z zachowaniem: motyw użytkownika", store.find(a)?.themes()?.get("Nocny")?.background, 0xFF222222.toInt())
        store.installer.stage(a1.inputStream(), own).let { s -> check("aktualizacja: starsza wersja", s.downgrade) { "nie" }; store.installer.commit(s, replace = false, keepEdits = false) }
        // podpis: ostrzeżenie tylko, gdy plik bez podpisu zastępuje podpisane; stan z 4.5 nie ma pola, więc decyduje autor
        eq("podpis: zastąpienie", listOf(true, true, false, false).map { t -> store.installer.stage(a1.inputStream(), own, t).let { s -> s.unsigns.also { store.installer.commit(s, replace = false, keepEdits = false) } } }, listOf(false, false, true, false))
        eq("aktualizacja bez zachowania: czysty stan", store.find(a)?.state?.edited, false)
        store.find(a)!!.let { q ->
            store.setSnippets(a, q.snippets.copy().apply { remove("html", "nowy") })
            eq("magazyn: usunięty wpis to zmiana", store.find(a)?.state?.edited, true)
            store.setSnippets(a, q.snippets.copy())
            eq("magazyn: cofnięcie do oryginału to brak zmian", store.find(a)?.state?.edited, false)
        }
        val part = { n: Int -> "{\"snippets\":{\"text\":{" + (1..12).joinToString { "\"k${n}_$it\":\"" + "x".repeat(16000) + "\"" } + "}}}" }
        val big = try { store.installer.stage(extension("Duży", files = arrayOf("blocks/a.json" to part(1), "blocks/b.json" to part(2)), fields = """"blocks":[{"source":"a.json"},{"source":"b.json"}]""").inputStream(), own); null } catch (e: ExtensionError) { e }
        eq("limit: suma plików z blokami", listOf(big?.key, big?.detail, big?.file), listOf("limit", "snippets_total", "blocks/b.json"))
        eq("aktualizacja: jedno rozszerzenie", store.list().size, 1)
        val night = store.find(a)!!.content.themes.getValue("Nocny")
        store.setTheme(a, "Nocny", ThemeJson.parse(theme(bg = "#222222")))
        eq("motyw rozszerzenia: zmiana zapisana", store.find(a)?.changes(), 1)
        store.setTheme(a, "Nocny", ThemeJson.Data(night.name, night.base, night.background, night.colors.copyOf(), night.author, night.fonts, night.allowEdit))
        eq("motyw rozszerzenia: zapis bez różnic to brak zmian", store.find(a)?.state?.edited, false)
        store.installer.stage(a2.inputStream(), own).let { s ->
            store.setEnabled(a, false); store.installer.commit(s, replace = false, keepEdits = true)
            eq("aktualizacja: wyłączony w trakcie zostaje wyłączony", store.find(a)?.state?.enabled, false); store.setEnabled(a, true)
        }
        store.setTheme(a, "Nocny", null)
        eq("motyw rozszerzenia usunięty z listy", open().find(a)?.themes()?.size, 0)
        // THEME-FLAGS: motyw przestaje być edytowalny – działają kolory z rozszerzenia
        store.installer.stage(a2.inputStream(), own).let { s -> store.installer.commit(s, replace = false, keepEdits = false) }
        store.setTheme(a, "Nocny", ThemeJson.parse(theme(bg = "#222222")))
        store.installer.stage(extension("A", "1.2", "themes/t.json" to theme(bg = "#333333"), fields = """"themes":[{"name":"Nocny","source":"t.json"}]""").inputStream(), own).let { s -> store.installer.commit(s, replace = false, keepEdits = true) }
        eq("motyw bez allowEdit: kolory z rozszerzenia", store.find(a)?.themes()?.get("Nocny")?.background, 0xFF333333.toInt())
        store.setTheme(a, "Nocny", ThemeJson.parse(theme(bg = "#444444"))); store.setTheme(a, "Nocny", null)
        eq("motyw bez allowEdit: bez edycji i usuwania", open().find(a)!!.themes().mapValues { it.value.background }, mapOf("Nocny" to 0xFF333333.toInt()))
        clean("aktualizacje")

        // zależności: B wymaga trybu z A, C wymaga B
        val pa = install(extension("ModA", files = arrayOf("syntax/moda.xml" to mode()), fields = """"syntax":[{"name":"Mod A","source":"moda.xml"}]"""))
        val pb = install(extension("ModB", files = arrayOf("syntax/modb.xml" to mode("moda::MAIN")), fields = """"syntax":[{"name":"Mod B","source":"modb.xml"}]"""))
        val pc = install(extension("ModC", files = arrayOf("syntax/modc.xml" to mode("modb::MAIN")), fields = """"syntax":[{"name":"Mod C","source":"modc.xml"}]"""))
        eq("zależności: wszystkie działają", listOf(pa, pb, pc).map { store.find(it)?.active }, listOf(true, true, true))
        eq("zależności: kto się wyłączy", store.dependents(pa).map { it.id }.toSet(), setOf(pb, pc))
        store.installer.stage(extension("ModA", "1.5", "snippets/s.json" to "{\"snippets\":{\"html\":{\"q\":\"p\"}}}", fields = """"snippets":[{"source":"s.json"}]""").inputStream(), own).let { d ->
            eq("zależności: aktualizacja bez trybu wyłączy inne", store.dependents(d).map { it.id }.toSet(), setOf(pb, pc)); d.dir.deleteRecursively()
        }
        store.installer.stage(extension("ModA", "1.5", "syntax/moda.xml" to mode(), fields = """"syntax":[{"name":"Mod A","source":"moda.xml"}]""").inputStream(), own).let { d ->
            eq("zależności: aktualizacja z trybem nikogo nie wyłącza", store.dependents(d).size, 0); d.dir.deleteRecursively()
        }
        store.remove(pa)
        eq("zależności: łańcuch wyłączony", listOf(pb, pc).map { store.find(it)?.active }, listOf(false, false))
        eq("zależności: powód", store.find(pb)?.flags?.missing, setOf("moda"))
        store.installer.stage(extension("ModD", files = arrayOf("syntax/modd.xml" to mode("moda::MAIN")), fields = """"syntax":[{"name":"Mod D","source":"modd.xml"}]""").inputStream(), own).let { d ->
            eq("zależności: ostrzeżenie przed instalacją", store.missing(d), setOf("moda")); d.dir.deleteRecursively()
        }
        store.setEnabled(pc, false)
        install(extension("ModA", "2", "syntax/moda.xml" to mode(), fields = """"syntax":[{"name":"Mod A","source":"moda.xml"}]"""))
        eq("zależności: powrót włącza tylko te, których nie wyłączono ręcznie", listOf(pb, pc).map { store.find(it)?.active }, listOf(true, false))
        // EXT-ID: zależności po id (autor i nazwa)
        val body = arrayOf("snippets/s.json" to "{\"snippets\":{\"html\":{\"q\":\"p\"}}}"); val list = """"snippets":[{"source":"s.json"}]"""
        fun need(name: String, vararg on: String) = extension(name, files = body, fields = list + ""","requires":[${on.joinToString { "{\"name\":\"$it\"}" }}]""")
        fun refused(zip: ByteArray) = try { store.installer.stage(zip.inputStream(), own).dir.deleteRecursively(); "" } catch (e: ExtensionError) { e.key + " " + e.detail }
        eq("EXT-ID: bez zależności nie ma instalacji", refused(need("Need2", "Need1")), "requires Need1")
        val n1 = install(extension("Need1", files = body, fields = list)); val n2 = install(need("Need2", "need1")); val n3 = install(need("Need3", "Need2"))
        eq("EXT-ID: działają i zapisane w manifeście", listOf(n1, n2, n3).map { open().find(it)?.active } to open().find(n2)?.manifest?.needs?.map { it.id }, listOf(true, true, true) to listOf(n1))
        eq("EXT-ID: kto się wyłączy", store.dependents(n1).map { it.id }.toSet(), setOf(n2, n3))
        store.setEnabled(n1, false)
        eq("EXT-ID: wyłączenie zależności", listOf(n2, n3).map { store.find(it)!!.run { active to lacks } }, listOf(false to (listOf("need1") to emptySet<String>()), false to (listOf("Need2") to emptySet())))
        eq("EXT-ID: wyłączona zależność nie wystarcza", refused(need("Need4", "Need1")), "requires Need1")
        store.setEnabled(n1, true)
        eq("EXT-ID: włączenie przywraca zależne", listOf(n2, n3).map { store.find(it)?.active }, listOf(true, true))
        eq("EXT-ID: samo siebie", refused(need("Need5", "NEED5")), "manifest_bad requires")
        fun oldest(v: String) = extension("Min", files = body, fields = """$list,"minApp":"$v"""")
        eq("EXT-MINAPP: za stara aplikacja, zła wersja", listOf(refused(oldest("999")), refused(extension("Min", fields = """"tools":7,"minApp":"999"""")), refused(oldest("x"))), listOf("app 999", "app 999", "manifest_bad minApp"))
        eq("EXT-MINAPP: zapisane", store.find(install(oldest("4.7")).also { ids -> eq("EXT-MINAPP: w JSON", ExtensionManifest.parse(store.find(ids)!!.manifest.toJson()).minApp, "4.7") })?.manifest?.minApp, "4.7")
        listOf(n1, n2, n3).forEach { store.remove(it) }
        install(extension("ModA", "3", "syntax/moda.xml" to mode(), fields = """"syntax":[{"name":"Mod A","source":"moda.xml"}]"""))
        check("składnia: aktualizacja nie koliduje sama ze sobą", store.find(pa)?.manifest?.version == "3") { "wersja" }
        val taken = try { store.installer.stage(extension("Inny", files = arrayOf("syntax/moda.xml" to mode()), fields = """"syntax":[{"name":"X","source":"moda.xml"}]""").inputStream(), own); null } catch (e: ExtensionError) { e }
        eq("składnia: nazwa zajęta przez inne rozszerzenie", taken?.key to taken?.detail, "mode_taken" to "ModA")
        clean("odrzucone rozszerzenie")

        val g = store.generation; store.invalidate()
        check("generacja rośnie po unieważnieniu", store.generation > g) { "$g" }

        // globy z PROPS: po instalacji i po restarcie te same
        val globMode = mode().replace("<PROPS/>", "<PROPS><PROPERTY NAME=\"filenameGlob\" VALUE=\"*.{gg,hh}\"/></PROPS>")
        val pg = install(extension("Globy", files = arrayOf("syntax/gg.xml" to globMode, "syntax/bez.xml" to mode()), fields = """"syntax":[{"name":"GG","source":"gg.xml"},{"name":"Bez","source":"bez.xml"}]"""))
        for (what in listOf("instalacja", "restart")) {
            eq("globy: $what", store.find(pg)?.content?.globs, mapOf("gg" to ("*.{gg,hh}" to ""), "bez" to ("" to "")))
            store = open()
        }
        store.remove(pg)

        // przerwana aktualizacja: poprzednia wersja wraca; niedokończona instalacja znika
        File(root, pa).renameTo(File(root, ".old-$pa")); File(root, ".tmp-x/content").mkdirs()
        store = open()
        check("przerwana aktualizacja: poprzednia wersja przywrócona", store.find(pa)?.active == true) { "brak" }
        clean("przerwana aktualizacja")
        File(File(root, pb), "content/manifest.json").writeText("{")
        store = open()
        check("uszkodzone rozszerzenie: pominięte, reszta działa, wpis w logu", store.find(pb) == null && logged == listOf("rozszerzenie: odczyt") && store.find(pa) != null && File(root, pb).isDirectory) { "nie" }

        // zintegrowany: nieusuwalny, zawsze włączony, motywy bez allowEdit – bez zmian
        val m = ExtensionManifest("Code IDE Themes", "Code IDE", "3.0", "", mapOf("Sys" to "s.json"), emptyMap(), emptyMap(), emptyMap(), emptyMap())
        val sys = IntegratedExtension(ExtensionContent(m, mapOf("Sys" to ThemeJson.parse(theme())!!), emptyMap(), emptySet(), mapOf("themes" to 1))) { throw IOException(it) }
        store = open(listOf(sys))
        eq("zintegrowany: pierwszy na liście", store.list().first().id, m.id)
        eq("zintegrowany: nie do usunięcia", store.remove(m.id), false)
        store.setTheme(m.id, "Sys", ThemeJson.parse("""{"background":"#ff0000","colors":{"NULL":"#ffffff"},"fonts":["DM Mono"]}"""))
        store.find(m.id)!!.themes().getValue("Sys").let { t ->
            check("bez allowEdit: kolory i czcionka bez zmian", t.background == 0xFF101010.toInt() && t.fonts.isEmpty() && store.find(m.id)!!.changes() == 0) { "$t" }
        }
        store.setTheme(m.id, "Sys", null)
        eq("bez allowEdit: motywu nie da się usunąć osobno", store.find(m.id)?.themes()?.size, 1)
        eq("EXT-FLAGS: wbudowany", store.find(m.id)!!.flags.run { listOf(builtin, enabled, types) }, listOf(true, true, setOf("themes")))
        store.setEnabled(m.id, false)
        eq("wbudowany: zostaje włączony", listOf(store, open(listOf(sys))).map { it.find(m.id)?.active }, listOf(true, true))
    } finally { root.deleteRecursively() }
}

/** Rozszerzenia wbudowane z repo (assets/extensions), odwołania i wybór czcionek. */
fun integratedExtensions() {
    val dir = File(System.getProperty("syntax.examples") ?: return, "../../extensions")
    val files = dir.walkTopDown().filter { it.isFile }.associate { it.relativeTo(dir).invariantSeparatorsPath to it.readBytes() }
    val all = ExtensionsEngine.integrated(files).associateBy { it.content.manifest.name }
    eq("wbudowane: tylko motyw domyślny", all.keys, setOf("Code IDE"))
    val themes = all.getValue("Code IDE").content
    check("wbudowane: autor i znacznik", all.values.all { it.content.manifest.author == "Code IDE" })
    check("wbudowane: motywy bez edycji, do kopiowania", themes.themes.keys == setOf("Tokyo Night") && themes.themes.values.all { it.allowEdit == null })
    check("motyw domyślny: jeden z wbudowanych", ExtensionsEngine.parseRef(com.code.ide.theme.ThemeRef.APP)?.let { (id, key) -> id == themes.manifest.id && key in themes.themes } == true)
    val repo = File(dir, "../../extensions")
    for ((path, keys) in listOf("themes/theme-collection" to listOf("Material You", "Material Design", "Catppuccin Mocha", "One Dark"), "fonts/google-fonts-pack" to listOf("DM Mono", "Space Mono"), "fonts/nerd-fonts-pack" to listOf("Fantasque Sans Mono"))) {
        val m = ExtensionManifest.parse(File(repo, "$path/manifest.json").readText())
        check("EXT-SPLIT: $path ma to, co wyszło z APK", m.themes.keys.containsAll(keys) || m.publicFonts.keys.containsAll(keys))
    }
    fun json(f: File) = org.json.JSONObject(f.readText())
    val poor = (File(repo, "themes/theme-collection/themes").listFiles()!!.toList() + File(dir, "themes/themes/01.json")).flatMap { f ->
        val t = ThemeJson.parse(f.readText())!!
        t.colors.filter { it != 0 }.map { com.code.ide.util.CssColor.contrast(it, t.background) }.filter { it < 4.49 }.map { "${f.name} $it" }
    }
    eq("motywy: każdy kolor czytelny na tle (4,5:1)", poor, emptyList<String>())
    // skrót bloku nie może być słowem, które podpowiada też sam język
    val common = "console document window log map filter test print println main list value data self this from self exit usage note todo".split(' ')
    val blocks = json(File(repo, "snippets/snippet-library/blocks/code-blocks.json")).getJSONObject("snippets")
    val clash = blocks.keys().asSequence().toList().flatMap { lang ->
        val mode = listOf(File(repo, "syntax/base-syntax/syntax/$lang.xml"), File(dir, "../syntax/modes/$lang.xml")).firstOrNull { it.exists() }?.readText().orEmpty()
        val words = Regex("<([A-Z]+[1-4]?)>([\\w-]+)</\\1>").findAll(mode).map { it.groupValues[2].lowercase() }.toSet() + common
        blocks.getJSONObject(lang).keys().asSequence().map { it.split(':', '<', '.')[0] }.filter { it.lowercase() in words }.map { "$lang $it" }.toList()
    }
    eq("bloki: skróty bez kolizji ze słowami języka", clash, emptyList<String>())
    check("wbudowane: brak pliku = błąd", try { ExtensionsEngine.integrated(files - "themes/themes/01.json"); false } catch (e: java.io.FileNotFoundException) { true })

    val ref = ExtensionsEngine.ref("jan-moje", "A/B mono")
    eq("odwołanie: tam i z powrotem", ExtensionsEngine.parseRef(ref), "jan-moje" to "A/B mono")
    eq("EXT-MANIFEST2: wpis w pliku i w aplikacji", listOf("@google/Lora:700", "@NerdFonts/Hack", "google:Lora", "lora.ttf").map { com.code.ide.fonts.GoogleFonts.entry(it)?.let { e -> e to com.code.ide.fonts.GoogleFonts.source(e) } },
        listOf("google:Lora:700" to "@google/Lora:700", "nerdfonts:Hack" to "@nerdfonts/Hack", "google:Lora" to "@google/Lora", null))
    eq("odwołanie: niepoprawne", listOf(null, "", "extension:", "extension:x", "extension:/k", "extension:x/", "custom:x/y").map { ExtensionsEngine.parseRef(it) }.toSet(), setOf(null))

    val m = ExtensionManifest("P", "Ja", "1", "", mapOf("T" to "t.json"), mapOf("Plik" to "a.ttf", "Zdalna" to "google:Fira Code:500", "Wolna" to "b.ttf"), emptyMap(), emptyMap(), emptyMap())
    val t = ThemeJson.parse("""{"background":"#000000","colors":{"NULL":"#ffffff"},"fonts":["Plik","Zdalna"]}""")!!
    val c = ExtensionContent(m, mapOf("T" to t), emptyMap(), emptySet(), emptyMap())
    eq("EXT-FONT: nazwa i wpis czcionki → klucz", listOf("wolna", "google:Fira Code:500", "google:Fira Code", "b.ttf").map { ExtensionsEngine.fontKey(m.fonts, it) }, listOf("Wolna", "Zdalna", null, null))
    val root = Files.createTempDirectory("wbud").toFile()
    try {
        val p = ExtensionStore(root, listOf(IntegratedExtension(c) { throw IOException(it) }), ExtensionEnv(emptySet(), { emptyMap() }, emptySet(), { true }, { { null } })).list().single()
        eq("czcionki motywu: plik, Google, wbudowana", listOf("Plik", "Zdalna", "Fantasque").map { ExtensionsEngine.themeFont(p, it) }, listOf(ExtensionsEngine.ref(p.id, "Plik"), "google:Fira Code:500", "Fantasque"))
    } finally { root.deleteRecursively() }
}
