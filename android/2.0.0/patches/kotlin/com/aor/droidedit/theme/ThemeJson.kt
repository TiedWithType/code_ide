package com.aor.droidedit.theme

import com.code.ide.syntax.Token
import org.json.JSONObject
import java.util.Locale

/**
 * Format pliku motywu (wbudowane: assets/themes/NN.json, własne: filesDir/themes/<id>.json, eksport/import ten sam):
 * {"format":"code-ide-theme","version":1,"name":…,"base":…,"background":"#RRGGBB","colors":{"NULL":…,"KEYWORD1":…}}.
 * Bez zależności od Androida (testy hosta).
 */
object ThemeJson {
    const val SLOTS = 19 // NULL + 18 tokenów, slot == id tokenu
    const val FORMAT = "code-ide-theme"

    /** Klucz grupy z poprzednich wersji dla tokenu (motywy w ustawieniach i themes.properties). */
    val LEGACY = arrayOf(
        "normal", "comment", "comment", "comment", "comment", "type", "function", "error",
        "reserved", "reserved", "reserved", "reserved", "identifier",
        "literal", "literal", "literal", "literal", "preprocessor", "operator",
    )

    class Data(val name: String?, val base: Int, val background: Int, val colors: IntArray)

    fun tokenName(slot: Int): String = Token.TOKEN_TYPES[slot]

    fun hex(color: Int): String = String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF)

    /** #RRGGBB albo #AARRGGBB (z # lub bez); null, gdy niepoprawny. */
    fun color(value: String?): Int? {
        val v = value?.trim()?.removePrefix("#") ?: return null
        if (!Regex("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?").matches(v)) return null
        val n = v.toLong(16)
        return if (v.length == 6) (n or 0xFF000000).toInt() else n.toInt()
    }

    fun toJson(d: Data): String {
        val colors = JSONObject()
        for (slot in 0 until SLOTS) colors.put(tokenName(slot), hex(d.colors[slot]))
        val json = JSONObject().put("format", FORMAT).put("version", 1)
        d.name?.let { json.put("name", it) }
        if (d.base >= 0) json.put("base", d.base)
        return json.put("background", hex(d.background)).put("colors", colors).toString(2)
    }

    /** Odczyt pliku motywu; brakujący kolor tokenu = kolor grupy z poprzednich wersji, potem NULL. */
    fun parse(text: String): Data? {
        val json = try { JSONObject(text) } catch (e: Exception) { return null }
        if (json.optString("format") != FORMAT) return null
        val c = json.optJSONObject("colors") ?: return null
        val background = color(json.optString("background")) ?: return null
        val normal = color(c.optString("NULL")) ?: return null
        val colors = IntArray(SLOTS) { slot ->
            if (slot == 0) normal else color(c.optString(tokenName(slot))) ?: color(c.optString(LEGACY[slot])) ?: normal
        }
        val name = json.optString("name").takeIf { it.isNotBlank() }?.take(80)
        return Data(name, json.optInt("base", -1), background, colors)
    }

    /**
     * Motyw z kluczy w stylu poprzednich wersji (get("background"), get("normal"), get("keyword1") albo grupa
     * get("reserved")…) – migracja motywów własnych z ustawień. Kolor tokenu: klucz tokenu, potem grupy, potem biały.
     */
    fun fromLegacy(get: (String) -> String?): Data? {
        val background = color(get("background")) ?: return null
        val colors = IntArray(SLOTS)
        colors[0] = color(get("normal")) ?: 0xFFFFFFFF.toInt()
        for (slot in 1 until SLOTS) {
            colors[slot] = color(get(tokenName(slot).lowercase(Locale.ROOT))) ?: color(get(LEGACY[slot])) ?: 0xFFFFFFFF.toInt()
        }
        return Data(get("name")?.takeIf { it.isNotBlank() }, get("base")?.trim()?.toIntOrNull() ?: -1, background, colors)
    }

    /** Id motywów własnych z kluczy ustawień "theme.<id>.background", w kolejności z poprzednich wersji (sortowanie kluczy). */
    fun legacyIds(keys: Collection<String>): List<String> =
        keys.filter { it.startsWith("theme.") && it.endsWith(".background") }.sorted()
            .map { it.substring(6, it.length - 11) }.filter { it.isNotEmpty() && !it.contains('.') }

    /** Kolejność motywów własnych: jak w poprzednich wersjach (id jako tekst), żeby zapisany indeks motywu nie przeskoczył. */
    fun order(ids: Collection<String>): List<String> = ids.sorted()

    /** Najmniejsze wolne id liczbowe. */
    fun nextId(ids: Collection<String>): String {
        val used = ids.mapNotNull { it.toIntOrNull() }.toHashSet()
        var id = 0
        while (id in used) id++
        return id.toString()
    }
}
