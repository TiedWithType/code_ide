package com.code.ide.theme

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.PaintDrawable
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.EditText
import android.widget.LinearLayout
import com.code.ide.ui.AppUi
import com.code.ide.ui.Fields
import com.code.ide.ui.Ui
import com.code.ide.util.Config
import com.code.ide.util.CssColor

/**
 * Wybór koloru: pole nasycenie × jasność, pasek odcienia, pasek krycia ([full]) i pole tekstowe w zapisie [format].
 * [changed] dostaje kolor po każdej zmianie zrobionej tutaj.
 */
class ColorPanel(context: Context, color: Int, private val full: Boolean, private val changed: (Int) -> Unit) : LinearLayout(context) {
    var color = color
        private set
    var format = 0
        set(v) { field = v; write() }
    private val hsv = FloatArray(3).also { Color.colorToHSV(color, it) }
    private var writing = false
    val field = EditText(context).apply {
        typeface = Typeface.MONOSPACE
        setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        filters = arrayOf(android.text.InputFilter.LengthFilter(60))
        hint = AppUi.text(context, if (full) "color_value" else "color_hex")
    }
    private val plane = Area(180, "color_plane") { x, y -> hsv[1] = x; hsv[2] = 1 - y; pick(Color.alpha(this.color)) }
    private val hue = Area(28, "theme_hue") { x, _ -> hsv[0] = minOf(x * 360, 359.9f); pick(Color.alpha(this.color)) }
    private val opacity = Area(28, "color_alpha") { x, _ -> pick((x * 100 + 0.5f).toInt() * 255 / 100) }

    init {
        orientation = VERTICAL
        for (v in listOfNotNull(plane, hue, if (full) opacity else null))
            addView(v, LayoutParams(MATCH_PARENT, Ui.dp(context, v.tall)).apply { bottomMargin = Ui.dp(context, 12) })
        addView(Fields.labeled(field))
        Ui.onText(field) {
            if (writing) return@onText
            val c = CssColor.parse(it.toString())?.first?.let { c -> if (full) c else (c and 0xFFFFFF) or (this.color and (0xFF shl 24)) }
            if (c == null) field.error = AppUi.text(context, "color_bad") else { set(c); field.error = null; changed(c) }
        }
        write(); draw()
    }

    /** Ustawia kolor z zewnątrz (ostatnio użyte). */
    fun show(c: Int) { set(c); write(); changed(c) }

    /** Szarości nie mają odcienia, a czerń nasycenia – zostają poprzednie położenia. */
    private fun set(c: Int) {
        val (h, s) = hsv
        color = c
        Color.colorToHSV(c, hsv)
        if (hsv[1] == 0f) hsv[0] = h
        if (hsv[2] == 0f) { hsv[0] = h; hsv[1] = s }
        draw()
    }

    private fun pick(a: Int) { color = Color.HSVToColor(a, hsv); draw(); write(); changed(color) }
    private fun write() { writing = true; field.setText(CssColor.format(color, format)); field.error = null; writing = false }

    private fun draw() {
        val pure = Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)); val solid = color or (0xFF shl 24)
        plane.set(hsv[1], 1 - hsv[2], solid) { w, h -> listOf(gradient(w, 0f, Color.WHITE, pure), gradient(0f, h, 0, Color.BLACK)) }
        hue.set(hsv[0] / 360, .5f, pure) { w, _ -> listOf(gradient(w, 0f, *IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f)) })) }
        opacity.set(Color.alpha(color) / 255f, .5f, solid) { w, _ -> listOf(checker(context), gradient(w, 0f, solid and 0xFFFFFF, solid)) }
    }

    private fun gradient(x: Float, y: Float, vararg colors: Int) = LinearGradient(0f, 0f, x, y, colors, null, Shader.TileMode.CLAMP)

    /** Pole przeciągania: tło z cieniowań, uchwyt w miejscu wartości (ułamki 0–1). */
    private inner class Area(val tall: Int, label: String, val move: (Float, Float) -> Unit) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var px = 0f; private var py = 0f; private var knob = 0
        private var shaders: (Float, Float) -> List<Shader> = { _, _ -> emptyList() }
        init { contentDescription = AppUi.text(context, label) }

        fun set(x: Float, y: Float, knob: Int, shaders: (Float, Float) -> List<Shader>) { px = x; py = y; this.knob = knob; this.shaders = shaders; invalidate() }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val r = Ui.dp(context, 12).toFloat()
            paint.style = Paint.Style.FILL
            for (s in shaders(w, h)) { paint.shader = s; c.drawRoundRect(0f, 0f, w, h, r, r, paint) }
            paint.shader = null
            val cx = r + px * (w - 2 * r); val cy = if (tall < 40) h / 2 else r + py * (h - 2 * r)
            paint.color = knob; c.drawCircle(cx, cy, r - 2, paint)
            paint.style = Paint.Style.STROKE
            paint.color = 0x99000000.toInt(); paint.strokeWidth = r / 3; c.drawCircle(cx, cy, r - r / 6, paint)
            paint.color = Color.WHITE; paint.strokeWidth = r / 4; c.drawCircle(cx, cy, r - r / 5, paint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.action == MotionEvent.ACTION_DOWN) { parent.requestDisallowInterceptTouchEvent(true); field.clearFocus() }
            if (e.action == MotionEvent.ACTION_DOWN || e.action == MotionEvent.ACTION_MOVE) {
                val r = Ui.dp(context, 12)
                move(((e.x - r) / (width - 2 * r)).coerceIn(0f, 1f), ((e.y - r) / (height - 2 * r)).coerceIn(0f, 1f))
            }
            return true
        }
    }

    companion object {
        /** Szachownica pod kolorami z kryciem. */
        private fun checker(c: Context): Shader {
            val n = Ui.dp(c, 6)
            val b = Bitmap.createBitmap(2 * n, 2 * n, Bitmap.Config.ARGB_8888)
            for (y in 0 until 2 * n) for (x in 0 until 2 * n) b.setPixel(x, y, if ((x < n) == (y < n)) 0xFFCCCCCC.toInt() else Color.WHITE)
            return BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }

        /** Próbka koloru na szachownicy, zaokrąglona o [radius] dp. */
        fun swatch(c: Context, color: Int, radius: Int) = LayerDrawable(arrayOf(
            PaintDrawable().apply { paint.shader = checker(c); setCornerRadius(Ui.dp(c, radius).toFloat()) },
            PaintDrawable(color).apply { setCornerRadius(Ui.dp(c, radius).toFloat()) }))
    }
}
