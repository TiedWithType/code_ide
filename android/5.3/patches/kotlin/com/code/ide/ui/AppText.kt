package com.code.ide.ui

import android.annotation.SuppressLint
import android.content.Context
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

/** Napisy zależne od czasu i nazwa nowego pliku (kontekst aplikacji ustawiany w onCreate). */
object AppText {
    @SuppressLint("StaticFieldLeak") // tylko kontekst aplikacji
    private var context: Context? = null

    @JvmStatic
    fun init(context: Context) {
        this.context = context.applicationContext
    }

    @JvmStatic
    fun untitled(): String = context?.let { AppUi.text(it, "file_untitled") } ?: "untitled"

    @JvmStatic
    fun timeAgo(time: Long): String {
        val c = context
        val ago = System.currentTimeMillis() - time
        if (c == null || time <= 0 || ago < 0 || ago >= 3 * DAY) {
            return DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(time))
        }
        return when {
            ago < MINUTE -> AppUi.text(c, "time_just_now")
            ago < HOUR -> quantity(c, "time_minutes", (ago / MINUTE).toInt())
            ago < DAY -> quantity(c, "time_hours", (ago / HOUR).toInt())
            ago < 2 * DAY -> AppUi.text(c, "time_yesterday")
            else -> quantity(c, "time_days", (ago / DAY).toInt())
        }
    }

    private fun quantity(c: Context, name: String, n: Int): String =
        AppUi.text(c, name, n)

    private const val MINUTE = 60_000L
    private const val HOUR = 3_600_000L
    private const val DAY = 86_400_000L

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
