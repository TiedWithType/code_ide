package com.aor.droidedit.theme

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * Motywy własne: tworzenie, zapis, kopiowanie, usuwanie, eksport i import. Pliki filesDir/themes/<id>.json
 * w formacie [ThemeJson] (ten sam co eksport); po każdej zmianie [Theme.reloadCustomThemes].
 */
object ThemeIO {
    const val SLOTS = ThemeJson.SLOTS

    fun tokenName(slot: Int): String = ThemeJson.tokenName(slot)

    fun hex(color: Int): String = ThemeJson.hex(color)

    fun parse(value: String?): Int? = ThemeJson.color(value)

    /** Nazwy motywów wbudowanych w kolejności indeksów. */
    fun builtinNames(context: Context): List<String> = Theme.builtinNames(context)

    fun name(context: Context, id: String): String? = Theme.custom(context, id)?.name

    fun base(context: Context, id: String): Int = Theme.custom(context, id)?.base ?: -1

    private fun file(context: Context, id: String) = File(Theme.customDir(context).apply { mkdirs() }, "$id.json")

    private fun store(context: Context, id: String, d: ThemeJson.Data): Boolean = try {
        Theme.write(file(context, id), d); true
    } catch (e: IOException) {
        Log.e("ThemeIO", "zapis motywu $id", e); false
    } finally {
        Theme.reloadCustomThemes()
    }

    private fun newId(context: Context): String = ThemeJson.nextId(
        Theme.customIds(context) + (Theme.customDir(context).list()?.map { it.substringBefore('.') } ?: emptyList()))

    /** Nowy motyw własny; zwraca id albo null przy błędzie zapisu. */
    fun create(context: Context, name: String?, base: Int, background: Int, colors: IntArray): String? {
        val id = newId(context)
        return if (store(context, id, ThemeJson.Data(name?.take(80), base, background, colors))) id else null
    }

    /** Zapis kolorów motywu własnego (nazwa i motyw bazowy bez zmian). */
    fun save(context: Context, id: String, theme: Theme): Boolean {
        val old = Theme.custom(context, id)
        return store(context, id, theme.data(old?.name, old?.base ?: -1))
    }

    fun remove(context: Context, id: String) {
        file(context, id).delete()
        Theme.reloadCustomThemes()
    }

    /** Nowy motyw własny jako kopia wbudowanego; zwraca id. */
    fun copyBuiltin(context: Context, index: Int, suffix: String): String? {
        val source = Theme.getTheme(index, context)
        val name = builtinNames(context).getOrNull(index)?.let { it + suffix }
        return create(context, name, index, source.getBackground(), IntArray(SLOTS) { source.getColor(it) })
    }

    fun toJson(context: Context, theme: Theme, id: String?): String =
        ThemeJson.toJson(theme.data(id?.let { name(context, it) }, -1), export = true)

    /** Import z JSON; zwraca id nowego motywu albo null, gdy plik nie jest motywem. */
    fun importJson(context: Context, text: String): String? {
        val d = ThemeJson.parse(text) ?: return null
        return create(context, d.name, -1, d.background, d.colors)
    }
}
