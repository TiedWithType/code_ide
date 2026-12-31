package com.code.ide.editor

import com.code.ide.syntax.Segment
import com.code.ide.syntax.TokenHandler
import com.code.ide.syntax.TokenMarker
import com.code.ide.text.Chars
import com.code.ide.text.LineIndex
import java.util.concurrent.ConcurrentHashMap

/**
 * CODEVIEW: kolory linii liczone w tle. Najpierw widoczne linie, potem konteksty od początku pliku do widocznego miejsca (nie dalej),
 * a linie pokolorowane bez znanego kontekstu są po dojściu do nich liczone jeszcze raz. Tekst i indeks należą do wątku interfejsu;
 * czytane i zmieniane pod blokadą tego obiektu, samo rozpoznawanie składni jest poza nią.
 */
class LineColors(private val marker: TokenMarker, private var text: CharSequence, private var index: LineIndex, private val color: (Int) -> Int?, private val ready: (Int, Int) -> Unit) {
    /** [exact]: kontekst był pewny; [stale]: linia albo jej kontekst zmieniły się od policzenia. */
    private class Entry(@JvmField val tokens: IntArray, @JvmField @Volatile var exact: Boolean, @JvmField @Volatile var stale: Boolean = false)

    private val lines = ConcurrentHashMap<Int, Entry>()
    /** Kontekst na początku linii; pewny dla linii 0..[done], do [known] sprzed ostatnich zmian. */
    private var contexts = arrayOfNulls<TokenMarker.LineContext>(index.count() + 2)
    @Volatile private var done = 0
    private var known = 0
    /** Linie przed tą trzeba przejść, nawet gdy kontekst się zgadza. */
    private var dirty = 0
    private var edition = 0
    private var from = 0
    /** Linie na ekranie, rosnąco: zwiniętych nie ma, a pierwsza może być przyklejonym nagłówkiem znad ekranu. */
    private var seen = IntArray(0)
    /** Ostatnia linia na ekranie; pusta ostatnia linia pliku nie ma wpisu w indeksie, dopóki nic w niej nie ma. */
    private var shown = -1
    private val to get() = minOf(shown, index.count() - 1)
    private var want = false
    private var stopped = false

    /** Trójki początek, koniec, kolor (przesunięcia w linii) albo null, gdy jeszcze nieznane. */
    fun tokens(line: Int): IntArray? = lines[line]?.tokens

    /** Kontekst na początku linii: pewny albo sprzed ostatnich zmian; null = nieznany. */
    fun context(line: Int): TokenMarker.LineContext? = synchronized(this) { contexts.getOrNull(line) }

    fun show(first: Int, last: Int, lines: IntArray = IntArray(maxOf(0, last - first + 1)) { first + it }) = synchronized(this) {
        from = first; shown = maxOf(last, lines.lastOrNull() ?: 0); seen = lines; want = true
        if (this.lines.size > KEEP) this.lines.keys.removeIf { it < first - KEEP / 4 || it > last + KEEP / 4 }
        wake()
    }

