package com.code.ide.extension

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.code.ide.document.Document
import com.code.ide.syntax.Mode
import com.code.ide.syntax.ModeProvider
import com.code.ide.theme.Theme
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice
import com.code.ide.util.AppLog
import com.code.ide.util.Config
import com.code.ide.util.Prefs
import java.io.IOException

/**
 * SYNTAX-HINT: plik, którego język jest w rozszerzeniu Code IDE (np. `.py` w Base Syntax), a rozszerzenia nie ma, jest wyłączone albo starsze:
 * powiadomienie z przyciskiem, raz na rozszerzenie w jednym uruchomieniu aplikacji. Spis nazw plików (assets/syntax/offers) tworzy apply.py.
 */
object SyntaxOffer {
    /** [version] – wydana razem z aplikacją; starsza zainstalowana mogła jeszcze nie mieć tego języka. */
    class Offer(val name: String, val version: String, private val globs: List<String>) {
        val id: String get() = ExtensionManifest.idOf(ExtensionsEngine.AUTHOR, name)
        fun fits(file: String): Boolean = globs.any { g -> Mode(name).run { setProperty("filenameGlob", g); init(); acceptFile(null, file) || acceptIdentical(null, file) } }
    }

    private val shown = HashSet<String>()

    /** Wiersz na rozszerzenie: nazwa, wersja i wzorce nazw plików, rozdzielone tabulatorem. */
    internal fun parse(text: String): List<Offer> = text.lines().filter { it.isNotEmpty() }.map { l -> l.split('\t').let { Offer(it[0], it[1], it.drop(2)) } }

    /** Napis przycisku dla rozszerzenia w tym stanie; null = język nie jest w nim, choć działa i jest aktualne (usunięty błędny tryb). */
    internal fun action(offer: Offer, installed: String?, active: Boolean): String? = when {
        installed == null -> "part_get"
        !active -> "extensions_title"
        ExtensionManifest.compareVersions(installed, offer.version) < 0 -> "extensions_update"
        else -> null
    }

    private fun read(c: Context) = try { parse(c.assets.open(Config.Assets.OFFERS).use { it.readBytes() }.decodeToString()) }
        catch (e: IOException) { AppLog.e("CodeIDE", "syntax offers", e); emptyList() }

    /** Po otwarciu pliku; wybrana wcześniej składnia dla tego rozszerzenia nazwy zostaje bez pytania. */
    fun check(a: Activity, d: Document) {
        if (d.getFile() == null) return
        if (ModeProvider.instance.getModes().isEmpty()) Theme.loadModeCatalog(a)
        val name = d.getName().removeSuffix(".gz"); val modes = ModeProvider.instance
        if (modes.getModeForFile(name, null) != null || modes.getMode(Prefs.of(a).getString("syntax.${d.getExtension()}", null)) != null) return
        val offer = read(a).firstOrNull { it.fits(name) } ?: return
        val have = ExtensionsEngine.store(a).find(offer.id)
        val action = action(offer, have?.manifest?.version, have?.active == true) ?: return
        if (!shown.add(offer.id)) return
        Notice.show(a, AppUi.text(a, "syntax_offer", offer.name), action = AppUi.text(a, action)) {
            if (action == "extensions_title") a.startActivity(Intent(a, ExtensionsActivity::class.java)) else ExtensionCatalogActivity.open(a, offer.name, offer.id)
        }
    }
}
