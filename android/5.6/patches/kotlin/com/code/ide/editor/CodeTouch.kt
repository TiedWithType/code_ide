package com.code.ide.editor

import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.ActionMode
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.widget.Magnifier
import android.widget.OverScroller

/** CODEVIEW: dotyk – przewijanie, suwak, kursor, zaznaczanie słów, uchwyty i pływające menu Wytnij/Kopiuj/Wklej. */
class CodeTouch(private val v: CodeView) {
    private enum class Drag { NONE, BAR, CARET, START, END, WORDS }
    private val density = v.resources.displayMetrics.density
    private val scroller = OverScroller(v.context)
    private var flingY = 0
    private var stopped = false
    private var drag = Drag.NONE
    private var grabX = 0f; private var grabY = 0f
    private var lastX = 0f; private var lastY = 0f
    /** Słowo, od którego zaczęło się zaznaczanie przeciąganiem. */
    private var word = intArrayOf(0, 0)
    private var caretUntil = 0L
    private var mode: ActionMode? = null

    private val handles: Array<Drawable?> = v.context.obtainStyledAttributes(intArrayOf(
        android.R.attr.textSelectHandleLeft, android.R.attr.textSelectHandleRight, android.R.attr.textSelectHandle)).run {
        try { Array(3) { getDrawable(it)?.mutate() } } finally { recycle() }
    }
    fun tint(color: Int) { for (h in handles) h?.setTint(color) }

