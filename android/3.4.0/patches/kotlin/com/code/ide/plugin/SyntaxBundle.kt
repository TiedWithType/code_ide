package com.code.ide.plugin

import android.app.Activity
import com.code.ide.document.Document
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.globToRE
import com.code.ide.ui.AppUi
import com.code.ide.util.AppLog
import java.io.IOException
import java.util.regex.Pattern

/**
 * Składnie wyjęte z aplikacji w 3.4.0 są w rozszerzeniu Syntax Bundle w repozytorium (plugins/syntax/syntax-bundle). Przy otwarciu pliku,
 * który by pokolorowało, aplikacja proponuje instalację; „Nie, dziękuję” – już nigdy.
 */
object SyntaxBundle {
    const val NAME = "Syntax Bundle"
    private const val DECLINED = "syntax_bundle_declined"
    private val id = PluginManifest.idOf("Code IDE", NAME)
    private var asked = false
    private var glob: Pattern? = null

    /** [globs] – nazwy plików ze wszystkich trybów rozszerzenia, po jednym globie w linii (apply.py, bundle_globs). */
    internal fun pattern(globs: String): Pattern =
        Pattern.compile(globToRE(globs.trim().lines().joinToString(",", "{", "}")), Pattern.CASE_INSENSITIVE)

    /** Raz na uruchomienie aplikacji, dopóki rozszerzenia nie ma. */
    fun offer(a: Activity, d: Document) {
        if (asked || a.isFinishing) return
        val name = d.getName()
        val prefs = @Suppress("DEPRECATION") android.preference.PreferenceManager.getDefaultSharedPreferences(a)
        if (prefs.getBoolean(DECLINED, false) || ModeProvider.instance.getModeForFile(name, null).let { it != null && it.getName() != "text" }) return
        val p = glob ?: try { pattern(a.assets.open("syntax/bundle.txt").use { it.reader().readText() }) } catch (e: IOException) {
            AppLog.w("CodeIDE", "syntax/bundle.txt", e); asked = true; return
        }.also { glob = it }
        if (!p.matcher(name).matches() || Plugins.store(a).list().any { it.id == id }) return
        asked = true
        AppUi.show(android.app.AlertDialog.Builder(a).setTitle(AppUi.text(a, "syntax_bundle_title")).setMessage(AppUi.text(a, "syntax_bundle_message", name))
            .setPositiveButton(AppUi.text(a, "syntax_bundle_show")) { _, _ -> PluginCatalogActivity.open(a, NAME) }
            .setNegativeButton(AppUi.text(a, "syntax_bundle_never")) { _, _ -> prefs.edit().putBoolean(DECLINED, true).apply() })
    }
}
