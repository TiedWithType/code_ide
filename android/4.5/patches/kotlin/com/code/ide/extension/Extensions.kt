package com.code.ide.extension

import android.app.Activity
import android.content.Context
import com.code.ide.syntax.CustomModes
import com.code.ide.syntax.ModePack
import com.code.ide.syntax.ModeProvider
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeFonts
import com.code.ide.theme.ThemeIO
import com.code.ide.theme.ThemeJson
import com.code.ide.tools.Programs
import com.code.ide.ui.Ui
import com.code.ide.util.Config
import com.code.ide.util.CustomFonts
import com.code.ide.util.GoogleFonts
import com.code.ide.util.Prefs
import java.io.File
import java.io.FileNotFoundException

/**
 * Rozszerzenia w aplikacji: jeden [ExtensionStore] na proces, rozszerzenia wbudowane z `assets/extensions.bin` i odświeżanie list po zmianie.
 * Element rozszerzenia zapisany w ustawieniach (motyw, czcionka) ma postać [ref]; brakujący element = wartość domyślna aplikacji,
 * a po powrocie rozszerzenia wybór znów działa.
 */
object Extensions {
    /** Motyw domyślny, od 4.5 jedyny w aplikacji. */
    private const val APP_THEME = "Tokyo Night"
    private const val MANIFEST = Config.Extensions.MANIFEST
    const val PREFIX = "extension:"
    /** Do 3.5.0: [PREFIX], początek kluczy w ustawieniach i folder w `files`. */
    private const val OLD = "plugin"
    private const val MOVED = "extensionsMoved"
    private const val SPLIT = "embeddedMoved"
    const val AUTHOR = "Code IDE"
    private fun id(name: String) = ExtensionManifest.idOf(AUTHOR, name)
    private val APP = id("Code IDE")
    /** Rozszerzenia wbudowane do 4.4 i te, które mają teraz ich motywy i czcionki. */
    private val THEMES = id("Embedded Themes")
    private val FONTS = "$PREFIX${id("Embedded Fonts")}/"
    private val GOOGLE_FONTS = "$PREFIX${id("Google Fonts Pack")}/"
    /** Czcionka z APK do 4.4, zapisana samą nazwą. */
    private const val FANTASQUE = "Fantasque Sans Mono"

    /** Czcionka z rozszerzenia do wyboru: [value] do ustawień, [label] z manifestu, [extension] – nazwa rozszerzenia. */
    class Font(val value: String, val label: String, val extension: String)

    private var store: ExtensionStore? = null
    private var packed: Map<String, ByteArray>? = null

    /** `extension:<id>/<klucz z manifestu>`; id nie zawiera ukośnika, klucz może. */
    fun ref(id: String, key: String) = "$PREFIX$id/$key"

    /** Odwołanie do motywu domyślnego. */
    val appTheme: String get() = ref(APP, APP_THEME)

    /** Motyw wbudowany do 4.4 → domyślny albo ten sam w rozszerzeniu Theme Collection: wybór działa znów po jego instalacji. */
    fun movedTheme(ref: String): String? = parseRef(ref)?.takeIf { it.first == THEMES }?.let { if (it.second == APP_THEME) appTheme else ref(id("Theme Collection"), it.second) }

