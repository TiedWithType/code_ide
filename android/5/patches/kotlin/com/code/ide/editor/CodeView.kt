package com.code.ide.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RenderNode
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.OverScroller
import com.code.ide.compat.Chars
import com.code.ide.compat.LineIndex
import com.code.ide.textops.TabWidth

/**
 * CODEVIEW (prototyp, etap 0 wersji 5): edytor, który układa i rysuje tylko widoczne linie, więc koszt nie zależy od rozmiaru pliku.
 * Pozycja przewinięcia to [Long] – widok nie ma wysokości tekstu, więc nie obowiązuje go limit 16,7 mln pikseli.
 * Linia do [LONG] znaków = własny StaticLayout (tabulatory, bidi, zawijanie na słowach) z pamięcią ostatnich; dłuższa = siatka kolumn:
 * rysowane są same widoczne znaki, zawijanie co stałą liczbę kolumn (tabulator i znak szeroki zajmują jedną). Narysowana linia zostaje
 * w RenderNode, więc przewijanie tylko ją przesuwa. Kolory liczy w tle [LineColors].
 */
class CodeView(c: Context) : View(c) {
    /** Podkreślenie falą zakresu tekstu. */
    class Mark(@JvmField val start: Int, @JvmField val end: Int, @JvmField val color: Int)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC0CAF5.toInt() }
    private val numbers = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.RIGHT; color = 0xFF737AA2.toInt() }
    private val bar = Paint().apply { color = 0x80808080.toInt() }

    var text: CharSequence = ""; private set
    var index: LineIndex = LineIndex.of(""); private set
    var wrap = false; private set
    private var rows: LineRows? = null
    private var lh = 1; private var ascent = 0; private var cw = 1f
    private var gutter = 0; private var cols = 80
    var top = 0L; private set
    private var left = 0
    private var widest = 0
    var caret = 0; private set

    var colors: LineColors? = null; private set
    /** Szerokość tabulatora w znakach. */
    var tabSize = 2
        set(v) { if (field != v) { field = v; reset() } }
    var marks: List<Mark> = emptyList()
        set(v) { field = v; invalidate() }
    private val wave = Path()
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var shownFrom = -1; private var shownTo = -1
    /** Czas rysowania ostatniej klatki (ns) – pomiary. */
    var drawNs = 0L; private set

    private class Laid(val layout: StaticLayout, val tokens: IntArray?) { var node: RenderNode? = null }
    private val laid = object : LinkedHashMap<Int, Laid>(256, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, Laid>) = size > KEEP
    }

    fun setTextSizePx(px: Float) { paint.textSize = px; numbers.textSize = px * 0.8f; metrics(); reset() }

    private fun metrics() {
        val m = paint.fontMetricsInt
        lh = m.descent - m.ascent; ascent = -m.ascent; cw = paint.measureText("0")
    }

    /** Nowy tekst; [painter] musi mieć ten sam tekst i indeks. */
    fun setContent(t: CharSequence, i: LineIndex, painter: LineColors?) {
        colors?.stop()
        text = t; index = i; top = 0; left = 0; caret = 0; marks = emptyList(); colors = painter
        reset()
        painter?.start()
    }

    fun setWrap(on: Boolean) { wrap = on; left = 0; reset() }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); colors?.stop() }

    private fun reset() {
        laid.clear(); shownFrom = -1
        gutter = gutterWidth()
        cols = ((width - gutter - 2 * PAD) / cw).toInt().coerceAtLeast(8)
        widest = 0
        if (!wrap) for (n in 0 until index.count()) widest = maxOf(widest, columns(n))
        rows = if (wrap && width > 0) LineRows(lines()) { guess(it) } else null
        invalidate()
    }

    private fun gutterWidth() = ((lines().toString().length.coerceAtLeast(2) + 1) * cw).toInt()

    /** Linie na ekranie: po końcowym znaku nowej linii jest jeszcze pusta, której indeks nie ma. */
    fun lines() = index.count() + if (text.isNotEmpty() && index.start(index.count() - 1) + index.length(index.count() - 1) < text.length) 1 else 0
    private fun len(n: Int) = if (n < index.count()) index.length(n) else 0
    private fun start(n: Int) = if (n < index.count()) index.start(n) else text.length
    private fun columns(n: Int) = if (n < index.count()) index.length(n) + index.tabs(n) * (tabSize - 1) else 0

    /** Liczba wierszy linii przed ułożeniem; dla długich dokładna. */
    private fun guess(n: Int) = maxOf(1, ((if (long(n)) len(n) else columns(n)) + cols - 1) / cols)

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { if (w != ow) reset() }

    private fun rowTop(line: Int): Long = (rows?.before(line) ?: line.toLong()) * lh
    private fun lineAt(y: Long): Int = (y / lh).let { r -> rows?.lineAt(r) ?: r.toInt() }.coerceIn(0, lines() - 1)
    private fun total(): Long = (rows?.total() ?: lines().toLong()) * lh
    private fun maxTop() = maxOf(0L, total() - height + lh)

    fun scrollToLine(n: Int) { top = rowTop(n.coerceIn(0, lines() - 1)).coerceIn(0, maxTop()); invalidate() }
    fun scrollBy(dx: Int, dy: Long): Boolean {
        val t = top; val l = left
        top = (top + dy).coerceIn(0, maxTop())
        if (!wrap) left = (left + dx).coerceIn(0, maxOf(0, (widest * cw).toInt() + gutter + 2 * PAD - width))
        if (t == top && l == left) return false
        invalidate(); return true
    }

    /** Nowe kolory linii [from]..[to] (z [LineColors], w wątku interfejsu). */
    fun recolored(from: Int, to: Int) { if (to >= shownFrom && from <= shownTo) invalidate() }

    private fun long(n: Int) = len(n) > LONG

    private fun laid(n: Int): Laid {
        val tokens = colors?.tokens(n)
        laid[n]?.let { if (it.tokens === tokens || tokens == null) return it }
        val from = start(n); val len = len(n)
        val buf = CharArray(len); Chars.get(text, from, from + len, buf)
        val s = SpannableString(String(buf))
        if (tokens != null) for (i in tokens.indices step 3) if (tokens[i] < minOf(tokens[i + 1], len))
            s.setSpan(ForegroundColorSpan(tokens[i + 2]), tokens[i], minOf(tokens[i + 1], len), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (n < index.count() && index.tabs(n) > 0) TabWidth.apply(s, paint, tabSize)
        val l = StaticLayout.Builder.obtain(s, 0, len, paint, if (wrap) maxOf(1, width - gutter - 2 * PAD) else 1 shl 20)
            .setIncludePad(false).setUseLineSpacingFromFallbacks(false).build()
        return Laid(l, tokens).also { laid[n] = it }
    }

    private fun paint(canvas: Canvas, l: Laid, x: Float, y: Float) {
        canvas.translate(x, y)
        if (canvas.isHardwareAccelerated) {
            var node = l.node
            if (node == null || !node.hasDisplayList()) {
                val w = if (wrap) l.layout.width else Math.ceil(l.layout.getLineWidth(0).toDouble()).toInt() + 1
                node = RenderNode("line").apply { setPosition(0, 0, w, l.layout.height); clipToBounds = false }
                l.layout.draw(node.beginRecording()); node.endRecording(); l.node = node
            }
            canvas.drawRenderNode(node)
        } else l.layout.draw(canvas)
        canvas.translate(-x, -y)
    }

    /** Położenie na ekranie narysowanych linii, od pierwszej widocznej. */
    private var tops = LongArray(64)

    private fun waves(canvas: Canvas, first: Int, last: Int, x0: Float) {
        val step = 2 * resources.displayMetrics.density
        pen.strokeWidth = step * 0.65f
        val from = start(first); val to = start(last) + len(last)
        for (m in marks) {
            if (m.end < from || m.start > to) continue
            pen.color = m.color; wave.rewind()
            for (n in maxOf(first, index.lineForOffset(m.start))..minOf(last, index.lineForOffset(m.end))) {
                val a = maxOf(0, m.start - start(n)); val b = minOf(len(n), m.end - start(n))
                if (b < a || a == b && m.end > m.start) continue
                fun row(r: Int, left: Float, right: Float) {
                    val y = tops[n - first] + r * lh + ascent + 1.5f * step
                    var x = maxOf(x0 + left, gutter - 2 * step); val end = minOf(maxOf(x0 + right, x0 + left + 4 * step), width.toFloat())
                    if (y < 0 || y > height + lh || x >= end) return
                    var up = true
                    wave.moveTo(x, y)
                    while (x < end) { x += step; wave.lineTo(x, if (up) y + step else y); up = !up }
                }
                if (long(n)) {
                    val per = if (wrap) cols else len(n)
                    val top = if (wrap) (-tops[n - first] / lh).toInt().coerceAtLeast(0) else 0
                    for (r in maxOf(a / per, top)..minOf(maxOf(a, b - 1) / per, top + height / lh + 1)) row(r, (maxOf(a, r * per) - r * per) * cw, (minOf(b, (r + 1) * per) - r * per) * cw)
                } else {
                    val l = laid(n).layout
                    for (r in l.getLineForOffset(a)..l.getLineForOffset(b)) {
                        val s = maxOf(a, l.getLineStart(r)); val e = minOf(b, l.getLineVisibleEnd(r))
                        if (e < s || e == s && b > a) continue
                        val x1 = l.getPrimaryHorizontal(s)
                        // koniec na granicy zawiniętego wiersza ma współrzędną następnego
                        val x2 = if (e == l.getLineEnd(r) && r < l.lineCount - 1) l.getLineRight(r) else l.getPrimaryHorizontal(e)
                        row(r, minOf(x1, x2), maxOf(x1, x2))
                    }
                }
            }
            canvas.drawPath(wave, pen)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val at = System.nanoTime()
        if (height == 0) return
        rows?.let { r ->   // przewijanie w górę: nowe linie ułożone przed rysowaniem, a ich różnica od oszacowania nie przesuwa tekstu pod palcem
            val n = lineAt(top)
            if (n < shownFrom && shownFrom - n < KEEP) for (i in n until shownFrom) if (!long(i)) top += r.set(i, laid(i).layout.lineCount).toLong() * lh
        }
        var n = lineAt(top)
        var y = rowTop(n) - top
        val first = n
        val count = lines()
        val x = (gutter + PAD - left).toFloat()
        canvas.save(); canvas.clipRect(gutter, 0, width, height)
        while (n < count && y < height) {
            val r: Int
            if (long(n)) { r = if (wrap) guess(n) else 1; grid(canvas, n, x, y) }
            else { val l = laid(n); r = l.layout.lineCount; paint(canvas, l, x, y.toFloat()); rows?.set(n, r) }
            tops[n - first] = y
            y += r.toLong() * lh; n++
            if (n - first == tops.size) tops = tops.copyOf(tops.size * 2)
        }
        if (marks.isNotEmpty()) waves(canvas, first, n - 1, x)
        canvas.restore()
        for (i in first until n) if (tops[i - first] > -lh) canvas.drawText((i + 1).toString(), gutter - cw / 2, tops[i - first].toFloat() + ascent, numbers)
        val all = total()
        if (all > height) {
            val size = maxOf(height * height.toLong() / all, 96L).toFloat()
            val pos = (height - size) * (top.toDouble() / maxOf(1L, maxTop())).toFloat()
            canvas.drawRect(width - 10f, pos, width - 2f, pos + size, bar)
        }
        if (first != shownFrom || n - 1 != shownTo) { shownFrom = first; shownTo = n - 1; colors?.show(first, n - 1) }
        drawNs = System.nanoTime() - at
    }

    /** Długa linia: tylko widoczne wiersze i kolumny. */
    private fun grid(canvas: Canvas, n: Int, x: Float, y: Long) {
        val start = index.start(n); val len = index.length(n); val tokens = colors?.tokens(n)
        val per = if (wrap) cols else len
        var row = if (wrap && y < 0) (-y / lh).toInt() else 0
        while (true) {
            val rowStart = row.toLong() * per
            val ry = y + row.toLong() * lh
            if (rowStart >= len || ry >= height) break
            val a = (rowStart + if (wrap) 0 else (left / cw).toInt()).coerceAtMost(len.toLong()).toInt()
            val b = minOf(len.toLong(), if (wrap) rowStart + per else a + cols + 2L).toInt()
            if (a < b) {
                val buf = CharArray(b - a); Chars.get(text, start + a, start + b, buf)
                for (i in buf.indices) if (buf[i] == '\t') buf[i] = ' '
                val px = if (wrap) x else x + a * cw
                run(canvas, buf, a, b, px, ry.toFloat() + ascent, tokens)
            }
            if (!wrap) break
            row++
        }
    }

    private fun run(canvas: Canvas, buf: CharArray, a: Int, b: Int, x: Float, y: Float, tokens: IntArray?) {
        val plain = paint.color
        var at = a
        if (tokens != null && tokens.isNotEmpty()) {
            var lo = 0; var hi = tokens.size / 3   // pierwszy token, który kończy się za a
            while (lo < hi) { val m = (lo + hi) ushr 1; if (tokens[m * 3 + 1] <= a) lo = m + 1 else hi = m }
            while (lo * 3 < tokens.size && at < b) {
                val s = maxOf(tokens[lo * 3], at); val e = minOf(tokens[lo * 3 + 1], b)
                if (s >= b) break
                if (s > at) canvas.drawText(buf, at - a, s - at, x + (at - a) * cw, y, paint)
                paint.color = tokens[lo * 3 + 2]; canvas.drawText(buf, s - a, e - s, x + (s - a) * cw, y, paint); paint.color = plain
                at = e; lo++
            }
        }
        if (at < b) canvas.drawText(buf, at - a, b - at, x + (at - a) * cw, y, paint)
    }

    /** Zastępuje [from, to) tekstem [with]; układane i kolorowane od nowa są tylko zmienione linie. */
    fun replace(from: Int, to: Int, with: CharSequence) {
        val t = text as Editable
        val removed = t.subSequence(from, to).toString()
        val was = lines(); val had = index.count()
        val change: LineIndex.Change
        synchronized(colors ?: this) {
            t.replace(from, to, with)
            change = index.edit(t, from, removed, with)
            colors?.edited(t, index, change, from - index.start(change.line), removed.length, with.length)
        }
        caret = from + with.length
        val n = change.line; val now = lines()
        val tail = n + change.old < had
        val old = if (tail) change.old else was - n
        val new = if (tail) change.new else now - n
        if (now != was) {
            val keep = laid.entries.filter { it.key < n || it.key >= n + old }.map { (if (it.key < n) it.key else it.key + now - was) to it.value }
            laid.clear(); for ((k, l) in keep) laid[k] = l
            shownFrom = -1
        }
        for (i in n until n + new) laid.remove(i)
        rows?.let { if (old == 1 && new == 1) it.set(n, guess(n)) else it.splice(n, old, new, ::guess) }
        for (i in n until n + change.new) widest = maxOf(widest, columns(i))
        if (marks.isNotEmpty()) marks = marks.mapNotNull { m ->
            val d = with.length - removed.length
            if (m.end <= from) m else if (m.start >= to) Mark(m.start + d, m.end + d, m.color) else null
        }
        if (gutterWidth() != gutter) reset() else invalidate()
    }

    // --- dotyk ---------------------------------------------------------------------------------------------------

    private val scroller = OverScroller(c)
    private var flingY = 0
    private val gestures = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { scroller.forceFinished(true); return true }
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { scrollBy(dx.toInt(), dy.toLong()); return true }
        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean {
            flingY = 0
            scroller.fling(left, 0, -vx.toInt(), -vy.toInt(), 0, Int.MAX_VALUE, Int.MIN_VALUE, Int.MAX_VALUE)
            postInvalidateOnAnimation(); return true
        }
    })
    private var dragging = false

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) dragging = e.x > width - 60
        if (dragging) {   // suwak: cały plik jednym ruchem
            top = (maxTop() * (e.y / height).coerceIn(0f, 1f).toDouble()).toLong(); invalidate(); return true
        }
        return gestures.onTouchEvent(e)
    }

    override fun computeScroll() {
        if (!scroller.computeScrollOffset()) return
        val y = scroller.currY
        val moved = scrollBy(scroller.currX - left, (y - flingY).toLong()); flingY = y
        if (moved || y == 0) postInvalidateOnAnimation() else scroller.forceFinished(true)
    }

    companion object {
        /** Dłuższa linia jest rysowana siatką kolumn. */
        const val LONG = 4_000
        private const val KEEP = 400
        private const val PAD = 6
    }
}
