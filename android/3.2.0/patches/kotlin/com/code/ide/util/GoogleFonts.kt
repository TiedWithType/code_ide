package com.code.ide.util

import android.content.Context
import android.graphics.Typeface
import android.provider.FontRequest
import android.provider.FontsContract
import android.widget.Toast
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import java.io.File

/**
 * FONT2/GFONT1: czcionki z Google Fonts. Najpierw dostawca Usług Google Play (jak w [GmsFonts]), potem fonts.googleapis.com:
 * spis dostawcy jest osobny i rzadko odświeżany (3.2.0: brakowało w nim ok. 1/5 rodzin, np. Geom z grudnia 2025). Nie są w APK:
 * pobierane do `files/gfonts` (ukryte w Pamięci aplikacji) i wczytywane jak wbudowane. Dwa zastosowania:
 *  - czcionki pluginów `google:<Rodzina>[:<grubość>[:italic]]` (grubość 100–900, domyślnie 400), pobierane przy instalacji
 *    pluginu ([download]) albo – gdy wtedy się nie udało – przy wyborze;
 *  - takie same wpisy w polu `fonts` motywu ([FontUtils.themeTypeface]).
 * Gdy pobranie się nie uda, wybór czcionki edytora się nie zapisuje (komunikat z powodem: `google_font_err_…`), a motyw używa
 * następnej czcionki z listy.
 */
object GoogleFonts {
    const val PREFIX = "google:"

    /** Czcionka Google: rodzina, grubość 100–900 i kursywa. */
    class Spec(val family: String, val weight: Int = 400, val italic: Boolean = false) {
        /** Nazwa pliku w `files/gfonts`; zwykła waga 400 jak dotąd (`dm-mono.ttf`), inne `<rodzina>-<waga>[i].ttf`. */
        val fileName: String get() {
            val slug = family.lowercase().map { c -> if (c in 'a'..'z' || c in '0'..'9') c else '-' }.joinToString("")
            return if (weight == 400 && !italic) "$slug.ttf" else "$slug-$weight${if (italic) "i" else ""}.ttf"
        }

        /** Napis do komunikatów: „IBM Plex Mono 500 italic”. */
        val label: String get() = family + (if (weight != 400) " $weight" else "") + (if (italic) " italic" else "")
    }

    internal const val DIR = "gfonts"
    private const val TAG = "GoogleFonts"
    private const val MAX_FILES = 40
    private const val PART = ".part"
    private val FAMILY = Regex("[A-Za-z0-9][A-Za-z0-9 -]{0,38}[A-Za-z0-9]")
    private val cache = HashMap<String, Typeface>()
    /** Trwające pobierania: plik → wywołania czekających na wynik (pusta lista = tylko w tle, bez komunikatów). */
    private val waiting = HashMap<String, MutableList<(Boolean) -> Unit>>()
    /** Czcionki, których pobranie w tym procesie się nie udało – bez ponawiania przy każdym zastosowaniu motywu. */
    private val failed = HashSet<String>()
    /** Wpis motywu `google:<Rodzina>[:<grubość>[:italic]]` → [Spec] albo null (inny wpis albo błędny). */
    @JvmStatic
    fun parse(entry: String): Spec? {
        if (!entry.startsWith(PREFIX, ignoreCase = true)) return null
        val parts = entry.substring(PREFIX.length).split(':').map { it.trim() }
        if (parts.size > 3) return null
        val family = parts[0].replace(Regex("\\s+"), " ").takeIf { FAMILY.matches(it) } ?: return null
        var weight = 400
        var italic = false
        for (p in parts.drop(1)) when {
            p.isEmpty() -> {}
            p.equals("italic", ignoreCase = true) -> italic = true
            p.length == 3 && p.all { it in '0'..'9' } -> weight = p.toInt().takeIf { it in 100..900 && it % 100 == 0 } ?: return null
            else -> return null
        }
        return Spec(family, weight, italic)
    }

    /** Usuwa pobrany plik czcionki (usunięcie motywu). */
    @JvmStatic
    fun delete(c: Context, s: Spec): Boolean {
        synchronized(cache) { cache.remove(s.fileName) }
        return file(c, s).delete()
    }

    /** Zapytanie dostawcy (np. „name=DM Mono&weight=400”). */
    @JvmStatic fun query(s: Spec): String = "name=${s.family}&weight=${s.weight}" + (if (s.italic) "&italic=1" else "")

    private fun file(c: Context, s: Spec): File = File(File(c.filesDir, DIR), s.fileName)

    /** Czcionka pobrana wcześniej albo null (jeszcze nie pobrana, błąd wczytania). */
    @JvmStatic
    fun typeface(c: Context, s: Spec): Typeface? = synchronized(cache) {
        cache[s.fileName]?.let { return it }
        val f = file(c, s).takeIf { it.isFile } ?: return null
        CustomFonts.guarded(c, f, DIR + "/" + f.name)?.also { cache[s.fileName] = it }
    }

