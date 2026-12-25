package com.code.ide.help

import android.app.Activity
import android.content.Intent
import android.view.Menu
import android.view.MenuItem
import com.code.ide.ui.AppUi
import com.code.ide.ui.Icons

/** Adres strony pomocy: tylko lokalne assety aplikacji. */
object HelpLink {
    private const val BASE = "https://${AssetPages.HOST}${AssetPages.HELP}"
    private const val INDEX = BASE + "index.html"

    /** Ikona pomocy na pasku ekranu: strona o snippetach w miejscu [anchor]. */
    fun action(a: Activity, menu: Menu, anchor: String) {
        menu.add(AppUi.text(a, "snip_help")).setIcon(Icons.get(a, "help")).setIconTintList(AppUi.tint(a))
            .setOnMenuItemClickListener {
                a.startActivity(Intent(a, HelpPageViewer::class.java).putExtra("help_url", BASE + "pages/languages.html#" + anchor)); true
            }.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
    }

    @JvmStatic
    fun url(intent: Intent?): String {
        val url = intent?.getStringExtra("help_url") ?: return INDEX
        if (!url.startsWith(BASE)) return INDEX
        val path = url.substring(BASE.length).substringBefore('#').substringBefore('?')
        val decoded = try { java.net.URLDecoder.decode(path, "UTF-8") } catch (e: Exception) { return INDEX }
        return if (decoded.contains("..") || decoded.contains('\\') || url.contains("..")) INDEX else url
    }
}
