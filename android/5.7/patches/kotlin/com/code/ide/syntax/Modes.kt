package com.code.ide.syntax

import android.content.Context
import android.util.Log
import com.code.ide.util.AppLog
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.Hashtable
import java.util.Locale
import java.util.Stack
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

private const val TAG = "CodeIDE"

/** An edit mode from the catalog; its rules (TokenMarker) are loaded on first use. */
class Mode(private val name: String) {
    private val props: MutableMap<String, Any?> = Hashtable()
    private var filepath: Pattern? = null   // wzorzec, nie Matcher: tryb dobiera też wątek podglądu
    private var firstline: Pattern? = null
    private var marker: TokenMarker? = null

    fun getName(): String = name
    override fun toString(): String = name

    fun getProperty(key: String): Any? = props[key]
    fun setProperty(key: String, value: Any) { props[key] = value }
    fun unsetProperty(key: String) { props.remove(key) }
    fun setProperties(map: Map<String, String>?) { if (map != null) props.putAll(map) }

    fun setTokenMarker(m: TokenMarker?) { marker = m }

    fun getTokenMarker(context: Context): TokenMarker? = synchronized(ModeProvider.LOAD) {
        loadIfNecessary(context)
        marker
    }

    /** Pod wspólną blokadą: [marker] jest ustawiany przed parsowaniem (tryby odwołują się do siebie w kółko), a import rozszerzenia wczytuje w tle. */
    fun loadIfNecessary(context: Context) = synchronized(ModeProvider.LOAD) {
        if (marker == null) {
            ModeProvider.instance.loadMode(this, context)
            if (marker == null) Log.e(TAG, "mode $name not loaded")
        }
    }

    /** Compiles FILE_NAME_GLOB / FIRST_LINE_GLOB (a bad glob disables the rest, as before). */
    fun init() {
        try {
            filepath = null
            val glob = getProperty("filenameGlob") as String?
            if (glob != null && glob.isNotEmpty()) {
                var re = globToRE(glob)
                re = if (re.contains("/") || re.contains("""\\""")) re.replace(Regex("""/|\\\\"""), """[/\\\\]""")
                else String.format("""(?:.*[/\\])?%s""", re)
                filepath = Pattern.compile(re, Pattern.CASE_INSENSITIVE)
            }
            firstline = null
            val first = getProperty("firstlineGlob") as String?
            if (first != null && first.isNotEmpty()) firstline = Pattern.compile(globToRE(first), Pattern.CASE_INSENSITIVE)
        } catch (e: PatternSyntaxException) {
            AppLog.e(TAG, "Invalid filename/firstline globs in mode $name", e)
        }
        marker = null
    }

    fun accept(filePath: String?, fileName: String?, firstLine: String?): Boolean =
        acceptFile(filePath, fileName) || acceptIdentical(filePath, fileName) || acceptFirstLine(firstLine)

    fun acceptFile(filePath: String?, fileName: String?): Boolean {
        val p = filepath ?: return false
        return (fileName != null && p.matcher(fileName).matches()) || (filePath != null && p.matcher(filePath).matches())
    }

    fun acceptFirstLine(firstLine: String?): Boolean {
        val p = firstline ?: return false
        // tryb dodany przez użytkownika: koszt dopasowania rośnie z długością linii (plik zminifikowany = jedna linia)
        val line = if (firstLine != null && getProperty("custom") != null) firstLine.take(MAX_FIRST_LINE) else firstLine
        return line != null && p.matcher(line).matches()
    }

    /** Proposed name of a new file in this mode (Save as): see [suggestedName]. */
    fun suggestedName(base: String): String = suggestedName(getProperty("filenameGlob") as String?, base)

    companion object {
        private const val MAX_FIRST_LINE = 512
        private val EXT = Regex("""\*\.([\w+-]+)""")

        /** base + the first "*.ext" of the glob ("*.{adoc,asciidoc}" → adoc); no such alternative → the first literal
         *  file name ("Makefile"); no glob → base.txt. */
        fun suggestedName(glob: String?, base: String): String {
            val alts = if (glob.isNullOrEmpty()) emptyList() else expand(glob)
            alts.firstNotNullOfOrNull { EXT.matchEntire(it)?.groupValues?.get(1) }?.let { return "$base.$it" }
            return alts.firstOrNull { a -> a.isNotEmpty() && a.none { it in "*?[]{}" } } ?: "$base.txt"
        }

        /** Brace alternatives of a glob, in order: "{*.r,.Rprofile}" → [*.r, .Rprofile]. */
        fun expand(glob: String): List<String> {
            val open = glob.indexOf('{')
            if (open < 0) return listOf(glob)
            var depth = 0; var close = -1; val cuts = ArrayList<Int>()
            for (i in open until glob.length) {
                when (glob[i]) {
                    '{' -> depth++
                    '}' -> if (--depth == 0) { close = i; break }
                    ',' -> if (depth == 1) cuts.add(i)
                }
            }
            if (close < 0) return listOf(glob)
            val head = glob.substring(0, open); val tail = glob.substring(close + 1)
            val bounds = listOf(open) + cuts + close
            return (0 until bounds.size - 1).flatMap { k -> expand(head + glob.substring(bounds[k] + 1, bounds[k + 1]) + tail) }
        }
    }

