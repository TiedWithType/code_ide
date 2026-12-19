@file:JvmName("Dump")

import java.nio.file.Files
import java.nio.file.Path
import org.gjt.sp.jedit.syntax.Token
import org.gjt.sp.jedit.syntax.TokenMarker

/** Dump <syntaxDir> <mode> <file>: tokeny jEdit linia po linii jako [TYP|tekst] (sąsiednie tokeny tego samego typu złączone). */
fun main(a: Array<String>) {
    loadCatalog(Path.of(a[0]).toAbsolutePath()) { m, id, arg -> System.err.println("LOAD_ERROR $m $id $arg") }
    val tm = mode(a[1]).tokenMarker
    var ctx: TokenMarker.LineContext? = null
    for ((n, line) in Files.readAllLines(Path.of(a[2])).withIndex()) {
        val (toks, next) = tokens(tm, line, ctx)
        ctx = next
        val sb = StringBuilder(String.format("%3d ", n + 1))
        var prev: Byte = -1
        val run = StringBuilder()
        fun flush() {
            if (run.isNotEmpty()) sb.append(if (prev == Token.NULL) run else "[" + Token.tokenToString(prev) + "|" + run + "]")
            run.setLength(0)
        }
        for (t in toks) {
            if (t.id != prev) { flush(); prev = t.id }
            run.append(line, t.offset, t.offset + t.length)
        }
        flush()
        println(sb)
    }
}
