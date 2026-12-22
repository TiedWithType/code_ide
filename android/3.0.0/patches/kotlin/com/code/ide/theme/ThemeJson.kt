package com.code.ide.theme

import com.code.ide.syntax.Token
import org.json.JSONObject
import java.util.Locale

/**
 * Format pliku motywu (wbudowane: assets/themes/NN.json, własne: filesDir/themes/<id>.json – zminifikowane, bez nagłówka):
 * {"name":…,"base":…,"background":"#RRGGBB","colors":{"NULL":…,"KEYWORD1":…},"readonly":true}. Pola "format"/"version"
 * z 2.x są ignorowane i nie są zapisywane.
 * Bez zależności od Androida (testy hosta).
 */
object ThemeJson {
    const val SLOTS = 19 // NULL + 18 tokenów, slot == id tokenu
    const val CONFIG = "config.json"
    const val MAX_FONTS = 8

    /** Nic nie robi: nagłówka z config.json już nie ma, zostaje dla wywołania w Theme. */
    fun configure(@Suppress("UNUSED_PARAMETER") text: String) {}

    /** Klucz grupy tokenu: kolor zapasowy, gdy plik motywu nie podaje koloru samego tokenu. */
    val GROUP = arrayOf(
        "normal", "comment", "comment", "comment", "comment", "type", "function", "error",
        "reserved", "reserved", "reserved", "reserved", "identifier",
        "literal", "literal", "literal", "literal", "preprocessor", "operator",
    )

    class Data(
        val name: String?,
        val base: Int,
        val background: Int,
        val colors: IntArray,
        val author: String? = null,
        /** Czcionki motywu w kolejności preferencji (pole `fonts`; dawne `font` = lista jednoelementowa). */
        val fonts: List<String> = emptyList(),
        /** Motyw z pluginu: bez kopiowania, edycji, eksportu i usuwania. */
        val readonly: Boolean = false,
    ) {
        /** Pierwsza czcionka z listy (zgodność: edytor motywu, eksport starszego pola). */
        val font: String? get() = fonts.firstOrNull()
    }

    fun tokenName(slot: Int): String = Token.TOKEN_TYPES[slot]

    fun hex(color: Int): String = String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF)

    /** #RRGGBB albo #AARRGGBB (z # lub bez); null, gdy niepoprawny. */
    fun color(value: String?): Int? {
        val v = value?.trim()?.removePrefix("#") ?: return null
        if (!Regex("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?").matches(v)) return null
        val n = v.toLong(16)
        return if (v.length == 6) (n or 0xFF000000).toInt() else n.toInt()
    }

    /** Zapis: zminifikowany (pliki motywów), z wcięciami dla eksportu ([export]). */
    fun toJson(d: Data, export: Boolean = false): String {
        val colors = JSONObject()
        for (slot in 0 until SLOTS) colors.put(tokenName(slot), hex(d.colors[slot]))
        val json = JSONObject()
        d.name?.let { json.put("name", it) }
        d.author?.let { json.put("author", it) }
        if (d.fonts.isNotEmpty()) json.put("fonts", org.json.JSONArray(d.fonts))
        if (d.base >= 0) json.put("base", d.base)
        json.put("background", hex(d.background)).put("colors", colors)
        if (d.readonly) json.put("readonly", true)
        return if (export) json.toString(2) else json.toString()
    }

    /** Odczyt pliku motywu; brakujący kolor tokenu = kolor grupy ([GROUP]), potem NULL. */
    fun parse(text: String): Data? {
        val json = try { JSONObject(text) } catch (e: Exception) { return null }
        val c = json.optJSONObject("colors") ?: return null
        val background = color(json.optString("background")) ?: return null
        val normal = color(c.optString("NULL")) ?: return null
        val colors = IntArray(SLOTS) { slot ->
            if (slot == 0) normal else color(c.optString(tokenName(slot))) ?: color(c.optString(GROUP[slot])) ?: normal
        }
        val name = json.optString("name").takeIf { it.isNotBlank() }?.trim()?.take(80)
        val author = json.optString("author").takeIf { it.isNotBlank() }?.trim()?.take(80)
        return Data(name, json.optInt("base", -1), background, colors, author, fonts(json), json.opt("readonly") == true)
    }

    /** Pole `fonts` (tablica nazw: wbudowana, `custom:<plik>` albo nazwa pliku z paczki) albo dawne `font`; do [MAX_FONTS], bez powtórzeń. */
    fun fonts(json: JSONObject): List<String> {
        val out = LinkedHashSet<String>()
        json.optJSONArray("fonts")?.let { a -> for (i in 0 until a.length()) a.optString(i).trim().take(80).takeIf { it.isNotEmpty() }?.let(out::add) }
        if (out.isEmpty()) json.optString("font").trim().take(80).takeIf { it.isNotEmpty() }?.let(out::add)
        return out.take(MAX_FONTS + 1)   // + znacznik ThemeFonts.EDITOR
    }

    /** Kolejność motywów własnych: id jako tekst (stała, więc zapisany indeks motywu nie przeskakuje). */
    fun order(ids: Collection<String>): List<String> = ids.sorted()

    /**
     * Wybrany motyw (indeks: wbudowane, potem własne w kolejności [order]) po zmianie listy motywów własnych:
     * ten sam motyw własny pod nowym indeksem; usunięty → 0 (pierwszy wbudowany); wbudowany bez zmian.
     */
    fun remap(index: Int, builtinCount: Int, before: List<String>, after: List<String>): Int {
        if (index < builtinCount) return index
        val id = before.getOrNull(index - builtinCount) ?: return 0
        val pos = after.indexOf(id)
        return if (pos >= 0) builtinCount + pos else 0
    }

    /** Najmniejsze wolne id liczbowe. */
    fun nextId(ids: Collection<String>): String {
        val used = ids.mapNotNull { it.toIntOrNull() }.toHashSet()
        var id = 0
        while (id in used) id++
        return id.toString()
    }
}
