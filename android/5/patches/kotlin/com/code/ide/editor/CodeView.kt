package com.code.ide.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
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

/**
 * CODEVIEW (prototyp, etap 0 wersji 5): edytor, który układa i rysuje tylko widoczne linie, więc koszt nie zależy od rozmiaru pliku.
 * Pozycja przewinięcia to [Long] – widok nie ma wysokości tekstu, więc nie obowiązuje go limit 16,7 mln pikseli.
 * Linia do [LONG] znaków = własny StaticLayout (tabulatory, bidi, zawijanie na słowach) z pamięcią ostatnich; dłuższa = siatka kolumn:
 * rysowane są same widoczne znaki, zawijanie co stałą liczbę kolumn. Kolory dostarcza [colors] (liczone poza wątkiem interfejsu).
 */
class CodeView(c: Context) : View(c) {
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

    /** Tokeny linii: trójki początek, koniec, kolor; null = jeszcze nieznane. */
    var colors: (Int) -> IntArray? = { null }
    /** Pierwsza i ostatnia widoczna linia po każdej zmianie. */
    var onVisible: (Int, Int) -> Unit = { _, _ -> }
    private var shownFrom = -1; private var shownTo = -1
    val lineSpan get() = maxOf(0, shownFrom)..shownTo
    /** Czas rysowania ostatniej klatki (ns) – pomiary. */
    var drawNs = 0L; private set

