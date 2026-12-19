@file:JvmName("CommentProbe")

import java.nio.file.Path
import org.gjt.sp.jedit.syntax.ModeProvider
import org.gjt.sp.jedit.syntax.Token

/** Dla każdego trybu z lineComment / commentStart+commentEnd: czy tekst po znaczniku jest komentarzem. */
fun main(a: Array<String>) {
    loadCatalog(Path.of(a[0]).toAbsolutePath()) { m, id, arg -> System.err.println("LOAD_ERROR $m $id $arg") }
    var bad = 0
    var checked = 0
    fun probe(m: org.gjt.sp.jedit.Mode, line: String, what: String) {
        checked++
        val t = types(tokens(m.tokenMarker, line).first, line.length)[line.indexOf("hello")]
        if (!Token.tokenToString(t).startsWith("COMMENT")) { bad++; println("$what -> ${Token.tokenToString(t)}") }
    }
    for (m in ModeProvider.instance.modes) {
        m.loadIfNecessary()
        val lc = m.getProperty("lineComment") as String?
        val cs = m.getProperty("commentStart") as String?
        val ce = m.getProperty("commentEnd") as String?
        if (!lc.isNullOrBlank()) probe(m, "$lc hello", "LINE  ${m.name} $lc")
        if (!cs.isNullOrBlank() && ce != null) probe(m, "$cs hello $ce", "BLOCK ${m.name} $cs $ce")
    }
    println("checked $checked, not comment: $bad")
}
