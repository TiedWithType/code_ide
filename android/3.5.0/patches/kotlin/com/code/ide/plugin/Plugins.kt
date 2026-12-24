package com.code.ide.plugin

import android.app.Activity
import android.content.Context
import com.code.ide.syntax.CustomModes
import com.code.ide.syntax.ModePack
import com.code.ide.syntax.ModeProvider
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeFonts
import com.code.ide.theme.ThemeJson
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import com.code.ide.util.CustomFonts
import com.code.ide.util.FontUtils
import com.code.ide.util.GoogleFonts
import java.io.File
import java.io.FileNotFoundException

/**
 * Pluginy w aplikacji: jeden [PluginStore] na proces, pluginy wbudowane z `assets/plugins.bin` i odświeżanie list po zmianie.
 * Element pluginu zapisany w ustawieniach (motyw, czcionka) ma postać [ref]; brakujący element = wartość domyślna aplikacji,
 * a po powrocie pluginu wybór znów działa.
 */
object Plugins {
    private const val PACK = "plugins.bin"
    /** Motyw domyślny; do 3.3.0 osobny plik z odwołaniem [OLD_APP], od 3.4.0 jeden z wbudowanych. */
    private const val APP_THEME = "Tokyo Night"
    private const val OLD_APP = "app"
    private const val MANIFEST = "manifest.json"
    const val PREFIX = "plugin:"
    const val AUTHOR = "Code IDE"
    private fun id(name: String) = PluginManifest.idOf(AUTHOR, name)
    private val THEMES = id("Embedded Themes")
    private val COLLECTION = id("Theme Collection")
    /** Do 3.3.0: „Code IDE Themes” i „Code IDE Fonts”; id to skrót nazwy, więc zapisane odwołania trzeba przenieść. */
    private val RENAMED = mapOf(id("Code IDE Themes") to THEMES, id("Code IDE Fonts") to id("Embedded Fonts"))
    /** Motywy, które w 3.4.0 przeszły z wbudowanych do Theme Collection (podobne do pozostałych). */
    private val MOVED = setOf("Material Deep Purple", "Blueberry Milk", "Cotton Candy", "Aurora Bloom")

    /** Czcionka z pluginu do wyboru: [value] do ustawień, [label] z manifestu, [plugin] – nazwa pluginu. */
    class Font(val value: String, val label: String, val plugin: String)

    private var store: PluginStore? = null
    private var packed: Map<String, ByteArray>? = null

    /** `plugin:<id>/<klucz z manifestu>`; id nie zawiera ukośnika, klucz może. */
    fun ref(id: String, key: String) = "$PREFIX$id/$key"

    /** Odwołanie do motywu wbudowanego do 3.3.0, także przeniesionego do Theme Collection. */
    fun systemTheme(name: String) = ref(if (name in MOVED) COLLECTION else THEMES, name)

    /** Odwołanie do motywu domyślnego. */
    val appTheme: String get() = ref(THEMES, APP_THEME)

    /** Odwołanie zapisane przed 3.4.0 → obecne; inne wartości bez zmian. */
    fun renamed(ref: String): String {
        if (ref == OLD_APP) return appTheme
        val id = RENAMED[ref.substringBefore('/').removePrefix(PREFIX)] ?: return ref
        val key = ref.substringAfter('/')
        return if (id == THEMES) systemTheme(key) else ref(id, key)
    }

    /** (id pluginu, klucz) albo null. */
    fun parseRef(ref: String?): Pair<String, String>? {
        val s = ref?.takeIf { it.startsWith(PREFIX) }?.let(::renamed)?.removePrefix(PREFIX) ?: return null
        val i = s.indexOf('/')
        return if (i <= 0 || i == s.length - 1) null else s.substring(0, i) to s.substring(i + 1)
    }

    @Synchronized
    private fun pack(c: Context): Map<String, ByteArray> = packed ?: c.assets.open(PACK).use { ModePack.readAll(it) }.also { packed = it }

    /** Pluginy wbudowane z paczki: `<katalog>/manifest.json` i pliki obok; treść sprawdzają testy hosta. */
    fun integrated(files: Map<String, ByteArray>): List<PluginStore.Integrated> =
        files.keys.filter { it.endsWith("/$MANIFEST") }.map { path ->
            val dir = path.removeSuffix(MANIFEST)
            val m = PluginManifest.parse(String(files.getValue(path), Charsets.UTF_8), trusted = true)
            val themes = m.themes.mapValues { (_, f) ->
                ThemeJson.parse(String(files["${dir}themes/$f"] ?: throw FileNotFoundException(f), Charsets.UTF_8)) ?: throw PluginError("theme_bad", f)
            }
            val counts = mapOf("themes" to m.themes.size, "fonts" to m.publicFonts.size)
            PluginStore.Integrated(PluginContent(m, themes, emptyMap(), emptySet(), counts)) { p -> (files[dir + p] ?: throw FileNotFoundException(p)).inputStream() }
        }

