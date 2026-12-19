@file:JvmName("RegexCheck")

import java.nio.file.Files
import java.nio.file.Path
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.system.exitProcess
import org.w3c.dom.Element

/**
 * ICU (regex Androida) odrzuca nawias klamrowy poza klasą znaków, który nie tworzy kwantyfikatora {n}, {n,}, {n,m}
 * (np. `-?}}`), choć java.util.regex na desktopie go przyjmuje. Zwraca opis błędu albo null.
 */
fun icuBraces(re: String): String? {
    var i = 0
    var inClass = 0
    while (i < re.length) {
        val c = re[i]
        when {
            c == '\\' -> {
                val nx = re.getOrNull(i + 1)
                i += if ((nx == 'p' || nx == 'P' || nx == 'x' || nx == 'N') && re.getOrNull(i + 2) == '{') re.indexOf('}', i).let { if (it < 0) re.length else it - i + 1 } else 2
                continue
            }
            inClass > 0 && c == '[' -> inClass++
            inClass > 0 && c == ']' -> inClass--
            inClass > 0 -> {}
            c == '[' -> { inClass = 1; if (re.getOrNull(i + 1) == '^') i++; if (re.getOrNull(i + 1) == ']') i++ }
            c == '{' -> {
                val m = Regex("""\{\d+(,\d*)?}""").matchAt(re, i) ?: return "'{' bez kwantyfikatora (pozycja $i)"
                i += m.value.length
                continue
            }
            c == '}' -> return "'}' bez pary (pozycja $i)"
        }
        i++
    }
    return null
}

/** RegexCheck <syntaxDir>: każde wyrażenie regularne w plikach XML trybów kompiluje się w java.util.regex i spełnia regułę ICU dla klamer. */
fun main(args: Array<String>) {
    var n = 0
    var errors = 0
    val b = DocumentBuilderFactory.newInstance().apply {
        setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
    }.newDocumentBuilder()
    val files = Files.list(Path.of(args[0], "modes")).use { s -> s.filter { it.toString().endsWith(".xml") }.sorted().toList() }
    for (p in files) {
        val nodes = b.parse(p.toFile()).getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as Element
            val tag = e.tagName
            var re: String? = null
            if (tag == "SEQ_REGEXP" || tag == "EOL_SPAN_REGEXP") re = e.textContent
            if (tag == "BEGIN" && e.parentNode.nodeName == "SPAN_REGEXP") re = e.textContent
            if (tag == "END" && e.getAttribute("REGEXP") == "TRUE") re = e.textContent.replace(Regex("\\$[0-9]+"), "DELIM")
            if (e.hasAttribute("DIGIT_RE")) re = e.getAttribute("DIGIT_RE")
            if (tag == "PROPERTY" && e.getAttribute("NAME").matches(Regex(".*(?:NextLines?|ThisLine)"))) re = e.getAttribute("VALUE")
            if (re == null) continue
            n++
            try {
                Pattern.compile(re)
                icuBraces(re)?.let { println("${p.fileName}:$tag: ICU $it :: $re"); errors++ }
            } catch (ex: PatternSyntaxException) {
                println("${p.fileName}:$tag: ${ex.description} :: $re")
                errors++
            }
        }
    }
    println("Regex patterns: $n, errors: $errors")
    if (errors > 0) exitProcess(1)
}
