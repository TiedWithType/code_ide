package com.code.ide.editor

import android.graphics.Paint
import android.text.method.QwertyKeyListener
import android.view.KeyEvent
import com.code.ide.text.Chars

/** CODEVIEW: klawiatura sprzętowa – ruch kursora i zaznaczanie; znaki, martwe klawisze i kasowanie robi systemowy [QwertyKeyListener]. */
class CodeKeys(private val v: CodeView) {
    private val typing = QwertyKeyListener.getInstanceForFullKeyboard()
    /** Kolumna (piksele), do której wracają strzałki góra/dół; -1 = z bieżącego miejsca. */
    private var goal = -1f

    fun up(code: Int, e: KeyEvent) = v.writable && typing.onKeyUp(v, v.text, code, e)

    fun down(code: Int, e: KeyEvent): Boolean {
        val ctrl = e.isCtrlPressed; val shift = e.isShiftPressed
        val o = v.selectionEnd; val some = v.selectionStart != o && !shift
        val kept = goal; goal = -1f
        val to = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (ctrl) word(o, false) else if (some) minOf(v.selectionStart, o) else step(o, false)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (ctrl) word(o, true) else if (some) maxOf(v.selectionStart, o) else step(o, true)
            KeyEvent.KEYCODE_DPAD_UP -> vertical(o, -1, kept)
            KeyEvent.KEYCODE_DPAD_DOWN -> vertical(o, 1, kept)
            KeyEvent.KEYCODE_PAGE_UP -> vertical(o, -v.page(), kept)
            KeyEvent.KEYCODE_PAGE_DOWN -> vertical(o, v.page(), kept)
            KeyEvent.KEYCODE_MOVE_HOME -> if (ctrl) 0 else home(o)
            KeyEvent.KEYCODE_MOVE_END -> if (ctrl) v.text.length else v.rowEnd(v.at(o))
            else -> -1
        }
        if (to >= 0) { v.select(if (shift) v.selectionStart else to, to); return true }
        if (ctrl && !e.isAltPressed) when (code) {   // Ctrl+Alt = AltGr: znaki narodowe
            KeyEvent.KEYCODE_A -> return v.command(android.R.id.selectAll)
            KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_INSERT -> return v.command(android.R.id.copy)
            KeyEvent.KEYCODE_X -> return v.command(android.R.id.cut)
            KeyEvent.KEYCODE_V -> return v.command(android.R.id.paste)
            KeyEvent.KEYCODE_Z -> return v.command(if (shift) android.R.id.redo else android.R.id.undo)
            KeyEvent.KEYCODE_Y -> return v.command(android.R.id.redo)
        }
        if (!v.writable) return false
        if (code == KeyEvent.KEYCODE_TAB && !ctrl && !shift) { v.type("\t"); return true }
        v.begin()
        try { return typing.onKeyDown(v, v.text, code, e) } finally { v.end() }
    }

    /** Początek wiersza ekranu; w pierwszym wierszu linii najpierw pierwszy znak po wcięciu. */
    private fun home(o: Int): Int {
        val p = v.at(o); val start = v.rowStart(p)
        if (p.row > 0) return start
        val end = v.lineEnd(p.line); var i = start
        while (i < end && i - start < LIMIT && (v.text[i] == ' ' || v.text[i] == '\t')) i++
        return if (o == i) start else i
    }

    private fun vertical(o: Int, rows: Int, kept: Float): Int {
        val p = v.at(o); val x = if (kept >= 0) kept else p.x
        goal = x
        return v.moved(p, rows, x)
    }

    /** Następny albo poprzedni znak widziany przez człowieka (emoji i litera ze znakiem łączonym to jeden). */
    fun step(o: Int, forward: Boolean): Int {
        val t = v.text; val n = v.lineOf(o); val from = v.start(n); val to = v.lineEnd(n)
        // zwinięty blok jest przeskakiwany w całości
        if (forward && o >= to) return v.folds.after(n).let { if (it > n + 1 && it < v.lines()) v.start(it) else minOf(o + 1, t.length) }
        if (!forward && o <= from) return v.folds.over(n - 1).let { if (it >= 0) v.lineEnd(it) else maxOf(o - 1, 0) }
        val a = maxOf(from, o - 32); val b = minOf(to, o + 32)
        val buf = CharArray(b - a); Chars.get(t, a, b, buf)
        val r = v.paint.getTextRunCursor(buf, 0, buf.size, false, o - a, if (forward) Paint.CURSOR_AFTER else Paint.CURSOR_BEFORE)
        return if (r < 0) o + (if (forward) 1 else -1) else a + r
    }

    fun word(o: Int, forward: Boolean): Int {
        val r = Chars.Reader(v.text); val end = r.length; var i = o
        if (forward) {
            while (i < end && r[i].isWhitespace()) i++
            if (i < end) { val k = kind(r[i]); while (i < end && kind(r[i]) == k) i++ }
        } else {
            while (i > 0 && r[i - 1].isWhitespace()) i--
            if (i > 0) { val k = kind(r[i - 1]); while (i > 0 && kind(r[i - 1]) == k) i-- }
        }
        return i
    }

    companion object {
        private const val LIMIT = 10_000

        fun kind(c: Char) = when { c.isWhitespace() -> 0; c.isLetterOrDigit() || c == '_' || c == '$' || c.isSurrogate() || Character.getType(c) == Character.NON_SPACING_MARK.toInt() -> 1; else -> 2 }

        /** Słowo przy [o] w linii [from]..[to]: ciąg liter i cyfr albo pojedynczy znak; na końcu linii ostatnie słowo. */
        fun wordAt(t: CharSequence, o: Int, from: Int, to: Int): IntArray {
            if (from >= to) return intArrayOf(from, from)
            val r = Chars.Reader(t)
            var i = o.coerceIn(from, to - 1)
            if (i > from && i == o && kind(r[i]) != 1 && (kind(r[i - 1]) == 1 || kind(r[i]) == 0 && kind(r[i - 1]) == 2)) i--   // dotknięcie tuż za słowem
            val k = kind(r[i]); var a = i; var b = i + 1
            if (k == 2) return intArrayOf(a, b)
            while (a > from && i - a < LIMIT && kind(r[a - 1]) == k) a--
            while (b < to && b - i < LIMIT && kind(r[b]) == k) b++
            return intArrayOf(a, b)
        }
    }
}
