package com.code.ide.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import com.code.ide.util.Config
import java.io.DataInputStream
import java.io.InputStream

/**
 * Ikony z jednego pliku [Config.Assets.ICONS] (źródło: assets/icons.psv, format: apply.py `pack_icons`). Osobne wektory XML zostały tylko tam,
 * gdzie obrazek wczytuje Android: powiadomienie, ikona programu.
 */
object Icons {
    /** Siatka [VIEWPORT] × (proporcjonalnie) wysokość; rozmiar w dp, [stroke] w jednostkach siatki (0 = wypełnienie zamiast linii). */
    class Shape(val width: Float, val height: Float, val stroke: Float, val ops: ByteArray, val points: FloatArray)

    private const val VIEWPORT = 240f
    /** Ikona zajmuje tyle swojego pola; pole (układ, dotyk) zostaje bez zmian. */
    private const val SCALE = 0.92f
    private const val END = 0
    private const val CLOSE = 1
    private const val MOVE = 2
    private const val LINE = 3
    private const val LINE_H = 4
    private const val LINE_V = 5
    const val CUBIC = 6
    private const val CUBIC_S = 7
    const val QUAD = 8
    private const val QUAD_T = 9

    private var shapes: Map<String, Shape>? = null
    private val paths = HashMap<String, Path>()

    /** Nowa ikona (własny kolor i przezroczystość) albo wektor z zasobów; null = nie ma takiej. */
    fun get(c: Context, name: String): Drawable? {
        val all = shapes ?: c.assets.open(Config.Assets.ICONS).use(::decode).also { shapes = it }
        val shape = all[name] ?: return AppUi.id(c, name, "drawable").let { if (it == 0) null else c.getDrawable(it) }
        return Icon(shape, paths.getOrPut(name) { path(shape) }, c.resources.displayMetrics.density, AppUi.color(c, "icon_normal").let { if (it == 0) -1 else c.getColor(it) })
    }

    /** Polecenia zamienione na bezwzględne M, L, C, Q, Z; współrzędne w pliku są różnicami od poprzedniego punktu. */
    fun decode(stream: InputStream): Map<String, Shape> = DataInputStream(stream.buffered()).use { d ->
        val names = String(ByteArray(d.readUnsignedShort()).also(d::readFully), Charsets.UTF_8).split('\u0000')
        val sizes = ByteArray(names.size * 3).also(d::readFully)
        val ops = ByteArray(d.readUnsignedShort()).also(d::readFully)
        var at = 0
        names.withIndex().associate { (i, name) ->
            val out = java.io.ByteArrayOutputStream()
            val points = ArrayList<Float>()
            var x = 0; var y = 0; var startX = 0; var startY = 0; var controlX = 0; var controlY = 0; var last = END
            fun delta() = d.readByte().toInt().let { if (it == -128) d.readShort().toInt() else it }
            fun point() { x += delta(); y += delta(); points += x.toFloat(); points += y.toFloat() }
            fun control() { point(); controlX = x; controlY = y }
            /** Odbicie poprzedniego punktu sterującego względem bieżącego punktu (S, T). */
            fun mirrored(curve: Int) {
                val cx = if (last == curve) 2 * x - controlX else x; val cy = if (last == curve) 2 * y - controlY else y
                points += cx.toFloat(); points += cy.toFloat()
                controlX = cx; controlY = cy
            }
            while (true) {
                val op = ops[at++].toInt()
                val kind = when (op) { END -> break; LINE_H, LINE_V -> LINE; CUBIC_S -> CUBIC; QUAD_T -> QUAD; else -> op }
                when (op) {
                    CLOSE -> { x = startX; y = startY }
                    MOVE -> { point(); startX = x; startY = y }
                    LINE -> point()
                    LINE_H -> { x += delta(); points += x.toFloat(); points += y.toFloat() }
                    LINE_V -> { y += delta(); points += x.toFloat(); points += y.toFloat() }
                    CUBIC -> { point(); control(); point() }
                    CUBIC_S -> { mirrored(CUBIC); control(); point() }
                    QUAD -> { control(); point() }
                    QUAD_T -> { mirrored(QUAD); point() }
                    else -> throw java.io.IOException("${Config.Assets.ICONS}: $name $op")
                }
                out.write(kind); last = kind
            }
            fun size(n: Int) = (sizes[i * 3 + n].toInt() and 0xFF).toFloat()
            name to Shape(size(0) / 3, size(1) / 3, size(2), out.toByteArray(), points.toFloatArray())
        }
    }

    private fun path(s: Shape) = Path().apply {
        val p = s.points
        var i = 0
        for (op in s.ops) when (op.toInt()) {
            CLOSE -> close()
            MOVE -> { moveTo(p[i], p[i + 1]); i += 2 }
            LINE -> { lineTo(p[i], p[i + 1]); i += 2 }
            CUBIC -> { cubicTo(p[i], p[i + 1], p[i + 2], p[i + 3], p[i + 4], p[i + 5]); i += 6 }
            QUAD -> { quadTo(p[i], p[i + 1], p[i + 2], p[i + 3]); i += 4 }
        }
    }

    private class Icon(private val shape: Shape, private val path: Path, density: Float, private val color: Int) : Drawable() {
        private val width = Math.round(shape.width * density)
        private val height = Math.round(shape.height * density)
        private var tint: ColorStateList? = null
        private var opacity = 255
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = this@Icon.color
            if (shape.stroke > 0) { style = Paint.Style.STROKE; strokeWidth = shape.stroke; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            val save = canvas.save()
            canvas.translate(b.left.toFloat(), b.top.toFloat())
            canvas.scale(SCALE, SCALE, b.width() / 2f, b.height() / 2f)
            canvas.scale(b.width() / VIEWPORT, b.height() / (VIEWPORT * shape.height / shape.width))
            canvas.drawPath(path, paint)
            canvas.restoreToCount(save)
        }

        /** Kolor ikony albo barwy [tint] w bieżącym stanie, razem z przezroczystością obu. */
        private fun recolor(): Boolean {
            val c = tint?.getColorForState(state, color) ?: color
            val next = c and 0xFFFFFF or ((c ushr 24) * opacity / 255 shl 24)
            if (next == paint.color) return false
            paint.color = next
            invalidateSelf()
            return true
        }

        override fun setTintList(list: ColorStateList?) { tint = list; recolor() }
        override fun setTintBlendMode(mode: BlendMode?) {}   // ikona ma jeden kolor, więc barwa go zastępuje (SRC_IN)
        override fun isStateful() = tint?.isStateful == true
        override fun onStateChange(state: IntArray) = recolor()
        override fun setAlpha(alpha: Int) { opacity = alpha; recolor() }
        override fun getAlpha() = opacity
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
        override fun getColorFilter(): ColorFilter? = paint.colorFilter
        override fun getIntrinsicWidth() = width
        override fun getIntrinsicHeight() = height
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
