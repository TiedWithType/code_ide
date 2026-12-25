package com.code.ide.theme

import com.code.ide.syntax.Token
import org.json.JSONObject
import java.util.Locale

/**
 * Format pliku motywu (wbudowane: assets/extensions/themes/themes, własne: filesDir/themes/<id>.json, z rozszerzenia: folder themes):
 * {"name":…,"base":…,"background":"#RRGGBB","colors":{"NULL":…,"KEYWORD1":…},"canEdit":true,"canCopy":false}. Pola "format"/"version"
 * z 2.x są ignorowane i nie są zapisywane.
 * Bez zależności od Androida (testy hosta).
 */
object ThemeJson {
    const val SLOTS = 19 // NULL + 18 tokenów, slot == id tokenu
    const val MAX_FONTS = 8
    private const val MAX_FONT_NAME = 160   // `extension:<id>/<nazwa do 80 znaków>`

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
        /** Edycja i usuwanie; brak = tylko motyw własny. */
        val canEdit: Boolean? = null,
        /** Podstawa nowego motywu; brak = tak. */
        val canCopy: Boolean? = null,
    ) {
        /** Pierwsza czcionka z listy (zgodność: edytor motywu, eksport starszego pola). */
        val font: String? get() = fonts.firstOrNull()

        fun withFonts(fonts: List<String>) = if (fonts == this.fonts) this else Data(name, base, background, colors, author, fonts, canEdit, canCopy)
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
        d.canEdit?.let { json.put("canEdit", it) }
        d.canCopy?.let { json.put("canCopy", it) }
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
        val old = if (json.opt("readonly") == true) false else null   // do 3.5.0: ani edycji, ani kopii
        return Data(name, json.optInt("base", -1), background, colors, author, fonts(json), json.opt("canEdit") as? Boolean ?: old, json.opt("canCopy") as? Boolean ?: old)
    }

    /** Pliki motywów własnych: [themes] id → motyw, [bad] nazwa pliku → numer linii z błędem JSON (0 = nieznany albo to nie motyw). */
    class Files(val themes: Map<String, Data>, val bad: Map<String, Int>)

    private fun files(dir: java.io.File) = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }

    /** Zmienia się po każdym zapisie pliku motywu, także w edytorze tej aplikacji. */
    fun stamp(dir: java.io.File): String = files(dir).joinToString("\n") { "${it.name} ${it.length()} ${it.lastModified()}" }

    fun read(dir: java.io.File): Files {
        val themes = HashMap<String, Data>(); val bad = LinkedHashMap<String, Int>()
        for (f in files(dir)) {
            val text = try { f.readText() } catch (e: java.io.IOException) { bad[f.name] = 0; continue }
            parse(text)?.let { themes[f.name.removeSuffix(".json")] = it } ?: bad.put(f.name, errorLine(text))
        }
        return Files(themes, bad)
    }

    private val AT = Regex("line (\\d+)]|at character (\\d+) of ")   // org.json na JVM i w Androidzie

    private fun errorLine(text: String): Int {
        val m = try { JSONObject(text); null } catch (e: Exception) { AT.find(e.message.orEmpty()) } ?: return 0
        return m.groupValues[1].toIntOrNull() ?: (1 + text.take(m.groupValues[2].toInt()).count { it == '\n' })
    }

    /** Pole `fonts` (tablica nazw: wbudowana, `custom:<plik>` albo nazwa pliku z paczki), do [MAX_FONTS], bez powtórzeń. */
    fun fonts(json: JSONObject): List<String> {
        val out = LinkedHashSet<String>()
        json.optJSONArray("fonts")?.let { a -> for (i in 0 until a.length()) a.optString(i).trim().take(MAX_FONT_NAME).takeIf { it.isNotEmpty() }?.let(out::add) }
        return out.take(MAX_FONTS + 1).map { com.code.ide.util.GoogleFonts.entry(it) ?: com.code.ide.extension.Extensions.current(it) }   // + znacznik ThemeFonts.EDITOR
    }

    /** Kolejność motywów własnych: id jako tekst (jak w 2.x, gdzie wybór był indeksem na tej liście). */
    fun order(ids: Collection<String>): List<String> = ids.sorted()

    /** Najmniejsze wolne id liczbowe. */
    fun nextId(ids: Collection<String>): String {
        val used = ids.mapNotNull { it.toIntOrNull() }.toHashSet()
        var id = 0
        while (id in used) id++
        return id.toString()
    }
}
