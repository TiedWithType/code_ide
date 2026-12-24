package com.code.ide.theme

import android.content.Context
import android.content.SharedPreferences
import com.code.ide.extension.Extensions

/**
 * Wybrany motyw jako stałe odwołanie: `own:<id>` (własny) albo `extension:<id>/<nazwa>`; [APP] = domyślny.
 */
object ThemeRef {
    val APP: String = Extensions.appTheme
    private const val OWN = "own:"
    private const val PREF = "themeRef"

    fun own(id: String) = OWN + id

    /** id motywu własnego albo null. */
    fun ownId(ref: String): String? = if (ref.startsWith(OWN)) ref.removePrefix(OWN) else null

    private fun prefs(c: Context): SharedPreferences = @Suppress("DEPRECATION") android.preference.PreferenceManager.getDefaultSharedPreferences(c)

    fun selected(c: Context): String = prefs(c).getString(PREF, null) ?: APP

    fun select(c: Context, ref: String) { prefs(c).edit().putString(PREF, ref).apply() }
}
