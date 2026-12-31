package com.code.ide.theme

import android.content.Context
import com.code.ide.extension.ExtensionsEngine
import java.io.File

/** Silnik motywów: lista (rozszerzenia i własne), wybrany motyw i odświeżanie po zmianie; zapis – [ThemeIO]. */
object ThemeEngine {
    private const val DIR = "themes"
    private var extensions: List<Theme> = emptyList()
    private var extensionsAt = -1
    private var own: List<Theme>? = null
    private var ownAt = ""
    private var bad: Map<String, Int> = emptyMap()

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

    /** Motyw jeszcze niezapisany (okno „Stwórz motyw”): bez odwołania, więc nie ma go na żadnej liście. */
    internal fun draft(d: ThemeJson.Data): Theme = Theme("", d.name.orEmpty(), d.author, d, null)

    /** Motyw domyślny: jeden z wbudowanych, więc nie da się go wyłączyć ani usunąć. */
    fun app(context: Context): Theme = extensions(context).first { it.ref == ThemeRef.APP }

    @Synchronized
    fun own(context: Context): List<Theme> { load(context); return own.orEmpty() }

    /** Pliki motywów z błędem ([ThemeJson.Files.bad]). */
    @Synchronized
    fun bad(context: Context): Map<String, Int> { load(context); return bad }

    /** Motywy działających rozszerzeń, w kolejności rozszerzeń i ich manifestów. */
    @Synchronized
    fun extensions(context: Context): List<Theme> {
        val store = ExtensionsEngine.store(context)
        val generation = store.generation
        if (extensionsAt != generation) {
            extensions = store.list().filter { it.active }.flatMap { p ->
                p.themes().map { (key, d) ->
                    val fonts = d.fonts.map { ExtensionsEngine.themeFont(p, it) }
                    val name = if (d.allowEdit == true && p.state.themes[key] != null) d.name ?: key else key   // nazwa zmieniona w edytorze motywu
                    Theme(ExtensionsEngine.ref(p.id, key), name, d.author ?: p.manifest.author,
                        ThemeJson.Data(d.name, -1, d.background, d.colors, d.author, fonts, d.allowEdit), p.manifest.name)
                }
            }
            extensionsAt = generation
        }
        return extensions
    }

    /** Wszystkie do wyboru: z rozszerzeń i własne. */
    fun all(context: Context): List<Theme> = extensions(context) + own(context)

    fun find(context: Context, ref: String): Theme? = when {
        ThemeRef.ownId(ref) != null -> own(context).firstOrNull { it.ref == ref }
        else -> extensions(context).firstOrNull { it.ref == ref }
    }

    /** Wybrany motyw edytora; gdy go nie ma (usunięte, wyłączone rozszerzenie) – domyślny. */
    fun current(context: Context): Theme = find(context, ThemeRef.selected(context)) ?: app(context)

    fun ownIds(context: Context): List<String> = own(context).mapNotNull { ThemeRef.ownId(it.ref) }

    /** Porzuca zmiany w obiektach motywów i czyta je od nowa. */
    @Synchronized
    fun reload() { own = null; extensionsAt = -1 }
}
