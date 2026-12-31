package com.code.ide.editor

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.text.TextPaint
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.code.ide.text.Blocks
import com.code.ide.text.Symbols

/** CODEVIEW: zwijanie bloków (strzałka zamiast numeru, „⋯ N” za nagłówkiem zwiniętego) i przyklejony nagłówek funkcji albo klasy, której początek jest nad ekranem. */
class CodeFolds(private val v: CodeView) {
    private val list = Folds()
    private var blocks: Blocks? = null
    private val named = HashMap<Int, Boolean>()
    private val density = v.resources.displayMetrics.density
    private val small = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint()
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val arrow = Path()

    /** Linia przyklejona u góry albo -1. */
    var head = -1; private set

    /** Ustawienia edytora: zwijanie włączone i od ilu ukrytych linii blok ma strzałkę. */
    var on = true; private set
    private var min = MIN
    fun set(on: Boolean, min: Int) {
        this.on = on; this.min = min.coerceAtLeast(1)
        if (!on && !list.empty()) { list.clear(); v.folded() }
        v.invalidate()
    }

    private fun blocks() = blocks ?: Blocks(v.text, v.index, TagPairs.supported(v.mode)).also { blocks = it }
    /** Linia ma strzałkę. */
    private fun marked(n: Int) = on && (list.last(n) >= 0 || blocks().tall(n, min))
    private fun changed() { blocks = null; named.clear() }

    /** Inna składnia: co jest funkcją albo klasą, trzeba sprawdzić od nowa. */
    fun renamed() = changed()

    fun empty() = list.empty()
    fun ranges() = list.ranges()
    fun over(n: Int) = if (list.empty()) -1 else list.over(n)
    fun after(n: Int) = if (list.empty()) n + 1 else list.after(n)
    /** Linia z zamknięciem zwiniętego bloku, pisana za „⋯ N”; -1 = brak. */
    fun closing(n: Int): Int = if (list.last(n) < 0) -1 else blocks().end(n)?.takeIf { it.closing && v.len(it.line) < 200 }?.line ?: -1

    /** Zwinięte bloki tekstu, który pokazuje pole. */
    fun starts() = list.starts()
    fun reset() { list.clear(); changed(); head = -1 }
    fun restore(starts: IntArray) {
        if (!on) return
        val known = starts.filter { blocks().end(it) != null }.toIntArray()
        list.set(known, IntArray(known.size) { blocks().end(known[it])!!.line }); if (!list.empty()) v.folded()
    }
    fun edited(line: Int, old: Int, new: Int): Boolean { changed(); return list.edited(line, old, new) }

    fun toggle(n: Int) {
        if (list.last(n) >= 0) list.remove(n)
        else {
            val end = blocks().end(n) ?: return
            list.add(n, end.line)
            uncover()
        }
        if (ValueAnimator.areAnimatorsEnabled()) { turned = n; since = SystemClock.uptimeMillis() }
        v.folded()
    }

    /** Kursor z ukrytej linii przechodzi na koniec nagłówka. */
    private fun uncover() {
        val h = maxOf(over(v.lineOf(v.selectionStart)), over(v.lineOf(v.selectionEnd)))
        if (h >= 0) v.lineEnd(h).let { v.select(it, it, false) }
    }

    /** Zwija wszystkie bloki ze strzałką, a gdy coś jest zwinięte – rozwija wszystko. false = nie ma czego zwinąć. */
    fun all(): Boolean {
        if (!list.empty()) list.clear()
        else {
            val (a, b) = blocks().all(min); if (a.isEmpty()) return false
            list.set(a, b); uncover()
        }
        v.folded(); return true
    }

    /** Odsłania linię [n]. */
    fun open(n: Int) {
        if (over(n) < 0) return
        list.open(n); v.folded()
    }

    // --- rysowanie ---

    private fun raised(): Int {
        val bg = (v.background as? ColorDrawable)?.color ?: 0xFF1A1B26.toInt(); val fg = v.paint.color
        fun mix(shift: Int) = ((bg ushr shift and 255) * 23 + (fg ushr shift and 255) * 2) / 25 shl shift
        return 0xFF shl 24 or mix(16) or mix(8) or mix(0)
    }

    /** Strzałka zamiast numeru linii [n], której góra jest w [y], wielkości cyfry; false = linia nie zaczyna bloku. */
    fun arrow(canvas: Canvas, n: Int, y: Float): Boolean {
        if (!marked(n)) return false
        val shut = list.last(n) >= 0
        val s = v.cell * 0.45f
        var turn = if (shut) 1f else 0f   // 0 = w dół, 1 = w prawo
        if (n == turned) {
            val left = 1 - (SystemClock.uptimeMillis() - since) / TURN
            if (left > 0) { turn += (if (shut) -1 else 1) * left * left; v.postInvalidateOnAnimation() } else turned = -1
        }
        arrow.rewind(); arrow.moveTo(-s, -s / 2); arrow.lineTo(0f, s / 2); arrow.lineTo(s, -s / 2)
        pen.strokeWidth = v.cell * 0.16f; pen.color = v.paint.color and 0xFFFFFF or if (shut) 0xFF000000.toInt() else 0xB0000000.toInt()
        canvas.save(); canvas.translate(v.gutterEnd - v.cell - pen.strokeWidth / 2, y + v.rowHeight / 2f); canvas.rotate(-90 * turn)
        canvas.drawPath(arrow, pen); canvas.restore()
        return true
    }
    /** Linia, której strzałka się obraca, i od kiedy. */
    private var turned = -1
    private var since = 0L

