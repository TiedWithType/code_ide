package com.code.ide.extension

import com.code.ide.emmet.SnippetData
import com.code.ide.syntax.CustomModes
import com.code.ide.theme.ThemeFonts
import com.code.ide.theme.ThemeJson
import com.code.ide.util.Config
import com.code.ide.util.GoogleFonts
import com.code.ide.util.Https
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.SAXParserFactory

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
    /** narzędzie → SHA-256 jego skryptów ([ExtensionArchive.hash]); zgoda użytkownika dotyczy tylko tej treści */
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

object ExtensionArchive {
    /** Wpisy paczki po kolei: nazwa i treść, którą można czytać tylko w trakcie wywołania. */
    fun interface Entries { fun forEach(entry: (String, InputStream) -> Unit) }

    const val MAX_ZIP = 32L shl 20
    const val MAX_UNPACKED = 64L shl 20
    const val MAX_ENTRIES = 500
    const val MAX_MANIFEST = 64 * 1024
    const val MAX_FONTS = 10
    const val MAX_FONT_BYTES = 5 shl 20
    /** Jeden skrypt narzędzia (parser TypeScriptu ma ponad 4 MB). */
    const val MAX_TOOL_BYTES = 8 shl 20
    const val MAX_THEMES = 32
    const val MAX_THEME_BYTES = 64 * 1024
    const val MAX_SNIPPET_BYTES = SnippetData.MAX_FILE_BYTES
    const val MAX_SNIPPETS_BYTES = 4L shl 20
    private const val MANIFEST = Config.Extensions.MANIFEST
    private const val STAGING = ".staging"

    /** Największy plik z folderu [path]. */
    fun maxBytes(path: String): Int = if (path.startsWith("tools/")) MAX_TOOL_BYTES else MAX_FONT_BYTES

    /** Rozpakowuje do pustego [dir] tylko pliki z manifestu i waliduje całość; po błędzie [dir] nie istnieje. */
    fun unpack(entries: Entries, dir: File, env: ExtensionEnv): ExtensionContent {
        require(dir.list().isNullOrEmpty()) { "dir: $dir" }   // po błędzie kasujemy całość, więc nie może tam być nic cudzego
        var done = false
        try {
            extract(entries, dir)
            return check(dir, env).also { done = true }
        } catch (e: ExtensionError) {
            throw e
        } catch (e: Exception) {
            throw ExtensionError("zip_bad", detail = e.message ?: "")
        } finally {
            if (!done) dir.deleteRecursively()
        }
    }

    /** Liczy bajty w locie, żeby przerwać bombę zanim trafi na dysk. */
    internal class Limited(input: InputStream, private val max: Long, private val what: String) : FilterInputStream(input) {
        private var total = 0L
        private fun count(n: Long) { total += n; if (total > max) throw ExtensionError("limit", detail = what) }
        override fun read(): Int = super.read().also { if (it >= 0) count(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count(it.toLong()) }
        override fun skip(n: Long): Long = super.skip(n).also { count(it) }
    }

    /** Wpisy ZIP-a; katalogi mają nazwę zakończoną ukośnikiem. */
    fun zip(input: InputStream) = Entries { entry ->
        val source = Limited(input, MAX_ZIP, "zip")
        val zip = ZipInputStream(source)
        while (true) entry((zip.nextEntry ?: break).name, zip)
        val rest = ByteArray(16 * 1024)
        while (source.read(rest) >= 0) {}   // katalog centralny też liczy się do rozmiaru ZIP-a
    }

    /** Brak miejsca to co innego niż zły plik ([unpack] zgłasza go jako `zip_bad`). */
    private fun <T> saving(work: () -> T): T = try { work() } catch (e: IOException) { throw ExtensionError("save") }