    fun store(context: Context): PluginStore {
        val c = context.applicationContext ?: context
        return synchronized(this) {
            store ?: run {
                if (ModeProvider.instance.names(false).isEmpty()) Theme.loadCatalog(c)
                val own = integrated(pack(c))
                val env = PluginEnv(ModeProvider.instance.names(false), { emptyMap() },
                    FontUtils.builtinNames(c).toSet() + own.flatMap { it.content.manifest.publicFonts.keys }, own.mapTo(HashSet()) { it.content.manifest.id },
                    { CustomFonts.valid(c, it) }, { CustomModes.trial(c) },
                    { val owner = AppUi.text(c, "plugin_legacy"); CustomModes.list(c).associate { it.name to owner } })
                PluginStore(File(c.filesDir, "plugins"), own, env, ::announce).also { store = it; CustomModes.register(c) }
            }
        }
    }

    /** Otwarte ekrany zależne od rozszerzeń → odświeżenie; tylko wątek interfejsu ([announce] tylko zleca). */
    private val views = LinkedHashMap<Activity, () -> Unit>()
    private val announced = java.util.concurrent.atomic.AtomicBoolean()

    /** Ekran [a] odświeża się przez [show] po każdej zmianie rozszerzeń (włączenie, instalacja, usunięcie, edycja), aż do [unwatch]. */
    fun watch(a: Activity, show: () -> Unit) { views[a] = show }

    fun unwatch(a: Activity) { views.remove(a) }

    /** Zmiana w magazynie, z dowolnego wątku; kilka naraz (zapis, potem [changed]) to jedno odświeżenie. */
    private fun announce() {
        if (announced.compareAndSet(false, true)) Ui.main.post {
            announced.set(false)
            views.entries.toList().forEach { (a, show) -> if (!a.isFinishing && !a.isDestroyed) show() }
        }
    }

    fun active(c: Context): List<PluginStore.Plugin> = store(c).list().filter { it.active }

    /** Po każdej zmianie pluginów albo trybów z 2.x: tryby na nowo (karty same dobierają składnię); motywy i snippety śledzą generację magazynu. */
    fun changed(c: Context) {
        store(c).invalidate()
        ModeProvider.instance.names(true).forEach { ModeProvider.instance.removeMode(it) }
        CustomModes.register(c)
    }

    fun commit(c: Context, staged: PluginStore.Staged, replace: Boolean, keepEdits: Boolean) {
        val before = google(staged.previous)
        store(c).commit(staged, replace, keepEdits)
        changed(c)
        ThemeFonts.deleteUnused(c, before)
    }

    fun setEnabled(c: Context, id: String, on: Boolean) { store(c).setEnabled(id, on); changed(c) }

    fun remove(c: Context, id: String): Boolean {
        val before = google(store(c).find(id))
        if (!store(c).remove(id)) return false
        changed(c)
        ThemeFonts.deleteUnused(c, before)
        return true
    }

    private fun google(p: PluginStore.Plugin?) = p?.manifest?.fonts?.values?.mapNotNull { GoogleFonts.parse(it) }.orEmpty()

    /** Czcionki Google z manifestu i z motywów pluginu, każda raz. */
    fun googleFonts(content: PluginContent): List<GoogleFonts.Spec> =
        (content.manifest.fonts.values + content.themes.values.flatMap { it.fonts }).mapNotNull { GoogleFonts.parse(it) }.distinctBy { it.fileName }

    // --- czcionki -----------------------------------------------------------------------------------------------

    /** Czcionki do wyboru wszędzie: ze wszystkich działających rozszerzeń, bez tych, które podał tylko motyw. */
    fun fonts(c: Context): List<Font> = active(c).flatMap { p ->
        p.manifest.publicFonts.keys.map { Font(ref(p.id, it), it, p.manifest.name) }
    }

    /** Wpis `fonts` motywu z pluginu: nazwa z manifestu → `google:…` albo [ref]; inne (wbudowane, już zamienione) bez zmian. */
    fun themeFont(p: PluginStore.Plugin, entry: String): String {
        val source = p.manifest.fonts[entry] ?: return entry
        return if (GoogleFonts.parse(source) != null) source else ref(p.id, entry)
    }

    /** [ref] czcionki → `google:…`, plik na dysku albo null (brak pluginu, wyłączony). */
    fun fontSource(c: Context, ref: String): Any? {
        val (id, key) = parseRef(ref) ?: return null
        val p = store(c).find(id)?.takeIf { it.active } ?: return null
        val source = p.manifest.fonts[key] ?: return null
        return if (GoogleFonts.parse(source) != null) source else p.dir?.let { File(it, "fonts/$source") }
    }

    /** Czcionka po samej nazwie („DM Mono” z ustawień 2.x i z pola `fonts` własnych motywów) albo wpisie do pobrania (`google:…`) → [ref]. */
    fun fontNamed(c: Context, name: String): String? = active(c).firstNotNullOfOrNull { p ->
        fontKey(p.manifest.publicFonts, name)?.let { ref(p.id, it) }
    }

    internal fun fontKey(fonts: Map<String, String>, name: String): String? =
        if (GoogleFonts.remote(name)) fonts.entries.firstOrNull { it.value == name }?.key else fonts.keys.firstOrNull { it.equals(name, ignoreCase = true) }
}
