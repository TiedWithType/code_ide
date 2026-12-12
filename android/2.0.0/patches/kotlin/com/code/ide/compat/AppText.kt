package com.code.ide.compat

import android.annotation.SuppressLint
import android.content.Context
import java.text.DateFormat
import java.util.Date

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
        c.resources.getQuantityString(AppUi.id(c, name, "plurals"), n, n)

    private const val MINUTE = 60_000L
    private const val HOUR = 3_600_000L
    private const val DAY = 86_400_000L
}
