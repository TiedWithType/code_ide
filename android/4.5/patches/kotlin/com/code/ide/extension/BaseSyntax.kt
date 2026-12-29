package com.code.ide.extension

import android.app.Activity
import android.app.AlertDialog
import com.code.ide.ui.AppUi
import com.code.ide.util.AppLog
import java.io.File
import java.io.IOException

/**
 * Informacja, że od 3.4.0 większość składni jest w rozszerzeniu Base Syntax w repozytorium (extensions/syntax/base-syntax). Raz: znacznikiem jest
 * plik w pamięci podręcznej, więc po jej wyczyszczeniu (albo po resecie danych aplikacji) okno pojawia się ponownie.
 */
object BaseSyntax {
    private const val NAME = "Base Syntax"
    private const val MARK = "base-syntax-info"
    private var checked = false

    fun notice(a: Activity) {
        if (checked || a.isFinishing) return
        checked = true
        val mark = File(a.cacheDir, MARK)
        if (mark.exists() || Extensions.store(a).find(ExtensionManifest.idOf(Extensions.AUTHOR, NAME)) != null) return
        try { mark.createNewFile() } catch (e: IOException) { AppLog.w("CodeIDE", MARK, e) }
        AppUi.show(AlertDialog.Builder(a).setTitle(AppUi.text(a, "base_syntax_title")).setMessage(AppUi.text(a, "base_syntax_message"))
            .setPositiveButton(AppUi.text(a, "base_syntax_show")) { _, _ -> ExtensionCatalogActivity.open(a, NAME) }
            .setNegativeButton(android.R.string.ok, null))
    }
}
