package com.code.ide.theme

import android.content.Context
import android.content.SharedPreferences
import com.code.ide.plugin.PluginManifest
import com.code.ide.plugin.Plugins

/**
 * Wybrany motyw jako stałe odwołanie: [APP] (motyw aplikacji), `own:<id>` (własny) albo `plugin:<id>/<nazwa>`. Do 2.x był to
 * indeks na liście („themePrefId”: 18 wbudowanych, potem własne); przenosi go [fromIndex] przy pierwszym odczycie.
 */
object ThemeRef {
    const val APP = "app"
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
        p.getString(PREF, null)?.let { return it }
        val old = p.getString(OLD_PREF, null)?.trim()?.toIntOrNull() ?: return APP
        return fromIndex(old, system(c), Theme.ownIds(c)).also { select(c, it) }
    }

    fun select(c: Context, ref: String) { prefs(c).edit().putString(PREF, ref).remove(OLD_PREF).apply() }

    /** Motywy systemowe 02–18 w kolejności z 2.x: po nazwach plików, bo kolejność kluczy JSON nie jest gwarantowana. */
    fun system(c: Context): List<String> {
        val p = Plugins.store(c).list().firstOrNull { it.manifest.integrated && it.content.themes.isNotEmpty() } ?: return emptyList()
        return system(p.manifest).map { Plugins.ref(p.id, it) }
    }

    fun system(m: PluginManifest): List<String> = m.themes.entries.sortedBy { it.value }.map { it.key }
}
