// Eksport jako rozszerzenie: ZIP z własnych elementów i jego ponowny import. Uruchamianie: run_host_tests.sh (wołane z HostTests.main).
package com.code.ide.compat

import com.code.ide.emmet.SnippetData
import com.code.ide.extension.ExtensionArchive
import com.code.ide.extension.ExtensionContent
import com.code.ide.extension.ExtensionEnv
import com.code.ide.extension.ExtensionError
import com.code.ide.extension.ExtensionExport
import com.code.ide.extension.ExtensionStore
import com.code.ide.theme.ThemeJson
import java.io.File
import java.nio.file.Files


fun extensionExport() {
    val root = Files.createTempDirectory("eksport").toFile()
    try {
        val env = ExtensionEnv(setOf("html", "css"), { emptyMap() }, setOf("DM Mono", "Roboto"), setOf("zastrzezone"), { it.readText().startsWith("FONT") }, { { null } })
        val colors = ThemeJson.parse("""{"name":"x","background":"#101010","colors":{"NULL":"#ffffff"}}""")!!.colors
        fun theme(name: String, vararg fonts: String, author: String? = null, bg: Int = 0xFF101010.toInt(), canCopy: Boolean? = null) =
            ThemeJson.Data(name, 7, bg, colors, author, fonts.toList(), canCopy = canCopy)
        fun file(path: String, text: String) = File(root, path).apply { parentFile!!.mkdirs(); writeText(text) }
        val fira = file("p/Fira Code.ttf", "FONT fira"); val emoji = file("p/zażółć 🎉.OTF", "FONT emoji")
        val extensionFont = file("p/x.ttf", "FONT rozszerzenie")
        fun source(e: String) = ExtensionExport.fontSource(e, env.builtinFonts) {
            if (it.startsWith("extension:many/")) File(root, it.substringAfter(':'))
            else when (it) { "extension:p/Fira Code", "Fira Code" -> fira; "extension:p/zażółć 🎉" -> emoji; "extension:p/Plik" -> extensionFont; "extension:p/dm mono" -> file("n/dm mono.ttf", "FONT n"); "extension:p/Sieć" -> "google:Lora:700"; "Z rozszerzenia" -> extensionFont; else -> null }
        }
        val head = ExtensionExport.header(" Moje\nrozszerzenie ", "Ja", "1.0", "")
        fun build(items: ExtensionExport.Items) = ExtensionExport.build(head, items, env.builtinFonts, ::source)
        val zip = File(root, "out.zip")
        val dir = File(root, "in")
        fun roundTrip(built: ExtensionExport.Built): ExtensionContent {
            ExtensionExport.write(built, zip, env)
            dir.deleteRecursively()
            return zip.inputStream().use { ExtensionArchive.unpack(it, dir, env) }
        }
        fun error(run: () -> Unit): String = try { run(); "brak" } catch (e: ExtensionError) { listOf(e.key, e.detail).filter { it.isNotEmpty() }.joinToString(":") }
        fun themeIn(c: ExtensionContent, key: String) = ThemeJson.parse(File(dir, "themes/" + c.manifest.themes[key]).readText())!!

        // źródła czcionek
        eq("eksport: czcionka po ścieżce poza folderem", source("custom:../p/x.ttf"), null)
        eq("eksport: wbudowana z rozszerzeniem", source("roboto.ttf"), "Roboto")

        // wszystko naraz: czcionki każdego rodzaju, snippety, bloki, grupy, readonly
        val data = SnippetData().apply {
            put("html", "card", "div.card", "Układ", SnippetData.KIND_EMMET)
            put("*", "main", "a \${1:x}\n\"ą\" 🎉", "Moje", SnippetData.KIND_TEXT)
        }
        val built = build(ExtensionExport.Items(
            listOf(theme("Nocny", "extension:p/Fira Code", "google:Lora:700", "DM Mono", "extension:p/Plik", "extension:p/Sieć", "Brak.ttf", "@editor", author = "Ktoś", canCopy = false),
                theme("Nocny", "Fira Code", "extension:gdzie/Brak", bg = 0xFF222222.toInt()), theme("🎉 <a/b>\u202E\n..", "extension:p/zażółć 🎉"), theme("")),
            data, data))
        val c = roundTrip(built)
        eq("eksport: pola oczyszczone", c.manifest.name, "Moje rozszerzenie")
        eq("eksport: brakujące czcionki zgłoszone", built.missing, setOf("Brak"))
        eq("eksport: motywy – nazwy i pliki unikalne", c.manifest.themes, mapOf("Nocny" to "nocny.json", "Nocny (2)" to "nocny-2.json", "🎉 <a/b> .." to "a-b.json", "theme" to "theme.json"))
        val lora = c.manifest.fonts.entries.single { it.value == "google:Lora:700" }.key
        eq("eksport: czcionki w manifeście", c.manifest.fonts, mapOf("Fira Code" to "fira-code.ttf", lora to "google:Lora:700", "Plik" to "plik.ttf", "zażółć 🎉" to "zazo-c.otf"))
        val first = themeIn(c, "Nocny")
        eq("eksport: czcionki motywu to klucze", first.fonts, listOf("Fira Code", lora, "DM Mono", "Plik", "@editor"))
        eq("eksport: autor, flagi", first.author to first.canCopy, "Ktoś" to false)
        check("eksport: kolory bez zmian", first.colors.contentEquals(colors) && themeIn(c, "Nocny (2)").background == 0xFF222222.toInt()) { "inne" }
        eq("eksport: ta sama czcionka raz", themeIn(c, "Nocny (2)").fonts, listOf("Fira Code"))
        eq("eksport: treść czcionek", File(dir, "fonts/plik.ttf").readText() + File(dir, "fonts/fira-code.ttf").readText(), "FONT rozszerzenieFONT fira")
        for ((folder, kind) in listOf("snippets" to SnippetData.KIND_EMMET, "blocks" to SnippetData.KIND_TEXT)) {
            val text = File(dir, "$folder/$folder.json").readText()
            check("eksport: $folder bez version/format", "\"version\"" !in text && "\"format\"" !in text) { text }
            eq("eksport: $folder tylko swój rodzaj", SnippetData.parse(text, kind).data.count(), 1)
        }

        // instalacja przez magazyn
        val store = ExtensionStore(File(root, "store").apply { mkdirs() }, emptyList(), env) { _, _ -> }
        zip.inputStream().use { store.commit(store.stage(it, SnippetData()), false, false) }
        val p = store.list().single()
        eq("eksport → instalacja: blok z grupą", p.snippets["*", "main"]?.let { listOf(it.body, it.group, it.kind) }, listOf("a \${1:x}\n\"ą\" 🎉", "Moje", SnippetData.KIND_TEXT))
        eq("eksport → instalacja: snippet z grupą", p.snippets["html", "card"]?.let { it.body to it.group }, "div.card" to "Układ")
        eq("eksport → instalacja: motywy", p.themes().size, 4)

        // błędy i limity – przed zapisem, bez pozostałości
        fun failing(what: String, want: String, items: ExtensionExport.Items) {
            eq("limit: $what", error { ExtensionExport.write(build(items), zip, env) }, want)
            check("limit: $what – brak plików", !zip.exists() && !File(zip.path + ".check").exists()) { "są" }
        }
        fun font(name: String, text: String) = "extension:" + file("many/$name", text).toRelativeString(root)
        fun fonts(n: Int) = ExtensionExport.Items((1..n).map { theme("t$it", font("f$it.ttf", "FONT $it")) })
        failing("za dużo czcionek", "limit:fonts", fonts(ExtensionArchive.MAX_FONTS + 1))
        eq("limit: najwięcej czcionek", roundTrip(build(fonts(ExtensionArchive.MAX_FONTS))).manifest.fonts.size, ExtensionArchive.MAX_FONTS)
        failing("za duża czcionka", "limit:font_size", ExtensionExport.Items(listOf(theme("t", font("big.ttf", "FONT" + "x".repeat(ExtensionArchive.MAX_FONT_BYTES.toInt()))))))
        failing("za dużo motywów", "limit:themes", ExtensionExport.Items((0..ExtensionArchive.MAX_THEMES).map { theme("t") }))
        failing("za dużo snippetów", "limit:snippets", ExtensionExport.Items(snippets = SnippetData().apply { for (i in 0..SnippetData.MAX_SNIPPETS) put("html", "s$i", "p", "", SnippetData.KIND_EMMET) }))
        failing("nic do eksportu", "manifest_empty", ExtensionExport.Items(snippets = SnippetData(), blocks = SnippetData()))
        failing("uszkodzona czcionka", "font_bad", ExtensionExport.Items(listOf(theme("t", font("bad.ttf", "nie")))))

        // pola: te same limity co w manifeście
        fun fields(n: Int = 1, a: Int = 1, v: Int = 1, d: Int = 0) = error { ExtensionExport.header("n".repeat(n), "a".repeat(a), "1".repeat(v), "d".repeat(d)) }
        eq("pola: najdłuższe", fields(ExtensionExport.MAX_NAME, ExtensionExport.MAX_NAME, ExtensionExport.MAX_VERSION, ExtensionExport.MAX_DESCRIPTION), "brak")
        eq("pola: za długie i puste", listOf(fields(n = ExtensionExport.MAX_NAME + 1), fields(a = ExtensionExport.MAX_NAME + 1), fields(v = ExtensionExport.MAX_VERSION + 1),
            fields(d = ExtensionExport.MAX_DESCRIPTION + 1), fields(n = 0), fields(a = 0), fields(v = 0)),
            listOf("name", "author", "version", "description", "name", "author", "version").map { "manifest_bad:$it" })

        // długie nazwy z emoji na granicy i osierocona połówka pary
        val long = "a".repeat(79) + "🎉"
        val labels = roundTrip(build(ExtensionExport.Items(listOf(theme(long), theme(long), theme("x\uD83C"), theme("font", "extension:p/Fira Code"))))).manifest.themes.keys
        eq("nazwy: skrócone bez połówki emoji", labels, setOf("a".repeat(79), "a".repeat(76) + " (2)", "x?", "font"))
        // plik nazwany jak czcionka wbudowana nie zasłania jej w manifeście
        eq("czcionka o nazwie wbudowanej", roundTrip(build(ExtensionExport.Items(listOf(theme("t", "extension:p/dm mono"))))).manifest.fonts.keys.toList(), listOf("dm mono (2)"))
    } finally { root.deleteRecursively() }
}
