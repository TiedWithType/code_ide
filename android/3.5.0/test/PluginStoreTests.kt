// Magazyn pluginów: instalacja, konflikty, aktualizacja, zależności, stan, pluginy zintegrowane. Uruchamianie: run_host_tests.sh (wołane z HostTests.main).
package com.code.ide.compat

import com.code.ide.emmet.SnippetData
import com.code.ide.emmet.SnippetLayers
import com.code.ide.plugin.PluginContent
import com.code.ide.plugin.PluginEnv
import com.code.ide.plugin.PluginError
import com.code.ide.plugin.PluginManifest
import com.code.ide.plugin.PluginStore
import com.code.ide.plugin.Plugins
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

private fun theme(readonly: Boolean = false, bg: String = "#101010") =
    """{"name":"x","background":"$bg","colors":{"NULL":"#ffffff"}${if (readonly) ",\"readonly\":true" else ""}}"""

private fun mode(delegate: String? = null) = "<?xml version=\"1.0\"?>\n<MODE><PROPS/><RULES>" +
    (if (delegate == null) "" else "<SPAN TYPE=\"MARKUP\" DELEGATE=\"$delegate\"><BEGIN>[</BEGIN><END>]</END></SPAN>") +
    "<EOL_SPAN TYPE=\"COMMENT1\">#</EOL_SPAN></RULES></MODE>"

