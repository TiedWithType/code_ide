package com.code.ide.extension

import com.code.ide.fonts.GoogleFonts
import com.code.ide.snippets.SnippetData
import com.code.ide.syntax.CustomModes
import com.code.ide.theme.ThemeFonts
import com.code.ide.theme.ThemeJson
import com.code.ide.util.Config
import com.code.ide.util.Https
import java.io.File
import java.io.StringReader
import java.security.MessageDigest
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/** Otoczenie, w którym rozszerzenie ma działać: zajęte nazwy i sprawdzenia wymagające urządzenia. */
class ExtensionEnv(
    val builtinModes: Set<String>,
    /** id sprawdzanego rozszerzenia → tryby pozostałych rozszerzeń (tryb → nazwa rozszerzenia); bez własnych, żeby aktualizacja nie kolidowała sama ze sobą */
    val otherModes: (String) -> Map<String, String>,
    val reservedIds: Set<String>,
    val fontOk: (File) -> Boolean,
    /** sprawdzenie trybów jednego rozszerzenia (leżą obok siebie): plik → null = ok, inaczej opis błędu */
    val modeOk: () -> (File) -> String?,
) {
    fun copy(otherModes: (String) -> Map<String, String>) = ExtensionEnv(builtinModes, otherModes, reservedIds, fontOk, modeOk)
}

class ExtensionContent(
    val manifest: ExtensionManifest,
    val themes: Map<String, ThemeJson.Data>,
    /** nazwa trybu → etykieta z manifestu */
    val modes: Map<String, String>,
    val requires: Set<String>,
    val counts: Map<String, Int>,
    /** nazwa trybu → (glob nazwy pliku, glob pierwszej linii) z PROPS */
    val globs: Map<String, Pair<String, String>> = emptyMap(),
    /** Pominięte błędne elementy (nie ma ich w [manifest] i reszcie pól): klucz jak w [ExtensionManifest.without] → powód. */
    val problems: Map<String, ExtensionError> = emptyMap(),
    /** narzędzie → SHA-256 jego skryptów ([ExtensionCheck.hash]); zgoda użytkownika dotyczy tylko tej treści */
    val hashes: Map<String, String> = emptyMap(),
) {
    /** Rodzaje elementów, które rozszerzenie ma. */
    val types: Set<String> get() = counts.filterValues { it > 0 }.keys

    /** Bez czcionek [bad] (klucz manifestu → powód), także na listach motywów. */
    fun withoutFonts(bad: Map<String, ExtensionError>): ExtensionContent {
        if (bad.isEmpty()) return this
        val m = manifest.without(bad.keys.mapTo(HashSet()) { "fonts/$it" })
        return ExtensionContent(m, themes.mapValues { (_, d) -> d.withFonts(d.fonts.filter { it !in bad }) }, modes, requires,
            counts + ("fonts" to m.publicFonts.size), globs, problems + bad.mapKeys { "fonts/" + it.key }, hashes)
    }
}

/** Treść rozpakowanego rozszerzenia: limity, brakujące i błędne pliki, zajęte nazwy; wynik to [ExtensionContent]. */
object ExtensionCheck {
    const val MAX_FONTS = 10
    const val MAX_FONT_BYTES = 5 shl 20
    /** Jeden skrypt narzędzia (parser TypeScriptu ma ponad 4 MB). */
    const val MAX_TOOL_BYTES = 8 shl 20
    const val MAX_THEMES = 32
    const val MAX_THEME_BYTES = 64 * 1024
    const val MAX_SNIPPET_BYTES = SnippetData.MAX_FILE_BYTES
    const val MAX_SNIPPETS_BYTES = 4L shl 20
    /** Największy plik z folderu [path]. */
    fun maxBytes(path: String): Int = if (path.startsWith("tools/")) MAX_TOOL_BYTES else MAX_FONT_BYTES

