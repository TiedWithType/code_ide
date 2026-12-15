package com.code.ide.storage

import android.annotation.SuppressLint
import android.content.Context

/** Kontekst aplikacji dla miejsc bez parametru Context (np. FileSystem.getIcon()). */
internal object Res {
    @SuppressLint("StaticFieldLeak")
    private var app: Context? = null

    fun init(context: Context) {
        if (app == null) app = context.applicationContext
    }

    fun drawable(name: String): Int {
        val c = app ?: return android.R.drawable.ic_menu_agenda
        val id = c.resources.getIdentifier(name, "drawable", c.packageName)
        return if (id != 0) id else android.R.drawable.ic_menu_agenda
    }
}
