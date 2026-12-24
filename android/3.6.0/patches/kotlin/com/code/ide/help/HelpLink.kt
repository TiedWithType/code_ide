package com.code.ide.help

import android.content.Intent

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