    private const val MAX_MANIFEST = ExtensionArchive.MAX_MANIFEST
    private const val MANIFEST = Config.Extensions.MANIFEST

    private fun limit(ok: Boolean, what: String, file: String = "") {
        if (!ok) throw ExtensionError("limit", file, what)
    }

    internal fun text(f: File, max: Int, what: String, path: String): String {
        limit(f.length() <= max, what, path)
        return f.readText().removePrefix("\uFEFF")
    }

    /** Błędy wpisów czcionek do pobrania znane bez sieci: klucz manifestu → powód. */
    fun badFonts(m: ExtensionManifest): Map<String, ExtensionError> = m.fonts.filterValues(GoogleFonts::remote).mapNotNull { (label, entry) ->
        GoogleFonts.problem(entry)?.let { label to fontError(entry, it) }
    }.toMap()

    /** [reason] z [GoogleFonts.problem] albo [GoogleFonts.download]. */
    fun fontError(entry: String, reason: String) = ExtensionError(if (reason == "entry") "font_google" else "font_$reason", detail = entry)

    /** Czcionki motywu [label]: najpierw jego własna z manifestu; te, których nie ma ani w rozszerzeniu, ani w aplikacji, znikają z listy. */
    fun knownFonts(label: String, d: ThemeJson.Data, m: ExtensionManifest): ThemeJson.Data = m.themeFonts[label].let { own ->
        d.withFonts((listOfNotNull(own) + d.fonts.filter { it != own && (it == ThemeFonts.EDITOR || it in m.fonts) }).take(ThemeJson.MAX_FONTS + 1))
    }

