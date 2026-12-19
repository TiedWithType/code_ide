@file:JvmName("JEditModes")

import java.nio.file.Path
import java.util.Locale
import javax.swing.text.Segment
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory
import org.gjt.sp.jedit.Mode
import org.gjt.sp.jedit.syntax.DefaultTokenHandler
import org.gjt.sp.jedit.syntax.ModeProvider
import org.gjt.sp.jedit.syntax.Token
import org.gjt.sp.jedit.syntax.TokenMarker
import org.gjt.sp.jedit.syntax.XModeHandler
import org.w3c.dom.Element

/** Wspólne dla narzędzi jEdit: parser XML bez zewnętrznych DTD, katalog trybów, tokeny linii. */
fun xmlBuilder(): DocumentBuilder = DocumentBuilderFactory.newInstance().apply {
    setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
}.newDocumentBuilder()

/**
 * Wczytuje BASE/modes/catalog do ModeProvider.instance (nazwy małymi literami, globy nazwy i 1. linii).
 * Tryby ładują się leniwie przez XModeHandler, który zgłasza błędy do [onError] (tryb, id, argument).
 * Zwraca liczbę wpisów katalogu.
 */
fun loadCatalog(base: Path, onError: (String, String?, Any?) -> Unit = { _, _, _ -> }): Int {
    ModeProvider.instance = object : ModeProvider() {
        override fun loadMode(m: Mode) = super.loadMode(m, object : XModeHandler(m.name) {
            override fun error(id: String?, arg: Any?) = onError(m.name, id, arg)
            override fun getTokenMarker(n: String): TokenMarker? = getMode(n)?.tokenMarker
        })
    }
    val modes = xmlBuilder().parse(base.resolve("modes/catalog").toFile()).getElementsByTagName("MODE")
    for (i in 0 until modes.length) {
        val e = modes.item(i) as Element
        val m = Mode(e.getAttribute("NAME").lowercase(Locale.ROOT))
        m.setProperty("file", base.resolve("modes").resolve(e.getAttribute("FILE")).toString())
        if (e.hasAttribute("FILE_NAME_GLOB")) m.setProperty("filenameGlob", e.getAttribute("FILE_NAME_GLOB"))
        if (e.hasAttribute("FIRST_LINE_GLOB")) m.setProperty("firstlineGlob", e.getAttribute("FIRST_LINE_GLOB"))
        m.init()
        ModeProvider.instance.addMode(m)
    }
    return modes.length
}

/** Tryb po nazwie, wczytany (błąd, gdy brak w katalogu). */
fun mode(name: String): Mode =
    (ModeProvider.instance.getMode(name.lowercase(Locale.ROOT)) ?: error("brak trybu $name")).also { it.loadIfNecessary() }

/** Tokeny jednej linii; [ctx] = kontekst poprzedniej linii, zwraca (tokeny bez END, nowy kontekst). */
fun tokens(tm: TokenMarker, line: String, ctx: TokenMarker.LineContext? = null): Pair<List<Token>, TokenMarker.LineContext> {
    val h = DefaultTokenHandler()
    h.init()
    val next = tm.markTokens(ctx, h, Segment(line.toCharArray(), 0, line.length))
    val out = ArrayList<Token>()
    var t: Token? = h.tokens
    while (t != null) { if (t.id != Token.END) out.add(t); t = t.next }
    return out to next
}

/** Typ tokenu dla każdego znaku linii. */
fun types(tokens: List<Token>, length: Int): ByteArray =
    ByteArray(length).also { a -> for (t in tokens) a.fill(t.id, t.offset, t.offset + t.length) }
