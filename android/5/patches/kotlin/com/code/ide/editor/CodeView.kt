package com.code.ide.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RenderNode
import android.text.Selection
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.content.ClipData
import android.content.ClipboardManager
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.code.ide.compat.Chars
import com.code.ide.compat.LineIndex
import com.code.ide.document.Document
import com.code.ide.textops.TabWidth

/**
 * CODEVIEW (prototyp wersji 5, etap 2 – pisanie): edytor, który układa i rysuje tylko widoczne linie, więc koszt nie zależy od rozmiaru pliku.
 * Pozycja przewinięcia to [Long] – widok nie ma wysokości tekstu, więc nie obowiązuje go limit 16,7 mln pikseli.
 * Linia do [LONG] znaków = własny StaticLayout (tabulatory, bidi, zawijanie na słowach) z pamięcią ostatnich; dłuższa = siatka kolumn:
 * rysowane są same widoczne znaki, zawijanie co stałą liczbę kolumn (tabulator i znak szeroki zajmują jedną). Narysowana linia zostaje
 * w RenderNode, więc przewijanie tylko ją przesuwa. Kolory liczy w tle [LineColors].
 * Tekst zmienia się tylko przez [CodeText]: klawiatura ekranowa ([CodeInput]), sprzętowa ([CodeKeys]), schowek i kod aplikacji idą tą samą drogą.
 */