    fun start() { Thread({ while (await()) step() }, "colors").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true }.start() }
    fun stop() = synchronized(this) { stopped = true; wake() }

    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN") private fun wake() = (this as Object).notifyAll()
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN") private fun await(): Boolean = synchronized(this) {
        while (!stopped && !pending()) (this as Object).wait()
        !stopped
    }

    private fun pending() = want || done <= to && done < index.count()

    /** Zmiana w linii [c].line od znaku [at] linii; wywołanie pod blokadą, razem ze zmianą tekstu i indeksu. */
    fun edited(t: CharSequence, i: LineIndex, c: LineIndex.Change, at: Int, removed: Int, inserted: Int) = synchronized(this) {
        text = t; index = i; edition++
        val n = c.line; val end = n + c.old; val d = c.new - c.old
        val last = maxOf(done, known)
        if (d != 0) {
            val old = contexts
            contexts = arrayOfNulls(index.count() + 2)
            System.arraycopy(old, 0, contexts, 0, n + 1)
            if (c.new > 0 && end < old.size) System.arraycopy(old, end, contexts, n + c.new, minOf(old.size - end, contexts.size - n - c.new))
            val kept = ArrayList<Pair<Int, Entry>>()
            for ((k, e) in lines) if (k >= end) kept += k + d to e
            lines.keys.removeIf { it >= n }
            for ((k, e) in kept) lines[k] = e
        } else for (k in n until end) lines[k]?.let { e -> lines[k] = Entry(if (c.old == 1) moved(e.tokens, at, removed, inserted) else e.tokens, false, true) }
        known = if (last >= end) last + d else minOf(last, n)
        done = minOf(done, n)
        dirty = maxOf(n + c.new, if (dirty > end) dirty + d else 0)
        want = true
        wake()
    }

    /** Kolory zmienionej linii do czasu policzenia nowych. */
    private fun moved(t: IntArray, at: Int, removed: Int, inserted: Int): IntArray {
        val r = t.copyOf()
        for (i in r.indices) if (i % 3 != 2 && r[i] > at) r[i] = maxOf(at, r[i] - removed) + inserted
        return r
    }

    /** Jedna porcja pracy; false = nie ma nic do zrobienia. */
    fun step(): Boolean {
        val ask: IntArray
        synchronized(this) {
            if (!pending()) return false
            ask = if (want) seen else NONE
            if (want) { want = false; if (ask.isEmpty()) return true }
        }
        if (ask.isEmpty()) { repeat(BATCH) { if (!context()) return true }; return true }
        var context: TokenMarker.LineContext? = null; var follows = false; var changed = false; var before = -1
        for (n in ask) {
            if (n != before + 1) follows = false
            before = n
            val stop = synchronized(this) { stopped || n >= index.count() || want && (n < from && n != seen.firstOrNull() || n > to) }
            if (stop) break
            if (lines[n]?.let { it.exact || !it.stale && n > done } == true) { follows = false; continue }
            val line = Line()
            synchronized(this) {
                if (stopped || n >= index.count()) return true   // po zatrzymaniu tekst zmienia się już poza tą blokadą
                line.exact = n <= done; line.edition = edition
                line.context = if (line.exact || !follows) contexts[n] else context
                line.read(n)
            }
            val tokens = Tokens()
            context = mark(line, tokens); follows = true
            synchronized(this) {
                if (line.edition != edition) { want = true; return true }
                val fresh = tokens.array()
                val old = lines[n]
                if (old == null || !old.tokens.contentEquals(fresh)) { lines[n] = Entry(fresh, line.exact); changed = true } else { old.exact = line.exact; old.stale = false }
                if (n == done) advance(context)
            }
        }
        if (changed) ready(ask.first(), ask.last())
        return true
    }

    /** Kontekst następnej linii pliku; false = dość na teraz. */
    private fun context(): Boolean {
        val line = Line()
        synchronized(this) {
            if (stopped || want || !pending()) return false
            line.edition = edition; line.context = contexts[done]; line.read(done)
        }
        val end = mark(line, Skip)
        synchronized(this) {
            if (line.edition != edition) return false
            advance(end)
            if (done > to) { if (seen.any { it <= to && lines[it]?.exact != true }) want = true; return false }
        }
        return true
    }

    /** Linia [done] przeliczona, na jej końcu jest [end]. */
    private fun advance(end: TokenMarker.LineContext?) {
        val next = done + 1
        val old = contexts[next]
        if (next <= known && old == end) {   // dalej nic się nie zmieniło
            if (next >= dirty) { done = known; dirty = 0 } else done = next
            return
        }
        val shared = contexts[done]
        contexts[next] = if (shared == end) shared else end
        done = next
        if (known <= next) known = next
        dirty = maxOf(dirty, next + 1)   // dalsze konteksty są jeszcze z poprzedniego stanu tej linii
        lines[next]?.let { it.exact = false; it.stale = true }
    }

    private fun mark(l: Line, handler: TokenHandler): TokenMarker.LineContext? = try {
        val s = Segment(); s.set(l.chars, 0, l.chars.size)
        marker.markTokens(l.context, handler, s)
    } catch (_: Exception) { l.context } catch (_: StackOverflowError) { l.context }   // zły regex trybu: linia bez koloru

    private inner class Line {
        var context: TokenMarker.LineContext? = null
        var chars = CharArray(0)
        var exact = false
        var edition = 0
        fun read(n: Int) { val s = index.start(n); chars = CharArray(index.length(n)); Chars.get(text, s, s + chars.size, chars) }
    }

    private object Skip : TokenHandler {
        override fun handleToken(seg: Segment, id: Byte, offset: Int, length: Int, context: TokenMarker.LineContext) {}
        override fun setLineContext(lineContext: TokenMarker.LineContext) {}
    }

    /** Tokeny od razu jako liczby, sąsiednie w tym samym kolorze scalone: linia 5 MB nie tworzy miliona obiektów. */
    private inner class Tokens : TokenHandler {
        private var a = IntArray(48); private var size = 0
        override fun handleToken(seg: Segment, id: Byte, offset: Int, length: Int, context: TokenMarker.LineContext) {
            val c = color(id.toInt()) ?: return
            if (length <= 0) return
            if (size > 0 && a[size - 1] == c && a[size - 2] == offset) { a[size - 2] = offset + length; return }
            if (size + 3 > a.size) a = a.copyOf(a.size * 2)
            a[size++] = offset; a[size++] = offset + length; a[size++] = c
        }
        override fun setLineContext(lineContext: TokenMarker.LineContext) {}
        fun array(): IntArray = a.copyOf(size)
    }

    private companion object { const val KEEP = 2_000; const val BATCH = 500; val NONE = IntArray(0) }
}