    /**
     * Czcionki Google z listy motywu pobierane w tle, po cichu (bez komunikatów, bez ponawiania nieudanych): lista motywu może mieć
     * kilka wpisów, a samo zastosowanie motywu pobiera tylko pierwszy brakujący – reszta jest potrzebna dopiero przy wyborze
     * w edytorze motywu, więc tam jest pobierana z wyprzedzeniem.
     */
    @JvmStatic
    fun prefetchSpecs(c: Context, specs: List<Spec>) {
        val app = c.applicationContext
        val missing = synchronized(waiting) {
            specs.distinctBy { it.fileName }.filter { typeface(app, it) == null && it.fileName !in failed && it.fileName !in waiting }
                .take(8).onEach { waiting[it.fileName] = mutableListOf() }
        }
        for (s in missing) startFetch(app, s)
    }

    /**
     * Wybór czcionki z listy: false, gdy nie ma czego pobierać (zwykła czcionka albo już pobrana). Inaczej pokazuje
     * komunikat, dołącza do trwającego pobierania (lub je uruchamia) i zwraca true; [done] na wątku UI dostaje wynik.
     */
    @JvmStatic
    fun gate(c: Context, label: String, done: (Boolean) -> Unit): Boolean {
        val spec = FontUtils.spec(c, label) ?: return false
        return request(c, spec, done, retry = true)
    }

    /**
     * GFONT1: czcionka motywu. Pobrana → false. Inaczej komunikat, dołączenie do trwającego pobierania albo nowe, true;
     * [done] dostaje wynik na wątku UI. Nieudane w tym procesie nie jest ponawiane ([retry] = false) – tylko wybór ręczny.
     */
    @JvmStatic
    fun request(c: Context, s: Spec, done: (Boolean) -> Unit, retry: Boolean = false): Boolean {
        if (typeface(c, s) != null) return false
        val app = c.applicationContext
        val start = synchronized(waiting) {
            if (!retry && s.fileName in failed) return false
            val list = waiting[s.fileName]
            if (list != null) { list.add(done); false } else { waiting[s.fileName] = mutableListOf(done); true }
        }
        if (start || retry) Toast.makeText(app, AppUi.text(app, "google_font_downloading", s.label), Toast.LENGTH_LONG).show()
        if (start) startFetch(app, s)
        return true
    }

    /**
     * Motyw: pierwsza z [specs] niepobrana jest pobierana; po błędzie następna. [done] (UI) po pierwszym sukcesie – wtedy
     * motyw ma pobraną czcionkę i można go zastosować jeszcze raz.
     */
    @JvmStatic
    fun requestAny(c: Context, specs: List<Spec>, done: () -> Unit) {
        val next = specs.firstOrNull { typeface(c, it) == null } ?: return
        val rest = specs.dropWhile { it !== next }.drop(1)
        val started = request(c, next, { ok -> if (ok) done() else requestAny(c, rest, done) })
        if (!started) requestAny(c, rest, done)   // już nieudane w tym procesie: następna z listy
    }

    /** Pobieranie w tle; wynik trafia do czekających (na wątku UI) i wyczyszczenie wpisu, by kolejny wybór mógł ponowić. */
    private fun startFetch(app: Context, s: Spec) {
        val target = file(app, s)
        Thread({
            val error = fetch(app, s, target)
            val ok = error == null
            val callbacks = synchronized(waiting) { waiting.remove(s.fileName) }.orEmpty()
            Ui.main.post {
                if (callbacks.isNotEmpty()) {
                    val text = if (error == null) AppUi.text(app, "google_font_ready", s.label)
                        else AppUi.text(app, "google_font_failed", s.label, reason(app, error))
                    Toast.makeText(app, text, Toast.LENGTH_LONG).show()
                }
                callbacks.forEach { it(ok) }
            }
        }, "google-font").start()
    }

    /** Pobranie jednej czcionki z oczekiwaniem (wątek roboczy, instalacja pluginu): null = jest i działa, inaczej powód do [reason]. */
    fun download(c: Context, s: Spec): String? = if (typeface(c, s) != null) null else fetch(c.applicationContext, s, file(c, s))

    fun reason(c: Context, error: String): String = AppUi.text(c, "google_font_err_$error")

    /** Pobranie i sprawdzenie (nagłówek sfnt, wczytanie) – wątek roboczy, blokuje. Null albo powód błędu. */
    private fun fetch(c: Context, s: Spec, target: File): String? {
        val error = try { fetchInto(c, s, target) } catch (e: Exception) { AppLog.w(TAG, "zapis czcionki", e); "save" }
        synchronized(waiting) { if (error != null) failed.add(s.fileName) else failed.remove(s.fileName) }
        return error
    }

