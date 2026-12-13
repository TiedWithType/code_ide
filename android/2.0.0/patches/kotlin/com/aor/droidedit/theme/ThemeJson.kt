package com.aor.droidedit.theme

import com.code.ide.syntax.Token
import org.json.JSONObject
import java.util.Locale

/**
 * Format pliku motywu (wbudowane: assets/themes/NN.json, własne: filesDir/themes/<id>.json – zminifikowane, bez nagłówka):
 * {"name":…,"base":…,"background":"#RRGGBB","colors":{"NULL":…,"KEYWORD1":…}}. Format i wersja są wspólne dla wszystkich
 * motywów w assets/themes/config.json ([configure]); plik eksportu (do udostępnienia) ma je w sobie: {"format":…,"version":…,…}.
 * Bez zależności od Androida (testy hosta).
 */
object ThemeJson {
    const val SLOTS = 19 // NULL + 18 tokenów, slot == id tokenu
    const val FORMAT = "code-ide-theme"
    const val CONFIG = "config.json"

    /** Nagłówek wspólny dla motywów (z assets/themes/config.json); domyślnie wartości z tej wersji aplikacji. */
    var format = FORMAT; private set
    var version = 1; private set

    fun configure(text: String) {
        val json = try { JSONObject(text) } catch (e: Exception) { return }
        format = json.optString("format", format).ifBlank { format }
        version = json.optInt("version", version)
    }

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

    /** Zapis: zminifikowany bez nagłówka (pliki motywów), z nagłówkiem i wcięciami dla eksportu ([export]). */
    fun toJson(d: Data, export: Boolean = false): String {
        val colors = JSONObject()
        for (slot in 0 until SLOTS) colors.put(tokenName(slot), hex(d.colors[slot]))
        val json = JSONObject()
        if (export) json.put("format", format).put("version", version)
        d.name?.let { json.put("name", it) }
        if (d.base >= 0) json.put("base", d.base)
        json.put("background", hex(d.background)).put("colors", colors)
        return if (export) json.toString(2) else json.toString()
    }

    /**
     * Odczyt pliku motywu; brakujący kolor tokenu = kolor grupy z poprzednich wersji, potem NULL. Nagłówek opcjonalny
     * (pliki motywów go nie mają); jeśli jest, format musi się zgadzać, a wersja nie może być nowsza od obsługiwanej.
     */
    fun parse(text: String): Data? {
        val json = try { JSONObject(text) } catch (e: Exception) { return null }
        if (json.has("format") && json.optString("format") != format) return null
        if (json.optInt("version", 0) > version) return null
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
