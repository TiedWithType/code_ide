package com.code.ide.syntax

import android.content.Context
import com.code.ide.plugin.Plugins
import com.code.ide.util.AppLog
import org.json.JSONArray
import org.json.JSONObject
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.File
import java.io.StringReader
import java.util.Locale
import javax.xml.parsers.SAXParserFactory

/**
 * SYN2: tryby składni (jEdit xmode XML) spoza aplikacji: z pluginów i zaimportowane w 2.x (filesDir/syntax-custom/<nazwa>.xml,
 * opis w catalog.json: nazwa, etykieta, glob nazwy, glob 1. linii – nowych tam nie przybywa).
 * Tryby trafiają do [ModeProvider] po katalogu wbudowanym; plik jest czytany przy pierwszym użyciu jak tryby z APK.
 */
object CustomModes {
    const val MAX_BYTES = 256 * 1024
    const val MAX_MODES = 256
    private const val DIR = "syntax-custom"
    private const val CATALOG = "catalog.json"
    private val NAME = Regex("[a-z0-9][a-z0-9_+.#-]{0,39}")

    class Entry(val name: String, val label: String, val glob: String, val firstLine: String) {
        fun toJson(): JSONObject = JSONObject().put("name", name).put("label", label).put("glob", glob).put("firstLine", firstLine)
    }

    /** Wynik walidacji: błędy (puste = poprawny) i liczba reguł / zestawów reguł. */
    class Check(val errors: List<String>, val rules: Int, val ruleSets: Int, val props: Map<String, String>) {
        val ok get() = errors.isEmpty()
    }

    fun dir(context: Context): File = File(context.filesDir, DIR)

    /** Wpisy z catalog.json (uszkodzony plik = brak własnych trybów). */
    fun list(context: Context): List<Entry> = parseCatalog(File(dir(context), CATALOG).takeIf { it.isFile }?.readText() ?: "")