    /**
     * Walidacja rozpakowanego katalogu; Błędny element jest pomijany
     * ([ExtensionContent.problems]); gdy nie zostaje żaden – błąd pierwszego. Limity, niedozwolone nazwy i zajęte składnie odrzucają całość.
     */
    fun check(dir: File, env: ExtensionEnv): ExtensionContent {
        val mf = File(dir, MANIFEST)
        if (!mf.isFile) throw ExtensionError("manifest_missing")
        var m = ExtensionManifest.parse(text(mf, MAX_MANIFEST, "manifest", MANIFEST), install = true)
        if (m.id in env.reservedIds) throw ExtensionError("reserved")
        limit(m.themes.size <= MAX_THEMES, "themes")
        limit(m.syntax.size <= CustomModes.MAX_MODES, "syntax")
        val files = m.files()
        limit(files.count { it.startsWith("fonts/") } <= MAX_FONTS, "fonts")
        val problems = LinkedHashMap<String, ExtensionError>()
        fun skip(key: String, e: ExtensionError) { problems[key] = e; m = m.without(setOf(key)) }
        for ((field, items) in listOf("themes" to m.themes, "fonts" to m.fonts.filterValues { !GoogleFonts.remote(it) }, "syntax" to m.syntax,
            "snippets" to m.snippets, "blocks" to m.blocks))
            for ((label, file) in items) if (!File(dir, "$field/$file").isFile) skip("$field/$label", ExtensionError("file_missing", "$field/$file"))
        for (t in m.tools.values) {
            t.files.firstOrNull { !File(dir, "tools/$it").isFile }?.let { skip("tools/${t.name}", ExtensionError("file_missing", "tools/$it")) }
            for (f in t.files) limit(File(dir, "tools/$f").length() <= MAX_TOOL_BYTES, "tool_size", "tools/$f")
        }
        // część aplikacji działa tylko w całości
        m.parts.flatMap { it.files }.firstOrNull { !File(dir, "parts/$it").isFile }?.let { throw ExtensionError("file_missing", "parts/$it") }
        for ((label, e) in badFonts(m)) skip("fonts/$label", e)
        for ((label, file) in m.fonts) if (!GoogleFonts.remote(file)) {
            val path = "fonts/$file"
            limit(File(dir, path).length() <= MAX_FONT_BYTES, "font_size", path)
            if (!env.fontOk(File(dir, path))) skip("fonts/$label", ExtensionError("font_bad", path))
        }

        val themes = LinkedHashMap<String, ThemeJson.Data>()
        for ((label, file) in m.themes) {
            val path = "themes/$file"
            val data = ThemeJson.parse(text(File(dir, path), MAX_THEME_BYTES, "theme_size", path))
            if (data == null) { skip("themes/$label", ExtensionError("theme_bad", path)); continue }
            val known = knownFonts(label, data, m)
            for (f in data.fonts - known.fonts.toSet()) if ("fonts/$f" !in problems) problems["fonts/$f"] = ExtensionError("font_unknown", path, f)
            themes[label] = known
        }
        val modes = LinkedHashMap<String, String>()
        val globs = LinkedHashMap<String, Pair<String, String>>()
        val badModes = HashSet<String>()
        var requires: Set<String>
        val checked = HashMap<String, CustomModes.Check>()
        while (true) {   // tryb korzystający z pominiętego też nie zadziała, więc po każdym błędzie od nowa
            modes.clear(); globs.clear()
            try { requires = syntax(dir, m, env, modes, globs, badModes, checked); break } catch (e: ExtensionError) {
                if (e.key != "mode_bad") throw e
                m.syntax.filterValues { "syntax/$it" == e.file }.keys.forEach { skip("syntax/$it", e) }
                CustomModes.nameFrom(e.file.substringAfter('/'))?.let(badModes::add)
            }
        }

        // wszystkie pliki snippetów czyta każdy start aplikacji
        limit((m.snippets.values.map { "snippets/$it" } + m.blocks.values.map { "blocks/$it" }).sumOf { File(dir, it).length() } <= MAX_SNIPPETS_BYTES, "snippets_total")
        var total = 0
        val all = SnippetData()   // razem, jak je zapisze edycja: suma plików też musi się zmieścić
        fun snippets(folder: String, files: Map<String, String>, kind: String): Int {
            var count = 0
            for ((label, file) in files) {
                val path = "$folder/$file"
                val json = text(File(dir, path), MAX_SNIPPET_BYTES, "snippets_size", path)
                val parsed = try {
                    SnippetData.parse(json, kind)
                } catch (e: SnippetData.FormatException) {
                    val big = e.message == "import_fail_many" || e.message == "import_fail_big"
                    if (big) throw ExtensionError("limit", path, "snippets")
                    skip("$folder/$label", ExtensionError("snippets_bad", path, e.message ?: ""))
                    continue
                } catch (e: StackOverflowError) {
                    skip("$folder/$label", ExtensionError("snippets_bad", path))
                    continue
                }
                // błędne wpisy pomija też [ExtensionStore]; reszta pliku działa, więc klucz nie może go wskazywać
                if (parsed.skipped > 0) problems["$path#"] = ExtensionError("snippets_bad", path, parsed.problems.firstOrNull() ?: "")
                count += parsed.data.count()
                total += parsed.data.count()
                limit(total <= SnippetData.MAX_SNIPPETS, "snippets", path)
                all.merge(parsed.data, SnippetData.MERGE_KEEP)
                limit(all.limitError() == null, "snippets_total", path)
            }
            return count
        }
        val counts = linkedMapOf("themes" to m.themes.size, "fonts" to m.publicFonts.size, "syntax" to m.syntax.size,
            "snippets" to snippets("snippets", m.snippets, SnippetData.KIND_EMMET), "blocks" to snippets("blocks", m.blocks, SnippetData.KIND_TEXT), "tools" to m.tools.size, "parts" to m.parts.size)
        if (problems.isNotEmpty() && counts.values.sum() == 0) throw problems.values.first()
        return ExtensionContent(m, themes, modes, requires, counts, globs, problems, m.tools.mapValues { (_, t) -> hash(dir, t) })
    }

