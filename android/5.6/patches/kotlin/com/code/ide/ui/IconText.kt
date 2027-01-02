package com.code.ide.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan

/** Nazwa z ikoną przed tekstem i kropką stanu za nim (karty edytora i ich lista); ikona stoi równo z tekstem i nie zmienia wysokości wiersza. */
object IconText {
    /** [dot] = barwa kropki, null = bez niej. */
    fun of(c: Context, icon: Drawable?, text: CharSequence, dot: Int? = null): CharSequence = SpannableStringBuilder().apply {
        val side = Ui.dp(c, 18)
        val gap = Ui.dp(c, 6)
        icon?.let {
            it.setBounds(0, 0, side, side)
            append(" ", Mark(side + gap) { canvas, x, y -> canvas.save(); canvas.translate(x, y - side / 2f); it.draw(canvas); canvas.restore() }, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        append(text)
        if (dot != null) {
            val r = Ui.dp(c, 4)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dot }
            append(" ", Mark(gap + 2 * r) { canvas, x, y -> canvas.drawCircle(x + gap + r, y, r.toFloat(), paint) }, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /** Znak w wierszu tekstu, rysowany na środku wysokości wielkich liter. */
    private class Mark(private val width: Int, private val show: (Canvas, Float, Float) -> Unit) : ReplacementSpan() {
        private val box = Rect()
        override fun getSize(p: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?) = width
        override fun draw(c: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, p: Paint) {
            p.getTextBounds("T", 0, 1, box)
            show(c, x, y - box.height() / 2f)
        }
    }
}
