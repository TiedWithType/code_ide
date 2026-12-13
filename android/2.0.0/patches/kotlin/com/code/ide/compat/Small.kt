package com.code.ide.compat

import android.content.Intent
import android.content.res.ColorStateList
import android.content.Context
import android.os.Trace
import android.text.TextUtils
import java.nio.file.Paths

/** Sprawdzanie ścieżek dla FileProvider (wołane z android.support.v4.content.FileProvider). */
object PlatformCompat {
    /** Czy [path] leży w [root] (porównanie składników ścieżki, nie prefiksu tekstu). */
    @JvmStatic
    fun contains(path: String, root: String): Boolean = Paths.get(path).startsWith(Paths.get(root))
}

/** Adres strony pomocy: tylko lokalne assety aplikacji. */
object HelpLink {
    private const val BASE = "https://appassets.androidplatform.net/assets/help/"
    private const val INDEX = BASE + "index.html"

    @JvmStatic
    fun url(intent: Intent?): String {
        val url = intent?.getStringExtra("help_url") ?: return INDEX
        if (!url.startsWith(BASE)) return INDEX
        val path = url.substring(BASE.length).substringBefore('#').substringBefore('?')
        val decoded = try { java.net.URLDecoder.decode(path, "UTF-8") } catch (e: Exception) { return INDEX }
        return if (decoded.contains("..") || decoded.contains('\\') || url.contains("..")) INDEX else url
    }
}

/** Wcięcie bieżącej linii (spacje i tabulatory od początku linii do kursora). */
object LineText {
    @JvmStatic
    fun indentPrefix(text: CharSequence, offset: Int): String {
        val pos = offset.coerceIn(0, text.length)
        var start = pos
        while (start > 0 && text[start - 1] != '\n') start--
        var end = start
        while (end < pos && (text[end] == ' ' || text[end] == '\t')) end++
        return TextUtils.substring(text, start, end)
    }

    /** Początek linii zawierającej [offset]. */
    @JvmStatic
    fun lineStart(text: CharSequence, offset: Int): Int {
        var p = offset.coerceIn(0, text.length)
        while (p > 0 && text[p - 1] != '\n') p--
        return p
    }

    /** Wcięcie bloku linii (od początku linii): [tab] przed każdą linią, bez wcięcia pustej linii po końcowym '\n'. */
    @JvmStatic
    fun indentBlock(block: String, tab: String): String {
        val s = tab + block.replace("\n", "\n" + tab)
        return if (s.endsWith("\n" + tab)) s.substring(0, s.length - tab.length) else s
    }

    /** Cofnięcie wcięcia bloku linii: usuwa [tab] z początku każdej linii, która się nim zaczyna. */
    @JvmStatic
    fun unindentBlock(block: String, tab: String): String {
        val s = block.replace("\n" + tab, "\n")
        return if (s.startsWith(tab)) s.substring(tab.length) else s
    }
}

/** Sekcje Systrace dla długich operacji (wyłączają się po pierwszym błędzie). */
internal object Perf {
    @Volatile private var enabled = true

    fun begin(name: String): Boolean {
        if (!enabled) return false
        return try { Trace.beginSection(name); true } catch (t: Throwable) { enabled = false; false }
    }

    fun end(started: Boolean) {
        if (!started) return
        try { Trace.endSection() } catch (t: Throwable) { enabled = false }
    }
}

/** Drobne pomocniki widoków tworzonych w kodzie. */
internal object Ui {
    fun dp(context: Context, value: Float): Int = (context.resources.displayMetrics.density * value + 0.5f).toInt()
    fun dp(context: Context, value: Int): Int = dp(context, value.toFloat())

    fun attrColor(context: Context, attr: Int, fallback: Int): Int {
        val a = context.obtainStyledAttributes(intArrayOf(attr))
        return try { (a.getColorStateList(0) as ColorStateList?)?.defaultColor ?: fallback } finally { a.recycle() }
    }

    fun primary(context: Context) = attrColor(context, android.R.attr.textColorPrimary, -0xdfdfe0)
    fun secondary(context: Context) = attrColor(context, android.R.attr.textColorSecondary, -0x8f8f90)
    fun accent(context: Context) = attrColor(context, android.R.attr.colorAccent, -0x7f4001)

    /** Kolor z zasobów aplikacji po nazwie (np. accent_primary), z wartością zapasową. */
    fun appColor(context: Context, name: String, fallback: Int): Int {
        val id = AppUi.id(context, name, "color")
        return if (id == 0) fallback else context.getColor(id)
    }

    fun drawable(context: Context, name: String): Int = AppUi.id(context, name, "drawable")

    fun text(context: Context, text: CharSequence, sp: Float, bold: Boolean, color: Int) =
        android.widget.TextView(context).apply {
            this.text = text
            textSize = sp
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    fun button(context: Context, text: CharSequence, click: () -> Unit) =
        android.widget.Button(context, null, android.R.attr.borderlessButtonStyle).apply {
            this.text = text
            isAllCaps = false
            setOnClickListener { click() }
        }
}
