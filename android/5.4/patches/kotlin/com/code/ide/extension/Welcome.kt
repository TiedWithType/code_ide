package com.code.ide.extension

import android.app.Activity
import android.app.AlertDialog
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs
import com.code.ide.util.Prefs

/**
 * WELCOME: raz: Code IDE opiera się na rozszerzeniach (składnie, Emmet, Pomoc, motywy, czcionki, narzędzia).
 */
object Welcome {
    private const val SEEN = "welcomeSeen"

    fun notice(a: Activity) {
        val prefs = Prefs.of(a)
        if (a.isFinishing || prefs.getBoolean(SEEN, false)) return
        prefs.edit().putBoolean(SEEN, true).apply()
        Dialogs.show(Dialogs.title(AlertDialog.Builder(a), AppUi.text(a, "welcome_title")).setMessage(AppUi.text(a, "welcome_message"))
            .setPositiveButton(AppUi.text(a, "catalog_title")) { _, _ -> ExtensionCatalogActivity.open(a) }
            .setNegativeButton(AppUi.text(a, "welcome_later"), null))
    }
}