    /** Zależy od wszystkiego, na co zgadza się użytkownik: treści skryptów, dostępu do ustawień projektu i pobieranego programu. */
    private fun hash(dir: File, tool: ExtensionTool): String {
        val d = MessageDigest.getInstance("SHA-256")
        d.update("project=${tool.project}\n".toByteArray())
        tool.program?.let { d.update("program=${it.url} ${it.sha256}\n".toByteArray()) }
        if (tool.terminal) d.update("terminal\n".toByteArray())
        for (f in tool.files) File(dir, "tools/$f").let { d.update("$f ${it.length()}\n".toByteArray()); d.update(it.readBytes()) }
        return Https.hex(d.digest())
    }

    /** Wypełnia [modes] i zwraca tryby wymagane spoza rozszerzenia i aplikacji. */
    private fun syntax(dir: File, m: ExtensionManifest, env: ExtensionEnv, modes: LinkedHashMap<String, String>,
                       globs: MutableMap<String, Pair<String, String>>, bad: Set<String>, checked: MutableMap<String, CustomModes.Check>): Set<String> {
        val otherModes = env.otherModes(m.id)
        val files = LinkedHashMap<String, File>()
        val delegates = HashMap<String, Set<String>>()
        for ((label, file) in m.syntax) {
            val path = "syntax/$file"
            val name = CustomModes.nameFrom(file) ?: throw ExtensionError("name_bad", path)
            if (name in env.builtinModes) throw ExtensionError("mode_builtin", path, name)
            otherModes[name]?.let { throw ExtensionError("mode_taken", path, it) }
            if (name in modes) throw ExtensionError("mode_duplicate", path, name)
            val f = File(dir, path)
            limit(f.length() <= CustomModes.MAX_BYTES, "syntax_size", path)
            val bytes = f.readBytes()
            val result = checked.getOrPut(file) { CustomModes.validate(bytes) }
            if (!result.ok) throw ExtensionError("mode_bad", path, result.errors.first())
            modes[name] = label
            files[name] = f
            globs[name] = result.props["filenameGlob"].orEmpty() to result.props["firstlineGlob"].orEmpty()
            delegates[name] = delegated(bytes)
            delegates.getValue(name).firstOrNull { it in bad }?.let { throw ExtensionError("mode_bad", path, "→ $it") }
        }
        fun external(name: String) = delegates.getValue(name).filter { it !in modes && it !in env.builtinModes }
        // silnik nie wczyta trybu bez zależności (także pośredniej, przez sąsiada z rozszerzenia) – to nie błąd rozszerzenia
        val unmet = modes.keys.filterTo(HashSet()) { n -> external(n).any { it !in otherModes } }
        while (modes.keys.filter { n -> n !in unmet && delegates.getValue(n).any { it in unmet } }.also { unmet.addAll(it) }.isNotEmpty()) {}
        val modeOk = env.modeOk()
        for ((name, f) in files) if (name !in unmet) modeOk(f)?.let { throw ExtensionError("mode_bad", "syntax/${f.name}", it) }
        return modes.keys.flatMapTo(LinkedHashSet()) { external(it) }
    }

    /** Tryby z `DELEGATE="tryb::ZESTAW"` (bez `::` = zestaw lokalny); XML przeszedł już walidację bez encji. */
    private fun delegated(bytes: ByteArray): Set<String> {
        val out = LinkedHashSet<String>()
        val handler = object : DefaultHandler() {
            override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
            override fun startElement(uri: String?, localName: String?, qName: String?, attrs: Attributes) {
                val d = attrs.getValue("DELEGATE") ?: return
                if (d.indexOf("::") > 0) out.add(d.substringBefore("::"))
            }
        }
        val factory = SAXParserFactory.newInstance()
        try { factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) } catch (_: Exception) {}
        val reader = factory.newSAXParser().xmlReader
        reader.contentHandler = handler
        reader.entityResolver = handler
        reader.parse(InputSource(bytes.inputStream()))
        return out
    }
}
