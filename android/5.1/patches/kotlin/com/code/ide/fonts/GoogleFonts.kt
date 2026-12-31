package com.code.ide.fonts

import android.content.Context
import android.graphics.Typeface
import android.provider.FontRequest
import android.provider.FontsContract
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import java.io.File

/**
 * FONT2/GFONT1: czcionki z Google Fonts. Najpierw fonts.googleapis.com, bo tylko serwer umie wyciąć same potrzebne znaki ([SUBSET], plik
 * mniejszy o 20–85%); gdy się nie uda – dostawca Usług Google Play (jak w [GmsFonts]). Nie są w APK:
 * pobierane do `files/gfonts` (ukryte w Pamięci aplikacji) i wczytywane jak wbudowane. Dwa zastosowania:
 *  - czcionki rozszerzeń `google:<Rodzina>[:<grubość>[:italic]]` (grubość 100–900, domyślnie 400), pobierane przy instalacji
 *    rozszerzenia ([download]) albo – gdy wtedy się nie udało – przy wyborze;
 *  - takie same wpisy w polu `fonts` motywu ([FontsEngine.themeTypeface]).
 * Tak samo działają wpisy `nerdfonts:…` ([NerdFonts], [Spec.nerd]).
 * Gdy pobranie się nie uda, wybór czcionki edytora się nie zapisuje (komunikat z powodem: `google_font_err_…`), a motyw używa
 * następnej czcionki z listy.
 */
object GoogleFonts {
    const val PREFIX = "google:"

    /** Czcionka do pobrania: rodzina, grubość 100–900 i kursywa; [nerd] – z Nerd Fonts zamiast Google Fonts. */
    class Spec(val family: String, val weight: Int = 400, val italic: Boolean = false, val nerd: Boolean = false) {
        /**
         * Nazwa pliku w `files/gfonts`; zwykła waga 400 jak dotąd (`dm-mono.ttf`), inne `<rodzina>-<waga>[i].ttf`; Nerd Fonts
         * z `nerd.` na początku (kropka nie wystąpi w nazwie z Google), jedna dla wszystkich nazw tej samej rodziny.
         */
        val fileName: String by lazy {
            val name = if (nerd) NerdFonts.find(family)?.file ?: family else family
            val slug = (if (nerd) "nerd." else "") + name.lowercase().map { c -> if (c in 'a'..'z' || c in '0'..'9') c else '-' }.joinToString("")
            if (weight == 400 && !italic) "$slug.ttf" else "$slug-$weight${if (italic) "i" else ""}.ttf"
        }

        /** Napis do komunikatów: „IBM Plex Mono 500 italic”. */
        val label: String get() = family + (if (nerd) " Nerd Font" else "") + (if (weight != 400) " $weight" else "") + (if (italic) " italic" else "")

        val source: String get() = if (nerd) "Nerd Fonts" else "Google Fonts"

        /** Wpis motywu i manifestu ([parse]). */
        val entry: String get() = (if (nerd) NerdFonts.PREFIX else PREFIX) + family + (if (weight != 400) ":$weight" else "") + (if (italic) ":italic" else "")
    }

    internal const val DIR = "gfonts"
    private const val TAG = "GoogleFonts"
    private const val MAX_FILES = 40
    private const val PART = ".part"
    private val FAMILY = Regex("[A-Za-z0-9][A-Za-z0-9 -]{0,38}[A-Za-z0-9]")
    private val NERD_FAMILY = Regex("[A-Za-z0-9][A-Za-z0-9 +-]{0,38}[A-Za-z0-9]")
    private val cache = HashMap<String, Typeface>()
    /** Trwające pobierania: plik → wywołania czekających na wynik (pusta lista = tylko w tle, bez komunikatów). */
    private val waiting = HashMap<String, MutableList<(Boolean) -> Unit>>()
    /** Czcionki, których pobranie w tym procesie się nie udało – bez ponawiania przy każdym zastosowaniu motywu. */
    private val failed = HashSet<String>()
    /** Czy to wpis czcionki do pobrania (`google:…`, `nerdfonts:…`), także błędny. */
    fun remote(entry: String): Boolean = entry.startsWith(PREFIX, ignoreCase = true) || entry.startsWith(NerdFonts.PREFIX, ignoreCase = true)

