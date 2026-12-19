package com.code.ide.theme


import com.code.ide.util.AppLog
import android.content.Context
import android.util.Log
import com.code.ide.syntax.ModeCatalogHandler
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.XMLUtilities
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Motyw edytora: wbudowane – assets/themes/NN.json, własne – filesDir/themes/<id>.json (format [ThemeJson]).
 * Indeks motywu (ustawienie "theme"): najpierw wbudowane, potem własne w kolejności id.
 */
class Theme(private val id: String, private val builtin: Boolean) {
    private var background = 0
    private var fonts: List<String> = emptyList()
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
    fun getFont(): String? = fonts.firstOrNull()
    fun getFonts(): List<String> = fonts
    /** Edytor motywu: jedna wybrana czcionka (null = czcionka edytora). */
    fun setFont(value: String?) { fonts = value?.takeIf { it.isNotBlank() }?.let { listOf(it) } ?: emptyList() }
    fun getStyles(): ArrayList<Style> = styles
    fun getStyleForToken(type: Int): Style? = if (type <= 0 || type >= styles.size) null else styles[type]

    internal fun data(name: String?, base: Int, author: String? = null) =
        ThemeJson.Data(name, base, background, IntArray(ThemeJson.SLOTS) { getColor(it) }, author, fonts)

    companion object {
        private const val TAG = "Theme"
        private const val DIR = "themes"
        private const val PACK = "themes.bin"
        private var themes: ArrayList<Theme>? = null
        private var customThemes: ArrayList<Theme>? = null
        private var builtinNames: List<String> = emptyList()
        private val customData = HashMap<String, ThemeJson.Data>()

        private fun of(id: String, builtin: Boolean, d: ThemeJson.Data) = Theme(id, builtin).apply {
            background = d.background
            fonts = d.fonts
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
            val files = builtinFiles(context)
            files[ThemeJson.CONFIG]?.let { ThemeJson.configure(String(it, Charsets.UTF_8)) } ?: Log.w(TAG, "brak ${ThemeJson.CONFIG}")
            for (f in files.keys.filter { it.endsWith(".json") && it != ThemeJson.CONFIG }.sorted()) {
                val d = try { ThemeJson.parse(String(files.getValue(f), Charsets.UTF_8)) } catch (e: Exception) { null } ?: continue
                list.add(of((list.size + 1).toString(), true, d)); names.add(d.name ?: "Theme ${list.size}")
            }
            themes = list; builtinNames = names
        }

        /** AUD2-9: wbudowane motywy z assets/themes/themes.bin (format ModePack); bez paczki – osobne pliki. */
        private fun builtinFiles(context: Context): Map<String, ByteArray> {
            try { return context.assets.open("$DIR/$PACK").use { com.code.ide.syntax.ModePack.readAll(it) } }
            catch (e: IOException) { /* brak paczki */ }
            val out = LinkedHashMap<String, ByteArray>()
            context.assets.list(DIR)?.filter { it.endsWith(".json") }?.forEach { f ->
                try { out[f] = context.assets.open("$DIR/$f").use { it.readBytes() } } catch (e: IOException) {}
            }
            return out
        }

        private fun loadCustom(context: Context) {
            val dir = customDir(context)
            val byId = HashMap<String, ThemeJson.Data>()
            dir.listFiles { f -> f.name.endsWith(".json") }?.forEach { f ->
                val d = try { ThemeJson.parse(f.readText()) } catch (e: IOException) { null }
                if (d != null) byId[f.name.removeSuffix(".json")] = d else Log.w(TAG, "pominięty motyw użytkownika")
            }
            customData.clear(); customData.putAll(byId)
            customThemes = ThemeJson.order(byId.keys).mapTo(ArrayList()) { of(it, false, byId.getValue(it)) }
        }

        internal fun write(f: File, d: ThemeJson.Data) {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(ThemeJson.toJson(d))
            if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw IOException("rename ${f.name}") }
        }

        // --- API ------------------------------------------------------------------------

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

        /** Autor motywów wbudowanych. */
        const val BUILTIN_AUTHOR = "Code IDE"

        /** Autorzy w kolejności indeksów (wbudowane: [BUILTIN_AUTHOR]). */
        @JvmStatic
        fun getThemeAuthors(context: Context): List<String?> {
            ensure(context)
            return builtinNames.map { BUILTIN_AUTHOR } + customThemes!!.map { customData[it.id]?.author }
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

        // --- katalog trybów składni ------------------------------------------------------------------------

        @JvmStatic
        fun loadModeCatalog(context: Context) {
            try {
                com.code.ide.syntax.ModePack.open(context.assets, "modes/catalog").use { XMLUtilities.parseXML(it, ModeCatalogHandler("modes")) }
            } catch (e: IOException) {
                AppLog.e("CodeIDE", "", e)
            }
            try { com.code.ide.syntax.CustomModes.register(context) } catch (e: Exception) { AppLog.e("CodeIDE", "custom modes", e) }   // SYN2
        }

        /** Tryby do wyboru (nazwa trybu, etykieta z katalogu), posortowane wg etykiety; bez trybów pomocniczych. */
        @JvmStatic
        fun syntaxChoices(context: Context): List<Pair<String, String>> {
            if (ModeProvider.instance.getModes().isEmpty()) loadModeCatalog(context)
            return ModeProvider.instance.getModes().mapNotNull { m -> (m.getProperty("label") as? String)?.let { m.getName() to it } }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second.trimStart('.') })
        }
    }
}