class CodeView(c: Context) : View(c) {
    /** Podkreślenie falą zakresu tekstu. */
    class Mark(@JvmField val start: Int, @JvmField val end: Int, @JvmField val color: Int)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC0CAF5.toInt() }
    private val numbers = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.RIGHT; color = 0xFF737AA2.toInt() }
    private val bar = Paint().apply { color = 0x80808080.toInt() }

    var text = CodeText("", this, this); private set
    var index: LineIndex = LineIndex.of(""); private set
    var wrap = false; private set
    private var rows: LineRows? = null
    private var lh = 1; private var ascent = 0; private var cw = 1f
    private var gutter = 0; private var cols = 80
    var top = 0L; private set
    private var left = 0
    private var widest = 0
    val selStart: Int get() = Selection.getSelectionStart(text).coerceAtLeast(0)
    val selEnd: Int get() = Selection.getSelectionEnd(text).coerceAtLeast(0)
    var editable = true
    /** Historia cofania; dostaje każdą zmianę. */
    var document: Document? = null
    /** Po zmianie tekstu albo zaznaczenia. */
    var changed: Runnable? = null
    var inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    private val fill = Paint()
    var selectionColor = 0x553D59A1
    var caretColor = 0xFFC0CAF5.toInt()
    var lineColor = 0x14FFFFFF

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
        batch++
        text = CodeText(t, painter ?: this, this); index = i; count = lines(); top = 0; left = 0; marks = emptyList(); colors = painter
        Selection.setSelection(text, 0)
        reset()
        painter?.start()
        batch--
        sent.fill(0); restartInput()
    }

    fun setWrap(on: Boolean) { val n = lineAt(top); wrap = on; left = 0; reset(); scrollToLine(n) }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); colors?.stop(); touch.finish() }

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
    fun len(n: Int) = if (n < index.count()) index.length(n) else 0
    fun start(n: Int) = if (n < index.count()) index.start(n) else text.length
    private fun columns(n: Int) = if (n < index.count()) index.length(n) + index.tabs(n) * (tabSize - 1) else 0

    /** Liczba wierszy linii przed ułożeniem; dla długich dokładna. */
    private fun guess(n: Int) = maxOf(1, ((if (long(n)) len(n) else columns(n)) + cols - 1) / cols)

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w != ow) { val n = if (ow > 0) lineAt(top) else 0; reset(); if (n > 0) scrollToLine(n) }
        if (isFocused && h < oh) reveal(selEnd)   // wysunięta klawiatura nie zasłania kursora
    }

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
        touch.scrolled(); invalidate(); return true
    }

    /** Nowe kolory linii [from]..[to] (z [LineColors], w wątku interfejsu). */
    fun recolored(from: Int, to: Int) { if (to >= shownFrom && from <= shownTo) invalidate() }

    private fun long(n: Int) = len(n) > LONG

    // --- miejsca w tekście ---------------------------------------------------------------------------------------

    /** Miejsce znaku: linia, wiersz ekranu w linii, odległość od początku tekstu w poziomie. */
    class Place(@JvmField val line: Int, @JvmField val row: Int, @JvmField val x: Float)

    val rowHeight: Int get() = lh
    val gutterEnd: Int get() = gutter
    fun left() = left
    fun page() = maxOf(1, height / lh - 1)
    fun lineEnd(n: Int) = start(n) + len(n)
    fun lineOf(o: Int) = if (o >= text.length) lines() - 1 else index.lineForOffset(o)

    /** Układ linii; liczba jej wierszy przestaje być oszacowaniem. */
    private fun layout(n: Int): StaticLayout = laid(n).layout.also { rows?.set(n, it.lineCount) }
    private fun rowsOf(n: Int) = if (!wrap) 1 else if (long(n)) guess(n) else layout(n).lineCount

    fun at(o: Int): Place {
        val n = lineOf(o); val c = (o - start(n)).coerceIn(0, len(n))
        if (long(n)) { val r = if (!wrap) 0 else minOf(c / cols, guess(n) - 1); return Place(n, r, (c - r * cols) * cw) }
        val l = layout(n); val r = l.getLineForOffset(c)
        return Place(n, r, l.getPrimaryHorizontal(c))
    }

    private fun offset(n: Int, row: Int, x: Float): Int {
        if (long(n)) {
            var c = Math.round(maxOf(0f, x) / cw)
            if (wrap) c = row * cols + minOf(c, if (row < guess(n) - 1) cols - 1 else cols)
            val o = start(n) + minOf(c, len(n))
            return if (o > start(n) && o < lineEnd(n) && text[o].isLowSurrogate() && text[o - 1].isHighSurrogate()) o - 1 else o
        }
        return start(n) + layout(n).getOffsetForHorizontal(row, x)
    }
    fun rowStart(p: Place) = start(p.line) + if (long(p.line)) (if (wrap) p.row * cols else 0) else layout(p.line).getLineStart(p.row)
    fun rowEnd(p: Place): Int {
        if (p.row >= rowsOf(p.line) - 1) return lineEnd(p.line)
        return start(p.line) + (if (long(p.line)) (p.row + 1) * cols else layout(p.line).getLineEnd(p.row)) - 1
    }

    /** O [by] wierszy ekranu dalej, w kolumnie [x]. */
    fun moved(p: Place, by: Int, x: Float): Int {
        var n = p.line; var r = p.row
        repeat(Math.abs(by)) {
            if (by > 0) { if (r + 1 < rowsOf(n)) r++ else if (n < lines() - 1) { n++; r = 0 } else return if (Math.abs(by) == 1) text.length else offset(n, r, x) }
            else if (r > 0) r-- else if (n > 0) { n--; r = rowsOf(n) - 1 } else return if (Math.abs(by) == 1) 0 else offset(n, r, x)
        }
        return offset(n, r, x)
    }

    /** Znak pod punktem widoku. */
    fun offsetAt(px: Float, py: Float): Int {
        val y = (top + py.toLong()).coerceIn(0, maxOf(0, total() - 1)); val n = lineAt(y)
        val r = ((y - rowTop(n)) / lh).toInt().coerceIn(0, rowsOf(n) - 1)
        return offset(n, r, px - gutter - PAD + left)
    }

    /** Punkt widoku (góra wiersza), w którym stoi kursor przed znakiem [o]. */
    fun spot(o: Int, out: FloatArray) { val p = at(o); out[0] = gutter + PAD - left + p.x; out[1] = (rowTop(p.line) + p.row.toLong() * lh - top).toFloat() }

    /** Przewija tyle, ile trzeba, żeby znak [o] był widoczny. */
    fun reveal(o: Int) {
        if (height == 0) return
        for (turn in 0 until 4) {
            val p = at(o); val y = rowTop(p.line) + p.row.toLong() * lh
            val to = (if (y < top) y - lh / 2 else if (y + lh + lh / 2 > top + height) y + lh + lh / 2 - height else top).coerceIn(0, maxTop())
            if (to == top) break
            top = to
            if (wrap) for (n in lineAt(top)..p.line) rowsOf(n)   // dokładne wysokości na ekranie, potem jeszcze raz
            else break
        }
        if (!wrap) {
            val x = at(o).x; val room = width - gutter - 2 * PAD; val m = minOf(4 * cw, room / 4f)
            if (x < left + m) left = maxOf(0, (x - m).toInt()) else if (x > left + room - m) left = (x - room + m).toInt()
        }
        invalidate()
    }

    /** Góra i dół suwaka albo null, gdy wszystko się mieści. */
    fun thumb(): FloatArray? {
        val all = total()
        if (all <= height) return null
        val size = maxOf(height * height.toLong() / all, 96L).toFloat()
        val pos = (height - size) * (top.toDouble() / maxOf(1L, maxTop())).toFloat()
        return floatArrayOf(pos, pos + size)
    }
    fun scrollToThumb(y: Float) {
        val t = thumb() ?: return
        top = (maxTop() * (y / maxOf(1f, height - (t[1] - t[0]))).coerceIn(0f, 1f).toDouble()).toLong(); touch.scrolled(); invalidate()
    }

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

    /** Widoczne fragmenty wierszy z tekstem [a]..[b] w liniach [first]..[last]: góra wiersza, lewa i prawa krawędź; [eol] = zaznaczony koniec linii ma szerokość. */
    private inline fun segments(first: Int, last: Int, a0: Int, b0: Int, x0: Float, eol: Boolean, draw: (Float, Float, Float) -> Unit) {
        if (b0 < start(first) || a0 > lineEnd(last)) return
        for (n in maxOf(first, lineOf(a0))..minOf(last, lineOf(b0))) {
            val a = maxOf(0, a0 - start(n)); val b = minOf(len(n), b0 - start(n)); val y0 = tops[n - first]
            val tail = if (eol && b0 > lineEnd(n)) cw * 0.6f else 0f
            if (b < a || a == b && b0 > a0 && tail == 0f) continue
            if (long(n)) {
                val per = if (wrap) cols else len(n)
                val r0 = maxOf(a / per, if (wrap) (-y0 / lh).toInt().coerceAtLeast(0) else 0)
                for (r in r0..minOf(maxOf(a, b - 1) / per, r0 + height / lh + 1))
                    draw((y0 + r.toLong() * lh).toFloat(), x0 + (maxOf(a, r * per) - r * per) * cw, x0 + (minOf(b.toLong(), (r + 1L) * per) - r * per) * cw)
            } else {
                val l = laid(n).layout; val end = l.getLineForOffset(b)
                for (r in l.getLineForOffset(a)..end) {
                    val s = maxOf(a, l.getLineStart(r)); val e = minOf(b, l.getLineVisibleEnd(r))
                    if (e < s || e == s && b > a) continue
                    val x1 = l.getPrimaryHorizontal(s)
                    // koniec na granicy zawiniętego wiersza ma współrzędną następnego
                    val x2 = if (e == l.getLineEnd(r) && r < l.lineCount - 1) l.getLineRight(r) else l.getPrimaryHorizontal(e)
                    val y = y0 + r * lh
                    if (y > -lh && y < height) draw(y.toFloat(), x0 + minOf(x1, x2), x0 + maxOf(x1, x2) + if (r == end) tail else 0f)
                }
            }
        }
    }

    private fun waves(canvas: Canvas, first: Int, last: Int, x0: Float) {
        val step = 2 * resources.displayMetrics.density
        pen.strokeWidth = step * 0.65f
        for (m in marks) {
            pen.color = m.color; wave.rewind()
            segments(first, last, m.start, m.end, x0, false) { top, x1, x2 ->
                val y = top + ascent + 1.5f * step
                var x = maxOf(x1, gutter - 2 * step); val end = minOf(maxOf(x2, x1 + 4 * step), width.toFloat())
                var up = true
                if (x < end) wave.moveTo(x, y)
                while (x < end) { x += step; wave.lineTo(x, if (up) y + step else y); up = !up }
            }
            canvas.drawPath(wave, pen)
        }
    }

    /** Pod tekstem: linia kursora i zaznaczenie. */
    private fun under(canvas: Canvas, first: Int, last: Int, x0: Float) {
        val a = minOf(selStart, selEnd); val b = maxOf(selStart, selEnd)
        if (a == b) {
            val n = lineOf(a)
            if (n !in first..last) return
            fill.color = lineColor
            val y = tops[n - first]
            canvas.drawRect(0f, maxOf(0L, y).toFloat(), width.toFloat(), minOf(height.toLong(), y + (rows?.let { rowsOf(n) } ?: 1).toLong() * lh).toFloat(), fill)
        } else {
            fill.color = selectionColor
            segments(first, last, a, b, x0, true) { y, x1, x2 -> canvas.drawRect(maxOf(x1, gutter.toFloat()), y, minOf(x2, width.toFloat()), y + lh, fill) }
        }
    }

    /** Nad tekstem: podkreślenie słowa, które klawiatura jeszcze składa, i kursor. */
    private fun over(canvas: Canvas, first: Int, last: Int, x0: Float) {
        val a = BaseInputConnection.getComposingSpanStart(text); val b = BaseInputConnection.getComposingSpanEnd(text)
        val d = resources.displayMetrics.density
        fill.color = caretColor
        if (a in 0 until b) segments(first, last, a, b, x0, false) { y, x1, x2 -> canvas.drawRect(x1, y + lh - 1.5f * d, x2, y + lh - 0.5f * d, fill) }
        if (!isFocused || !editable || selStart != selEnd) return
        val n = lineOf(selEnd)
        if (n !in first..last) return
        val since = android.os.SystemClock.uptimeMillis() - blink
        postInvalidateDelayed(500 - since % 500)
        if (since % 1000 >= 500) return
        spot(selEnd, point)
        canvas.drawRect(point[0] - d * 0.75f, point[1], point[0] + d * 0.75f, point[1] + lh, fill)
    }
    private val point = FloatArray(2)
    private var blink = 0L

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
        while (n < count && y < height) {
            tops[n - first] = y
            y += rowsOf(n).toLong() * lh; n++
            if (n - first == tops.size) tops = tops.copyOf(tops.size * 2)
        }
        under(canvas, first, n - 1, x)
        canvas.save(); canvas.clipRect(gutter, 0, width, height)
        for (i in first until n) if (long(i)) grid(canvas, i, x, tops[i - first]) else paint(canvas, laid(i), x, tops[i - first].toFloat())
        if (marks.isNotEmpty()) waves(canvas, first, n - 1, x)
        over(canvas, first, n - 1, x)
        canvas.restore()
        for (i in first until n) if (tops[i - first] > -lh) canvas.drawText((i + 1).toString(), gutter - cw / 2, tops[i - first].toFloat() + ascent, numbers)
        thumb()?.let { canvas.drawRect(width - 10f, it[0], width - 2f, it[1], bar) }
        touch.draw(canvas)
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

    // --- zmiany tekstu -------------------------------------------------------------------------------------------

    /** Linie na ekranie i w indeksie przed ostatnią zmianą. */
    private var count = 1
    private var had = 1

    /** Z [CodeText], pod blokadą tekstu: indeks i kolory. */
    fun indexed(t: CodeText, from: Int, removed: String, with: String): LineIndex.Change {
        had = index.count()
        return index.edit(t, from, removed, with).also { colors?.edited(t, index, it, from - index.start(it.line), removed.length, with.length) }
    }

    /** Z [CodeText], po zmianie: układane od nowa są tylko zmienione linie. */
    fun edited(change: LineIndex.Change, from: Int, removed: String, with: String) {
        val n = change.line; val was = count; val now = lines(); count = now
        val tail = n + change.old < had
        val old = if (tail) change.old else was - n
        val new = if (tail) change.new else now - n
        if (now != was) {
            val keep = laid.entries.filter { it.key < n || it.key >= n + old }.map { (if (it.key < n) it.key else it.key + now - was) to it.value }
            laid.clear(); for ((k, l) in keep) laid[k] = l
            shownFrom = -1
        }
        if (new > KEEP) laid.clear() else for (i in n until n + new) laid.remove(i)
        rows?.let { if (old == 1 && new == 1) it.set(n, guess(n)) else it.splice(n, old, new, ::guess) }
        for (i in n until n + change.new) widest = maxOf(widest, columns(i))
        val to = from + removed.length; val d = with.length - removed.length
        if (marks.isNotEmpty()) marks = marks.mapNotNull { m -> if (m.end <= from) m else if (m.start >= to) Mark(m.start + d, m.end + d, m.color) else null }
        if (gutterWidth() != gutter) { val at = lineAt(top); val y = top - rowTop(at); reset(); top = rowTop(at) + y }
        top = top.coerceIn(0, maxTop())
        if (!replaying) document?.textChanged(from, removed, with)
        dirty = true
        flush()
    }

    private var batch = 0
    private var dirty = false
    /** Zaznaczenie i kompozycja, o których wie klawiatura. */
    private val sent = IntArray(4)
    private var lastStart = 0; private var lastEnd = 0
    /** Klawiatura prosi o każdą zmianę okna tekstu. */
    var monitor: ExtractedTextRequest? = null

    /** Kilka zmian naraz: widok i klawiatura dowiadują się po ostatniej. */
    fun begin() { batch++ }
    fun end() { batch--; flush() }
    /** Z [CodeText]: zmieniło się zaznaczenie. */
    fun moved() = flush()

    private fun flush() {
        if (batch > 0) return
        val s = selStart; val e = selEnd
        val moved = s != lastStart || e != lastEnd
        lastStart = s; lastEnd = e
        if (moved || dirty) {
            blink = android.os.SystemClock.uptimeMillis()
            if (dirty) touch.typed() else touch.moved()
            if (moved && follow) reveal(e)
        }
        invalidate()
        val imm = imm()
        val a = BaseInputConnection.getComposingSpanStart(text); val b = BaseInputConnection.getComposingSpanEnd(text)
        if (s != sent[0] || e != sent[1] || a != sent[2] || b != sent[3]) {
            sent[0] = s; sent[1] = e; sent[2] = a; sent[3] = b
            imm.updateSelection(this, minOf(s, e), maxOf(s, e), a, b)
        }
        if (moved || dirty) {
            monitor?.let { imm.updateExtractedText(this, it.token, CodeInput.extract(this)) }
            dirty = false
            changed?.run()
        }
    }
    private var follow = true

    fun select(a: Int, b: Int, show: Boolean = true) {
        val n = text.length
        follow = show
        try { Selection.setSelection(text, a.coerceIn(0, n), b.coerceIn(0, n)) } finally { follow = true }
    }

    /** Tekst w miejsce zaznaczenia, kursor za nim. */
    fun type(s: String) {
        val a = minOf(selStart, selEnd); val b = maxOf(selStart, selEnd)
        begin()
        try { BaseInputConnection.removeComposingSpans(text); text.replace(a, b, s); Selection.setSelection(text, a + s.length) } finally { end() }
        reveal(selEnd)
    }

    private var replaying = false
    private fun replay(steps: (Document) -> List<Triple<Int, Int, String>>): Boolean {
        val d = document ?: return false
        begin(); replaying = true
        try {
            BaseInputConnection.removeComposingSpans(text)
            val edits = steps(d)
            if (edits.isEmpty()) return true
            for ((a, b, s) in edits) text.replace(a, b, s)
            Selection.setSelection(text, d.getSelectionStart().coerceIn(0, text.length))
        } finally { replaying = false; end() }
        reveal(selEnd); restartInput()
        return true
    }

    // --- schowek i polecenia ---

    private fun clipboard() = context.getSystemService(ClipboardManager::class.java)
    fun canPaste() = kept != null || clipboard().hasPrimaryClip()

    /** Zaznaczenie do schowka. Systemowy przyjmuje ok. 1 MB, więc większe zostaje w pamięci aplikacji; false = nic nie skopiowano. */
    private fun copy(): Boolean {
        val a = minOf(selStart, selEnd); val b = maxOf(selStart, selEnd)
        if (a == b) return false
        val s = text.substring(a, b)
        try {
            if (s.length > CLIP) { clipboard().clearPrimaryClip(); kept = s }
            else { clipboard().setPrimaryClip(ClipData.newPlainText(null, s)); kept = null }
        } catch (_: RuntimeException) { clipboard().clearPrimaryClip(); kept = s }
        return true
    }

    private fun paste(): Boolean {
        val clip = if (clipboard().hasPrimaryClip()) clipboard().primaryClip else null
        val s = if (clip != null) (0 until clip.itemCount).joinToString("\n") { clip.getItemAt(it).coerceToText(context) } else kept ?: return false
        type(s.replace("\r\n", "\n").replace('\r', '\n'))
        return true
    }

    /** Polecenie menu, klawiatury ekranowej albo skrótu (android.R.id). */
    fun command(id: Int): Boolean {
        when (id) {
            android.R.id.selectAll -> select(0, text.length, false)
            android.R.id.copy -> return copy()
            android.R.id.cut -> return editable && copy().also { if (it) type("") }
            android.R.id.paste, android.R.id.pasteAsPlainText -> return editable && paste()
            android.R.id.undo -> return editable && replay { d -> d.undo().map { Triple(it.getStart(), it.getStart() + it.getNewText().length, it.getOldText()) } }
            android.R.id.redo -> return editable && replay { d -> d.redo().map { Triple(it.getStart(), it.getStart() + it.getOldText().length, it.getNewText()) } }
            else -> return false
        }
        return true
    }

    // --- klawiatura i dotyk --------------------------------------------------------------------------------------

    private val touch = CodeTouch(this)
    private val keys = CodeKeys(this)
    init { isFocusable = true; isFocusableInTouchMode = true; defaultFocusHighlightEnabled = false; importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO }

    private fun imm() = context.getSystemService(InputMethodManager::class.java)
    private fun restartInput() { monitor = null; if (isFocused) imm().restartInput(this) }
    fun keyboard() { if (editable) imm().showSoftInput(this, 0) }

    override fun onCheckIsTextEditor() = editable
    override fun onCreateInputConnection(info: EditorInfo): InputConnection? {
        if (!editable) return null
        info.inputType = inputType
        info.imeOptions = EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_ENTER_ACTION or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        val a = minOf(selStart, selEnd); val b = maxOf(selStart, selEnd)
        info.initialSelStart = a; info.initialSelEnd = b
        val from = maxOf(0, a - 2048); val to = minOf(text.length, b + 2048)
        if (to - from < 65_536) info.setInitialSurroundingSubText(text.substring(from, to), from)
        sent[0] = selStart; sent[1] = selEnd; sent[2] = BaseInputConnection.getComposingSpanStart(text); sent[3] = BaseInputConnection.getComposingSpanEnd(text)
        return CodeInput(this)
    }

    override fun onFocusChanged(on: Boolean, direction: Int, from: android.graphics.Rect?) {
        super.onFocusChanged(on, direction, from)
        blink = android.os.SystemClock.uptimeMillis()
        if (!on) { touch.typed(); BaseInputConnection.removeComposingSpans(text) }
        invalidate()
    }

    override fun onKeyDown(code: Int, e: KeyEvent) = keys.down(code, e) || super.onKeyDown(code, e)
    override fun onKeyUp(code: Int, e: KeyEvent) = keys.up(code, e) || super.onKeyUp(code, e)
    override fun onKeyMultiple(code: Int, n: Int, e: KeyEvent): Boolean {
        @Suppress("DEPRECATION") val s = e.characters
        if (!editable || code != KeyEvent.KEYCODE_UNKNOWN || s.isNullOrEmpty()) return super.onKeyMultiple(code, n, e)
        type(s); return true
    }

    override fun onTouchEvent(e: MotionEvent) = touch.event(e)
    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_SCROLL) return super.onGenericMotionEvent(e)
        return scrollBy((e.getAxisValue(MotionEvent.AXIS_HSCROLL) * 3 * lh).toInt(), (-e.getAxisValue(MotionEvent.AXIS_VSCROLL) * 3 * lh).toLong())
    }
    override fun computeScroll() = touch.compute()

    companion object {
        /** Dłuższa linia jest rysowana siatką kolumn. */
        const val LONG = 4_000
        private const val KEEP = 400
        private const val PAD = 6
        private const val CLIP = 250_000
        /** Zaznaczenie za duże dla schowka systemu. */
        private var kept: String? = null
    }
}
