package com.code.ide.theme

import com.code.ide.CodeActivity

import android.content.Context
import android.preference.PreferenceManager
import android.util.Log
import com.code.ide.R
import com.code.ide.syntax.ModeCatalogHandler
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.XMLUtilities
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Motyw edytora (dawniej smali, themes.properties i klucze theme.<id>.* w ustawieniach). Od 2.0.0:
 * wbudowane – assets/themes/NN.json, własne – filesDir/themes/<id>.json (format [ThemeJson]); przy pierwszym
 * odczycie motywy własne z ustawień przenoszone do plików (klucze usuwane). Indeks motywu (ustawienie "theme"):
 * najpierw wbudowane, potem własne w kolejności id – jak w poprzednich wersjach.
 */
class Theme(private val id: String, private val builtin: Boolean) {
    private var background = 0
    private val styles = ArrayList<Style>()

    fun getId(): String = id
    fun isBuiltin(): Boolean = builtin
    fun getBackground(): Int = background
    fun setBackground(color: Int) { background = color }
    fun getBackgroundHex(): String = "#FF" + ThemeJson.hex(background).substring(1)
    fun getColor(slot: Int): Int = styles[slot].getForeground()
    fun getColorHex(slot: Int): String = "#FF" + ThemeJson.hex(getColor(slot)).substring(1)
    fun setColor(slot: Int, color: Int) { styles[slot] = Style(color) }
    fun getDefaultStyle(): Style = styles[0]
    fun getStyles(): ArrayList<Style> = styles
    fun getStyleForToken(type: Int): Style? = if (type <= 0 || type >= styles.size) null else styles[type]

    internal fun data(name: String?, base: Int) =
        ThemeJson.Data(name, base, background, IntArray(ThemeJson.SLOTS) { getColor(it) })

    companion object {
        private const val TAG = "Theme"
        private const val DIR = "themes"
        private var themes: ArrayList<Theme>? = null
        private var customThemes: ArrayList<Theme>? = null
        private var builtinNames: List<String> = emptyList()
        private val customData = HashMap<String, ThemeJson.Data>()

        private fun of(id: String, builtin: Boolean, d: ThemeJson.Data) = Theme(id, builtin).apply {
            background = d.background
            for (c in d.colors) styles.add(Style(c))
        }

        @JvmStatic
        fun customDir(context: Context): File = File(context.applicationContext.filesDir, DIR)

        @Synchronized
        private fun ensure(context: Context) {
            if (themes == null) loadBuiltin(context)
            if (customThemes == null) loadCustom(context)
        }

        private fun loadBuiltin(context: Context) {
            val list = ArrayList<Theme>(); val names = ArrayList<String>()
            try { context.assets.open("$DIR/${ThemeJson.CONFIG}").bufferedReader().use { ThemeJson.configure(it.readText()) } }
            catch (e: IOException) { Log.w(TAG, "brak ${ThemeJson.CONFIG}") }
            val files = context.assets.list(DIR)?.filter { it.endsWith(".json") && it != ThemeJson.CONFIG }?.sorted() ?: emptyList()
            for (f in files) {
                val d = try { context.assets.open("$DIR/$f").bufferedReader().use { ThemeJson.parse(it.readText()) } }
                        catch (e: IOException) { null } ?: continue
                list.add(of((list.size + 1).toString(), true, d)); names.add(d.name ?: "Theme ${list.size}")
            }
            themes = list; builtinNames = names
        }

        private fun loadCustom(context: Context) {
            migrate(context)
            val dir = customDir(context)
            val byId = HashMap<String, ThemeJson.Data>()
            dir.listFiles { f -> f.name.endsWith(".json") }?.forEach { f ->
                val d = try { ThemeJson.parse(f.readText()) } catch (e: IOException) { null }
                if (d != null) byId[f.name.removeSuffix(".json")] = d else Log.w(TAG, "pominięty motyw ${f.name}")
            }
            customData.clear(); customData.putAll(byId)
            customThemes = ThemeJson.order(byId.keys).mapTo(ArrayList()) { of(it, false, byId.getValue(it)) }
        }

        /** Jednorazowo: motywy własne z ustawień (theme.<id>.*) → pliki JSON; klucze usuwane po zapisie. */
        private fun migrate(context: Context) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val all = prefs.all
            val ids = ThemeJson.legacyIds(all.keys)
            if (ids.isEmpty()) return
            val dir = customDir(context).apply { mkdirs() }
            val e = prefs.edit()
            for (id in ids) {
                val d = ThemeJson.fromLegacy { k -> all["theme.$id.$k"] as? String }
                val f = File(dir, "$id.json")
                if (d != null && !f.exists()) {
                    try { write(f, d) } catch (x: IOException) { Log.e(TAG, "migracja motywu $id", x); continue }
                }
                for (k in all.keys) if (k.startsWith("theme.$id.")) e.remove(k)
            }
            e.apply()
        }

