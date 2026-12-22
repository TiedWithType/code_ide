package com.code.ide.theme

import com.code.ide.plugin.Plugins
import com.code.ide.util.AppLog
import android.content.Context
import java.io.File
import java.io.IOException

/** Zapis motywów: własne w filesDir/themes/<id>.json ([ThemeJson]), zmiany w motywie pluginu w stanie pluginu. Po zmianie [Theme.reload]. */
object ThemeIO {
    const val SLOTS = ThemeJson.SLOTS

    fun tokenName(slot: Int): String = ThemeJson.tokenName(slot)

    fun hex(color: Int): String = ThemeJson.hex(color)

    fun parse(value: String?): Int? = ThemeJson.color(value)

    /** Nazwa/autor z pola edytora: przycięte, maks. 80 znaków, puste = brak. */
    fun clean(text: CharSequence?): String? = text?.toString()?.trim()?.take(80)?.ifEmpty { null }

    private fun file(context: Context, id: String) = File(Theme.customDir(context).apply { mkdirs() }, "$id.json")

    private fun store(what: () -> Unit): Boolean = try {
        what(); true
    } catch (e: IOException) {
        AppLog.e("ThemeIO", "zapis motywu", e); false
    } finally {
        Theme.reload()
    }

    /** Nowy motyw własny; zwraca odwołanie ([ThemeRef]) albo null przy błędzie zapisu. */
    private fun create(context: Context, d: ThemeJson.Data): String? {
        val id = ThemeJson.nextId(Theme.ownIds(context) + Theme.customDir(context).list()?.map { it.substringBefore('.') }.orEmpty())
        val own = ThemeJson.Data(clean(d.name), d.base, d.background, d.colors, clean(d.author), d.fonts)
        return if (store { Theme.write(file(context, id), own) }) ThemeRef.own(id) else null
    }

    /** Zapis kolorów, czcionki, nazwy i autora (motywu readonly nie da się edytować). */
    fun save(context: Context, theme: Theme, name: String?, author: String?): Boolean = store {
        val d = theme.data(clean(name), clean(author))
        val own = ThemeRef.ownId(theme.ref)
        if (own != null) Theme.write(file(context, own), d)
        else Plugins.parseRef(theme.ref)?.let { (id, key) -> Plugins.store(context).setTheme(id, key, d) }
    }

    /** Usuwa motyw własny (z jego czcionkami) albo motyw z pluginu; aplikacji i readonly nie można. */
    fun remove(context: Context, theme: Theme): Boolean {
        if (theme.readonly || theme.ref == ThemeRef.APP) return false
        val own = ThemeRef.ownId(theme.ref)
        return store {
            if (own != null) file(context, own).delete()
            else Plugins.parseRef(theme.ref)?.let { (id, key) -> Plugins.store(context).setTheme(id, key, null) }
        }.also { if (own != null) ThemeFonts.cleanup(context, own, theme.getFonts()) }   // TFONT1: czcionki z paczki i pobrane Google tego motywu
    }

    /** Zapis nowego motywu ([Theme.draft]) jako własnego. */
    fun create(context: Context, draft: Theme, name: String?, author: String?): String? = create(context, draft.data(name, author))

    /** Kolory nowego motywu: czarne tło, biały tekst, błędy na czerwono. */
    private fun empty() = ThemeJson.Data(null, -1, 0xFF000000.toInt(), IntArray(SLOTS) { if (it == INVALID) 0xFFFF0000.toInt() else 0xFFFFFFFF.toInt() })
    private const val INVALID = 7

    /** Nowy motyw na podstawie [from] (null = pusty); „Przywróć kolory” zostaje tylko dla motywu aplikacji (indeks 0). */
    fun draft(from: Theme?, name: String?, author: String?): Theme {
        val d = from?.data(null, null, if (from.ref == ThemeRef.APP) 0 else -1) ?: empty()
        return Theme.draft(ThemeJson.Data(name, d.base, d.background, d.colors, author, d.fonts))
    }

    /** Kolory do „Przywróć kolory”: motywu, z którego skopiowano własny (indeks z 2.x), albo oryginału z pluginu; null = brak. */
    fun origin(context: Context, theme: Theme): ThemeJson.Data? {
        Plugins.parseRef(theme.ref)?.let { (id, key) -> return Plugins.store(context).find(id)?.content?.themes?.get(key) }
        if (theme.base < 0) return null
        return Theme.find(context, ThemeRef.fromIndex(theme.base, ThemeRef.system(context), emptyList()))?.data(null, null)
    }
}
