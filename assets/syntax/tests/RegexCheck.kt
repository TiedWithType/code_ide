@file:JvmName("RegexCheck")

import java.nio.file.Files
import java.nio.file.Path
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.system.exitProcess
import org.w3c.dom.Element

/** RegexCheck <syntaxDir>: każde wyrażenie regularne w plikach XML trybów kompiluje się w java.util.regex. */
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
            } catch (ex: PatternSyntaxException) {
                println("${p.fileName}:$tag: ${ex.description} :: $re")
                errors++
            }
        }
    }
    println("Regex patterns: $n, errors: $errors")
    if (errors > 0) exitProcess(1)
}
