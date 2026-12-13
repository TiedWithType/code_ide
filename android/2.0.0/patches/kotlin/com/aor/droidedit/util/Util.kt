// Port of com.aor.droidedit.util (M2). Same class names and JVM signatures as the smali callers expect.
package com.aor.droidedit.util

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
import com.aor.droidedit.lib.R
import com.code.ide.compat.AppText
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

/** Editor font names as stored in preferences (historic field names kept for the smali callers). */
object FontTypes {
    @JvmField val Anonymous = "DM Mono"
    @JvmField val DejaVu = "Space Mono"
    @JvmField val DroidSans = "System Default"
    @JvmField val SourceCode = "Fantasque Sans Mono"
}

object FontUtils {
    private val assets = mapOf(
        FontTypes.SourceCode to "fonts/fantasque-mono.ttf",
        FontTypes.Anonymous to "fonts/dm-mono.ttf",
        FontTypes.DejaVu to "fonts/space-mono.ttf",
    )
    /** Typeface.createFromAsset reads the file each time; cache per asset. */
    private val cache = HashMap<String, Typeface>()

    @JvmStatic
    fun getTypeface(context: Context, name: String?): Typeface {
        val asset = assets[name] ?: return Typeface.MONOSPACE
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
    private const val SIZE_DECIMAL = "fontSizeDecimal"   // znacznik jednorazowej migracji
    const val SIZE_MIN = 4
    const val SIZE_MAX = 72

    /**
     * Rozmiar czcionki edytora w sp (dziesiętnie, 4–72). Do 2.0.0 edytor czytał ustawienie w systemie dwunastkowym
     * (Integer.parseInt(…, 12) po przycięciu do „4”–„60”): przy pierwszym odczycie zapisane ustawienie zamieniane jest
     * na liczbę dającą ten sam wygląd ([legacyToDecimal]), np. „12” → „14”.
     */
    @JvmStatic
    fun textSizeSp(context: Context): Float {
        val prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(context)
        migrateSize(prefs)
        return sizeSp(prefs.getString(SIZE_KEY, SIZE_DEFAULT))
    }

    @JvmStatic
    fun migrateSize(prefs: android.content.SharedPreferences) {
        if (prefs.getBoolean(SIZE_DECIMAL, false)) return
        val e = prefs.edit().putBoolean(SIZE_DECIMAL, true)
        if (prefs.contains(SIZE_KEY)) e.putString(SIZE_KEY, legacyToDecimal(prefs.getString(SIZE_KEY, null)))
        e.apply()
    }

    /** Wartość dawnego ustawienia → ten sam rozmiar zapisany dziesiętnie (dawny odczyt: przycięcie do 4–60, base 12, błąd = „12”). */
    @JvmStatic
    fun legacyToDecimal(raw: String?): String {
        val s = try {
            val n = (raw ?: "12").trim().toInt()
            when { n > 60 -> "60"; n < 4 -> "4"; else -> n.toString() }
        } catch (e: NumberFormatException) { "12" }
        return s.toInt(12).toString()
    }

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
