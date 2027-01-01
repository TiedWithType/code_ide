package com.code.ide.extension

import android.app.Activity
import android.content.Context
import com.code.ide.fonts.CustomFonts
import com.code.ide.fonts.GoogleFonts
import com.code.ide.syntax.CustomModes
import com.code.ide.syntax.ModePack
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.SyntaxEngine
import com.code.ide.theme.ThemeFonts
import com.code.ide.theme.ThemeJson
import com.code.ide.tools.Programs
import com.code.ide.ui.Ui
import com.code.ide.ui.onDestroyed
import com.code.ide.util.Config
import java.io.File
import java.io.FileNotFoundException

/**
 * Rozszerzenia w aplikacji: jeden [ExtensionStore] na proces, rozszerzenia wbudowane z `assets/extensions.bin` i odświeżanie list po zmianie.
 * Element rozszerzenia zapisany w ustawieniach (motyw, czcionka) ma postać [ref]; brakujący element = wartość domyślna aplikacji,
 * a po powrocie rozszerzenia wybór znów działa.
 */
object ExtensionsEngine {
    /** Motyw domyślny, od 4.5 jedyny w aplikacji. */
    private const val APP_THEME = "Tokyo Night"
    private const val MANIFEST = Config.Extensions.MANIFEST
    const val PREFIX = "extension:"
    const val AUTHOR = "Code IDE"
    private val APP = ExtensionManifest.idOf(AUTHOR, "Code IDE")

    /** Czcionka z rozszerzenia do wyboru: [value] do ustawień, [label] z manifestu. */
    class Font(val value: String, val label: String)

    @Volatile private var store: ExtensionStore? = null
    private var packed: Map<String, ByteArray>? = null

    /** `extension:<id>/<klucz z manifestu>`; id nie zawiera ukośnika, klucz może. */
    fun ref(id: String, key: String) = "$PREFIX$id/$key"

    /** Odwołanie do motywu domyślnego. */
    val appTheme: String get() = ref(APP, APP_THEME)