fun pluginStore() {
    val root = Files.createTempDirectory("pluginy").toFile()
    try {
        val env = PluginEnv(setOf("html", "css"), { emptyMap() }, setOf("DM Mono"), setOf("zastrzezone"), { true }, { { null } })
        val logged = ArrayList<String>()
        fun open(integrated: List<PluginStore.Integrated> = emptyList()) = PluginStore(root, integrated, env) { what, _ -> logged.add(what) }
        var store = open()
        val own = SnippetData().apply { put("html", "card", "div.moja", "", SnippetData.KIND_EMMET) }
        fun plugin(name: String, version: String = "1.0", vararg files: Pair<String, String>, fields: String) =
            zip("manifest.json" to """{"name":"$name","author":"Ja","version":"$version",$fields}""", *files)
        fun install(bytes: ByteArray, replace: Boolean = false, keep: Boolean = false) = store.stage(bytes.inputStream(), own).also { store.commit(it, replace, keep) }.content.manifest.id
        fun clean(what: String) = check("$what: brak pozostałości na dysku", root.list().orEmpty().none { it.startsWith(".") }) { root.list().orEmpty().joinToString() }

        // czcionki bez pliku na serwerze: pominięte także po restarcie i na liście motywu
        val f1 = plugin("F", files = arrayOf("themes/t.json" to theme().replaceFirst("{", "{\"fonts\":[\"Zła\",\"Dobra\"],")),
            fields = """"fonts":{"Dobra":"google:DM Mono","Zła":"google:Nie Ma","Hack 500":"nerdfonts:Hack:500"},"themes":{"T":"t.json"}""")
        val f = store.stage(f1.inputStream(), own).also { st ->
            eq("czcionki: błąd znany bez sieci", st.content.problems.keys, setOf("fonts/Hack 500"))
            check("czcionki: zostaje coś do instalacji", st.skipFonts(mapOf("Zła" to PluginError("font_missing", detail = "google:Nie Ma"))))
            store.commit(st, false, false)
        }.content.manifest.id
        store = open()
        store.find(f)!!.content.let { eq("czcionki: po restarcie", Triple(it.manifest.fonts.keys.toList(), it.themes.values.single().fonts, it.counts["fonts"]), Triple(listOf("Dobra"), listOf("Dobra"), 1)) }
        File(root, "$f/index.json").let { i -> i.writeText(org.json.JSONObject(i.readText()).apply { remove("skip") }.toString()) }
        store = open()
        eq("czcionki: instalacja bez zapisu pominiętych", store.find(f)!!.content.manifest.fonts.keys, setOf("Dobra", "Zła"))
        store.remove(f)
        store.stage(plugin("G", fields = """"fonts":{"Z":"google:Nie Ma"}""").inputStream(), own).let { check("czcionki: nic nie zostaje", !it.skipFonts(mapOf("Z" to PluginError("font_missing")))); store.cancel(it) }

        // konflikt: Scal / Zastąp, własny wpis wraca po wyłączeniu i usunięciu
            val a1 = plugin("A", files = arrayOf("snippets/s.json" to "{\"snippets\":{\"html\":{\"card\":\"article.card\",\"nowy\":\"p\"}}}", "themes/t.json" to theme()),
            fields = """"snippets":["s.json"],"themes":{"Nocny":"t.json"}""")
        val staged = store.stage(a1.inputStream(), own)
        eq("magazyn: konflikt wykryty", staged.conflicts, setOf("html\ncard"))
        check("magazyn: przed potwierdzeniem nic nie zainstalowano", store.list().isEmpty()) { "jest" }
        store.cancel(staged); clean("magazyn: anulowanie")
        fun card() = SnippetLayers(own, store.layers()).effective["html", "card"]?.body
        val a = install(a1)
        eq("magazyn: Scal – własny wygrywa", card(), "div.moja")
        eq("magazyn: Scal – nowy wpis widoczny", SnippetLayers(own, store.layers()).effective["html", "nowy"]?.body, "p")
        check("magazyn: usunięcie", store.remove(a)) { "nie" }; clean("magazyn: usunięcie")
        eq("magazyn: po usunięciu pusto", store.layers().size, 0)
        install(a1, replace = true)
        eq("magazyn: Zastąp – plugin wygrywa", card(), "article.card")
        store = open()
        eq("magazyn: Zastąp przetrwało restart", card(), "article.card")
        store.setEnabled(a, false)
        eq("magazyn: wyłączony – własny wraca", card(), "div.moja")
        store = open(); eq("magazyn: wyłączenie przetrwało restart", store.find(a)?.active, false)
        store.setEnabled(a, true)

        // uszkodzony state.json: plugin działa ze stanem domyślnym, plik zostaje jako .bad
        val stateFile = File(File(root, a), "state.json"); val saved = stateFile.readText()
        stateFile.writeText("{ucięty")
        store = open()
        eq("magazyn: uszkodzony stan – plugin nadal włączony", store.find(a)?.active, true)
        eq("magazyn: uszkodzony stan zachowany jako .bad", File(stateFile.path + ".bad").takeIf { it.isFile }?.readText(), "{ucięty")
        check("magazyn: uszkodzony stan zgłoszony", logged.any { it.startsWith("plugin: stan") }) { logged.joinToString() }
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
        val a2 = plugin("A", "1.1", "snippets/s.json" to "{\"snippets\":{\"html\":{\"card\":\"article.v2\",\"nowy\":\"p.v2\",\"extra\":\"b\"}}}", "themes/t.json" to theme(),
            fields = """"snippets":["s.json"],"themes":{"Nocny":"t.json"}""")
        store.stage(a2.inputStream(), own).let { s ->
            check("aktualizacja: rozpoznana, zmieniona przez użytkownika, nie starsza", s.previous?.id == a && s.edited && !s.downgrade) { "$s" }
            eq("aktualizacja: własna warstwa nie jest konfliktem", s.conflicts, setOf("html\ncard"))
            store.commit(s, replace = true, keepEdits = true)
        }
        val merged = SnippetLayers(own, store.layers()).effective
        eq("aktualizacja z zachowaniem: zmieniony wpis zostaje, reszta nowa", listOf("card", "nowy", "extra").map { merged["html", it]?.body }, listOf("article.v2", "p.moj", "b"))
        eq("aktualizacja z zachowaniem: motyw użytkownika", store.find(a)?.themes()?.get("Nocny")?.background, 0xFF222222.toInt())
        store.stage(a1.inputStream(), own).let { s -> check("aktualizacja: starsza wersja", s.downgrade) { "nie" }; store.commit(s, replace = false, keepEdits = false) }
        eq("aktualizacja bez zachowania: czysty stan", store.find(a)?.state?.edited, false)
        store.find(a)!!.let { q ->
            store.setSnippets(a, q.snippets.copy().apply { remove("html", "nowy") })
            eq("magazyn: usunięty wpis to zmiana", store.find(a)?.state?.edited, true)
            store.setSnippets(a, q.snippets.copy())
            eq("magazyn: cofnięcie do oryginału to brak zmian", store.find(a)?.state?.edited, false)
        }
        val part = { n: Int -> "{\"snippets\":{\"text\":{" + (1..12).joinToString { "\"k${n}_$it\":\"" + "x".repeat(16000) + "\"" } + "}}}" }
        val big = try { store.stage(plugin("Duży", files = arrayOf("blocks/a.json" to part(1), "blocks/b.json" to part(2)), fields = """"blocks":["a.json","b.json"]""").inputStream(), own); null } catch (e: PluginError) { e }
        eq("limit: suma plików z blokami", listOf(big?.key, big?.detail, big?.file), listOf("limit", "snippets_total", "blocks/b.json"))
        eq("aktualizacja: jeden plugin", store.list().size, 1)
        val night = store.find(a)!!.content.themes.getValue("Nocny")
        store.setTheme(a, "Nocny", ThemeJson.parse(theme(bg = "#222222")))
        eq("motyw pluginu: zmiana zapisana", store.find(a)?.changes(), 1)
        store.setTheme(a, "Nocny", ThemeJson.Data(night.name, night.base, night.background, night.colors.copyOf(), night.author, night.fonts))
        eq("motyw pluginu: zapis bez różnic to brak zmian", store.find(a)?.state?.edited, false)
        store.stage(a2.inputStream(), own).let { s ->
            store.setEnabled(a, false); store.commit(s, replace = false, keepEdits = true)
            eq("aktualizacja: wyłączony w trakcie zostaje wyłączony", store.find(a)?.state?.enabled, false); store.setEnabled(a, true)
        }
        store.setTheme(a, "Nocny", null)
        eq("motyw pluginu usunięty z listy", open().find(a)?.themes()?.size, 0)
        clean("aktualizacje")

        // zależności: B wymaga trybu z A, C wymaga B
        val pa = install(plugin("ModA", files = arrayOf("syntax/moda.xml" to mode()), fields = """"syntax":{"Mod A":"moda.xml"}"""))
        val pb = install(plugin("ModB", files = arrayOf("syntax/modb.xml" to mode("moda::MAIN")), fields = """"syntax":{"Mod B":"modb.xml"}"""))
        val pc = install(plugin("ModC", files = arrayOf("syntax/modc.xml" to mode("modb::MAIN")), fields = """"syntax":{"Mod C":"modc.xml"}"""))
        eq("zależności: wszystkie działają", listOf(pa, pb, pc).map { store.find(it)?.active }, listOf(true, true, true))
        eq("zależności: kto się wyłączy", store.dependents(pa).map { it.id }.toSet(), setOf(pb, pc))
        store.stage(plugin("ModA", "1.5", "snippets/s.json" to "{\"snippets\":{\"html\":{\"q\":\"p\"}}}", fields = """"snippets":["s.json"]""").inputStream(), own).let { d ->
            eq("zależności: aktualizacja bez trybu wyłączy inne", store.dependents(d).map { it.id }.toSet(), setOf(pb, pc)); store.cancel(d)
        }
        store.stage(plugin("ModA", "1.5", "syntax/moda.xml" to mode(), fields = """"syntax":{"Mod A":"moda.xml"}""").inputStream(), own).let { d ->
            eq("zależności: aktualizacja z trybem nikogo nie wyłącza", store.dependents(d).size, 0); store.cancel(d)
        }
        store.remove(pa)
        eq("zależności: łańcuch wyłączony", listOf(pb, pc).map { store.find(it)?.active }, listOf(false, false))
        eq("zależności: powód", store.find(pb)?.flags?.missing, setOf("moda"))
        store.stage(plugin("ModD", files = arrayOf("syntax/modd.xml" to mode("moda::MAIN")), fields = """"syntax":{"Mod D":"modd.xml"}""").inputStream(), own).let { d ->
            eq("zależności: ostrzeżenie przed instalacją", store.missing(d), setOf("moda")); store.cancel(d)
        }
        store.setEnabled(pc, false)
        install(plugin("ModA", "2", "syntax/moda.xml" to mode(), fields = """"syntax":{"Mod A":"moda.xml"}"""))
        eq("zależności: powrót włącza tylko te, których nie wyłączono ręcznie", listOf(pb, pc).map { store.find(it)?.active }, listOf(true, false))
        install(plugin("ModA", "3", "syntax/moda.xml" to mode(), fields = """"syntax":{"Mod A":"moda.xml"}"""))
        check("składnia: aktualizacja nie koliduje sama ze sobą", store.find(pa)?.manifest?.version == "3") { "wersja" }
        val taken = try { store.stage(plugin("Inny", files = arrayOf("syntax/moda.xml" to mode()), fields = """"syntax":{"X":"moda.xml"}""").inputStream(), own); null } catch (e: PluginError) { e }
        eq("składnia: nazwa zajęta przez inny plugin", taken?.key to taken?.detail, "mode_taken" to "ModA")
        fun ide(name: String, vararg modes: String) = zip("manifest.json" to """{"name":"$name","author":"Code IDE","version":"1","syntax":{${modes.joinToString { "\"$it\":\"$it.xml\"" }}}}""",
            *modes.map { "syntax/$it.xml" to mode() }.toTypedArray())
        val rare = install(ide("Rare languages", "rzadki"))
        store.stage(ide("Extra Syntax", "rzadki").inputStream(), own).let { eq("Extra Syntax: okno wymienia zastępowane", store.replacedBy(it)?.id, rare); store.cancel(it) }
        val extra = install(ide("Extra Syntax", "rzadki", "nowy"))
        eq("Extra Syntax zastępuje Rare languages", listOf(rare, extra).map { store.find(it)?.content?.modes?.size }, listOf(null, 2)); clean("Extra Syntax"); store.remove(extra)
        clean("odrzucony plugin")

        // tryby zaimportowane w 2.x: zajmują nazwę i spełniają zależność; po ich usunięciu plugin się wyłącza
        val legacy = mutableMapOf("stary" to "Zaimportowane wcześniej")
        val lroot = File(root, "legacy"); val lenv = PluginEnv(setOf("html"), { emptyMap() }, emptySet(), emptySet(), { true }, { { null } }, { legacy })
        PluginStore(lroot, emptyList(), lenv) { what, _ -> logged.add(what) }.let { l ->
            fun add(b: ByteArray) = l.stage(b.inputStream(), own).also { l.commit(it, false, false) }.content.manifest.id
            val p = add(plugin("Zależny", files = arrayOf("syntax/nowy.xml" to mode("stary::MAIN")), fields = """"syntax":{"Nowy":"nowy.xml"}"""))
            eq("2.x: zależność od starego trybu spełniona", l.find(p)?.active, true)
            eq("2.x: usunięcie trybu wyłączy plugin", l.dependentsOnLegacy("stary").map { it.id }, listOf(p))
            eq("2.x: usunięcie innego trybu nikogo nie wyłącza", l.dependentsOnLegacy("inny").size, 0)
            val e = try { add(plugin("Kolizja", files = arrayOf("syntax/stary.xml" to mode()), fields = """"syntax":{"S":"stary.xml"}""")); null } catch (e: PluginError) { e }
            eq("2.x: nazwa starego trybu zajęta", e?.key to e?.detail, "mode_taken" to "Zaimportowane wcześniej")
            val g = l.generation; legacy.clear(); l.invalidate()
            eq("2.x: tryb usunięty → plugin wyłączony z powodem", l.find(p)?.let { it.active to it.flags.missing }, false to setOf("stary"))
            check("generacja rośnie po unieważnieniu", l.generation > g) { "$g" }
        }
        lroot.deleteRecursively()

        // globy z PROPS: po instalacji i po restarcie te same
        val globMode = mode().replace("<PROPS/>", "<PROPS><PROPERTY NAME=\"filenameGlob\" VALUE=\"*.{gg,hh}\"/></PROPS>")
        val pg = install(plugin("Globy", files = arrayOf("syntax/gg.xml" to globMode, "syntax/bez.xml" to mode()), fields = """"syntax":{"GG":"gg.xml","Bez":"bez.xml"}"""))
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
        check("uszkodzony plugin: pominięty, reszta działa, wpis w logu", store.find(pb) == null && logged == listOf("plugin: odczyt") && store.find(pa) != null && File(root, pb).isDirectory) { "nie" }

        // zintegrowany: nieusuwalny, wyłączalny, readonly – bez zmian
        val m = PluginManifest("Code IDE Themes", "Code IDE", "3.0", "", false, false, mapOf("Sys" to "s.json"), emptyMap(), emptyMap(), emptyMap(), emptyMap())
        val sys = PluginStore.Integrated(PluginContent(m, mapOf("Sys" to ThemeJson.parse(theme(readonly = true))!!), emptyMap(), emptySet(), mapOf("themes" to 1))) { throw IOException(it) }
        store = open(listOf(sys))
        eq("zintegrowany: pierwszy na liście", store.list().first().id, m.id)
        eq("zintegrowany: nie do usunięcia", store.remove(m.id), false)
        store.setTheme(m.id, "Sys", ThemeJson.parse("""{"background":"#ff0000","colors":{"NULL":"#ffffff"},"fonts":["DM Mono"]}"""))
        store.find(m.id)!!.themes().getValue("Sys").let { t ->
            check("readonly: kolory i czcionka bez zmian", t.background == 0xFF101010.toInt() && t.fonts.isEmpty() && t.readonly && store.find(m.id)!!.changes() == 0) { "$t" }
        }
        store.setTheme(m.id, "Sys", null)
        eq("readonly: motywu nie da się usunąć osobno", store.find(m.id)?.themes()?.size, 1)
        eq("EXT-FLAGS: wbudowany", store.find(m.id)!!.flags.run { listOf(builtin, enabled, canDisable, canRemove, types) }, listOf(true, true, false, false, setOf("themes")))
        store.setEnabled(m.id, false)
        eq("wbudowany z canDisable = false: zostaje włączony", listOf(store, open(listOf(sys))).map { it.find(m.id)?.active }, listOf(true, true))
    } finally { root.deleteRecursively() }
}