    /** The glob is literally the file name (e.g. "Makefile"). */
    fun acceptIdentical(filePath: String?, fileName: String?): Boolean {
        val glob = getProperty("filenameGlob") as String? ?: return false
        if (fileName != null && fileName.equals(glob, ignoreCase = true)) return true
        if (filePath == null) return false
        return filePath.substring(maxOf(filePath.lastIndexOf('/'), filePath.lastIndexOf('\\')) + 1).equals(glob, ignoreCase = true)
    }
}

/** All modes from the catalog, in catalog order. */
class ModeProvider {
    /** Zmiany i odczyt pod blokadą mapy: lista jest potrzebna także wątkom podglądu i importu rozszerzeń. */
    private val modes = LinkedHashMap<String, Mode>(180)
    private fun all(): List<Mode> = synchronized(modes) { ArrayList(modes.values) }

    /** Zmienia się przy każdej zmianie listy trybów (import/usunięcie trybu własnego): karty z trybem dobranym automatycznie dobierają go od nowa. */
    @Volatile var generation = 0

    fun addMode(mode: Mode) = synchronized(modes) {
        modes.remove(mode.getName())
        modes[mode.getName()] = mode
        generation++
    }

    fun getMode(name: String?): Mode? = synchronized(modes) { modes[name] }

    /** Modes for the user (without "common-*" helper modes). */
    fun getModes(): Array<Mode> = all().filter { !it.getName().startsWith("common-") }.toTypedArray()

    /** Nazwy trybów wbudowanych (także pomocniczych) albo dodanych ([custom]). */
    fun names(custom: Boolean): Set<String> = all().filter { (it.getProperty("custom") != null) == custom }.mapTo(LinkedHashSet()) { it.getName() }

    /** Tryby wczytane na nowo przy następnym użyciu: wbudowane korzystają też z trybów rozszerzeń (HTML → Python, Ruby…). */
    fun reload() = synchronized(LOAD) { all().forEach { it.setTokenMarker(null) } }

    fun removeMode(name: String) { synchronized(modes) { if (modes.remove(name) != null) generation++ } }

    fun getModeForFile(fileName: String?, firstLine: String?): Mode? = getModeForFile(null, fileName, firstLine)

    /** Several matches: exact glob name, then glob + first line, then glob, then the last-defined mode. */
    fun getModeForFile(filePath: String?, fileName: String?, firstLine: String?): Mode? {
        val path = filePath?.removeSuffix(".gz")
        val name = fileName?.removeSuffix(".gz")
        val found = all().filterTo(ArrayList(1)) { it.accept(path, name, firstLine) }
        if (found.size <= 1) return found.firstOrNull()
        found.reverse()
        return found.firstOrNull { it.acceptIdentical(path, name) }
            ?: found.firstOrNull { it.acceptFile(path, name) && it.acceptFirstLine(firstLine) }
            ?: found.firstOrNull { it.acceptFile(path, name) }
            ?: found[0]
    }

    fun loadMode(mode: Mode, context: Context) {
        loadMode(context, mode, object : XModeHandler(mode.getName(), context) {
            override fun error(what: String, subst: Any?) {
                if (what != MODE_MISSING) Log.e(TAG, "${mode.getName()}: $what")   // AUD-E: bez subst (treść z pliku trybu)
            }

            override fun getTokenMarker(modeName: String): TokenMarker? = getMode(modeName)?.getTokenMarker(context)
        })
    }

    fun loadMode(context: Context, mode: Mode, handler: XModeHandler) {
        val file = mode.getProperty("file") as String?
        mode.setTokenMarker(handler.getTokenMarker())
        if (mode.getProperty("custom") != null) handler.getTokenMarker().budgetAll = true   // audyt 2.3.0: ReDoS własnego trybu
        val input = try {
            // SYN2: tryb z rozszerzenia ma ścieżkę bezwzględną, wbudowane – modes.bin / assets
            BufferedInputStream(if (file != null && file.startsWith("/")) FileInputStream(file) else ModePack.open(context.assets, file ?: ""))
        } catch (e: Exception) {
            AppLog.e(TAG, "mode file", e)
            return
        }
        try {
            if (CompiledXml.isCompiled(input)) {
                CompiledXml.replay(input, handler)
            } else {
                val reader = SAXParserFactory.newInstance().newSAXParser().xmlReader
                reader.contentHandler = handler
                reader.dtdHandler = handler
                reader.entityResolver = handler
                reader.errorHandler = handler
                reader.parse(InputSource(input))
            }
            mode.setProperties(handler.getModeProperties())
        } catch (e: Exception) {
            AppLog.e(TAG, "mode parse", e)   // uszkodzony tryb zostaje z regułami wczytanymi do tego miejsca
        } finally {
            try { input.close() } catch (e: Exception) {}
        }
    }

