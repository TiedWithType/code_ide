package com.code.ide.browser

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import com.code.ide.extension.AppParts
import com.code.ide.files.FSElement
import com.code.ide.files.FSFolder
import android.widget.ImageView
import com.code.ide.ui.AppUi
import com.code.ide.ui.IconText
import com.code.ide.ui.Icons
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import java.io.File
import java.io.IOException

/**
 * Ikony plików i folderów według nazwy z rozszerzenia [AppParts.ICONS] (opis wierszy na początku jego icons.txt). Bez rozszerzenia, bez pasującego
 * wiersza i przy błędzie w nim zostaje ikona aplikacji.
 */
class FileIcons(lines: Sequence<String>) {
    /** Kreska [width] w jednostkach siatki (0 = wypełnienie) o barwie [color]; [ops] to litery m, l, c, z, a [points] ich współrzędne bezwzględne. */
    class Layer(val color: Int, val width: Float, val ops: String, val points: FloatArray) {
        val path: Path by lazy {
            Path().apply {
                var i = 0
                for (op in ops) when (op) {
                    'm' -> { moveTo(points[i], points[i + 1]); i += 2 }
                    'l' -> { lineTo(points[i], points[i + 1]); i += 2 }
                    'c' -> { cubicTo(points[i], points[i + 1], points[i + 2], points[i + 3], points[i + 4], points[i + 5]); i += 6 }
                    else -> close()
                }
            }
        }
    }

    private val rows = HashMap<String, String>()   // wzór → „barwa:grubość:ścieżka|…”
    private val ready = HashMap<String, List<Layer>?>()

    init {
        for (l in lines) if (!l.startsWith("#")) { val end = l.indexOf('|'); if (end > 0) for (p in l.substring(0, end).split(' ')) rows[p] = l.substring(end + 1) }
    }

    /** Wzór dla nazwy: cała nazwa, najdłuższa końcówka od kropki, na końcu dowolny plik albo folder; null = nie ma. */
    fun match(name: String, folder: Boolean): String? {
        val n = name.lowercase()
        if (folder) return "$n/".takeIf { it in rows } ?: "*/".takeIf { it in rows }
        if (n in rows) return n
        var dot = n.indexOf('.')
        while (dot >= 0) { n.substring(dot).let { if (it in rows) return it }; dot = n.indexOf('.', dot + 1) }
        return "*".takeIf { it in rows }
    }

    fun layers(name: String, folder: Boolean): List<Layer>? {
        val key = match(name, folder) ?: return null
        return ready.getOrPut(key) { try { rows.getValue(key).split('|').map(::layer) } catch (e: RuntimeException) { null } }
    }

    companion object {
        private const val GRID = 160f
        private val STEP = Regex("([mlcz])([^mlcz]*)")
        private val NUMBER = Regex("-?\\d+")
        private var from: Pair<String, Long>? = null
        private var loaded: FileIcons? = null

        /** Ikony włączonego rozszerzenia; wczytane raz, od nowa po jego aktualizacji. */
        fun of(c: Context): FileIcons? {
            val file = AppParts.dir(c, AppParts.ICONS)?.let { File(it, "icons.txt") }
            val key = file?.let { it.path to it.lastModified() }
            if (key != from) {
                from = key
                loaded = try { file?.useLines { FileIcons(it) } } catch (e: IOException) { AppLog.w("CodeIDE", "icons.txt", e); null }
            }
            return loaded
        }

        fun layer(text: String): Layer {
            val (color, width, path) = text.split(':')
            val ops = StringBuilder(); val points = ArrayList<Float>()
            var x = 0; var y = 0; var startX = 0; var startY = 0
            for (m in STEP.findAll(path)) {
                val op = m.groupValues[1][0]
                val n = NUMBER.findAll(m.groupValues[2]).map { it.value.toInt() }.toList()
                if (op == 'z') { ops.append(op); x = startX; y = startY; continue }
                val size = if (op == 'c') 6 else 2
                require(n.isNotEmpty() && n.size % size == 0)
                for (part in n.chunked(size)) {
                    ops.append(op)
                    for (i in part.indices step 2) { points += (x + part[i]).toFloat(); points += (y + part[i + 1]).toFloat() }
                    x += part[size - 2]; y += part[size - 1]
                    if (op == 'm') { startX = x; startY = y }
                }
            }
            return Layer(0xFF shl 24 or color.toInt(16), width.toFloat(), ops.toString(), points.toFloatArray())
        }
    }

    /** Ikona w barwach rozszerzenia; zaznaczony wiersz barwi ją w całości ([setTintList]). */
    class Icon(private val layers: List<Layer>, private val size: Int) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
        private var tint: ColorStateList? = null
        private var opacity = 255

        override fun draw(canvas: Canvas) {
            val save = canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.scale(bounds.width() / GRID, bounds.height() / GRID)
            for (l in layers) {
                paint.color = tint?.defaultColor ?: l.color
                paint.alpha = opacity
                paint.style = if (l.width > 0) Paint.Style.STROKE else Paint.Style.FILL
                paint.strokeWidth = l.width
                canvas.drawPath(l.path, paint)
            }
            canvas.restoreToCount(save)
        }

        override fun setTintList(list: ColorStateList?) { tint = list; invalidateSelf() }
        override fun setAlpha(alpha: Int) { opacity = alpha; invalidateSelf() }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
        override fun getIntrinsicWidth() = size
        override fun getIntrinsicHeight() = size
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}

/** Ikona [item] na liście: z rozszerzenia ([icons]), a gdy go nie ma – zwykła ikona pliku albo folderu, w barwie aplikacji. */
fun fileIcon(c: Context, icons: FileIcons?, item: FSElement): Drawable? =
    icons.takeIf { item.getName() != ".." }.icon(c, item.getName(), item is FSFolder) ?: Icons.get(c, item.getIcon())?.mutate()?.apply { setTintList(AppUi.tint(c)) }

/** Pokazuje w wierszu listy ikonę [item], tak dużą jak nazwa obok ([IconText.size]). */
fun ImageView.showFile(icons: FileIcons?, item: FSElement) {
    val side = IconText.size(context, 24, 16f)
    if (layoutParams.width != side) layoutParams = layoutParams.apply { width = side; height = side }
    setImageDrawable(fileIcon(context, icons, item))
}

/** Ikona karty pliku [name]; zwykła ma barwę [color]. */
fun fileIcon(c: Context, icons: FileIcons?, name: String, color: Int): Drawable? = icons.icon(c, name, false) ?: Icons.get(c, "file")?.apply { setTint(color) }

private fun FileIcons?.icon(c: Context, name: String, folder: Boolean): Drawable? = this?.layers(name, folder)?.let { FileIcons.Icon(it, Ui.dp(c, 22)) }
