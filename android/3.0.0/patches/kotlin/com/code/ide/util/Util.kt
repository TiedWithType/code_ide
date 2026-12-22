package com.code.ide.util

import android.content.Context
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import com.code.ide.R
import com.code.ide.ui.AppText
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

/** Toast with a title (layout toast_layout: android:id/title + android:id/message). */
object Alert {
    @JvmStatic fun show(context: Context, title: Int, message: Int) = show(context, context.getString(title), context.getString(message))
    @JvmStatic fun show(context: Context, title: Int, message: String?) = show(context, context.getString(title), message)
    @JvmStatic fun show(context: Context, title: String?, message: Int) = show(context, title, context.getString(message))

    @JvmStatic
    fun show(context: Context, title: String?, message: String?) {
        try {
            val view = LayoutInflater.from(context).inflate(R.layout.toast_layout, null)
            view.findViewById<TextView>(android.R.id.message).text = message
            view.findViewById<TextView>(android.R.id.title).text = title
            @Suppress("DEPRECATION")
            Toast(context).apply {
                duration = Toast.LENGTH_SHORT
                setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, 0)
                this.view = view
            }.show()
        } catch (e: Exception) {
            // A toast is best effort (e.g. called from a finishing activity).
        }
    }
}

/** Pressed state for ImageView buttons without a selector drawable. */
class Buttonizer : View.OnTouchListener {
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        val image = v as? ImageView ?: return false
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                image.drawable?.setColorFilter(-1, PorterDuff.Mode.MULTIPLY)
                image.setBackgroundColor(0xFF999999.toInt())
                image.invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                image.drawable?.clearColorFilter()
                image.setBackgroundColor(0)
                image.invalidate()
            }
        }
        return false
    }
}

/** Editor font names as stored in preferences. */
object FontTypes {
    @JvmField val DroidSans = "System Default"
}

object FontUtils {
    /** Wbudowane czcionki: assets/fonts/fonts.psv (plik|nazwa), budowane z katalogu repo assets/fonts (apply.py fonts_pack). */
    private var builtin: Map<String, String>? = null
    /** Typeface.createFromAsset reads the file each time; cache per asset. */
    private val cache = HashMap<String, Typeface>()

    /** Nazwy wbudowanych czcionek w kolejności listy (bez „System Default”). */
    @JvmStatic
    fun builtinNames(context: Context): List<String> = index(context).keys.toList()

    private fun index(context: Context): Map<String, String> = synchronized(cache) {
        builtin ?: (try {
            context.assets.open("fonts/fonts.psv").bufferedReader().useLines { lines ->
                lines.map { it.split('|') }.filter { it.size >= 2 && it[0].isNotBlank() }
                    .associateTo(LinkedHashMap()) { it[1] to "fonts/" + it[0] }
            }
        } catch (e: java.io.IOException) {
            LinkedHashMap()
        }).also { builtin = it }
    }

    /**
     * Czcionka motywu (GFONT1): pierwsza dostępna z listy `fonts` w kolejności listy (wybór w edytorze motywu przesuwa wpis
     * na początek). Wpis `google:<Rodzina>[:<grubość>[:italic]]` – po pobraniu (niepobrane przed pierwszą dostępną są pobierane
     * w tle, a [onReady] wywoła się po pobraniu, by zastosować motyw ponownie); wpis lokalny – `custom:<plik>`, nazwa wbudowana
     * albo nazwa pliku/etykieta czcionki użytkownika („DM Mono.ttf”, „DM Mono”). Żadna niedostępna → null (czcionka edytora).
     */
    @JvmStatic
    fun themeTypeface(context: Context, fonts: List<String>, onReady: (() -> Unit)? = null): Typeface? {
        if (fonts.isEmpty() || com.code.ide.theme.ThemeFonts.usesEditorFont(fonts)) return null   // TFONT1: „Przywróć domyślną”
        val user by lazy { CustomFonts.list(context) }
        fun local(f: String): Typeface? {
            resolve(context, f)?.let { return it }
            val base = f.substringBeforeLast('.')
            val file = user.firstOrNull { it.equals(f, ignoreCase = true) } ?: user.firstOrNull { CustomFonts.label(it).equals(base, ignoreCase = true) }
            file?.let { CustomFonts.typeface(context, it) }?.let { return it }
            return index(context).keys.firstOrNull { it.equals(base, ignoreCase = true) }?.let { resolve(context, it) }
        }
        // kolejność listy decyduje (wybór w edytorze motywu przesuwa wpis na początek); niepobrane czcionki Google przed
        // pierwszą dostępną są pobierane w tle i po pobraniu [onReady] stosuje motyw ponownie
        val pending = ArrayList<GoogleFonts.Spec>()
        for (f in fonts) {
            val spec = spec(context, f)
            if (spec != null) { GoogleFonts.typeface(context, spec)?.let { return it }; pending.add(spec); continue }
            local(f)?.let { face ->
                if (onReady != null && pending.isNotEmpty()) GoogleFonts.requestAny(context, pending, onReady)
                return face
            }
        }
        if (onReady != null && pending.isNotEmpty()) GoogleFonts.requestAny(context, pending, onReady)
        return null
    }