    fun parseCatalog(text: String): List<Entry> = try {
        val a = if (text.isBlank()) JSONArray() else JSONArray(text)
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val n = o.optString("name")
            if (!NAME.matches(n)) null else Entry(n, o.optString("label", n), o.optString("glob"), o.optString("firstLine"))
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun catalogJson(entries: List<Entry>): String = JSONArray().apply { entries.forEach { put(it.toJson()) } }.toString(1)

    /** Nazwa trybu z nazwy pliku: małe litery, dozwolone znaki, bez rozszerzenia (null, gdy nic nie zostaje). */
    fun nameFrom(fileName: String): String? {
        val base = fileName.substringAfterLast('/').substringBeforeLast('.').lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9_+.#-]+"), "-").trim('-', '.')
        return base.take(40).takeIf { NAME.matches(it) }
    }

    /**
     * Walidacja bez kontekstu (testy hosta i urządzenie): rozmiar, poprawny XML bez zewnętrznych encji,
     * korzeń MODE, co najmniej jeden RULES, poprawne wyrażenia regularne (SEQ_REGEXP, SPAN_REGEXP/BEGIN, EOL_SPAN_REGEXP, HASH_CHAR…).
     */
    fun validate(bytes: ByteArray): Check {
        val errors = ArrayList<String>()
        if (bytes.isEmpty()) return Check(listOf("empty"), 0, 0, emptyMap())
        if (bytes.size > MAX_BYTES) return Check(listOf("too_big"), 0, 0, emptyMap())
        // audyt 2.2.0: bez deklaracji encji (rozwinięcie wewnętrznych encji – „billion laughs”); tryby jEdit ich nie używają
        if (String(bytes, Charsets.ISO_8859_1).contains("<!ENTITY", ignoreCase = true)) return Check(listOf("xml: <!ENTITY"), 0, 0, emptyMap())
        // audyt 2.3.0: tylko UTF-8/ASCII – w UTF-16/32 (bajty 0) powyższy filtr encji byłby ominięty
        if (bytes.any { it.toInt() == 0 } || (bytes.size >= 2 && (bytes[0].toInt() and 0xFE) == 0xFE && (bytes[1].toInt() and 0xFE) == 0xFE))
            return Check(listOf("xml: UTF-8"), 0, 0, emptyMap())
        var root: String? = null
        var rules = 0; var ruleSets = 0
        val props = LinkedHashMap<String, String>()
        val text = StringBuilder()
        var regexTag: String? = null
        val handler = object : DefaultHandler() {
            override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))   // bez DTD z sieci/dysku
            override fun startElement(uri: String?, localName: String?, qName: String, attrs: Attributes) {
                if (root == null) root = qName
                when (qName) {
                    "RULES" -> ruleSets++
                    "PROPERTY" -> attrs.getValue("NAME")?.let { props[it] = attrs.getValue("VALUE") ?: "" }
                    "SEQ", "SPAN", "EOL_SPAN", "MARK_FOLLOWING", "MARK_PREVIOUS", "KEYWORDS", "IMPORT" -> rules++
                    "SEQ_REGEXP", "EOL_SPAN_REGEXP", "SPAN_REGEXP" -> rules++
                }
                if (qName == "SEQ_REGEXP" || qName == "EOL_SPAN_REGEXP") regexTag = qName
                if (qName == "BEGIN" && regexParent) regexTag = "SPAN_REGEXP"
                if (qName == "END" && attrs.getValue("REGEXP") == "TRUE") regexTag = "END"
                if (qName == "SPAN_REGEXP") regexParent = true
                attrs.getValue("DIGIT_RE")?.let { checkRegex("DIGIT_RE", it) }
                text.setLength(0)
            }
            var regexParent = false
            override fun characters(ch: CharArray, start: Int, length: Int) { text.append(ch, start, length) }
            override fun endElement(uri: String?, localName: String?, qName: String) {
                if (regexTag != null && (qName == "SEQ_REGEXP" || qName == "EOL_SPAN_REGEXP" || qName == "BEGIN" || qName == "END")) {
                    checkRegex(regexTag!!, text.toString()); regexTag = null
                }
                if (qName == "SPAN_REGEXP") regexParent = false
            }
            fun checkRegex(tag: String, re: String) {
                val p = try { java.util.regex.Pattern.compile(re) } catch (e: java.util.regex.PatternSyntaxException) {
                    if (errors.size < 10) errors.add("regex $tag: ${e.description} :: ${re.take(80)}")
                    return
                }
                if (slowRegex(p, re) && errors.size < 10) errors.add("regex $tag: slow :: ${re.take(80)}")
            }
        }
        try {
            val f = SAXParserFactory.newInstance()
            try { f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) } catch (_: Exception) {}
            val r = f.newSAXParser().xmlReader
            r.contentHandler = handler; r.entityResolver = handler; r.errorHandler = handler
            r.parse(InputSource(ByteArrayInputStream(bytes)))
        } catch (e: SAXParseException) {
            errors.add("xml ${e.lineNumber}:${e.columnNumber}: ${e.message}")
        } catch (e: Exception) {
            errors.add("xml: ${e.message}")
        }
        if (errors.isEmpty() && root != "MODE") errors.add("root")
        if (errors.isEmpty() && ruleSets == 0) errors.add("no_rules")
        if (errors.isEmpty()) for (key in listOf("filenameGlob", "firstlineGlob")) props[key]?.let { checkGlob(key, it)?.let(errors::add) }
        return Check(errors, rules, ruleSets, props)
    }

    /** Audyt 3.0.0: glob trybu (też `(re)…`) dopasowuje się przy otwieraniu każdego pliku, na wątku UI – te same próby co dla reguł. */
    private fun checkGlob(key: String, glob: String): String? {
        if (glob.length > MAX_GLOB) return "$key: > $MAX_GLOB"
        val re = globToRE(glob)
        val p = try { java.util.regex.Pattern.compile(re, java.util.regex.Pattern.CASE_INSENSITIVE) } catch (e: java.util.regex.PatternSyntaxException) {
            return "regex $key: ${e.description} :: ${glob.take(80)}"
        }
        return if (slowRegex(p, re)) "regex $key: slow :: ${glob.take(80)}" else null
    }

    /**
     * AUD-E (ReDoS): wyrażenie z wykładniczym nawracaniem (np. `(a+)+b`) zawiesiłoby wątek UI przy kolorowaniu – ICU nie
     * da się przerwać. Próba przy imporcie: find() na ciągach 8…24 powtórzeń znaków z wyrażenia (+ znak, który nie pasuje);
     * czas rośnie z długością, więc pierwsza próba ponad [SLOW_MS] (powtórzona – nie przypadkowa pauza GC) odrzuca tryb.
     */
    fun slowRegex(p: java.util.regex.Pattern, re: String): Boolean {
        if (nestedQuantifier(re)) return true
        val chars = LinkedHashSet<Char>()
        for (c in re) if (c.isLetterOrDigit() || c in " \t_-.,:;/\\\"'<>=#@$%&*+!?()[]{}") chars.add(c)
        chars.addAll(listOf('a', '1', ' ', '_'))
        val probes = chars.take(24)
        val pairs = re.zipWithNext().filter { (x, y) -> x.isLetterOrDigit() && y.isLetterOrDigit() }.distinct().take(12).map { (x, y) -> "$x$y" }   // (ab|ab)+c
        fun ms(s: String): Long { val t = System.nanoTime(); p.matcher(s).find(); return (System.nanoTime() - t) / 1_000_000 }
        var n = 8
        while (n <= 24) {
            for (c in probes.map { it.toString() } + pairs) {
                val s = c.repeat(n) + "\u0001"
                if (ms(s) > SLOW_MS && ms(s) > SLOW_MS) return true
            }
            n += 4
        }
        return polynomial(p, probes)
    }

    /**
     * AUD3-A2b: wielomianowe nawracanie (`a*a*a*a*b`, `\\s*\\s*\\s*x`) – dla 8…24 znaków jest jeszcze szybkie, a dla linii
     * tysięcy znaków zawiesza wątek (ICU nie da się przerwać). Próba rosnąca: 32 i 64 powtórzenia; odrzucenie, gdy 64 trwa
     * ponad [SLOW_MS] albo czas rośnie ≥ [POLY_RATIO]× przy podwojeniu długości (stopień ≥ 4) i przekracza [POLY_MIN_MS].
     */
    private fun polynomial(p: java.util.regex.Pattern, probes: List<Char>): Boolean {
        fun ms(s: String): Long { val t = System.nanoTime(); p.matcher(s).find(); return (System.nanoTime() - t) / 1_000_000 }
        for (c in probes) {
            val t32 = ms(c.toString().repeat(32) + "\u0001")
            if (t32 > EARLY_MS && ms(c.toString().repeat(32) + "\u0001") > EARLY_MS) return true   // stopień ≥ 6: sama próba 64 zawiesiłaby import – odrzucamy bez niej
            var t64 = ms(c.toString().repeat(64) + "\u0001")
            if (t64 > SLOW_MS || (t64 > POLY_MIN_MS && t64 >= POLY_RATIO * maxOf(t32, 1L))) {
                t64 = minOf(t64, ms(c.toString().repeat(64) + "\u0001"))   // powtórzenie: pauza GC/JIT nie odrzuca dobrego trybu
                if (t64 > SLOW_MS || (t64 > POLY_MIN_MS && t64 >= POLY_RATIO * maxOf(t32, 1L))) return true
            }
        }
        return false
    }

    const val SLOW_MS = 50L
    private const val MAX_GLOB = 1000
    private const val POLY_MIN_MS = 4L
    private const val EARLY_MS = 20L
    private const val POLY_RATIO = 12L
    private val OPEN_RANGE = Regex("""\{\d*,\}""")

    /**
     * Statycznie (niezależnie od silnika – Java 9+ zapamiętuje pętle, ICU na Androidzie nie): grupa z kwantyfikatorem
     * nieograniczonym (*, +, {n,}), której alternatywa składa się tylko z atomów z kwantyfikatorem, ma w środku
     * kwantyfikator nieograniczony i jest pojedynczym atomem albo ma atom opcjonalny (?, *, {0,…}) – `(a+)+`,
     * `(\\w+\\s?)+`, `(\\d+,?)*`. Obowiązkowy separator (`(?:_[0-9]+)*`, `((x)?::)*`) albo `(\\s+\\w+)+` przechodzą.
     */
    fun nestedQuantifier(re: String): Boolean {
        class G { var danger = false; var count = 0; var allQ = true; var opt = false; var unb = false
            fun endAlt() { if (count > 0 && allQ && unb && (count == 1 || opt)) danger = true; count = 0; allQ = true; opt = false; unb = false }
        }
        val stack = ArrayList<G>()
        fun unboundedAt(j: Int): Boolean = j < re.length && (re[j] == '*' || re[j] == '+' ||
            (re[j] == '{' && OPEN_RANGE.find(re, j)?.range?.first == j))
        fun atom(end: Int) {   // atom kończy się przed [end]; kwantyfikator za nim
            val g = stack.lastOrNull() ?: return
            g.count++
            val q = if (end < re.length) re[end] else ' '
            when {
                q == '?' || q == '*' || re.startsWith("{0", end) -> g.opt = true
                q == '+' || q == '{' -> {}
                else -> g.allQ = false
            }
            if (unboundedAt(end)) g.unb = true
        }
        var i = 0
        while (i < re.length) {
            when (re[i]) {
                '\\' -> { i += 2; atom(i) }
                '[' -> {
                    var j = i + 1
                    if (j < re.length && re[j] == '^') j++
                    if (j < re.length && re[j] == ']') j++
                    while (j < re.length && re[j] != ']') { if (re[j] == '\\') j++; j++ }
                    i = j + 1; atom(i)
                }
                '(' -> {
                    stack.add(G())
                    i++
                    if (i < re.length && re[i] == '?') {   // (?: (?= (?! (?<= (?<! (?<name> (?i)
                        i++
                        if (i + 1 < re.length && re[i] == '<' && re[i + 1] != '=' && re[i + 1] != '!') { while (i < re.length && re[i] != '>') i++; i++ }
                        else { while (i < re.length && re[i] != ':' && re[i] != ')' && re[i] != '=' && re[i] != '!') i++; if (i < re.length && re[i] != ')') i++ }
                    }
                }
                ')' -> {
                    val g = stack.removeLastOrNull()
                    i++
                    if (g != null) {
                        g.endAlt()
                        if (g.danger && unboundedAt(i)) return true
                        atom(i)
                    }
                }
                '|' -> { stack.lastOrNull()?.endAlt(); i++ }
                '*', '+', '?' -> { i++; if (i < re.length && (re[i] == '?' || re[i] == '+')) i++ }
                '{' -> { val e = re.indexOf('}', i); i = if (e < 0) re.length else e + 1 }
                '^', '$' -> i++
                else -> { i++; atom(i) }
            }
        }
        return false
    }

    /** AUD-E: zapis przez plik tymczasowy i rename – przerwany zapis nie zostawia uciętego catalog.json. */
    private fun writeAtomic(f: File, text: String) {
        val t = File(f.parentFile, f.name + ".tmp")
        t.writeText(text)
        if (!t.renameTo(f)) { t.delete(); throw java.io.IOException("rename ${f.name}") }
    }

    /** Dodaje tryby zaimportowane w 2.x i z działających pluginów (po katalogu wbudowanym; nazwa wbudowana nie jest nadpisywana). */
    @JvmStatic
    fun register(context: Context) {
        val d = dir(context)
        for (e in list(context)) add(e, File(d, "${e.name}.xml"))
        for (p in Plugins.active(context)) for (label in p.manifest.syntax.keys) {
            val file = p.manifest.syntax.getValue(label)
            val name = nameFrom(file) ?: continue
            val globs = p.content.globs[name]
            add(Entry(name, label, globs?.first.orEmpty(), globs?.second.orEmpty()), File(p.dir ?: continue, "syntax/$file"))
        }
    }

    private fun add(e: Entry, f: File) {
        if (!f.isFile) return
        val old = ModeProvider.instance.getMode(e.name)
        if (old != null && old.getProperty("custom") == null) return
        val m = Mode(e.name)
        m.setProperty("label", e.label)
        m.setProperty("file", f.absolutePath)
        m.setProperty("custom", "1")
        if (e.glob.isNotEmpty()) m.setProperty("filenameGlob", e.glob)
        if (e.firstLine.isNotEmpty()) m.setProperty("firstlineGlob", e.firstLine)
        m.init()
        ModeProvider.instance.addMode(m)
    }

    /**
     * Próbne wczytanie trybów jednego pluginu silnikiem aplikacji (nieznany typ tokenu, brakujący zestaw w DELEGATE); leżą obok siebie i mają
     * pierwszeństwo przed zainstalowanymi. Każdy jest wczytywany raz, także gdy korzystają z niego inne. Null = poprawny, inaczej pierwszy błąd.
     */
    fun trial(context: Context): (File) -> String? {
        var siblings: Map<String?, File>? = null
        val loaded = HashMap<String, Mode>()
        val errors = HashMap<String, String>()
        fun load(name: String, f: File): TokenMarker? {
            val m = Mode(name).apply { setProperty("file", f.absolutePath) }
            loaded[name] = m   // przed wczytaniem: tryby mogą wskazywać na siebie nawzajem
            ModeProvider.instance.loadMode(context, m, object : XModeHandler(name, context) {
                override fun error(what: String, subst: Any?) { errors.putIfAbsent(name, "$what ${subst ?: ""}".trim()) }
                override fun getTokenMarker(modeName: String): TokenMarker? =
                    loaded[modeName]?.getTokenMarker(context) ?: siblings?.get(modeName)?.let { load(modeName, it) }
                        ?: ModeProvider.instance.getMode(modeName)?.getTokenMarker(context)
            })
            return m.getTokenMarker(context)
        }
        return check@{ file ->
            val name = nameFrom(file.name) ?: return@check "name"
            if (siblings == null) siblings = file.parentFile?.listFiles().orEmpty().associateBy { nameFrom(it.name) }
            if (name !in loaded) load(name, file)
            errors[name]
        }
    }

    @Synchronized
    fun remove(context: Context, name: String) {
        val d = dir(context)
        File(d, "$name.xml").delete()
        try { writeAtomic(File(d, CATALOG), catalogJson(list(context).filter { it.name != name })) } catch (e: Exception) { AppLog.e("CodeIDE", "catalog", e) }
        Plugins.changed(context)
    }
}