        internal fun write(f: File, d: ThemeJson.Data) {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(ThemeJson.toJson(d))
            if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw IOException("rename ${f.name}") }
        }

        // --- API dla smali (CodeActivity) i Kotlina ------------------------------------

        @JvmStatic
        fun getTheme(index: Int, context: Context): Theme {
            ensure(context)
            val b = themes!!; val c = customThemes!!
            return when {
                index in b.indices -> b[index]
                index - b.size in c.indices -> c[index - b.size]
                else -> b[0]
            }
        }

        @JvmStatic
        fun getCustomTheme(index: Int, context: Context): Theme { ensure(context); return customThemes!![index] }

        /** Nazwy w kolejności indeksów [getThemes]: wbudowane, potem własne (nazwa z pliku albo id). */
        @JvmStatic
        fun getThemeNames(context: Context): List<String> {
            ensure(context)
            return builtinNames + customThemes!!.map { customData[it.id]?.name ?: it.id }
        }

        @JvmStatic
        fun getThemes(context: Context): Array<CharSequence> {
            ensure(context)
            return Array(themes!!.size + customThemes!!.size) { it.toString() }
        }

        @JvmStatic
        fun getCustomThemes(context: Context): Array<CharSequence> {
            ensure(context)
            val n = themes!!.size
            return Array(customThemes!!.size) { (n + it).toString() }
        }

        @JvmStatic
        fun builtinNames(context: Context): List<String> { ensure(context); return builtinNames }

        /** Dane motywu własnego (nazwa, motyw bazowy) albo null. */
        @JvmStatic
        fun custom(context: Context, id: String): ThemeJson.Data? { ensure(context); return customData[id] }

        @JvmStatic
        fun customIds(context: Context): List<String> { ensure(context); return customThemes!!.map { it.id } }

        @JvmStatic
        fun reloadCustomThemes() { customThemes = null }

        @JvmStatic
        fun tokenKey(token: Int): String = ThemeJson.tokenName(token).lowercase(Locale.ROOT)

        // --- katalog trybów składni (dawniej też tutaj; wołane ze smali i Document) ---------------------------

        @JvmStatic
        fun loadModeCatalog(context: Context) {
            try {
                context.assets.open("syntax/modes/catalog").use { XMLUtilities.parseXML(it, ModeCatalogHandler("modes")) }
            } catch (e: IOException) {
                Log.e("CodeIDE", "", e)
            }
        }

        @JvmStatic
        fun getSyntaxTypes(context: Context): Array<String?> {
            if (ModeProvider.instance.getModes().isEmpty()) loadModeCatalog(context)
            val modes = ModeProvider.instance.getModes()
            return arrayOf<String?>(null) + modes.map { it.getName() }
        }

        @JvmStatic
        fun getSyntaxNames(context: Context): Array<String?> {
            if (ModeProvider.instance.getModes().isEmpty()) loadModeCatalog(context)
            val modes = ModeProvider.instance.getModes()
            return arrayOf<String?>(context.getString(R.string.syntax_default)) +
                modes.map { (it.getProperty("displayName") ?: it.getName()) as String }
        }
    }
}
