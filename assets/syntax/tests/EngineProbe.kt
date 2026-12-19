@file:JvmName("EngineProbe")

import java.nio.file.Files
import java.nio.file.Path
import org.gjt.sp.jedit.syntax.ModeProvider
import org.gjt.sp.jedit.syntax.Token
import org.gjt.sp.jedit.syntax.TokenMarker

/**
 * EngineProbe <syntaxDir>: wczytuje każdy tryb katalogu (błędy na stderr, brak TokenMarkera = wyjątek).
 * EngineProbe <syntaxDir> <mode> <file>: tokeny każdej linii pliku jako TYP|tekst.
 * Kompilacja razem z narzędziami z tools (JEditModes).
 */
fun main(args: Array<String>) {
    val n = loadCatalog(Path.of(args[0]).toAbsolutePath()) { m, id, arg -> System.err.println("MODE_ERROR $m $id $arg") }
    if (args.size == 1) {
        for (m in ModeProvider.instance.modes) {
            println("LOAD " + m.name)
            m.loadIfNecessary()
            if (m.tokenMarker == null) throw AssertionError(m.name)
        }
        println("Loaded $n catalog entries")
        return
    }
    val tm = mode(args[1]).tokenMarker
    var ctx: TokenMarker.LineContext? = null
    for (line in Files.readAllLines(Path.of(args[2]))) {
        val (toks, next) = tokens(tm, line, ctx)
        ctx = next
        println("LINE: $line")
        for (t in toks) println(Token.tokenToString(t.id) + "|" + line.substring(t.offset, t.offset + t.length))
    }
}
