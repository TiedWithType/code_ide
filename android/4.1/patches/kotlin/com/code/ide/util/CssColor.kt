package com.code.ide.util

import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** Zapis kolorów CSS (#hex, rgb()/rgba(), hsl()/hsla()) i kontrast WCAG 2; kolory jako ARGB. */
object CssColor {
    val FORMATS = listOf("HEX", "RGB", "HSL")
    private val HEX = Regex("#?([0-9a-f]{3,4}|[0-9a-f]{6}|[0-9a-f]{8})")
    private val CALL = Regex("(rgb|hsl)a?\\(([^()]*)\\)")
    private val NUMBER = Regex("([-+]?(?:\\d+\\.?\\d*|\\.\\d+))(%|deg)?")

    /** Kolor i numer zapisu z [FORMATS]; null = to nie jest kolor. */
    fun parse(text: String): Pair<Int, Int>? {
        val s = text.trim().lowercase(Locale.ROOT)
        HEX.matchEntire(s)?.let { m ->
            val h = m.groupValues[1].let { if (it.length < 5) it.map { c -> "$c$c" }.joinToString("") else it }
            val n = h.toLong(16)
            return (if (h.length == 6) n or 0xFF000000 else (n shr 8) or ((n and 0xFF) shl 24)).toInt() to 0
        }
        val m = CALL.matchEntire(s) ?: return null
        val parts = m.groupValues[2].split(' ', ',', '/', '\t').filter { it.isNotEmpty() }.map { NUMBER.matchEntire(it) ?: return null }
        if (parts.size !in 3..4 || parts.any { !it.groupValues[1].toDouble().isFinite() }) return null
        fun v(i: Int, whole: Double) = parts[i].groupValues[1].toDouble().let { if (parts[i].groupValues[2] == "%") it * whole / 100 else it }
        val a = if (parts.size == 4) v(3, 1.0) else 1.0
        if (m.groupValues[1] == "rgb") return argb(a, v(0, 255.0) / 255, v(1, 255.0) / 255, v(2, 255.0) / 255) to 1
        val h = ((v(0, 360.0) % 360) + 360) % 360
        val sat = (v(1, 100.0) / 100).coerceIn(0.0, 1.0); val l = (v(2, 100.0) / 100).coerceIn(0.0, 1.0)
        fun f(n: Int): Double { val k = (n + h / 30) % 12; return l - sat * minOf(l, 1 - l) * maxOf(-1.0, minOf(k - 3, 9 - k, 1.0)) }
        return argb(a, f(0), f(8), f(4)) to 2
    }

    fun format(color: Int, format: Int): String {
        val a = color ushr 24
        if (format == 0) return if (a == 255) "#%06X".format(color and 0xFFFFFF) else "#%06X%02X".format(color and 0xFFFFFF, a)
        val body = if (format == 1) "${channel(color, 16)}, ${channel(color, 8)}, ${channel(color, 0)}"
            else hsl(color).let { (h, s, l) -> "${h.roundToInt() % 360}, ${(s * 100).roundToInt()}%, ${(l * 100).roundToInt()}%" }
        val name = if (format == 1) "rgb" else "hsl"
        return if (a == 255) "$name($body)" else "${name}a($body, ${alpha(a)})"
    }

    /** Najkrótszy zapis krycia, który daje z powrotem ten sam bajt (128 → 0.5). */
    private fun alpha(a: Int): String {
        val short = (a / 2.55).roundToInt() / 100.0
        val v = if ((short * 255).roundToInt() == a) short else (a / 0.255).roundToInt() / 1000.0
        return v.toString().removeSuffix(".0")
    }

    private fun hsl(color: Int): Triple<Double, Double, Double> {
        val r = channel(color, 16) / 255.0; val g = channel(color, 8) / 255.0; val b = channel(color, 0) / 255.0
        val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min; val l = (max + min) / 2
        if (d == 0.0) return Triple(0.0, 0.0, l)
        val h = 60 * when (max) { r -> (g - b) / d + 6; g -> (b - r) / d + 2; else -> (r - g) / d + 4 }
        return Triple(h % 360, d / (1 - abs(2 * l - 1)), l)
    }

    /** Kontrast [color] (z kryciem) na kryjącym tle [bg], 1–21. */
    fun contrast(color: Int, bg: Int): Double {
        val a = luminance(over(color, bg)); val b = luminance(bg)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    /** Kolor nałożony na kryjące tło. */
    fun over(color: Int, bg: Int): Int {
        val a = (color ushr 24) / 255.0
        fun mix(s: Int) = (channel(color, s) * a + channel(bg, s) * (1 - a)) / 255
        return argb(1.0, mix(16), mix(8), mix(0))
    }

    fun luminance(c: Int): Double {
        fun lin(s: Int) = (channel(c, s) / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * lin(16) + 0.7152 * lin(8) + 0.0722 * lin(0)
    }

    private fun channel(c: Int, shift: Int) = (c ushr shift) and 0xFF
    private fun argb(a: Double, r: Double, g: Double, b: Double): Int {
        fun byte(v: Double) = (v.coerceIn(0.0, 1.0) * 255).roundToInt()
        return (byte(a) shl 24) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
    }
}
