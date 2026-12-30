package com.code.ide.editor

import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.code.ide.CodeActivity
import com.code.ide.tools.PackageScripts
import com.code.ide.ui.Ui

/** Nazwy skryptów w package.json: podświetlone i podkreślone, dotknięcie uruchamia skrypt w terminalu. Reszta wiersza służy do edycji jak dotąd. */
class ScriptLinks(private val editor: ObservableEditText) {
    private var list: List<PackageScripts.Script>? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pressed: PackageScripts.Script? = null
    private var x = 0f
    private var y = 0f

    /** Zmiana tekstu, karty albo narzędzi: policzyć przy następnym rysowaniu. */
    fun reset() { list = null }

    private fun list() = list ?: ((editor.context as? CodeActivity)?.let { RunAction.scripts(it, editor.text) } ?: emptyList()).also { list = it }

    /** [use] dostaje prostokąt części nazwy w wierszu ekranowym (długa nazwa może się zawijać). */
    private inline fun boxes(s: PackageScripts.Script, use: (Float, Float, Float, Float) -> Unit) {
        val layout = editor.layout ?: return
        if (s.end > layout.text.length) return
        val left = editor.compoundPaddingLeft; val top = editor.extendedPaddingTop
        for (row in layout.getLineForOffset(s.start)..layout.getLineForOffset(s.end)) {
            val from = maxOf(s.start, layout.getLineStart(row)); val to = minOf(s.end, layout.getLineEnd(row))
            if (from >= to) continue
            val end = if (to == layout.getLineEnd(row)) layout.getLineRight(row) else layout.getPrimaryHorizontal(to)
            use(layout.getPrimaryHorizontal(from) + left, (layout.getLineTop(row) + top).toFloat(), end + left, (layout.getLineBottom(row) + top).toFloat())
        }
    }

    fun draw(canvas: Canvas) {
        val color = Ui.accent(editor.context)
        val line = Ui.dp(editor.context, 1).toFloat()
        for (s in list()) boxes(s) { l, t, r, b ->
            paint.color = (color and 0xFFFFFF) or 0x33000000
            canvas.drawRoundRect(l - 2 * line, t, r + 2 * line, b, 3 * line, 3 * line, paint)
            paint.color = color
            canvas.drawRect(l, b - 2 * line, r, b - line, paint)
        }
    }

    private fun at(e: MotionEvent): PackageScripts.Script? {
        val px = e.x + editor.scrollX; val py = e.y + editor.scrollY; val near = Ui.dp(editor.context, 6)
        for (s in list()) boxes(s) { l, t, r, b -> if (py >= t && py < b && px >= l - near && px <= r + near) return s }
        return null
    }

    /** true – dotknięcie nazwy skryptu: pole ma dostać CANCEL zamiast przesunięcia kursora. Przytrzymanie i zaznaczanie działają jak w zwykłym tekście. */
    fun tapped(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x = e.x; y = e.y; pressed = if (editor.selectionStart == editor.selectionEnd) at(e) else null }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> pressed = null
            MotionEvent.ACTION_MOVE -> if (Math.hypot((e.x - x).toDouble(), (e.y - y).toDouble()) > ViewConfiguration.get(editor.context).scaledTouchSlop) pressed = null
            MotionEvent.ACTION_UP -> {
                val s = pressed ?: return false
                pressed = null
                if (e.eventTime - e.downTime >= ViewConfiguration.getLongPressTimeout()) return false
                RunAction.show(editor.context as CodeActivity, s.name)
                return true
            }
        }
        return false
    }
}