    /** Wartość ustawienia `fontFace`; sama nazwa czcionki z pluginu („DM Mono” z 2.x) zamieniana raz na odwołanie do pluginu. */
    @JvmStatic
    fun selected(context: Context): String {
        val p = android.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val name = p.getString("fontFace", FontTypes.DroidSans) ?: FontTypes.DroidSans
        if (name == FontTypes.DroidSans || ':' in name || name in index(context)) return name
        return com.code.ide.plugin.Plugins.fontNamed(context, name)?.also { p.edit().putString("fontFace", it).apply() } ?: name
    }

    /** Plik czcionki pluginu, wpis `google:…` albo null (inna czcionka). */
    private fun pluginSource(context: Context, name: String): Any? = when {
        name == FontTypes.DroidSans || name.startsWith(CustomFonts.PREFIX) || name in index(context) -> null
        name.startsWith(com.code.ide.plugin.Plugins.PREFIX) -> com.code.ide.plugin.Plugins.fontSource(context, name)
        else -> com.code.ide.plugin.Plugins.fontNamed(context, name)?.let { com.code.ide.plugin.Plugins.fontSource(context, it) }
    }

    /** Czcionka Google do pobrania dla nazwy z ustawień albo wpisu motywu; null, gdy to zwykła czcionka. */
    @JvmStatic
    fun spec(context: Context, name: String?): GoogleFonts.Spec? {
        if (name == null) return null
        if (name.startsWith(GoogleFonts.PREFIX, ignoreCase = true)) return GoogleFonts.parse(name)
        return (pluginSource(context, name) as? String)?.let { GoogleFonts.parse(it) }
    }

    /** Czcionka o tej nazwie (wbudowana, `custom:<plik>`, z pluginu) albo null, gdy nie istnieje lub jest niepobrana. */
    @JvmStatic
    fun resolve(context: Context, name: String?): Typeface? {
        if (name == null) return null
        if (name.startsWith(CustomFonts.PREFIX)) return CustomFonts.typeface(context, name.removePrefix(CustomFonts.PREFIX))
        index(context)[name]?.let { return asset(context, it) }
        spec(context, name)?.let { return GoogleFonts.typeface(context, it) }
        return (pluginSource(context, name) as? java.io.File)?.let { CustomFonts.typeface(context, it, name) }
    }

    @JvmStatic
    fun getTypeface(context: Context, name: String?): Typeface = resolve(context, name) ?: Typeface.MONOSPACE

    private fun asset(context: Context, asset: String): Typeface {
        synchronized(cache) {
            cache[asset]?.let { return it }
            val face = try {
                Typeface.createFromAsset(context.assets, asset)
            } catch (e: RuntimeException) {
                null
            } ?: return Typeface.MONOSPACE
            cache[asset] = face
            return face
        }
    }

    const val SIZE_KEY = "fontSize"
    const val SIZE_DEFAULT = "14"
    const val SIZE_MIN = 4
    const val SIZE_MAX = 72

    /** Rozmiar czcionki edytora w sp (dziesiętnie, 4–72). */
    @JvmStatic
    fun textSizeSp(context: Context): Float =
        sizeSp(android.preference.PreferenceManager.getDefaultSharedPreferences(context).getString(SIZE_KEY, SIZE_DEFAULT))

    /** Rozmiar w sp z ustawienia (dziesiętnie, przycięty do [SIZE_MIN]–[SIZE_MAX]; niepoprawny = domyślny). */
    @JvmStatic
    fun sizeSp(raw: String?): Float =
        (raw?.trim()?.toIntOrNull() ?: SIZE_DEFAULT.toInt()).coerceIn(SIZE_MIN, SIZE_MAX).toFloat()

    @JvmStatic
    fun setFont(view: TextView, typeface: Typeface?) {
        view.typeface = typeface
        view.paintFlags = view.paintFlags or Paint.SUBPIXEL_TEXT_FLAG
    }
}

object StringFormatter {
    @JvmStatic fun getTimeAgo(time: Long): String = AppText.timeAgo(time)

    /** "" for -1 (unknown); SI units ("1.5 kB") or binary ("1.5 KiB"). */
    @JvmStatic
    fun humanReadableByteCount(bytes: Long, si: Boolean): String {
        if (bytes == -1L) return ""
        val unit = if (si) 1000 else 1024
        if (bytes < unit) return "$bytes B"
        val exp = (ln(bytes.toDouble()) / ln(unit.toDouble())).toInt()
        val prefix = (if (si) "kMGTPE" else "KMGTPE")[exp - 1] + (if (si) "" else "i")
        return String.format(Locale.getDefault(), "%.1f %sB", bytes / unit.toDouble().pow(exp), prefix)
    }
}

/** Long press shows the view's content description. */
class TooltipListener(private val context: Context) : View.OnLongClickListener {
    override fun onLongClick(v: View): Boolean {
        Toast.makeText(context, v.contentDescription, Toast.LENGTH_SHORT).show()
        return true
    }
}