    /** Zapis w plikach `@google/<Rodzina>[:…]`, `@nerdfonts/…` albo wpis używany w aplikacji (`google:…`, `nerdfonts:…`) → ten wpis; inny napis → null. */
    fun entry(source: String): String? = SOURCES.firstOrNull { source.startsWith(it.first, ignoreCase = true) }?.let { it.second + source.substring(it.first.length) }
        ?: source.takeIf(::remote)

    /** Odwrotność [entry]: do plików eksportu; nazwa pliku bez zmian. */
    fun source(entry: String): String = SOURCES.firstOrNull { entry.startsWith(it.second, ignoreCase = true) }?.let { it.first + entry.substring(it.second.length) } ?: entry

    private val SOURCES = listOf("@google/" to PREFIX, "@nerdfonts/" to NerdFonts.PREFIX)

    /** Wpis motywu `google:<Rodzina>[:<grubość>[:italic]]` (tak samo `nerdfonts:`) → [Spec] albo null (inny wpis albo błędny). */
    @JvmStatic
    fun parse(entry: String): Spec? {
        if (!remote(entry)) return null
        val nerd = entry.startsWith(NerdFonts.PREFIX, ignoreCase = true)
        val parts = entry.substringAfter(':').split(':').map { it.trim() }
        if (parts.size > 3) return null
        val family = parts[0].replace(Regex("\\s+"), " ").takeIf { (if (nerd) NERD_FAMILY else FAMILY).matches(it) } ?: return null
        var weight = 400
        var italic = false
        for (p in parts.drop(1)) when {
            p.isEmpty() -> {}
            p.equals("italic", ignoreCase = true) -> italic = true
            p.length == 3 && p.all { it in '0'..'9' } -> weight = p.toInt().takeIf { it in 100..900 && it % 100 == 0 } ?: return null
            else -> return null
        }
        return Spec(family, weight, italic, nerd)
    }

    /** Błąd wpisu [remote] znany bez sieci: „entry” (zapis), „missing”, „variant” (Nerd Fonts); null = trzeba spróbować pobrać. */
    fun problem(entry: String): String? {
        val s = parse(entry) ?: return "entry"
        return if (s.nerd) nerdPath(s).second else null
    }

    /** Powód z [download], którego ponowienie nie zmieni: czcionki nie ma albo jej plik się nie nadaje. */
    fun permanent(error: String): Boolean = error == "missing" || error == "variant" || error == "bad" || error == "size"