    /** Znaczniki na ekranie: linia, lewa, góra, prawa. */
    private val pills = ArrayList<FloatArray>()

    /** „⋯ N” za tekstem nagłówka [n], który kończy się w [x], i linia z zamknięciem. */
    fun pill(canvas: Canvas, n: Int, x: Float, y: Float, tail: (Int, Float) -> Unit) {
        val last = list.last(n); if (last < 0) return
        val close = closing(n)
        small.set(v.paint); small.textSize = v.paint.textSize * 0.8f
        val label = "⋯ ${last - n - if (close >= 0) 1 else 0}"
        val pad = 6 * density; val w = small.measureText(label) + 2 * pad
        val l = minOf(x + pad, v.width - w - 14 * density).coerceAtLeast(v.gutterEnd.toFloat())
        val m = v.rowHeight * 0.1f
        fill.color = raised(); canvas.drawRoundRect(l, y + m, l + w, y + v.rowHeight - m, pad, pad, fill)
        fill.color = v.paint.color and 0xFFFFFF or 0x2A000000; canvas.drawRoundRect(l, y + m, l + w, y + v.rowHeight - m, pad, pad, fill)
        canvas.drawText(label, l + pad, y + v.rowHeight / 2f - (small.ascent() + small.descent()) / 2, small)
        pills += floatArrayOf(n.toFloat(), l, y, l + w)
        if (close >= 0) tail(close, l + w + pad)
    }
    fun begin() = pills.clear()

    /** Funkcja albo klasa, w której jest linia [line], albo -1. */
    private fun above(line: Int) = blocks().around(line) { n -> named.getOrPut(n) { Symbols.declares(v.mode, blocks().raw(n, 300)) } }

    /** Który nagłówek przykleić, gdy pod nim pierwsza jest linia [under], a ekran zaczyna się w linii [first] ([cut] = zaczyna się w jej środku). */
    fun stick(first: Int, cut: Boolean, under: Int) {
        head = if (v.height < 6 * v.rowHeight || first == 0 && !cut) -1
        else above(under).takeIf { it in 0 until first || cut && it == first } ?: -1
        if (head >= 0 && v.len(head) > CodeView.LONG) head = -1
    }

    fun strip(canvas: Canvas, text: () -> Unit) {
        if (head < 0) return
        val h = v.rowHeight.toFloat(); val low = 5 * density; val w = v.width.toFloat()
        fill.color = raised(); canvas.drawRect(0f, 0f, w, h, fill)
        shade.shader = LinearGradient(0f, h, 0f, h + low, 0x60000000, 0, Shader.TileMode.CLAMP); canvas.drawRect(0f, h, w, h + low, shade)
        canvas.save(); canvas.clipRect(0f, 0f, w, h); text(); canvas.restore()
    }

    // --- dotyk ---

    private var hold: (() -> Unit)? = null
    private var x = 0f; private var y = 0f

    private fun at(e: MotionEvent): (() -> Unit)? {
        if (head >= 0 && e.y < v.rowHeight && (e.x < v.width - 24 * density || v.thumb() == null)) { val n = head; return { open(n); v.scrollToLine(n, above(n) >= 0) } }
        for (p in pills) if (e.y >= p[2] && e.y < p[2] + v.rowHeight && e.x >= p[1] - 6 * density && e.x <= p[3] + 6 * density) return { toggle(p[0].toInt()) }
        if (!v.numbered || e.x > v.gutterEnd + 2 * density) return null
        // wiersz jest niski: liczy się też strzałka pół wiersza wyżej albo niżej
        for (d in floatArrayOf(0f, -0.5f, 0.5f)) { val n = v.lineAt(e.y + d * v.rowHeight); if (n >= 0 && marked(n)) return { toggle(n) } }
        return null
    }

    /** true = dotknięcie strzałki, „⋯ N” albo nagłówka: pole ma dostać CANCEL zamiast przesunięcia kursora. */
    fun tapped(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x = e.x; y = e.y; hold = at(e) }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> hold = null
            MotionEvent.ACTION_MOVE -> if (Math.hypot((e.x - x).toDouble(), (e.y - y).toDouble()) > ViewConfiguration.get(v.context).scaledTouchSlop) hold = null
            MotionEvent.ACTION_UP -> { val act = hold ?: return false; hold = null; act(); return true }
        }
        return false
    }
    /** Trwa dotknięcie strzałki albo nagłówka: bez zaznaczania słowa po przytrzymaniu. */
    fun held() = hold != null

    companion object {
        /** Ustawienia: włączone, najmniejsza liczba ukrytych linii. */
        const val ON = "folding"
        const val LINES = "foldingLines"
        const val MIN = 5
        /** Czas obrotu strzałki w ms. */
        private const val TURN = 180f
    }
}
