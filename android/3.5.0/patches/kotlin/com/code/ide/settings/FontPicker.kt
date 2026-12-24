package com.code.ide.settings

import android.app.Activity
import com.code.ide.plugin.Plugins
import com.code.ide.ui.AppUi
import com.code.ide.util.CustomFonts
import com.code.ide.util.FontUtils
import com.code.ide.util.GoogleFonts
import java.text.Collator

/**
 * FONT-PICK: jedno okno wyboru czcionki dla edytora ([Preferences]) i motywu ([ThemePreferences]): domyślna na górze, reszta alfabetycznie,
 * każda nazwa swoim krojem. Ekrany różnią się tylko pozycją domyślną i czcionkami własnymi motywu (dopisek [Item.note]).
 */
internal class FontPicker(private val a: Activity, private val title: String, private val default: Item, fonts: List<Item>) {
    /** [value] – ustawienie albo wpis motywu (null – czcionka edytora); [note] – dopisek na liście. */
    class Item(val value: String?, val label: String, val note: String = "")

    val items = listOf(default) + sorted(fonts)

    private fun named(i: Item): CharSequence = (i.label + i.note).let { s -> i.value?.let { AppUi.inFace(s, FontUtils.themeTypeface(a, listOf(it))) } ?: s }

    /** Tekst pola dla wartości [value]; nieznana = domyślna. */
    fun shown(value: String?): CharSequence = named(items.firstOrNull { it.value == value } ?: default)

    /** Okno z zaznaczoną [current]. Czcionka do pobrania trafia do [done] dopiero po pobraniu, o ile nie wybrano w tym czasie innej. */
    fun show(current: String?, done: (String?) -> Unit) = AppUi.pick(a, title, items.map(::named), items.indexOfFirst { it.value == current }) { i ->
        val value = items[i].value
        val choice = Any()
        last = choice
        if (value == null || !GoogleFonts.gate(a, value) { ok -> if (ok && last === choice) done(value) }) done(value)
    }

    companion object {
        /** Ostatni wybór; pobranie wcześniejszego już go nie zmieni. */
        private var last: Any? = null

        fun sorted(fonts: List<Item>): List<Item> = Collator.getInstance().let { c -> fonts.sortedWith { x, y -> c.compare(x.label, y.label) } }

        /** Czcionki do wyboru wszędzie: z aplikacji, z rozszerzeń i dodane w 2.x (bez [except]). */
        fun shared(a: Activity, except: Set<String> = emptySet()): List<Item> = FontUtils.builtinNames(a).map { Item(it, it) } +
            Plugins.fonts(a).map { Item(it.value, it.label) } + CustomFonts.list(a).filter { it !in except }.map { Item(CustomFonts.PREFIX + it, CustomFonts.label(it)) }
    }
}