    private fun nerdPath(s: Spec): Pair<String, String?> {
        val family = NerdFonts.find(s.family) ?: return "" to "missing"
        return family.path(s.weight, s.italic)?.let { it to null } ?: ("" to "variant")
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
        val spec = FontsEngine.spec(c, label) ?: return false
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
        if (start || retry) Notice.show(app, AppUi.text(app, "google_font_downloading", s.label, s.source))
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
                        else AppUi.text(app, "google_font_failed", s.label, reason(app, s, error))
                    Notice.show(app, text)
                }
                callbacks.forEach { it(ok) }
            }
        }, "google-font").start()
    }

    /** Pobranie jednej czcionki z oczekiwaniem (wątek roboczy, instalacja rozszerzenia): null = jest i działa, inaczej powód do [reason]. */
    fun download(c: Context, s: Spec): String? = if (typeface(c, s) != null) null else fetch(c.applicationContext, s, file(c, s))

    fun reason(c: Context, s: Spec, error: String): String = AppUi.text(c, "google_font_err_$error", s.source, maxBytes(s) / (1024 * 1024))

    private fun maxBytes(s: Spec): Int = if (s.nerd) NerdFonts.MAX_BYTES else CustomFonts.MAX_BYTES.toInt()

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
            val error = (if (s.nerd) nerd(s, tmp) else web(s, tmp)) ?: if (valid(c, tmp, maxBytes(s))) null else "bad"
            if (error != null) {
                val provided = try { !s.nerd && provider(c, s, tmp) && valid(c, tmp, maxBytes(s)) } catch (e: Exception) { AppLog.w(TAG, "dostawca czcionek", e); false }
                if (!provided) return error
            }
            synchronized(cache) { cache.remove(s.fileName) }
            return if (tmp.renameTo(target)) null else "save"
        } finally { tmp.delete() }
    }

    private fun valid(c: Context, f: File, max: Int): Boolean {
        val head = ByteArray(4)
        return f.length() in 12..max && f.inputStream().use { it.read(head) } == 4 && CustomFonts.kind(head) != null &&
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

    /** Znaki w pobranej czcionce: łacina, greka, cyrylica, interpunkcja, strzałki, matematyka i ramki; inne rysuje czcionka systemowa. Ligatury zostają. */
    private val SUBSET = listOf(0x20..0x7e, 0xa0..0x17f, 0x218..0x21b, 0x384..0x3ce, 0x401..0x45f, 0x490..0x491, 0x2010..0x2026, 0x2030..0x2030,
        0x2039..0x203a, 0x20ac..0x20ac, 0x2116..0x2116, 0x2122..0x2122, 0x2190..0x2195, 0x2200..0x2265, 0x2500..0x257f, 0x2580..0x259f)
    private val subset: String by lazy { java.net.URLEncoder.encode(SUBSET.flatMap { r -> r.map { it.toChar() } }.joinToString(""), "UTF-8") }

    /** Arkusz CSS czcionki; [exact] = false – sama rodzina, do sprawdzenia, czy w ogóle istnieje. */
    internal fun cssUrl(s: Spec, exact: Boolean = true): String = "https://fonts.googleapis.com/css2?family=" + s.family.replace(' ', '+') +
        (if (!exact) "" else (if (s.italic) ":ital,wght@1,${s.weight}" else ":wght@${s.weight}") + "&text=" + subset)

    private val CSS_FONT = Regex("""url\((https://fonts\.gstatic\.com/[A-Za-z0-9_./?=&%-]+)\)\s*format\('(?:truetype|opentype)'\)""")

    /** Adres pliku TTF/OTF z arkusza – tylko z serwera czcionek Google; null, gdy go nie ma. */
    internal fun cssFont(css: String): String? = CSS_FONT.find(css)?.groupValues?.get(1)

    /** Pobranie z serwera Google Fonts do [out]: null = zapisane, inaczej powód błędu. */
    private fun web(s: Spec, out: File): String? = try {
        fun css(exact: Boolean) = java.io.ByteArrayOutputStream().let { get(cssUrl(s, exact), 256 * 1024, it) to it.toString("UTF-8") }
        val (code, css) = css(true)
        val url = if (code == 200) cssFont(css) else null
        when {
            url != null -> save(url, out, maxBytes(s))
            code == 400 || code == 404 -> when (css(false).first) {
                200 -> "variant"
                400, 404 -> "missing"
                else -> "server"
            }
            else -> "server"
        }
    } catch (e: java.io.IOException) { AppLog.w(TAG, "Google Fonts", e); "offline" }

    /** Jak [web], z repozytorium Nerd Fonts; brak rodziny albo odmiany wiadomy bez sieci. */
    private fun nerd(s: Spec, out: File): String? {
        val (path, problem) = nerdPath(s)
        if (problem != null) return problem
        return try { save(NerdFonts.url(path), out, maxBytes(s)) } catch (e: java.io.IOException) { AppLog.w(TAG, "Nerd Fonts", e); "offline" }
    }

    private fun save(url: String, out: File, max: Int): String? {
        val code = out.outputStream().use { get(url, max, it) }
        return if (code != 200) "server" else if (out.length() == 0L) "bad" else if (out.length() > max) "size" else null
    }

    /**
     * Kod odpowiedzi; treść (tylko dla 200) do [out], przerwana zaraz po przekroczeniu [max]. Bez przekierowań. Prosty User-Agent = CSS
     * z plikami TTF.
     */
    private fun get(url: String, max: Int, out: java.io.OutputStream): Int {
        val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 20000; instanceFollowRedirects = false
            setRequestProperty("User-Agent", "CodeIDE")
        }
        try {
            val code = conn.responseCode
            if (code == 200) conn.inputStream.use { st ->
                val buf = ByteArray(16 * 1024)
                var sum = 0
                while (sum <= max) { val n = st.read(buf); if (n < 0) break; out.write(buf, 0, n); sum += n }
            }
            return code
        } finally { conn.disconnect() }
    }
}