    private val gestures = GestureDetector(v.context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { stopped = !scroller.isFinished; scroller.forceFinished(true); return true }
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { v.scrollBy(dx.toInt(), dy.toLong()); return true }
        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean {
            flingY = 0
            scroller.fling(v.left(), 0, -vx.toInt(), -vy.toInt(), 0, Int.MAX_VALUE, Int.MIN_VALUE, Int.MAX_VALUE)
            v.postInvalidateOnAnimation(); return true
        }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (stopped) return true   // dotknięcie tylko zatrzymało przewijanie
            val o = v.offsetAt(e.x, e.y); val same = v.selectionStart == v.selectionEnd && o == v.selectionEnd && caretUntil > now()
            v.requestFocus()
            finish()
            v.select(o, o)
            caretUntil = now() + CARET; v.postInvalidateDelayed(CARET)
            if (same) menu()   // drugie dotknięcie w tym samym miejscu: Wklej
            v.keyboard()
            return true
        }
        override fun onDoubleTap(e: MotionEvent): Boolean { if (!v.folds.held()) words(e); return true }
        override fun onLongPress(e: MotionEvent) { if (v.folds.held()) return; v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); words(e) }
    })

    private fun now() = android.os.SystemClock.uptimeMillis()

    private fun words(e: MotionEvent) {
        v.requestFocus()
        val o = v.offsetAt(e.x, e.y); val n = v.lineOf(o)
        word = CodeKeys.wordAt(v.text, o, v.start(n), v.lineEnd(n))
        drag = Drag.WORDS; lastX = e.x; lastY = e.y
        finish()
        v.select(word[0], word[1])
        if (word[0] == word[1]) { caretUntil = now() + CARET; v.postInvalidateDelayed(CARET) }
    }

    fun event(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            drag = Drag.NONE
            val bar = v.thumb()
            if (bar != null && e.x > v.width - 24 * density && e.y > bar[0] - 24 * density && e.y < bar[1] + 24 * density) { drag = Drag.BAR; grabY = e.y - bar[0]; scroller.forceFinished(true); return true }
            grab(e)?.let { drag = it; scroller.forceFinished(true); mode?.hide(LONG); return true }
        }
        if (drag == Drag.NONE) return gestures.onTouchEvent(e)
        if (drag == Drag.WORDS) gestures.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (drag == Drag.WORDS && Math.hypot((e.x - lastX).toDouble(), (e.y - lastY).toDouble()) < 8 * density && !moving) return true
                moving = true; lastX = e.x; lastY = e.y
                if (drag == Drag.BAR) v.scrollToThumb(e.y - grabY) else { extend(); v.removeCallbacks(edge); v.post(edge) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val was = drag
                drag = Drag.NONE; moving = false; v.removeCallbacks(edge); lens?.dismiss(); lens = null
                if (was == Drag.CARET) { caretUntil = now() + CARET; v.postInvalidateDelayed(CARET); if (Math.hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) < 8 * density) menu() }
                else if (was != Drag.BAR) menu()
                if (was == Drag.WORDS) v.keyboard()
                v.invalidate()
            }
        }
        return true
    }
    private var moving = false
    private var downX = 0f; private var downY = 0f

    /** Przeciąganie przy górnej albo dolnej krawędzi przewija dalej. */
    private val edge = object : Runnable {
        override fun run() {
            if (drag == Drag.NONE || drag == Drag.BAR) return
            val zone = 1.5f * v.rowHeight
            val dy = if (lastY < zone) lastY - zone else if (lastY > v.height - zone) lastY - v.height + zone else 0f
            val dx = if (lastX > v.width - 24 * density) 12 else if (lastX < 24 * density) -12 else 0
            if ((dy != 0f || dx != 0) && v.scrollBy(dx, (dy / 3).toLong())) { extend(); v.postOnAnimation(this) }
        }
    }

    /** Zaznaczenie albo kursor do miejsca palca. */
    private fun extend() {
        if (drag == Drag.WORDS) {
            val o = v.offsetAt(lastX, lastY); val n = v.lineOf(o)
            val w = CodeKeys.wordAt(v.text, o, v.start(n), v.lineEnd(n))
            if (o < word[0]) v.select(word[1], minOf(w[0], o), false) else v.select(word[0], if (o <= word[1]) word[1] else maxOf(w[1], o), false)
            return
        }
        val o = v.offsetAt(lastX - grabX, lastY - grabY)
        val a = minOf(v.selectionStart, v.selectionEnd); val b = maxOf(v.selectionStart, v.selectionEnd)
        when (drag) {
            Drag.CARET -> v.select(o, o, false)
            Drag.START -> if (o < b) v.select(b, o, false)
            Drag.END -> if (o > a) v.select(a, o, false)
            else -> {}
        }
        magnify()
    }

    /** Lupa nad przeciąganym uchwytem: środek wiersza z kursorem, w poziomie palec. */
    private var lens: Magnifier? = null
    private fun magnify() {
        v.spot(v.selectionEnd, spot)
        val y = spot[1] + v.rowHeight / 2f
        if (y < 0 || y > v.height) { lens?.dismiss(); lens = null; return }
        (lens ?: Magnifier.Builder(v).build().also { lens = it }).show((lastX - grabX).coerceIn(v.gutterEnd.toFloat(), v.width.toFloat()), y)
    }

    // --- uchwyty ---

    private val spot = FloatArray(2)
    private val box = Rect()

    /** Prostokąt uchwytu [i] (0 początek, 1 koniec, 2 kursor); false = poza ekranem. */
    private fun place(i: Int): Boolean {
        val d = handles[i] ?: return false
        val a = v.selectionStart; val b = v.selectionEnd
        v.spot(if (i == 0) minOf(a, b) else maxOf(a, b), spot)
        val y = spot[1] + v.rowHeight
        if (y < 0 || y > v.height + 1 || spot[0] < v.gutterEnd - 2 || spot[0] > v.width) return false
        val w = d.intrinsicWidth; val x = (spot[0] - w * (if (i == 0) 0.75f else if (i == 1) 0.25f else 0.5f)).toInt()
        box.set(x, y.toInt(), x + w, y.toInt() + d.intrinsicHeight)
        return true
    }

    private fun shown(i: Int) = if (v.selectionStart == v.selectionEnd) i == 2 && v.writable && (caretUntil > now() || drag == Drag.CARET) else i < 2

    fun draw(canvas: Canvas) {
        if (!v.isFocused) return
        for (i in 0..2) if (shown(i) && place(i)) { handles[i]!!.bounds = box; handles[i]!!.draw(canvas) }
    }

    private fun grab(e: MotionEvent): Drag? {
        if (!v.isFocused) return null
        var best: Drag? = null; var near = Double.MAX_VALUE
        for (i in 0..2) if (shown(i) && place(i)) {
            val m = (10 * density).toInt()
            val d = Math.hypot(e.x.toDouble() - box.centerX(), e.y.toDouble() - box.centerY())
            if (e.x < box.left - m || e.x > box.right + m || e.y < box.top || e.y > box.bottom + m || d >= near) continue
            near = d; best = arrayOf(Drag.START, Drag.END, Drag.CARET)[i]
            grabX = e.x - spot[0]; grabY = e.y - spot[1] - v.rowHeight / 2f   // palec trzyma uchwyt, a wskazuje środek wiersza nad nim
            lastX = e.x; lastY = e.y; downX = e.x; downY = e.y
        }
        return best
    }

    // --- menu ---

    fun menu() {
        finish()
        if (!v.isFocused) return
        mode = v.startActionMode(object : ActionMode.Callback2() {
            override fun onCreateActionMode(m: ActionMode, menu: Menu): Boolean = onPrepareActionMode(m, menu).let { menu.size() > 0 }
            override fun onPrepareActionMode(m: ActionMode, menu: Menu): Boolean {
                menu.clear()
                val some = v.selectionStart != v.selectionEnd
                fun item(id: Int, text: Int, order: Int) = menu.add(0, id, order, text).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                if (some && v.writable) item(android.R.id.cut, android.R.string.cut, 0)
                if (some) item(android.R.id.copy, android.R.string.copy, 1)
                if (v.writable && v.canPaste()) item(android.R.id.paste, android.R.string.paste, 2)
                if (v.text.isNotEmpty() && Math.abs(v.selectionStart - v.selectionEnd) < v.text.length) item(android.R.id.selectAll, android.R.string.selectAll, 3)
                return true
            }
            override fun onActionItemClicked(m: ActionMode, item: MenuItem): Boolean {
                val done = v.command(item.itemId)
                if (item.itemId == android.R.id.selectAll) menu() else m.finish()
                return done
            }
            override fun onDestroyActionMode(m: ActionMode) { if (mode === m) mode = null }
            override fun onGetContentRect(m: ActionMode, view: View, out: Rect) {
                val a = FloatArray(2); val b = FloatArray(2)
                v.spot(minOf(v.selectionStart, v.selectionEnd), a); v.spot(maxOf(v.selectionStart, v.selectionEnd), b)
                val one = a[1] == b[1]
                val y1 = a[1].toInt().coerceIn(0, v.height); val y2 = (b[1] + v.rowHeight).toInt().coerceIn(0, v.height)
                out.set(if (one) a[0].toInt().coerceIn(0, v.width) else 0, y1, if (one) b[0].toInt().coerceIn(0, v.width) else v.width, maxOf(y1 + 1, y2))
            }
        }, ActionMode.TYPE_FLOATING)
    }

    fun finish() { val m = mode; mode = null; m?.finish() }

    /** Pisanie: uchwyt kursora i menu znikają. */
    fun typed() { caretUntil = 0; finish() }
    /** Ruch zaznaczenia spoza dotyku. */
    fun moved() { if (drag == Drag.NONE) { if (mode != null && v.selectionStart == v.selectionEnd) finish() else mode?.invalidateContentRect() } }
    fun scrolled() { mode?.hide(300); mode?.invalidateContentRect() }

    fun compute() {
        if (!scroller.computeScrollOffset()) return
        val y = scroller.currY
        val moved = v.scrollBy(scroller.currX - v.left(), (y - flingY).toLong()); flingY = y
        if (moved || y == 0) v.postInvalidateOnAnimation() else scroller.forceFinished(true)
    }

    private companion object { const val CARET = 4_000L; const val LONG = 60_000L }
}