    companion object {
        internal val LOAD = Any()

        @JvmField var instance = ModeProvider()   // jak parseXML: wołane z AppDump.kt (engine_dump.sh)
    }
}

/** Reads assets/syntax/modes/catalog into [ModeProvider.instance]. */
class ModeCatalogHandler(private val directory: String) : DefaultHandler() {
    override fun resolveEntity(publicId: String?, systemId: String?): InputSource? = XMLUtilities.findEntity(systemId, "catalog.dtd")

    override fun startElement(uri: String?, localName: String?, qName: String, attrs: Attributes) {
        if (qName != "MODE") return
        val name = attrs.getValue("NAME")
        val file = attrs.getValue("FILE")
        if (file == null) Log.e(TAG, "$directory catalog: mode $name without FILE")
        val glob = attrs.getValue("FILE_NAME_GLOB")
        val firstLine = attrs.getValue("FIRST_LINE_GLOB")
        val mode = Mode(name.lowercase(Locale.ROOT))
        // LABEL: nazwa w wyborze składni; bez niej tryb pomocniczy (importowany przez inne), ukryty w wyborze
        attrs.getValue("LABEL")?.let { mode.setProperty("label", it) }
        ModeProvider.instance.addMode(mode)
        mode.setProperty("file", "$directory/$file")
        mode.unsetProperty("filenameGlob")
        if (glob != null) mode.setProperty("filenameGlob", glob)
        mode.unsetProperty("firstlineGlob")
        if (firstLine != null) mode.setProperty("firstlineGlob", firstLine)
        mode.init()
    }
}

object XMLUtilities {
    /** External DTDs are read from the working directory only (Android's parser does not load them). */
    fun findEntity(systemId: String?, name: String): InputSource? {
        if (systemId != null && systemId.endsWith(name)) {
            try {
                return InputSource(BufferedInputStream(FileInputStream(File(name))))
            } catch (e: Exception) {
                // no DTD file: let the parser go on without it
            }
        }
        return null
    }

    /** Parses [input] (XML or compiled, see CompiledXml) with [handler]; returns true on error (as before). */
    @JvmStatic
    @Throws(java.io.IOException::class)
    fun parseXML(input: InputStream, handler: DefaultHandler): Boolean {
        val buffered = BufferedInputStream(input)
        try {
            if (CompiledXml.isCompiled(buffered)) {
                CompiledXml.replay(buffered, handler)
                return false
            }
            val reader = SAXParserFactory.newInstance().newSAXParser().xmlReader
            val source = InputSource(buffered)
            source.systemId = "jedit.jar"
            reader.contentHandler = handler
            reader.dtdHandler = handler
            reader.entityResolver = handler
            reader.errorHandler = handler
            reader.parse(source)
        } catch (e: SAXException) {
            AppLog.e(TAG, "parseXML", e)
            return true
        } catch (e: javax.xml.parsers.ParserConfigurationException) {
            AppLog.e(TAG, "parseXML", e)
            return true
        }
        return false
    }
}

/** jEdit glob → regex: * ? {a,b} {!a} \x; "(re)..." is a regex as is. */
internal fun globToRE(glob: String): String {
    if (glob.startsWith("(re)")) return glob.substring(4)
    val neg = Any()
    val group = Any()
    val state = Stack<Any>()
    val b = StringBuilder()
    var backslash = false
    for (i in glob.indices) {
        val c = glob[i]
        if (backslash) {
            b.append('\\').append(c)
            backslash = false
            continue
        }
        when (c) {
            '\\' -> backslash = true
            '?' -> b.append('.')
            '.', '+', '(', ')' -> b.append('\\').append(c)
            '*' -> b.append(".*")
            '|' -> b.append('|')
            '{' -> {
                b.append('(')
                if (i + 1 != glob.length && glob[i + 1] == '!') {
                    b.append('?')
                    state.push(neg)
                } else {
                    state.push(group)
                }
            }
            ',' -> b.append(if (state.isNotEmpty() && state.peek() === group) '|' else ',')
            '}' -> if (state.isNotEmpty()) {
                b.append(')')
                if (state.pop() === neg) b.append(".*")
            } else {
                b.append('}')
            }
            else -> b.append(c)
        }
    }
    return b.toString()
}
