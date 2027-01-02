package com.code.ide.util

import android.content.Context

/** Ustawienia aplikacji. */
object Prefs {
    fun of(c: Context): android.content.SharedPreferences = c.getSharedPreferences(c.packageName + "_preferences", Context.MODE_PRIVATE)
}