    /**
     * Manifest może być ostatnim wpisem, więc kandydaci trafiają najpierw do [STAGING] pod numerami
     * (nazwa z ZIP-a nigdy nie jest ścieżką na dysku), a potem pod nazwy z manifestu.
     */
    private fun extract(entries: Entries, dir: File) {
        val staging = File(dir, STAGING)
        if (!staging.mkdirs()) throw ExtensionError("zip_bad", detail = "mkdir")
        val candidates = LinkedHashMap<String, File>()
        val names = HashSet<String>()
        val top = HashSet<String>()
        var unpacked = 0L
        val buffer = ByteArray(16 * 1024)
        entries.forEach { name, input ->
            if (names.size >= MAX_ENTRIES) throw ExtensionError("limit", detail = "entries")
            val parts = name.split('/')
            if (name.startsWith("/") || '\\' in name || ".." in parts) throw ExtensionError("zip_path", name)
            if (!names.add(name.lowercase(Locale.ROOT))) throw ExtensionError("zip_duplicate", name)
            val junk = parts[0] == "__MACOSX" || parts.last() == ".DS_Store"
            if (!junk) top.add(parts[0])
            val keep = !junk && !name.endsWith('/') && parts.size <= 3 &&
                (parts.last().equals(MANIFEST, ignoreCase = true) && parts.size <= 2 ||
                    parts.size >= 2 && parts[parts.size - 2].lowercase(Locale.ROOT) in ExtensionCatalog.TYPES)
            val target = if (keep) File(staging, candidates.size.toString()).also { candidates[name] = it } else null
            val out = target?.let { saving { it.outputStream() } }
            out.use {
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    unpacked += n
                    if (unpacked > MAX_UNPACKED) throw ExtensionError("limit", detail = "unpacked")
                    if (out != null) saving { out.write(buffer, 0, n) }
                }
            }
        }
        if (names.isEmpty()) throw ExtensionError("zip_bad")

        fun find(path: String): File? = candidates[path] ?: candidates.entries.singleOrNull { it.key.equals(path, ignoreCase = true) }?.value
        var root = ""
        var manifest = find(MANIFEST)
        if (manifest == null) {
            root = (top.singleOrNull() ?: throw ExtensionError("manifest_missing")) + "/"
            manifest = find(root + MANIFEST) ?: throw ExtensionError("manifest_missing")
        }
        val files = ExtensionManifest.parse(text(manifest, MAX_MANIFEST, "manifest", MANIFEST), install = true).files()
        saving { manifest.copyTo(File(dir, MANIFEST)) }
        for (path in files) {
            val from = find(root + path) ?: continue   // brak zgłosi [check]
            saving { from.copyTo(File(dir, path)) }
        }
        staging.deleteRecursively()
    }

    private fun limit(ok: Boolean, what: String, file: String = "") {
        if (!ok) throw ExtensionError("limit", file, what)
    }

    private fun text(f: File, max: Int, what: String, path: String): String {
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
    fun knownFonts(label: String, d: ThemeJson.Data, m: ExtensionManifest, env: ExtensionEnv): ThemeJson.Data = m.themeFonts[label].let { own ->
        d.withFonts((listOfNotNull(own) + d.fonts.filter { it != own && (it == ThemeFonts.EDITOR || it in m.fonts) }).take(ThemeJson.MAX_FONTS + 1))
    }

    /**
     * Walidacja rozpakowanego katalogu; [trusted] = rozszerzenie z APK (może mieć zastrzeżone id, `canRemove` i `canDisable`). Błędny element jest pomijany
     * ([ExtensionContent.problems]); gdy nie zostaje żaden – błąd pierwszego. Limity, niedozwolone nazwy i zajęte składnie odrzucają całość.
     */
    fun check(dir: File, env: ExtensionEnv, trusted: Boolean = false): ExtensionContent {
        val mf = File(dir, MANIFEST)
        if (!mf.isFile) throw ExtensionError("manifest_missing")
        var m = ExtensionManifest.parse(text(mf, MAX_MANIFEST, "manifest", MANIFEST), trusted, install = true)
        if (!trusted && m.id in env.reservedIds) throw ExtensionError("reserved")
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
            val known = knownFonts(label, data, m, env)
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

    /** Eksport: manifest.json i pliki z [ExtensionManifest.files]; [out] zamyka wywołujący. */
    fun write(out: OutputStream, manifest: ExtensionManifest, open: (String) -> InputStream) {
        val zip = ZipOutputStream(out)
        zip.putNextEntry(ZipEntry(MANIFEST))
        zip.write(manifest.toJson().toByteArray())
        zip.closeEntry()
        for (path in manifest.files()) {
            zip.putNextEntry(ZipEntry(path))
            open(path).use { it.copyTo(zip) }
            zip.closeEntry()
        }
        zip.finish()
    }
}
