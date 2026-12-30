package com.code.ide.extension

import android.app.Activity
import android.app.AlertDialog
import com.code.ide.ui.AppUi
import com.code.ide.util.Prefs

/**
 * WELCOME: raz, także po aktualizacji do 4.5: Code IDE opiera się na rozszerzeniach (składnie, Emmet, Pomoc, motywy, czcionki, narzędzia).
 * Zastępuje okno o wydzieleniu składni do Base Syntax z 3.4.0.
 */
object Welcome {
    private const val SEEN = "welcomeSeen"

    fun notice(a: Activity) {
        val prefs = Prefs.of(a)
        if (a.isFinishing || prefs.getBoolean(SEEN, false)) return
        prefs.edit().putBoolean(SEEN, true).apply()
        AppUi.show(AppUi.title(AlertDialog.Builder(a), AppUi.text(a, "welcome_title")).setMessage(AppUi.text(a, "welcome_message"))
            .setPositiveButton(AppUi.text(a, "catalog_title")) { _, _ -> ExtensionCatalogActivity.open(a) }
            .setNegativeButton(AppUi.text(a, "welcome_later"), null))
    }
}
