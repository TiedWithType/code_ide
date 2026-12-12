package com.aor.droidedit.theme

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager
import com.aor.droidedit.highlighting.syntax.Token
import org.json.JSONObject
import java.util.Locale
import java.util.Properties

/**
 * Zapis, kopiowanie, eksport i import motywów własnych.
 * Klucze w SharedPreferences: theme.<id>.background, .normal, .<token> (małe litery) oraz klucze
 * grup z poprzednich wersji (reserved, literal, comment, type, identifier, preprocessor, error,
 * function, operator). Dodatkowo .name i .base (indeks motywu wbudowanego, z którego powstał).
 */
object ThemeIO {
    const val SLOTS = 19 // NULL + 18 tokenów, slot == id tokenu
    private const val FORMAT = "code-ide-theme"

    /** Klucz grupy dla tokenu (pierwszy token grupy ustala kolor grupy). */
    private val LEGACY = arrayOf(
        "normal", "comment", "comment", "comment", "comment", "type", "function", "error",
        "reserved", "reserved", "reserved", "reserved", "identifier",
        "literal", "literal", "literal", "literal", "preprocessor", "operator",
    )

    fun prefs(context: Context): SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)

    fun tokenName(slot: Int): String = Token.TOKEN_TYPES[slot]

    fun hex(color: Int): String = String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF)

    /** Nazwy motywów wbudowanych w kolejności indeksów (theme.1 = indeks 0). */
    fun builtinNames(context: Context): List<String> {
        val p = Properties()
        context.assets.open("themes/themes.properties").use { p.load(it) }
        val names = ArrayList<String>()
        var n = 1
        while (p.getProperty("theme.$n.background") != null) {
            names.add(p.getProperty("theme.$n.name")?.trim() ?: "Theme $n")
            n++
        }
        return names
    }

    fun nextId(context: Context): String {
        val used = HashSet<Int>()
        for (key in prefs(context).all.keys) {
            if (key.startsWith("theme.") && key.endsWith(".background")) {
                key.substring(6, key.length - 11).toIntOrNull()?.let { used.add(it) }
            }
        }
        var id = 0
        while (id in used) id++
        return id.toString()
    }

    /** Zapisuje kolory pod danym id (tło + 19 slotów). */
    fun write(editor: SharedPreferences.Editor, id: String, background: Int, colors: IntArray) {
        editor.putString("theme.$id.background", argb(background))
        editor.putString("theme.$id.normal", argb(colors[0]))
        for (slot in SLOTS - 1 downTo 1) {
            val c = argb(colors[slot])
            editor.putString("theme.$id." + tokenName(slot).lowercase(Locale.ROOT), c)
            editor.putString("theme.$id." + LEGACY[slot], c) // ostatni zapis = pierwszy token grupy
        }
    }

    private fun argb(color: Int) = "#" + String.format(Locale.ROOT, "%08X", color or (0xFF shl 24))

    fun colorsOf(theme: Theme): IntArray = IntArray(SLOTS) { theme.getColor(it) }

    fun remove(context: Context, id: String) {
        val e = prefs(context).edit()
        val prefix = "theme.$id."
        for (key in prefs(context).all.keys) if (key.startsWith(prefix)) e.remove(key)
        e.commit()
    }

    fun name(context: Context, id: String): String? = prefs(context).getString("theme.$id.name", null)

    fun base(context: Context, id: String): Int = prefs(context).getString("theme.$id.base", null)?.toIntOrNull() ?: -1

    /** Nowy motyw własny jako kopia wbudowanego; zwraca id. */
    fun copyBuiltin(context: Context, index: Int, suffix: String): String {
        val source = Theme.getTheme(index, context)
        val id = nextId(context)
        val e = prefs(context).edit()
        write(e, id, source.getBackground(), colorsOf(source))
        builtinNames(context).getOrNull(index)?.let { e.putString("theme.$id.name", it + suffix) }
        e.putString("theme.$id.base", index.toString())
        e.commit()
        Theme.reloadCustomThemes()
        return id
    }

    fun toJson(context: Context, theme: Theme, id: String?): String {
        val colors = JSONObject()
        for (slot in 0 until SLOTS) colors.put(tokenName(slot), hex(theme.getColor(slot)))
        val json = JSONObject()
            .put("format", FORMAT)
            .put("version", 1)
            .put("background", hex(theme.getBackground()))
            .put("colors", colors)
        id?.let { name(context, it) }?.let { json.put("name", it) }
        return json.toString(2)
    }

    /** Import z JSON; zwraca id nowego motywu albo null, gdy plik nie jest motywem. */
    fun importJson(context: Context, text: String): String? {
        val json = try { JSONObject(text) } catch (e: Exception) { return null }
        if (json.optString("format") != FORMAT) return null
        val colorsJson = json.optJSONObject("colors") ?: return null
        val background = parse(json.optString("background")) ?: return null
        val normal = parse(colorsJson.optString("NULL")) ?: return null
        val colors = IntArray(SLOTS)
        colors[0] = normal
        for (slot in 1 until SLOTS) {
            colors[slot] = parse(colorsJson.optString(tokenName(slot)))
                ?: parse(colorsJson.optString(LEGACY[slot])) ?: normal
        }
        val id = nextId(context)
        val e = prefs(context).edit()
        write(e, id, background, colors)
        json.optString("name").takeIf { it.isNotBlank() }?.let { e.putString("theme.$id.name", it.take(80)) }
        e.commit()
        Theme.reloadCustomThemes()
        return id
    }

    fun parse(value: String?): Int? {
        val v = value?.trim()?.removePrefix("#") ?: return null
        if (!Regex("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?").matches(v)) return null
        val n = v.toLong(16)
        return if (v.length == 6) (n or 0xFF000000).toInt() else n.toInt() // #RRGGBB albo #AARRGGBB
    }
}
