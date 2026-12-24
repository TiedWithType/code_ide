import android.content.Context
import android.content.res.AssetManager
import com.code.ide.syntax.ModeCatalogHandler
import com.code.ide.syntax.Segment
import com.code.ide.syntax.DefaultTokenHandler
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.Token
import com.code.ide.syntax.TokenMarker
import com.code.ide.syntax.XMLUtilities
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

/**
 * Zrzut tokenów silnikiem składni aplikacji (com.code.ide.syntax z APK 2.0.0+ po dex2jar), uruchamiany na JVM.
 * Wyjście jak assets/syntax/tools/Dump: „== plik (tryb)”, potem jedna linia źródła = jedna linia „[TYP|tekst]…”.
 * Tylko API Javy (bez kotlin.*): klasy biblioteki Kotlin w APK są okrojone przez R8 i mają pierwszeństwo na ścieżce klas.
 * Użycie: java -cp silnik.jar:zaślepki AppDumpKt KATALOG_ASSETS PLIK…  (tryb dobierany jak w aplikacji: nazwa + 1. linia)
 */
fun main(args: Array<String>) {
    val am = AssetManager(File(args[0]))
    val ctx = object : Context() { override fun getAssets() = am }
    if (ModeProvider.instance == null) ModeProvider.instance = ModeProvider()
    XMLUtilities.parseXML(ctx.getAssets().open("syntax/modes/catalog"), ModeCatalogHandler("modes"))
    val out = StringBuilder()
    if (args.size > 1 && args[1] == "--all-modes") {   // każdy tryb na tym samym korpusie (pliki args[2..])
        val text = StringBuilder()
        for (i in 2 until args.size) text.append(String(Files.readAllBytes(File(args[i]).toPath()), StandardCharsets.UTF_8)).append('\n')
        val lines = java.util.regex.Pattern.compile("\n").split(text, -1).let { a -> val l = ArrayList<String>(a.size); var i = 0; while (i < a.size) l.add(a[i++]); l }
        val all = ModeProvider.instance.getModes()
        var k = 0
        while (k < all.size) {   // bez iteratora tablicy: klasy kotlin.* w APK są okrojone przez R8
            val mode = all[k++]
            out.append("== * (").append(mode.getName()).append(")\n")
            try {
                mark(out, mode.getTokenMarker(ctx), lines)
            } catch (e: RuntimeException) {
                out.append("! ").append(e).append('\n')
            }
        }
        System.out.print(out)
        return
    }
    for (i in 1 until args.size) {
        val f = File(args[i])
        val lines = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)
        val mode = ModeProvider.instance.getModeForFile(f.getName(), if (lines.isEmpty()) "" else lines[0])
        out.append("== ").append(f.name).append(" (").append(mode?.getName() ?: "-").append(")\n")
        if (mode == null) continue
        mark(out, mode.getTokenMarker(ctx), lines)
    }
    System.out.print(out)
}

/** Linie przez TokenMarker jak w aplikacji: Segment nad CharSequence (Segment.set), kontekst z linii do linii. */
fun mark(out: StringBuilder, marker: TokenMarker, lines: List<String>) {
    val h = DefaultTokenHandler()
    val seg = Segment()
    // typ z wnioskowania: od 3.6.0 APK nie ma atrybutu InnerClasses, więc kotlinc nie zna nazwy TokenMarker.LineContext
    var lc = if (lines.isEmpty()) return else none(marker.markTokens(null, h, seg))
    for (source in lines) {
        // Linia dłuższa niż okno silnika (TokenMarker.CHUNK, 2048) ma budżet 100 ms i wynik zależałby od obciążenia komputera (CI): idzie w częściach
        // do 2048 znaków, każda jak osobna linia. Sam budżet sprawdzają testy hosta.
        var from = 0
        do {
            val to = if (source.length - from > PART) from + PART else source.length
            val line = StringBuilder(); line.append(source, from, to)   // bez substring: kotlinc dodałby wywołanie kotlin.*
            h.init()
            seg.set(line, 0, line.length)
            lc = marker.markTokens(lc, h, seg)
            var t: Token? = h.getTokens()
            while (t != null && t.id != Token.END) {
                out.append('[').append(Token.TOKEN_TYPES[t.id.toInt()]).append('|').append(line, t.offset, t.offset + t.length).append(']')
                t = t.next
            }
            out.append('\n')
            from = to
        } while (from < source.length)
    }
}

private fun <T> none(x: T): T? = null

private const val PART = 2048
