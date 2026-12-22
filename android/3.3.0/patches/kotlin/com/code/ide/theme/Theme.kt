package com.code.ide.theme


import com.code.ide.util.AppLog
import android.content.Context
import com.code.ide.plugin.Plugins
import com.code.ide.syntax.ModeCatalogHandler
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.XMLUtilities
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Motyw edytora: motyw aplikacji, własne (filesDir/themes/<id>.json, format [ThemeJson]) i z działających pluginów. [ref] – patrz [ThemeRef].
 * [readonly] – motyw z pluginu: nie do edycji ani kopiowania; [plugin] – nazwa pluginu (null = aplikacja albo własny).
 */
class Theme private constructor(val ref: String, val name: String, val author: String?, private val source: ThemeJson.Data, val plugin: String?) {
    private var background = source.background
    private var fonts: List<String> = source.fonts
    private val styles = source.colors.mapTo(ArrayList()) { Style(it) }

    val readonly: Boolean get() = source.readonly
    /** Indeks motywu bazowego z 2.x („Przywróć kolory”) albo -1. */
    val base: Int get() = source.base
    val isOwn: Boolean get() = ThemeRef.ownId(ref) != null

    fun getBackground(): Int = background
    fun setBackground(color: Int) { background = color }
    fun getColor(slot: Int): Int = styles[slot].getForeground()
    fun setColor(slot: Int, color: Int) { styles[slot] = Style(color) }
    fun getDefaultStyle(): Style = styles[0]
    fun getFonts(): List<String> = fonts
    /** TFONT1: wybór w edytorze motywu – [ThemeFonts.choose]. */
    fun setFonts(value: List<String>) { fonts = value }
    fun getStyles(): ArrayList<Style> = styles
    fun getStyleForToken(type: Int): Style? = if (type <= 0 || type >= styles.size) null else styles[type]

    internal fun data(name: String?, author: String?, base: Int = this.base) =
        ThemeJson.Data(name, base, background, IntArray(ThemeJson.SLOTS) { getColor(it) }, author, fonts, readonly)

    companion object {
        private const val DIR = "themes"
        /** Autor motywu aplikacji. */
        const val APP_AUTHOR = "Code IDE"
        private var app: Theme? = null
        private var plugins: List<Theme> = emptyList()
        private var pluginsAt = -1
        private var own: List<Theme>? = null

        @JvmStatic
        fun customDir(context: Context): File = File(context.applicationContext.filesDir, DIR)

        private fun loadOwn(context: Context): List<Theme> {
            val byId = HashMap<String, ThemeJson.Data>()
            customDir(context).listFiles { f -> f.name.endsWith(".json") }?.forEach { f ->
                try { ThemeJson.parse(f.readText())?.let { byId[f.name.removeSuffix(".json")] = it } }
                catch (e: IOException) { AppLog.w("Theme", "pominięty motyw użytkownika", e) }
            }
            return ThemeJson.order(byId.keys).map { id -> byId.getValue(id).let { Theme(ThemeRef.own(id), it.name ?: id, it.author, it, null) } }
        }

        internal fun write(f: File, d: ThemeJson.Data) {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(ThemeJson.toJson(d))
            if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw IOException("rename ${f.name}") }
        }

        /** Motyw jeszcze niezapisany (okno „Stwórz motyw”): bez odwołania, więc nie ma go na żadnej liście. */
        internal fun draft(d: ThemeJson.Data): Theme = Theme("", d.name.orEmpty(), d.author, d, null)

        // --- API ------------------------------------------------------------------------

        @JvmStatic
        @Synchronized
        fun app(context: Context): Theme = app ?: Plugins.appTheme(context).let { Theme(ThemeRef.APP, it.name ?: "", APP_AUTHOR, it, null) }.also { app = it }

        @JvmStatic
        @Synchronized
        fun own(context: Context): List<Theme> = own ?: loadOwn(context).also { own = it }

        /** Motywy działających pluginów, w kolejności pluginów i ich manifestów. */
        @JvmStatic
        @Synchronized
        fun plugins(context: Context): List<Theme> {
            val store = Plugins.store(context)
            val generation = store.generation
            if (pluginsAt != generation) {
                plugins = store.list().filter { it.active }.flatMap { p ->
                    p.themes().map { (key, d) ->
                        val fonts = d.fonts.map { Plugins.themeFont(p, it) }
                        val name = if (!d.readonly && p.state.themes[key] != null) d.name ?: key else key   // nazwa zmieniona w edytorze motywu
                        Theme(Plugins.ref(p.id, key), name, d.author ?: p.manifest.author,
                            ThemeJson.Data(d.name, -1, d.background, d.colors, d.author, fonts, d.readonly), p.manifest.name)
                    }
                }
                pluginsAt = generation
            }
            return plugins
        }

        /** Wszystkie do wyboru: aplikacji, z pluginów, własne. */
        @JvmStatic
        fun all(context: Context): List<Theme> = listOf(app(context)) + plugins(context) + own(context)

        @JvmStatic
        fun find(context: Context, ref: String): Theme? = when {
            ref == ThemeRef.APP -> app(context)
            ThemeRef.ownId(ref) != null -> own(context).firstOrNull { it.ref == ref }
            else -> plugins(context).firstOrNull { it.ref == ref }
        }

        /** Wybrany motyw edytora; gdy go nie ma (usunięty, wyłączony plugin) – motyw aplikacji. */
        @JvmStatic
        fun current(context: Context): Theme = find(context, ThemeRef.selected(context)) ?: app(context)

        @JvmStatic
        fun ownIds(context: Context): List<String> = own(context).mapNotNull { ThemeRef.ownId(it.ref) }

        /** Porzuca zmiany w obiektach motywów i czyta je od nowa. */
        @JvmStatic
        @Synchronized
        fun reload() { app = null; own = null; pluginsAt = -1 }

        @JvmStatic
        fun tokenKey(token: Int): String = ThemeJson.tokenName(token).lowercase(Locale.ROOT)

        // --- katalog trybów składni ------------------------------------------------------------------------

        /** Katalog wbudowany i tryby z pluginów. */
        @JvmStatic
        fun loadModeCatalog(context: Context) {
            loadCatalog(context)
            try { com.code.ide.syntax.CustomModes.register(context) } catch (e: Exception) { AppLog.e("CodeIDE", "custom modes", e) }
        }

        internal fun loadCatalog(context: Context) {
            try {
                com.code.ide.syntax.ModePack.open(context.assets, "modes/catalog").use { XMLUtilities.parseXML(it, ModeCatalogHandler("modes")) }
            } catch (e: IOException) {
                AppLog.e("CodeIDE", "", e)
            }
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
