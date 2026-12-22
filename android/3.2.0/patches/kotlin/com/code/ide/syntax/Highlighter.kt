package com.code.ide.syntax

import com.code.ide.textops.LongLines

/** Line layout of the highlighted text (LineIndex in the app, a plain list in host tests). */
interface HighlightLines {
    fun count(): Int
    fun start(line: Int): Int
    fun length(line: Int): Int
    fun lineForOffset(offset: Int): Int
}

/** Where spans go (the editor's Spannable in the app). */
interface HighlightSink {
    fun clear(from: Int, to: Int)
    fun span(color: Int, from: Int, to: Int)
}

/** Token id → foreground colour; null = token not coloured. */
fun interface TokenColors {
    fun color(id: Int): Int?
}

/** Context at the start of each line (cache of the last highlighting pass; not persisted). */
class LineContextCache {
    private val list = ArrayList<TokenMarker.LineContext?>()

    operator fun get(line: Int): TokenMarker.LineContext? = if (line < list.size) list[line] else null

    operator fun set(line: Int, context: TokenMarker.LineContext?) {
        if (line < 0) return
        while (line >= list.size) list.add(null)
        list[line] = context
    }

    /** Zmienia się po [clear]: zapamiętane tokeny długiej linii są wtedy nieaktualne. */
    var edition = 0
        private set

    fun clear() { list.clear(); edition++ }
    fun size(): Int = list.size
}

/**
 * Incremental highlighting pass (former Document.syntaxHighlight loop, 1.0.0 semantics):
 * lines [lstart, lend] are visible; with [change] the edited range [start, end] is re-marked and marking continues
 * past it until a line's end context matches the cached start context of the next line. Lines highlighted in the
 * previous pass ([lastStart], [lastEnd]) that are no longer visible lose their spans.
 *
 * 2.0.0: the pass starts at the first line that can need work instead of line 0 – every line before it only
 * carried the cached context forward (see [firstLine]); the result is identical (host test highlighterFromTop).
 */
object Highlighter {
    /** LONG2: widoczny zakres znaków (z układu edytora) dla długich linii; -1 = nieznany (długie linie bez koloru). */
    @JvmField var focusFrom = -1
    @JvmField var focusTo = -1

    /** C3: tokeny ostatniej długiej linii – samo przewijanie nie przechodzi jej od nowa; każda edycja je unieważnia. */
    private class LongTokens(val cache: LineContextCache, val edition: Int, val marker: TokenMarker, val context: TokenMarker.LineContext?,
                             val line: Int, val offset: Int, val length: Int, val first: Token?)
    @Volatile private var recent: java.lang.ref.SoftReference<LongTokens>? = null

    @JvmStatic
    fun run(
        marker: TokenMarker, text: CharSequence, lines: HighlightLines, cache: LineContextCache, sink: HighlightSink,
        colors: TokenColors, start: Int, end: Int, lstart: Int, lend: Int, change: Boolean, lastStart: Int, lastEnd: Int,
    ) = runFrom(marker, text, lines, cache, sink, colors, start, end, lstart, lend, change, lastStart, lastEnd, -1)

    /** First line whose handling differs from "take the cached context of the next line". */
    internal fun firstLine(lines: HighlightLines, start: Int, end: Int, lstart: Int, stopAfter: Int, change: Boolean, lastStart: Int): Int {
        var first = minOf(lstart, lastStart, stopAfter)
        if (change && end >= 0) first = minOf(first, if (start <= 0) 0 else lines.lineForOffset(start))
        return maxOf(0, first)
    }

    /** [from] < 0: computed with [firstLine]; 0: the literal 1.0.0 pass from the first line. */
    internal fun runFrom(
        marker: TokenMarker, text: CharSequence, lines: HighlightLines, cache: LineContextCache, sink: HighlightSink,
        colors: TokenColors, start: Int, end: Int, lstart: Int, lend: Int, change: Boolean, lastStart: Int, lastEnd: Int,
        from: Int,
    ) {
        if (change) recent = null
        var stopAfter = lend
        if (change && end >= 0) stopAfter = maxOf(lend, lines.lineForOffset(end))
        val count = lines.count()
        var line = if (from >= 0) from else firstLine(lines, start, end, lstart, stopAfter, change, lastStart)
        if (line >= count) return
        var offset = lines.start(line)
        var context: TokenMarker.LineContext? = if (line == 0) null else cache[line]
        val segment = Segment()
        while (line < count) {
            val length = lines.length(line)
            val nextCached = cache[line + 1]
            val atStart = context
            val visible = line in lstart..lend
            if (line in lastStart..lastEnd && !visible) sink.clear(offset, offset + length)
            val inChange = change && start <= offset + length && end >= offset
            val mark = inChange || (!change && visible) || (cache[line] !== context && visible)
            if (mark) {
                sink.clear(offset, offset + length)
                try {
                    val handler = DefaultTokenHandler()
                    segment.set(text, lines.start(line), length)
                    val window = if (length > LongLines.MAX_HIGHLIGHT) LongLines.window(offset, length, focusFrom, focusTo) else null
                    if (window != null) {
                        // LONG2: cała linia przez marker (budżet czasu regexów), spany tylko w oknie; kontekst bez zmian jak dotąd,
                        // by wynik dla następnych linii nie zależał od przewinięcia
                        val known = recent?.get()?.takeIf {
                            it.cache === cache && it.edition == cache.edition && it.marker === marker && it.context === context &&
                                it.line == line && it.offset == offset && it.length == length
                        }
                        var token = if (known != null) known.first else {
                            marker.markTokens(context, handler, segment)
                            handler.getTokens().also {
                                recent = java.lang.ref.SoftReference(LongTokens(cache, cache.edition, marker, context, line, offset, length, it))
                            }
                        }
                        var spans = 0
                        while (token != null && spans < LongLines.MAX_SPANS) {
                            val spanFrom = maxOf(offset + token.offset, window.first)
                            val spanTo = minOf(offset + token.offset + token.length, window.last + 1)
                            if (visible && spanFrom < spanTo) {
                                val color = colors.color(token.id.toInt())
                                if (color != null) { sink.span(color, spanFrom, spanTo); spans++ }
                            }
                            if (offset + token.offset > window.last) break
                            token = token.next
                        }
                    } else {
                    context = LongLines.markTokens(marker, context, handler, segment)
                    var token = handler.getTokens()
                    while (token != null) {
                        if (visible && token.length > 0) {
                            val color = colors.color(token.id.toInt())
                            if (color != null) sink.span(color, offset + token.offset, offset + token.offset + token.length)
                        }
                        token = token.next
                    }
                    }
                } catch (e: Exception) {
                } catch (e: StackOverflowError) {   // PERF1: regex rekurencyjny na długiej linii – linia bez koloru, nie awaria
                }
                cache[line] = atStart
            } else {
                context = cache[line + 1]
            }
            if (line >= stopAfter && nextCached != null && nextCached == context) return
            offset += length + 1
            line++
        }
    }
}