    /** (id rozszerzenia, klucz) albo null. */
    fun parseRef(ref: String?): Pair<String, String>? {
        val s = ref?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX) ?: return null
        val i = s.indexOf('/')
        return if (i <= 0 || i == s.length - 1) null else s.substring(0, i) to s.substring(i + 1)
    }

    /** Odwołanie zapisane do 3.5.0 (`plugin:…`) albo do 4.4 (czcionki wbudowane), także w plikach motywów → obecne; inne bez zmian. */
    fun current(ref: String): String {
        val now = if (ref.startsWith("$OLD:")) PREFIX + ref.substring(OLD.length + 1) else ref
        return if (now.startsWith(FONTS)) GOOGLE_FONTS + now.substring(FONTS.length) else now
    }

    /**
     * EXT-PATHS: raz po aktualizacji z 3.5.0, zanim ktokolwiek czyta ustawienia albo rozszerzenia ([com.code.ide.storage.FileShare] startuje pierwszy):
     * folder, klucze i odwołania pod nową nazwą. EXT-SPLIT: raz po aktualizacji z 4.4 odwołania do czcionek, które wyszły z APK. Przerwane powtarza się w całości.
     */
    fun migrate(c: Context) {
        try { ExtensionCatalog.useBranch(c.assets.open(Config.Assets.BRANCH).use { it.readBytes() }.decodeToString().trim()) } catch (e: FileNotFoundException) { }   // wydanie
        val prefs = Prefs.of(c)
        if (prefs.getBoolean(SPLIT, false) || !prefs.getBoolean(MOVED, false) && !moveFolder(c.filesDir)) return
        val e = prefs.edit().putBoolean(MOVED, true).putBoolean(SPLIT, true)
        for ((key, value) in renamed(prefs.all)) if (value == null) e.remove(key) else e.putString(key, value)
        e.commit()
    }

    /** Folder rozszerzeń pod nową nazwą. Własny folder użytkownika o tej nazwie dostaje numer. False = nie udało się, następny start spróbuje znowu. */
    internal fun moveFolder(files: File): Boolean {
        val old = File(files, OLD + "s"); val new = File(files, Config.Storage.EXTENSIONS)
        val ours = new.listFiles().orEmpty().any { File(it, "content").isDirectory || File(it, "state.json").isFile }
        if (new.exists() && !ours && !new.renameTo(generateSequence(2) { it + 1 }.map { File(files, "${new.name} ($it)") }.first { !it.exists() })) return false
        return !old.exists() || new.exists() || old.renameTo(new)
    }

    /** Zmiany w ustawieniach: klucz → wartość, null = usunąć. */
    internal fun renamed(all: Map<String, *>): Map<String, String?> {
        val out = LinkedHashMap<String, String?>()
        for ((key, value) in all) {
            if (value !is String) continue
            val name = if (key.startsWith(OLD)) "extension" + key.removePrefix(OLD) else key
            if (name != key) out[key] = null
            val now = if (key == ThemeFonts.FONT_PREF && value == FANTASQUE) ref(id("Nerd Fonts Pack"), value) else current(value)
            if (name != key || now != value) out[name] = now
        }
        return out
    }

    @Synchronized
    private fun pack(c: Context): Map<String, ByteArray> = packed ?: c.assets.open(Config.Assets.EXTENSIONS).use { ModePack.readAll(it) }.also { packed = it }

    /** Rozszerzenia wbudowane z paczki: `<katalog>/manifest.json` i pliki obok; treść sprawdzają testy hosta. */
    fun integrated(files: Map<String, ByteArray>): List<ExtensionStore.Integrated> =
        files.keys.filter { it.endsWith("/$MANIFEST") }.map { path ->
            val dir = path.removeSuffix(MANIFEST)
            val m = ExtensionManifest.parse(String(files.getValue(path), Charsets.UTF_8), trusted = true)
            val themes = m.themes.mapValues { (_, f) ->
                ThemeJson.parse(String(files["${dir}themes/$f"] ?: throw FileNotFoundException(f), Charsets.UTF_8)) ?: throw ExtensionError("theme_bad", f)
            }
            val counts = mapOf("themes" to m.themes.size, "fonts" to m.publicFonts.size)
            ExtensionStore.Integrated(ExtensionContent(m, themes, emptyMap(), emptySet(), counts)) { p -> (files[dir + p] ?: throw FileNotFoundException(p)).inputStream() }
        }

    fun store(context: Context): ExtensionStore {
        val c = context.applicationContext ?: context
        return synchronized(this) {
            store ?: run {
                if (ModeProvider.instance.names(false).isEmpty()) Theme.loadCatalog(c)
                val own = integrated(pack(c))
                val env = ExtensionEnv(ModeProvider.instance.names(false), { emptyMap() },
                    emptySet(), own.mapTo(HashSet()) { it.content.manifest.id },
                    { CustomFonts.valid(c, it) }, { CustomModes.trial(c) })
                ExtensionStore(File(c.filesDir, Config.Storage.EXTENSIONS), own, env, ::announce).also { store = it; CustomModes.register(c) }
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

    fun active(c: Context): List<ExtensionStore.Extension> = store(c).list().filter { it.active }

    /** Po każdej zmianie rozszerzeń: tryby na nowo (karty same dobierają składnię); motywy i snippety śledzą generację magazynu. */
    fun changed(c: Context) {
        store(c).invalidate()
        Programs.deleteUnused(c)
        ModeProvider.instance.names(true).forEach { ModeProvider.instance.removeMode(it) }
        CustomModes.register(c)
    }

    fun commit(c: Context, staged: ExtensionStore.Staged, replace: Boolean, keepEdits: Boolean) {
        val before = google(staged.previous)
        store(c).commit(staged, replace, keepEdits)
        ThemeIO.keepEdits(c)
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

    private fun google(p: ExtensionStore.Extension?) = p?.manifest?.fonts?.values?.mapNotNull { GoogleFonts.parse(it) }.orEmpty()

    /** Czcionki Google z manifestu i z motywów rozszerzenia, każda raz. */
    fun googleFonts(content: ExtensionContent): List<GoogleFonts.Spec> =
        (content.manifest.fonts.values + content.themes.values.flatMap { it.fonts }).mapNotNull { GoogleFonts.parse(it) }.distinctBy { it.fileName }

    // --- czcionki -----------------------------------------------------------------------------------------------

    /** Czcionki do wyboru wszędzie: ze wszystkich działających rozszerzeń, bez tych, które podał tylko motyw. */
    fun fonts(c: Context): List<Font> = active(c).flatMap { p ->
        p.manifest.publicFonts.keys.map { Font(ref(p.id, it), it, p.manifest.name) }
    }

    /** Wpis `fonts` motywu z rozszerzenia: nazwa z manifestu → `google:…` albo [ref]; inne (już zamienione) bez zmian. */
    fun themeFont(p: ExtensionStore.Extension, entry: String): String {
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