    private fun fetchInto(c: Context, s: Spec, target: File): String? {
        val dir = target.parentFile ?: return "save"
        if (!dir.isDirectory && !dir.mkdirs()) return "save"
        val old = System.currentTimeMillis() - 3_600_000L   // pozostałości po przerwanych pobraniach
        dir.listFiles()?.forEach { if (it.name.endsWith(PART) && it.lastModified() < old) it.delete() }
        if (!target.exists() && dir.list().orEmpty().count { !it.endsWith(PART) } >= MAX_FILES) return "limit"
        val tmp = File.createTempFile("font", PART, dir)
        try {
            val provided = try { provider(c, s, tmp) && valid(c, tmp) } catch (e: Exception) { AppLog.w(TAG, "dostawca czcionek", e); false }
            if (!provided) {
                web(s) { tmp.writeBytes(it) }?.let { return it }
                if (!valid(c, tmp)) return "bad"
            }
            synchronized(cache) { cache.remove(s.fileName) }
            return if (tmp.renameTo(target)) null else "save"
        } finally { tmp.delete() }
    }

    private fun valid(c: Context, f: File): Boolean {
        val head = ByteArray(4)
        return f.length() in 12..CustomFonts.MAX_BYTES && f.inputStream().use { it.read(head) } == 4 && CustomFonts.kind(head) != null &&
            CustomFonts.guarded(c, f, DIR + "/" + f.name) != null
    }

    /** Usługi Google Play; false, gdy ich nie ma, nie mają sieci albo nie znają czcionki (nie mówią, co z tego). */
    private fun provider(c: Context, s: Spec, out: File): Boolean {
        val r = FontsContract.fetchFonts(c, null, FontRequest(GmsFonts.AUTHORITY, GmsFonts.PACKAGE, query(s), GmsFonts.certs(c)))
        if (r.statusCode != FontsContract.FontFamilyResult.STATUS_OK) return false
        val uri = r.fonts.filter { it.resultCode == FontsContract.Columns.RESULT_CODE_OK && it.isItalic == s.italic }
            .minByOrNull { Math.abs(it.weight - s.weight) }?.uri ?: return false
        val input = c.contentResolver.openInputStream(uri) ?: return false
        input.use { st -> out.outputStream().use { o -> st.copyTo(o, 16 * 1024) } }
        return true
    }

    // --- fonts.googleapis.com ---------------------------------------------------------------------------------

    /** Arkusz CSS czcionki; [exact] = false – sama rodzina, do sprawdzenia, czy w ogóle istnieje. */
    internal fun cssUrl(s: Spec, exact: Boolean = true): String = "https://fonts.googleapis.com/css2?family=" + s.family.replace(' ', '+') +
        (if (!exact) "" else if (s.italic) ":ital,wght@1,${s.weight}" else ":wght@${s.weight}")

    private val CSS_FONT = Regex("""url\((https://fonts\.gstatic\.com/[A-Za-z0-9_./?=&%-]+)\)\s*format\('(?:truetype|opentype)'\)""")

    /** Adres pliku TTF/OTF z arkusza – tylko z serwera czcionek Google; null, gdy go nie ma. */
    internal fun cssFont(css: String): String? = CSS_FONT.find(css)?.groupValues?.get(1)

    /** Pobranie z serwera Google Fonts: null = zapisane przez [save], inaczej powód błędu. */
    private fun web(s: Spec, save: (ByteArray) -> Unit): String? {
        val font = try {
            val (code, css) = get(cssUrl(s), 256 * 1024)
            if (code == 400 || code == 404) return when (get(cssUrl(s, exact = false), 256 * 1024).first) {
                200 -> "variant"
                400, 404 -> "missing"
                else -> "server"
            }
            val url = (if (code == 200) cssFont(String(css, Charsets.UTF_8)) else null) ?: return "server"
            get(url, CustomFonts.MAX_BYTES.toInt()).also { if (it.first != 200) return "server" }.second
        } catch (e: java.io.IOException) {
            AppLog.w(TAG, "Google Fonts", e)
            return "offline"
        }
        if (font.isEmpty()) return "size"
        save(font)
        return null
    }

    /** Kod odpowiedzi i treść (tylko dla 200; pusta, gdy większa niż [max]). Bez przekierowań. Prosty User-Agent = CSS z plikami TTF. */
    private fun get(url: String, max: Int): Pair<Int, ByteArray> {
        val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 20000; instanceFollowRedirects = false
            setRequestProperty("User-Agent", "CodeIDE")
        }
        try {
            val code = conn.responseCode
            if (code != 200) return code to ByteArray(0)
            val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(16 * 1024)
            conn.inputStream.use { st ->
                while (true) {
                    val n = st.read(buf); if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > max) return code to ByteArray(0)
                }
            }
            return code to out.toByteArray()
        } finally { conn.disconnect() }
    }
}