/** Pluginy wbudowane z repo (assets/plugins), odwołania i wybór czcionek. */
fun integratedPlugins() {
    val dir = File(System.getProperty("syntax.examples") ?: return, "../../plugins")
    val files = dir.walkTopDown().filter { it.isFile }.associate { it.relativeTo(dir).invariantSeparatorsPath to it.readBytes() }
    val all = Plugins.integrated(files).associateBy { it.content.manifest.name }
    eq("wbudowane: dwa pluginy", all.keys, setOf("Embedded Themes", "Embedded Fonts"))
    val themes = all.getValue("Embedded Themes").content
    check("wbudowane: autor i znacznik", all.values.all { it.content.manifest.author == "Code IDE" && !it.content.manifest.canRemove && !it.content.manifest.canDisable })
    // nazwy są częścią zapisanego odwołania; motyw wbudowany do 3.3.0 jest nadal wbudowany albo w Theme Collection
    val collection = PluginManifest.parse(File(dir, "../../extensions/themes/theme-collection/manifest.json").readText())
    val known = listOf(themes.manifest, collection).flatMap { m -> m.themes.keys.map { Plugins.ref(m.id, it) } }.toSet()
    val system = com.code.ide.theme.ThemeRef.system
    check("wbudowane: 17 motywów z 2.x w kolejności, każdy istnieje", system.size == 17 && system.all { it in known } && system[0].endsWith("/Material You") && system[16].endsWith("/Aurora Bloom")) { "${system - known}" }
    val old = { name: String, key: String -> Plugins.ref(PluginManifest.idOf("Code IDE", name), key) }
    eq("3.4.0: stare odwołania do wbudowanych", listOf("app", old("Code IDE Themes", "Nord"), old("Code IDE Themes", "Cotton Candy"), old("Code IDE Fonts", "DM Mono"), "google:Roboto", "plugin:x/y/z").map(Plugins::renamed),
        listOf(old("Embedded Themes", "Tokyo Night"), old("Embedded Themes", "Nord"), old("Theme Collection", "Cotton Candy"), old("Embedded Fonts", "DM Mono"), "google:Roboto", "plugin:x/y/z"))
    eq("3.4.0: czcionka własnego motywu", ThemeJson.parse("""{"background":"#000000","colors":{"NULL":"#ffffff"},"fonts":["${old("Code IDE Fonts", "Space Mono")}"]}""")!!.fonts, listOf(old("Embedded Fonts", "Space Mono")))
    check("wbudowane: wszystkie motywy tylko do odczytu", themes.themes.size == 14 && themes.themes.values.all { it.readonly })
    check("motyw domyślny: jeden z wbudowanych", Plugins.parseRef(com.code.ide.theme.ThemeRef.APP)?.let { (id, key) -> id == themes.manifest.id && key in themes.themes } == true)
    val fonts = all.getValue("Embedded Fonts").content
    eq("wbudowane: czcionki Google", fonts.manifest.fonts, mapOf("DM Mono" to "google:DM Mono", "Space Mono" to "google:Space Mono"))
    check("wbudowane: brak pliku = błąd", try { Plugins.integrated(files - "themes/themes/06.json"); false } catch (e: java.io.FileNotFoundException) { true })

    val ref = Plugins.ref("jan-moje", "A/B mono")
    eq("odwołanie: tam i z powrotem", Plugins.parseRef(ref), "jan-moje" to "A/B mono")
    eq("EXT-MANIFEST2: wpis w pliku i w aplikacji", listOf("@google/Lora:700", "@NerdFonts/Hack", "google:Lora", "lora.ttf").map { com.code.ide.util.GoogleFonts.entry(it)?.let { e -> e to com.code.ide.util.GoogleFonts.source(e) } },
        listOf("google:Lora:700" to "@google/Lora:700", "nerdfonts:Hack" to "@nerdfonts/Hack", "google:Lora" to "@google/Lora", null))
    eq("odwołanie: niepoprawne", listOf(null, "", "plugin:", "plugin:x", "plugin:/k", "plugin:x/", "custom:x/y").map { Plugins.parseRef(it) }.toSet(), setOf(null))

    val m = PluginManifest("P", "Ja", "1", "", true, true, mapOf("T" to "t.json"), mapOf("Plik" to "a.ttf", "Zdalna" to "google:Fira Code:500", "Wolna" to "b.ttf"), emptyMap(), emptyMap(), emptyMap())
    val t = ThemeJson.parse("""{"background":"#000000","colors":{"NULL":"#ffffff"},"fonts":["Plik","Zdalna"]}""")!!
    val c = PluginContent(m, mapOf("T" to t), emptyMap(), emptySet(), emptyMap())
    eq("EXT-FONT: nazwa i wpis czcionki → klucz", listOf("wolna", "google:Fira Code:500", "google:Fira Code", "b.ttf").map { Plugins.fontKey(m.fonts, it) }, listOf("Wolna", "Zdalna", null, null))
    val root = Files.createTempDirectory("wbud").toFile()
    try {
        val p = PluginStore(root, listOf(PluginStore.Integrated(c) { throw IOException(it) }), PluginEnv(emptySet(), { emptyMap() }, emptySet(), emptySet(), { true }, { { null } })).list().single()
        eq("czcionki motywu: plik, Google, wbudowana", listOf("Plik", "Zdalna", "Fantasque").map { Plugins.themeFont(p, it) }, listOf(Plugins.ref(p.id, "Plik"), "google:Fira Code:500", "Fantasque"))
    } finally { root.deleteRecursively() }
}
