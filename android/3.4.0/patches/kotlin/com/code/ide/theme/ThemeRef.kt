package com.code.ide.theme

import android.content.Context
import android.content.SharedPreferences
import com.code.ide.plugin.Plugins

/**
 * Wybrany motyw jako stałe odwołanie: `own:<id>` (własny) albo `plugin:<id>/<nazwa>`; [APP] = domyślny. Do 2.x był to
 * indeks na liście („themePrefId”: 18 wbudowanych, potem własne); przenosi go [fromIndex] przy pierwszym odczycie.
 */
object ThemeRef {
    val APP: String = Plugins.appTheme
    private const val OWN = "own:"
    private const val PREF = "themeRef"
    private const val OLD_PREF = "themePrefId"

    fun own(id: String) = OWN + id

    /** id motywu własnego albo null. */
    fun ownId(ref: String): String? = if (ref.startsWith(OWN)) ref.removePrefix(OWN) else null

    /** [system] – odwołania do motywów wbudowanych 02–18 w kolejności z 2.x; [own] – id motywów własnych. */
    fun fromIndex(index: Int, system: List<String>, own: Collection<String>): String = when {
        index <= 0 -> APP
        index <= system.size -> system[index - 1]
        else -> ThemeJson.order(own).getOrNull(index - system.size - 1)?.let(::own) ?: APP
    }

    private fun prefs(c: Context): SharedPreferences = @Suppress("DEPRECATION") android.preference.PreferenceManager.getDefaultSharedPreferences(c)

    fun selected(c: Context): String {
        val p = prefs(c)
        p.getString(PREF, null)?.let { return Plugins.renamed(it) }
        val old = p.getString(OLD_PREF, null)?.trim()?.toIntOrNull() ?: return APP
        return fromIndex(old, system, Theme.ownIds(c)).also { select(c, it) }
    }

    fun select(c: Context, ref: String) { prefs(c).edit().putString(PREF, ref).remove(OLD_PREF).apply() }

    /** Motywy wbudowane w 2.x (02–18) w tamtej kolejności: po niej przenosi się wybór zapisany jako indeks. */
    val system: List<String> by lazy {
        listOf("Material You", "Monokai Dark", "Candy One", "Material Deep Purple", "Material Design", "Catppuccin Mocha", "One Dark", "Nord", "Gruvbox Dark",
            "Synthwave 84", "Everforest Dark", "Pastel Dream", "Sakura Night", "Blueberry Milk", "Matcha Latte", "Cotton Candy", "Aurora Bloom").map(Plugins::systemTheme)
    }
}
