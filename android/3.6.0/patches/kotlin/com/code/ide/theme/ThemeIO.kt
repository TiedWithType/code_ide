package com.code.ide.theme

import com.code.ide.extension.Extensions
import com.code.ide.util.AppLog
import android.content.Context
import java.io.File
import java.io.IOException

/** Zapis motywów: własne w filesDir/themes/<id>.json ([ThemeJson]), zmiany w motywie rozszerzenia w stanie rozszerzenia. Po zmianie [Theme.reload]. */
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

    /** Zapis kolorów, czcionki, nazwy i autora ([Theme.canEdit]). */
    fun save(context: Context, theme: Theme, name: String?, author: String?): Boolean = store {
        val d = theme.data(clean(name), clean(author))
        val own = ThemeRef.ownId(theme.ref)
        if (own != null) Theme.write(file(context, own), d)
        else Extensions.parseRef(theme.ref)?.let { (id, key) -> Extensions.store(context).setTheme(id, key, d) }
    }

    /** Usuwa motyw własny (z jego czcionkami) albo motyw z rozszerzenia; tylko [Theme.canEdit]. */
    fun remove(context: Context, theme: Theme): Boolean {
        if (!theme.canEdit) return false
        val own = ThemeRef.ownId(theme.ref)
        return store {
            if (own != null) file(context, own).delete()
            else Extensions.parseRef(theme.ref)?.let { (id, key) -> Extensions.store(context).setTheme(id, key, null) }
        }.also { if (own != null) ThemeFonts.deleteUnused(context, theme.getFonts().mapNotNull(com.code.ide.util.GoogleFonts::parse)) }
    }

    /**
     * Motywy z rozszerzeń są od 3.6.0 tylko do kopiowania ([ThemeJson.Data.canEdit]): kolory zmienione wcześniej (albo przed aktualizacją, która
     * wyłączyła edycję) stają się motywem własnym, wybranym, gdy wybrany był tamten.
     */
    fun keepEdits(context: Context) = try { Extensions.store(context).moveEdits { id, key, d ->
        val ref = create(context, if (d.name == null) ThemeJson.Data(key, -1, d.background, d.colors, d.author, d.fonts) else d)
        if (ref != null && ThemeRef.selected(context) == Extensions.ref(id, key)) ThemeRef.select(context, ref)
        ref != null
    } } catch (e: IOException) { AppLog.e("ThemeIO", "zmienione motywy", e) }

    /** Zapis nowego motywu ([Theme.draft]) jako własnego. */
    fun create(context: Context, draft: Theme, name: String?, author: String?): String? = create(context, draft.data(name, author))

    /** Kolory nowego motywu: czarne tło, biały tekst, błędy na czerwono. */
    private fun empty() = ThemeJson.Data(null, -1, 0xFF000000.toInt(), IntArray(SLOTS) { if (it == INVALID) 0xFFFF0000.toInt() else 0xFFFFFFFF.toInt() })
    private const val INVALID = 7

    /** Nowy motyw na podstawie [from] (null = pusty); „Przywróć kolory” zostaje tylko dla motywu domyślnego (indeks 0). */
    fun draft(from: Theme?, name: String?, author: String?): Theme {
        val d = from?.data(null, null, if (from.ref == ThemeRef.APP) 0 else -1) ?: empty()
        return Theme.draft(ThemeJson.Data(name, d.base, d.background, d.colors, author, d.fonts))
    }

    /** Kolory do „Przywróć kolory”: motywu domyślnego, gdy własny z niego powstał ([Theme.base] 0), albo oryginału z rozszerzenia; null = brak. */
    fun origin(context: Context, theme: Theme): ThemeJson.Data? {
        Extensions.parseRef(theme.ref)?.let { (id, key) -> return Extensions.store(context).find(id)?.content?.themes?.get(key) }
        return if (theme.base == 0) Theme.app(context).data(null, null) else null
    }
}
