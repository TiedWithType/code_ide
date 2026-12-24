package com.code.ide.theme


import com.code.ide.util.AppLog
import android.content.Context
import com.code.ide.extension.Extensions
import com.code.ide.syntax.ModeCatalogHandler
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.XMLUtilities
import java.io.File
import java.io.IOException

/**
 * Motyw edytora: własne (filesDir/themes/<id>.json, format [ThemeJson]) i z działających rozszerzeń. [ref] – patrz [ThemeRef].
 * [canEdit] – motyw z rozszerzenia tylko z `"canEdit": true`, własny zawsze poza `false`; [canCopy] – może być podstawą nowego; [extension] – nazwa rozszerzenia (null = własny).
 */
class Theme private constructor(val ref: String, val name: String, val author: String?, private val source: ThemeJson.Data, val extension: String?) {
    private var background = source.background
    private var fonts: List<String> = source.fonts
    private val styles = source.colors.mapTo(ArrayList()) { Style(it) }

    val canEdit: Boolean get() = source.canEdit ?: isOwn
    val canCopy: Boolean get() = source.canCopy ?: true
    /** 0 = powstał z motywu domyślnego („Przywróć kolory”), inaczej -1. */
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
    fun getStyleForToken(type: Int): Style? = if (type <= 0 || type >= styles.size) null else styles[type]

    internal fun data(name: String?, author: String?, base: Int = this.base) =
        ThemeJson.Data(name, base, background, IntArray(ThemeJson.SLOTS) { getColor(it) }, author, fonts, source.canEdit, source.canCopy)

    companion object {
        private const val DIR = "themes"
        private var extensions: List<Theme> = emptyList()
        private var extensionsAt = -1
        private var own: List<Theme>? = null
        private var ownAt = ""
        private var bad: Map<String, Int> = emptyMap()

        @JvmStatic
        fun customDir(context: Context): File = File(context.applicationContext.filesDir, DIR)

        /** Pliki motywów zmienione poza ekranem motywów (np. w edytorze) czytane są od nowa. */
        private fun load(context: Context) {
            val stamp = ThemeJson.stamp(customDir(context))
            if (own != null && stamp == ownAt) return
            val files = ThemeJson.read(customDir(context))
            own = ThemeJson.order(files.themes.keys).map { id -> files.themes.getValue(id).let { Theme(ThemeRef.own(id), it.name ?: id, it.author, it, null) } }
            bad = files.bad
            ownAt = stamp
        }

        internal fun write(f: File, d: ThemeJson.Data) {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(ThemeJson.toJson(d))
            if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw IOException("rename ${f.name}") }
        }

        /** Motyw jeszcze niezapisany (okno „Stwórz motyw”): bez odwołania, więc nie ma go na żadnej liście. */
        internal fun draft(d: ThemeJson.Data): Theme = Theme("", d.name.orEmpty(), d.author, d, null)

        // --- API ------------------------------------------------------------------------

        /** Motyw domyślny: jeden z wbudowanych, więc nie da się go wyłączyć ani usunąć. */
        @JvmStatic
        fun app(context: Context): Theme = extensions(context).first { it.ref == ThemeRef.APP }

        @JvmStatic
        @Synchronized
        fun own(context: Context): List<Theme> { load(context); return own.orEmpty() }

        /** Pliki motywów z błędem ([ThemeJson.Files.bad]). */
        @Synchronized
        fun bad(context: Context): Map<String, Int> { load(context); return bad }

        /** Motywy działających rozszerzeń, w kolejności rozszerzeń i ich manifestów. */
        @JvmStatic
        @Synchronized
        fun extensions(context: Context): List<Theme> {
            val store = Extensions.store(context)
            val generation = store.generation
            if (extensionsAt != generation) {
                extensions = store.list().filter { it.active }.flatMap { p ->
                    p.themes().map { (key, d) ->
                        val fonts = d.fonts.map { Extensions.themeFont(p, it) }
                        val name = if (d.canEdit == true && p.state.themes[key] != null) d.name ?: key else key   // nazwa zmieniona w edytorze motywu
                        Theme(Extensions.ref(p.id, key), name, d.author ?: p.manifest.author,
                            ThemeJson.Data(d.name, -1, d.background, d.colors, d.author, fonts, d.canEdit, d.canCopy), p.manifest.name)
                    }
                }
                extensionsAt = generation
            }
            return extensions
        }

        /** Wszystkie do wyboru: z rozszerzeń i własne. */
        @JvmStatic
        fun all(context: Context): List<Theme> = extensions(context) + own(context)

        @JvmStatic
        fun find(context: Context, ref: String): Theme? = when {
            ThemeRef.ownId(ref) != null -> own(context).firstOrNull { it.ref == ref }
            else -> extensions(context).firstOrNull { it.ref == ref }
        }

        /** Wybrany motyw edytora; gdy go nie ma (usunięte, wyłączone rozszerzenie) – domyślny. */
        @JvmStatic
        fun current(context: Context): Theme = ThemeRef.selected(context).let { find(context, it) ?: Extensions.movedTheme(it)?.let { ref -> find(context, ref) } } ?: app(context)

        @JvmStatic
        fun ownIds(context: Context): List<String> = own(context).mapNotNull { ThemeRef.ownId(it.ref) }

        /** Porzuca zmiany w obiektach motywów i czyta je od nowa. */
        @JvmStatic
        @Synchronized
        fun reload() { own = null; extensionsAt = -1 }

        // --- katalog trybów składni ------------------------------------------------------------------------

        /** Katalog wbudowany i tryby z rozszerzeń. */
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
            return ModeProvider.instance.getModes().mapNotNull { m -> (m.getProperty("label") as? String)?.let { m.getName() to it } }.sortedWith(BY_LABEL)
        }

        /** Kolejność list języków: wg etykiety, bez wielkości liter i wiodącej kropki. */
        @JvmField val BY_LABEL: Comparator<Pair<String, String>> = compareBy(String.CASE_INSENSITIVE_ORDER) { it.second.trimStart('.') }
    }
}