    private class Laid(val layout: StaticLayout, val colored: Boolean)
    private val laid = object : LinkedHashMap<Int, Laid>(256, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, Laid>) = size > KEEP
    }

    fun setTextSizePx(px: Float) { paint.textSize = px; numbers.textSize = px * 0.8f; metrics(); reset() }

    private fun metrics() {
        val m = paint.fontMetricsInt
        lh = m.descent - m.ascent; ascent = -m.ascent; cw = paint.measureText("0")
    }

    fun setContent(t: CharSequence, i: LineIndex) { text = t; index = i; top = 0; left = 0; caret = 0; reset() }
    fun setWrap(on: Boolean) { wrap = on; left = 0; reset() }

    private fun reset() {
        laid.clear(); shownFrom = -1
        gutter = ((index.count().toString().length.coerceAtLeast(2) + 1) * cw).toInt()
        cols = ((width - gutter - 2 * PAD) / cw).toInt().coerceAtLeast(8)
        widest = 0
        if (!wrap) for (n in 0 until index.count()) widest = maxOf(widest, index.length(n) + index.tabs(n) * (TAB - 1))
        rows = if (wrap && width > 0) LineRows(index.count()) { guess(it) } else null
        invalidate()
    }

    /** Liczba wierszy linii przed ułożeniem; dla długich dokładna. */
    private fun guess(n: Int) = maxOf(1, (index.length(n) + index.tabs(n) * (TAB - 1) + cols - 1) / cols)

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { if (w != ow) reset() }

    private fun rowTop(line: Int): Long = (rows?.before(line) ?: line.toLong()) * lh
    private fun lineAt(y: Long): Int = (y / lh).let { r -> rows?.lineAt(r) ?: r.toInt() }.coerceIn(0, index.count() - 1)
    private fun total(): Long = (rows?.total() ?: index.count().toLong()) * lh
    private fun maxTop() = maxOf(0L, total() - height + lh)

    fun scrollToLine(n: Int) { top = rowTop(n.coerceIn(0, index.count() - 1)).coerceIn(0, maxTop()); invalidate() }
    fun scrollBy(dx: Int, dy: Long): Boolean {
        val t = top; val l = left
        top = (top + dy).coerceIn(0, maxTop())
        if (!wrap) left = (left + dx).coerceIn(0, maxOf(0, (widest * cw).toInt() + gutter + 2 * PAD - width))
        if (t == top && l == left) return false
        invalidate(); return true
    }

    /** Nowe kolory linii [from]..[to]. */
    fun recolor(from: Int, to: Int) { for (n in from..to) laid.remove(n); if (to >= shownFrom && from <= shownTo) invalidate() }

    private fun long(n: Int) = index.length(n) > LONG

    private fun layout(n: Int): StaticLayout {
        val tokens = colors(n)
        laid[n]?.let { if (it.colored || tokens == null) return it.layout }
        val from = index.start(n); val len = index.length(n)
        val buf = CharArray(len); Chars.get(text, from, from + len, buf)
        val s = SpannableString(String(buf))
        if (tokens != null) for (i in tokens.indices step 3) if (tokens[i] < minOf(tokens[i + 1], len))
            s.setSpan(ForegroundColorSpan(tokens[i + 2]), tokens[i], minOf(tokens[i + 1], len), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val l = StaticLayout.Builder.obtain(s, 0, len, paint, if (wrap) maxOf(1, width - gutter - 2 * PAD) else 1 shl 20)
            .setIncludePad(false).setUseLineSpacingFromFallbacks(false).build()
        laid[n] = Laid(l, tokens != null)
        return l
    }

    override fun onDraw(canvas: Canvas) {
        val at = System.nanoTime()
        if (index.count() == 0 || height == 0) return
        rows?.let { r ->   // przewijanie w górę: nowe linie ułożone przed rysowaniem, a ich różnica od oszacowania nie przesuwa tekstu pod palcem
            val n = lineAt(top)
            if (n < shownFrom && shownFrom - n < KEEP) for (i in n until shownFrom) if (!long(i)) top += r.set(i, layout(i).lineCount).toLong() * lh
        }
        var n = lineAt(top)
        var y = rowTop(n) - top
        val first = n
        val count = index.count()
        val x = (gutter + PAD - left).toFloat()
        while (n < count && y < height) {
            var r = 1
            canvas.save(); canvas.clipRect(gutter, 0, width, height)
            if (long(n)) { r = if (wrap) guess(n) else 1; grid(canvas, n, x, y) }
            else {
                val l = layout(n); r = l.lineCount
                canvas.translate(x, y.toFloat()); l.draw(canvas)
                rows?.set(n, r)
            }
            canvas.restore()
            if (y > -lh) canvas.drawText((n + 1).toString(), gutter - cw / 2, y.toFloat() + ascent, numbers)
            y += r.toLong() * lh; n++
        }
        val all = total()
        if (all > height) {
            val size = maxOf(height * height.toLong() / all, 96L).toFloat()
            val pos = (height - size) * (top.toDouble() / maxOf(1L, maxTop())).toFloat()
            canvas.drawRect(width - 10f, pos, width - 2f, pos + size, bar)
        }
        if (first != shownFrom || n - 1 != shownTo) { shownFrom = first; shownTo = n - 1; onVisible(first, n - 1) }
        drawNs = System.nanoTime() - at
    }

    /** Długa linia: tylko widoczne wiersze i kolumny. */
    private fun grid(canvas: Canvas, n: Int, x: Float, y: Long) {
        val start = index.start(n); val len = index.length(n); val tokens = colors(n)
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

    /** Zmiana tekstu: [t] już po zmianie; układ tylko zmienionej linii. */
    fun edited(t: CharSequence, at: Int, removed: Int, inserted: CharSequence) {
        val n = index.lineForOffset(at); val before = index.count()
        index = index.updated(t, at, removed, inserted); text = t; caret = at + inserted.length
        if (index.count() != before) { laid.clear(); if (wrap) rows = LineRows(index.count()) { guess(it) } } else { laid.remove(n); rows?.set(n, guess(n)) }
        widest = maxOf(widest, index.length(n))
        invalidate()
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
        private const val TAB = 8
        private const val PAD = 6
    }
}

/** Liczby wierszy linii przy zawijaniu: sumy w drzewie Fenwicka, więc zmiana, pozycja linii i linia na pozycji są w O(log n). */
class LineRows(private val count: Int, guess: (Int) -> Int) {
    private val rows = IntArray(count) { guess(it) }
    private val tree = LongArray(count + 1)
    private var sum = 0L
    private val step = if (count == 0) 0 else Integer.highestOneBit(count)

    init {
        for (i in 1..count) {
            tree[i] += rows[i - 1].toLong(); sum += rows[i - 1]
            val up = i + (i and -i); if (up <= count) tree[up] += tree[i]
        }
    }

    fun total() = sum

    /** Zwraca zmianę liczby wierszy. */
    fun set(line: Int, value: Int): Int {
        val d = value - rows[line]; if (d == 0) return 0
        rows[line] = value; sum += d
        var i = line + 1
        while (i <= count) { tree[i] += d.toLong(); i += i and -i }
        return d
    }

    /** Wiersze przed linią. */
    fun before(line: Int): Long { var i = line; var s = 0L; while (i > 0) { s += tree[i]; i -= i and -i }; return s }

    /** Linia, w której jest wiersz [row]. */
    fun lineAt(row: Long): Int {
        var at = 0; var left = row; var s = step
        while (s > 0) { if (at + s <= count && tree[at + s] <= left) { at += s; left -= tree[at] }; s = s shr 1 }
        return minOf(at, maxOf(0, count - 1))
    }
}
