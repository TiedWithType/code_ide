// Eksport jako plugin: ZIP z własnych elementów i jego ponowny import. Uruchamianie: run_host_tests.sh (wołane z HostTests.main).
package com.code.ide.compat

import com.code.ide.emmet.SnippetData
import com.code.ide.plugin.PluginArchive
import com.code.ide.plugin.PluginContent
import com.code.ide.plugin.PluginEnv
import com.code.ide.plugin.PluginError
import com.code.ide.plugin.PluginExport
import com.code.ide.plugin.PluginStore
import com.code.ide.syntax.CustomModes
import com.code.ide.theme.ThemeJson
import java.io.File
import java.nio.file.Files

private const val EXPORT_RULES = "<RULES><EOL_SPAN TYPE=\"COMMENT1\">#</EOL_SPAN></RULES>"

fun pluginExport() {
    val root = Files.createTempDirectory("eksport").toFile()
    try {
        val env = PluginEnv(setOf("html", "css"), { emptyMap() }, setOf("DM Mono", "Roboto"), setOf("zastrzezone"), { it.readText().startsWith("FONT") }, { { null } })
        val colors = ThemeJson.parse("""{"name":"x","background":"#101010","colors":{"NULL":"#ffffff"}}""")!!.colors
        fun theme(name: String, vararg fonts: String, author: String? = null, bg: Int = 0xFF101010.toInt(), readonly: Boolean = false) =
            ThemeJson.Data(name, 7, bg, colors, author, fonts.toList(), readonly)
        fun file(path: String, text: String) = File(root, path).apply { parentFile!!.mkdirs(); writeText(text) }
        val user = listOf(file("user/Fira Code.ttf", "FONT fira"), file("user/zażółć 🎉.OTF", "FONT emoji"))
        val pluginFont = file("p/x.ttf", "FONT plugin")
        fun source(e: String) = PluginExport.fontSource(e, env.builtinFonts, user) {
            when (it) { "plugin:p/Plik" -> pluginFont; "plugin:p/Sieć" -> "google:Lora:700"; "Z pluginu" -> pluginFont; else -> null }
        }
        val head = PluginExport.header(" Mój\nplugin ", "Ja", "1.0", "")
        fun build(items: PluginExport.Items) = PluginExport.build(head, items, env.builtinFonts, ::source)
        val zip = File(root, "out.zip")
        val dir = File(root, "in")
        fun roundTrip(built: PluginExport.Built): PluginContent {
            PluginExport.write(built, zip, env)
            dir.deleteRecursively()
            return zip.inputStream().use { PluginArchive.unpack(it, dir, env) }
        }
        fun error(run: () -> Unit): String = try { run(); "brak" } catch (e: PluginError) { listOf(e.key, e.detail).filter { it.isNotEmpty() }.joinToString(":") }
        fun themeIn(c: PluginContent, key: String) = ThemeJson.parse(File(dir, "themes/" + c.manifest.themes[key]).readText())!!

        // źródła czcionek
        eq("eksport: czcionka po ścieżce poza folderem", source("custom:../p/x.ttf"), null)
        eq("eksport: nazwa pliku bez wielkości liter", source("fira code"), user[0])
        eq("eksport: wbudowana z rozszerzeniem", source("roboto.ttf"), "Roboto")

        // wszystko naraz: czcionki każdego rodzaju, snippety, bloki, grupy, readonly
        val data = SnippetData().apply {
            put("html", "card", "div.card", "Układ", SnippetData.KIND_EMMET)
            put("*", "main", "a \${1:x}\n\"ą\" 🎉", "Moje", SnippetData.KIND_TEXT)
        }
        val m = CustomModes.Entry("foo", "Foo 🎉", "*.{foo,bar}", "#!*foo & \"ż\"*")
        val plain = "<?xml version=\"1.0\"?>\n<MODE>\n<PROPS/>\n$EXPORT_RULES</MODE>"
        val built = build(PluginExport.Items(
            listOf(theme("Nocny", "custom:Fira Code.ttf", "google:Lora:700", "DM Mono", "plugin:p/Plik", "plugin:p/Sieć", "Brak.ttf", "@editor", author = "Ktoś", readonly = true),
                theme("Nocny", "Fira Code", "plugin:gdzie/Brak", bg = 0xFF222222.toInt()), theme("🎉 <a/b>\u202E\n..", "custom:zażółć 🎉.OTF"), theme("")),
            data, data, listOf(user[0]), listOf(m to file("m/foo.xml", plain))))
        val c = roundTrip(built)
        eq("eksport: pola oczyszczone", c.manifest.name, "Mój plugin")
        eq("eksport: brakujące czcionki zgłoszone", built.missing, setOf("Brak"))
        eq("eksport: motywy – nazwy i pliki unikalne", c.manifest.themes, mapOf("Nocny" to "nocny.json", "Nocny (2)" to "nocny-2.json", "🎉 <a/b> .." to "a-b.json", "theme" to "theme.json"))
        val lora = c.manifest.fonts.entries.single { it.value == "google:Lora:700" }.key
        eq("eksport: czcionki w manifeście", c.manifest.fonts, mapOf("Fira Code" to "fira-code.ttf", lora to "google:Lora:700", "Plik" to "plik.ttf", "zażółć 🎉" to "zazo-c.otf"))
        val first = themeIn(c, "Nocny")
        eq("eksport: czcionki motywu to klucze", first.fonts, listOf("Fira Code", lora, "DM Mono", "Plik", "@editor"))
        eq("eksport: autor, tylko do odczytu", first.author to first.readonly, "Ktoś" to true)
        check("eksport: kolory bez zmian", first.colors.contentEquals(colors) && themeIn(c, "Nocny (2)").background == 0xFF222222.toInt()) { "inne" }
        eq("eksport: ta sama czcionka raz", themeIn(c, "Nocny (2)").fonts, listOf("Fira Code"))
        eq("eksport: treść czcionek", File(dir, "fonts/plik.ttf").readText() + File(dir, "fonts/fira-code.ttf").readText(), "FONT pluginFONT fira")
        for ((folder, kind) in listOf("snippets" to SnippetData.KIND_EMMET, "blocks" to SnippetData.KIND_TEXT)) {
            val text = File(dir, "$folder/$folder.json").readText()
            check("eksport: $folder bez version/format", "\"version\"" !in text && "\"format\"" !in text) { text }
            eq("eksport: $folder tylko swój rodzaj", SnippetData.parse(text, kind).data.count(), 1)
        }
        eq("eksport: wzorce tylko z katalogu", c.globs["foo"], m.glob to m.firstLine)
        eq("eksport: etykieta trybu", c.manifest.syntax, mapOf("Foo 🎉" to "foo.xml"))

        // instalacja przez magazyn
        val store = PluginStore(File(root, "store").apply { mkdirs() }, emptyList(), env) { _, _ -> }
        zip.inputStream().use { store.commit(store.stage(it, SnippetData()), false, false) }
        val p = store.list().single()
        eq("eksport → instalacja: blok z grupą", p.snippets["*", "main"]?.let { listOf(it.body, it.group, it.kind) }, listOf("a \${1:x}\n\"ą\" 🎉", "Moje", SnippetData.KIND_TEXT))
        eq("eksport → instalacja: snippet z grupą", p.snippets["html", "card"]?.let { it.body to it.group }, "div.card" to "Układ")
        eq("eksport → instalacja: motywy", p.themes().size, 4)

        // wzorce w XML-u: reszta bajtów bez zmian
        fun mode(xml: ByteArray, glob: String, line: String): ByteArray {
            val f = File(root, "m/foo.xml").apply { writeBytes(xml) }
            val b = build(PluginExport.Items(modes = listOf(CustomModes.Entry("foo", "Foo", glob, line) to f)))
            eq("tryb: wzorce po imporcie", roundTrip(b).globs["foo"], glob to line)
            return b.files.getValue("syntax/foo.xml")().use { it.readBytes() }
        }
        fun modeText(xml: String, glob: String, line: String) = String(mode(xml.toByteArray(), glob, line))
        val props = "<MODE><!-- <PROPS> --><PROPS><PROPERTY VALUE='*.a' NAME = 'filenameGlob' /><PROPERTY NAME=\"x\" VALUE=\"1>0\"/></PROPS>$EXPORT_RULES</MODE>"
        eq("tryb: zgodne wzorce – plik bez zmian", modeText(props, "*.a", ""), props)
        eq("tryb: podmiana i dopisanie", modeText(props, "*.b", "#!b"), props.replace("<PROPERTY VALUE='*.a' NAME = 'filenameGlob' />",
            "<PROPERTY NAME=\"firstlineGlob\" VALUE=\"#!b\"/><PROPERTY NAME=\"filenameGlob\" VALUE=\"*.b\"/>"))
        check("tryb: wzorzec wyczyszczony przez użytkownika", "*.a" !in modeText(props, "", "")) { "został" }
        eq("tryb: bez PROPS", modeText("<MODE>$EXPORT_RULES</MODE>", "*.q", ""), "<MODE><PROPS><PROPERTY NAME=\"filenameGlob\" VALUE=\"*.q\"/></PROPS>$EXPORT_RULES</MODE>")
        val latin = "<?xml version=\"1.0\" encoding=\"ISO-8859-2\"?><!-- żółć --><MODE><PROPS></PROPS>$EXPORT_RULES</MODE>".toByteArray(charset("ISO-8859-2"))
        check("tryb: inne kodowanie zachowane", "żółć" in String(mode(latin, "*.ż", ""), charset("ISO-8859-2"))) { "uszkodzone" }

        // błędy i limity – przed zapisem, bez pozostałości
        fun failing(what: String, want: String, items: PluginExport.Items) {
            eq("limit: $what", error { PluginExport.write(build(items), zip, env) }, want)
            check("limit: $what – brak plików", !zip.exists() && !File(zip.path + ".check").exists()) { "są" }
        }
        fun fonts(n: Int) = PluginExport.Items(fonts = (1..n).map { file("many/f$it.ttf", "FONT $it") })
        failing("za dużo czcionek", "limit:fonts", fonts(PluginArchive.MAX_FONTS + 1))
        eq("limit: najwięcej czcionek", roundTrip(build(fonts(PluginArchive.MAX_FONTS))).manifest.fonts.size, PluginArchive.MAX_FONTS)
        failing("za duża czcionka", "limit:font_size", PluginExport.Items(fonts = listOf(file("big.ttf", "FONT" + "x".repeat(PluginArchive.MAX_FONT_BYTES.toInt())))))
        failing("za dużo motywów", "limit:themes", PluginExport.Items((0..PluginArchive.MAX_THEMES).map { theme("t") }))
        failing("za dużo snippetów", "limit:snippets", PluginExport.Items(snippets = SnippetData().apply { for (i in 0..SnippetData.MAX_SNIPPETS) put("html", "s$i", "p", "", SnippetData.KIND_EMMET) }))
        failing("nic do eksportu", "manifest_empty", PluginExport.Items(snippets = SnippetData(), blocks = SnippetData()))
        failing("uszkodzona czcionka", "font_bad", PluginExport.Items(fonts = listOf(file("bad.ttf", "nie"))))
        failing("tryb wbudowany", "mode_builtin:css", PluginExport.Items(modes = listOf(CustomModes.Entry("css", "CSS", "", "") to file("m/css.xml", plain))))
        check("limit: zły XML trybu", error { build(PluginExport.Items(modes = listOf(CustomModes.Entry("zly", "Zły", "", "") to file("m/zly.xml", "<MODE>")))) }.startsWith("mode_bad")) { "przeszedł" }

        // pola: te same limity co w manifeście
        fun fields(n: Int = 1, a: Int = 1, v: Int = 1, d: Int = 0) = error { PluginExport.header("n".repeat(n), "a".repeat(a), "1".repeat(v), "d".repeat(d)) }
        eq("pola: najdłuższe", fields(PluginExport.MAX_NAME, PluginExport.MAX_NAME, PluginExport.MAX_VERSION, PluginExport.MAX_DESCRIPTION), "brak")
        eq("pola: za długie i puste", listOf(fields(n = PluginExport.MAX_NAME + 1), fields(a = PluginExport.MAX_NAME + 1), fields(v = PluginExport.MAX_VERSION + 1),
            fields(d = PluginExport.MAX_DESCRIPTION + 1), fields(n = 0), fields(a = 0), fields(v = 0)),
            listOf("name", "author", "version", "description", "name", "author", "version").map { "manifest_bad:$it" })

        // długie nazwy z emoji na granicy i osierocona połówka pary
        val long = "a".repeat(79) + "🎉"
        val labels = roundTrip(build(PluginExport.Items(listOf(theme(long), theme(long), theme("x\uD83C"), theme("font", "custom:Fira Code.ttf"))))).manifest.themes.keys
        eq("nazwy: skrócone bez połówki emoji", labels, setOf("a".repeat(79), "a".repeat(76) + " (2)", "x?", "font"))
        // plik użytkownika nazwany jak czcionka wbudowana nie zasłania jej w manifeście
        eq("czcionka o nazwie wbudowanej", roundTrip(build(PluginExport.Items(fonts = listOf(file("n/dm mono.ttf", "FONT n"))))).manifest.fonts.keys.toList(), listOf("dm mono (2)"))
    } finally { root.deleteRecursively() }
}
