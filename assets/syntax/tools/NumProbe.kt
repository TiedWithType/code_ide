@file:JvmName("NumProbe")

import java.nio.file.Path
import org.gjt.sp.jedit.syntax.Token

/** NumProbe dir "mode1,mode2" "lit1 lit2 ...": czy każdy literał jest w całości DIGIT. */
fun main(a: Array<String>) {
    loadCatalog(Path.of(a[0]).toAbsolutePath())
    for (mn in a[1].split(',')) {
        val tm = mode(mn).tokenMarker
        val bad = a[2].split(' ').filter { lit ->
            tokens(tm, "x = $lit ;").first.none { it.id == Token.DIGIT && it.offset == 4 && it.length == lit.length }
        }
        println(String.format("%-12s %s", mn, if (bad.isEmpty()) "OK" else "źle: $bad"))
    }
}