    /** (id rozszerzenia, klucz) albo null. */
    fun parseRef(ref: String?): Pair<String, String>? {
        val s = ref?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX) ?: return null
        val i = s.indexOf('/')
        return if (i <= 0 || i == s.length - 1) null else s.substring(0, i) to s.substring(i + 1)
    }

    /** Spis rozszerzeń buildu testowego, zanim ktokolwiek go czyta. */
    fun start(c: Context) {
        try { ExtensionCatalog.useBranch(c.assets.open(Config.Assets.BRANCH).use { it.readBytes() }.decodeToString().trim()) } catch (e: FileNotFoundException) { }   // wydanie
    }

    @Synchronized
    private fun pack(c: Context): Map<String, ByteArray> = packed ?: c.assets.open(Config.Assets.EXTENSIONS).use { ModePack.readAll(it) }.also { packed = it }

    /** Rozszerzenia wbudowane z paczki: `<katalog>/manifest.json` i pliki obok; treść sprawdzają testy hosta. */
    fun integrated(files: Map<String, ByteArray>): List<IntegratedExtension> =
        files.keys.filter { it.endsWith("/$MANIFEST") }.map { path ->
            val dir = path.removeSuffix(MANIFEST)
            val m = ExtensionManifest.parse(String(files.getValue(path), Charsets.UTF_8))
            val themes = m.themes.mapValues { (_, f) ->
                ThemeJson.parse(String(files["${dir}themes/$f"] ?: throw FileNotFoundException(f), Charsets.UTF_8)) ?: throw ExtensionError("theme_bad", f)
            }
            val counts = mapOf("themes" to m.themes.size, "fonts" to m.publicFonts.size)
            IntegratedExtension(ExtensionContent(m, themes, emptyMap(), emptySet(), counts)) { p -> (files[dir + p] ?: throw FileNotFoundException(p)).inputStream() }
        }

    fun store(context: Context): ExtensionStore {
        store?.let { return it }
        val c = context.applicationContext ?: context
        return synchronized(ModeProvider.LOAD) {   // ta sama blokada co [SyntaxEngine.ready], więc katalog wczytuje jeden wątek
            store ?: run {
                if (ModeProvider.instance.names(false).isEmpty()) SyntaxEngine.loadBuiltIn(c)
                val own = integrated(pack(c))
                val env = ExtensionEnv(ModeProvider.instance.names(false), { emptyMap() },
                    own.mapTo(HashSet()) { it.content.manifest.id },
                    { CustomFonts.valid(c, it) }, { CustomModes.trial(c) })
                ExtensionStore(File(c.filesDir, Config.Storage.EXTENSIONS), own, env, ::announce).also { store = it; registerModes(c) }
            }
        }
    }

    /** Otwarte ekrany zależne od rozszerzeń → odświeżenie; tylko wątek interfejsu ([announce] tylko zleca). */
    private val views = LinkedHashMap<Activity, () -> Unit>()
    private val announced = java.util.concurrent.atomic.AtomicBoolean()

    /** Ekran [a] odświeża się przez [show] po każdej zmianie rozszerzeń (włączenie, instalacja, usunięcie, edycja), aż do jego zamknięcia. */
    fun watch(a: Activity, show: () -> Unit) { if (views.put(a, show) == null) a.onDestroyed { views.remove(a) } }

    /** Zmiana w magazynie, z dowolnego wątku; kilka naraz (zapis, potem [changed]) to jedno odświeżenie. */
    private fun announce() {
        if (announced.compareAndSet(false, true)) Ui.main.post {
            announced.set(false)
            views.entries.toList().forEach { (a, show) -> if (!a.isFinishing && !a.isDestroyed) show() }
        }
    }

    fun active(c: Context): List<Extension> = store(c).list().filter { it.active }

    /** Po każdej zmianie rozszerzeń: tryby na nowo (karty same dobierają składnię); motywy i snippety śledzą generację magazynu. */
    fun changed(c: Context) {
        store(c).invalidate()
        Programs.deleteUnused(c)
        ModeProvider.instance.names(true).forEach { ModeProvider.instance.removeMode(it) }
        registerModes(c)
        ModeProvider.instance.reload()
    }

    /** Tryby z działających rozszerzeń (po katalogu wbudowanym; nazwa wbudowana nie jest nadpisywana). */
    private fun registerModes(c: Context) {
        for (p in active(c)) for ((label, file) in p.manifest.syntax) {
            val name = CustomModes.nameFrom(file) ?: continue
            val globs = p.content.globs[name]
            CustomModes.add(CustomModes.Entry(name, label, globs?.first.orEmpty(), globs?.second.orEmpty()), File(p.dir ?: continue, "syntax/$file"))
        }
    }

    fun commit(c: Context, staged: StagedExtension, replace: Boolean, keepEdits: Boolean) {
        val before = google(staged.previous)
        store(c).installer.commit(staged, replace, keepEdits)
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

    private fun google(p: Extension?) = p?.manifest?.fonts?.values?.mapNotNull { GoogleFonts.parse(it) }.orEmpty()

    /** Czcionki Google z manifestu i z motywów rozszerzenia, każda raz. */
    fun googleFonts(content: ExtensionContent): List<GoogleFonts.Spec> =
        (content.manifest.fonts.values + content.themes.values.flatMap { it.fonts }).mapNotNull { GoogleFonts.parse(it) }.distinctBy { it.fileName }

    // --- czcionki -----------------------------------------------------------------------------------------------

    /** Czcionki do wyboru wszędzie: ze wszystkich działających rozszerzeń, bez tych, które podał tylko motyw. */
    fun fonts(c: Context): List<Font> = active(c).flatMap { p ->
        p.manifest.publicFonts.keys.map { Font(ref(p.id, it), it) }
    }

    /** Wpis `fonts` motywu z rozszerzenia: nazwa z manifestu → `google:…` albo [ref]; inne (już zamienione) bez zmian. */
    fun themeFont(p: Extension, entry: String): String {
        val source = p.manifest.fonts[entry] ?: return entry
        return if (GoogleFonts.parse(source) != null) source else ref(p.id, entry)
    }

    /** [ref] czcionki → `google:…`, plik na dysku albo null (brak rozszerzenia, wyłączone). */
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
