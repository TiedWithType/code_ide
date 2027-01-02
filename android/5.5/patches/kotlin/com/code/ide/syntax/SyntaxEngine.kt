package com.code.ide.syntax

import android.content.Context
import com.code.ide.util.AppLog
import java.io.IOException

/** Składnia: katalog trybów wbudowanych i dodanych przez rozszerzenia, wybór trybu do listy. */
object SyntaxEngine {
    /** Dodaje tryby spoza APK po wczytaniu katalogu; ustawia start procesu (CodeProvider). */
    @Volatile var added: (Context) -> Unit = {}

    /** Cały katalog, także z [added]. */
    @Volatile private var loaded = false

    /** Katalog trybów wczytany (pierwsze użycie w procesie). */
    fun ready(context: Context): ModeProvider {
        if (!loaded) synchronized(ModeProvider.LOAD) {
            if (loaded) return@synchronized
            if (ModeProvider.instance.getModes().isEmpty()) loadBuiltIn(context)   // mógł go już wczytać magazyn rozszerzeń
            try { added(context) } catch (e: Exception) { AppLog.e("CodeIDE", "custom modes", e) }
            loaded = ModeProvider.instance.getModes().isNotEmpty()
        }
        return ModeProvider.instance
    }

    internal fun loadBuiltIn(context: Context) {
        try {
            ModePack.open(context.assets, "modes/catalog").use { XMLUtilities.parseXML(it, ModeCatalogHandler("modes")) }
        } catch (e: IOException) {
            AppLog.e("CodeIDE", "", e)
        }
    }

    /** Tryby do wyboru (nazwa trybu, etykieta z katalogu), posortowane wg etykiety; bez trybów pomocniczych. */
    fun choices(context: Context): List<Pair<String, String>> =
        ready(context).getModes().mapNotNull { m -> (m.getProperty("label") as? String)?.let { m.getName() to it } }.sortedWith(BY_LABEL)

    /** Kolejność list języków: wg etykiety, bez wielkości liter i wiodącej kropki. */
    val BY_LABEL: Comparator<Pair<String, String>> = compareBy(String.CASE_INSENSITIVE_ORDER) { it.second.trimStart('.') }
}
