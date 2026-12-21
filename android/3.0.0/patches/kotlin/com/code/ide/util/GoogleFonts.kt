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
 * FONT2/GFONT1: czcionki z Google Fonts (dostawca Usług Google Play, jak w [GmsFonts]). Nie są w APK: pobierane do `files/gfonts`
 * (ukryte w Pamięci aplikacji) i wczytywane jak wbudowane. Dwa zastosowania:
 *  - lista czcionek edytora: DM Mono i Space Mono (waga 400, jak dotąd);
 *  - wpisy `google:<Rodzina>[:<grubość>[:italic]]` w polu `fonts` motywu (grubość 100–900, domyślnie 400). Kolejność użycia
 *    motywu ([FontUtils.themeTypeface]): czcionki Google z listy → czcionka lokalna → czcionka z ustawień edytora.
 * Bez Usług Google Play albo sieci pobranie się nie udaje: wybór czcionki edytora się nie zapisuje (komunikat), a motyw używa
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

    /** Nazwy na liście czcionek edytora (ta sama wartość ustawienia, co dotąd). */
    private val LABELS = listOf("DM Mono", "Space Mono")
    private const val DIR = "gfonts"
    private const val TAG = "GoogleFonts"
    private const val MAX_FILES = 40
    private val FAMILY = Regex("[A-Za-z0-9][A-Za-z0-9 -]{0,38}[A-Za-z0-9]")
    private val cache = HashMap<String, Typeface>()
    /** Trwające pobierania: plik → wywołania czekających na wynik (pusta lista = tylko w tle, bez komunikatów). */
    private val waiting = HashMap<String, MutableList<(Boolean) -> Unit>>()
    /** Czcionki, których pobranie w tym procesie się nie udało – bez ponawiania przy każdym zastosowaniu motywu. */
    private val failed = HashSet<String>()
    private var prefetchStarted = false

    @JvmStatic fun labels(): List<String> = LABELS

    @JvmStatic fun isGoogle(label: String): Boolean = label in LABELS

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

    /** TFONT1: DM Mono / Space Mono z listy czcionek edytora (waga 400) – nie usuwane razem z motywem. */
    @JvmStatic fun isEditorFont(s: Spec): Boolean = s.weight == 400 && !s.italic && LABELS.any { Spec(it).fileName == s.fileName }

    /** Usuwa pobrany plik czcionki (usunięcie motywu). */
    @JvmStatic
    fun delete(c: Context, s: Spec): Boolean {
        synchronized(cache) { cache.remove(s.fileName) }
        return file(c, s).delete()
    }

    /** Zapytanie dostawcy dla rodziny (np. „name=DM Mono&weight=400”). */
    @JvmStatic fun query(label: String): String = query(Spec(label))

    @JvmStatic fun query(s: Spec): String = "name=${s.family}&weight=${s.weight}" + (if (s.italic) "&italic=1" else "")

    private fun file(c: Context, s: Spec): File = File(File(c.filesDir, DIR), s.fileName)

    /** Czcionka z listy edytora pobrana wcześniej albo null. */
    @JvmStatic
    fun typeface(c: Context, label: String): Typeface? = typeface(c, Spec(label))

    /** Czcionka pobrana wcześniej albo null (jeszcze nie pobrana, błąd wczytania). */
    @JvmStatic
    fun typeface(c: Context, s: Spec): Typeface? = synchronized(cache) {
        cache[s.fileName]?.let { return it }
        val f = file(c, s).takeIf { it.isFile } ?: return null
        val face = try { Typeface.createFromFile(f) } catch (e: RuntimeException) { null }?.takeIf { it !== Typeface.DEFAULT }
        face?.also { cache[s.fileName] = it }
    }

    /**
     * Pierwsze uruchomienie procesu: pobranie wszystkich brakujących rodzin z listy edytora w tle, bez komunikatów. Nieudane
     * pobranie nie blokuje niczego – przy wyborze czcionki pobieranie zostanie ponowione z komunikatem.
     */
    @JvmStatic
    fun prefetch(c: Context) {
        val app = c.applicationContext
        val missing = synchronized(waiting) {
            if (prefetchStarted) return
            prefetchStarted = true
            LABELS.map { Spec(it) }.filter { typeface(app, it) == null && it.fileName !in waiting }.onEach { waiting[it.fileName] = mutableListOf() }
        }
        for (s in missing) startFetch(app, s)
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
        if (!isGoogle(label)) return false
        return request(c, Spec(label), done, retry = true)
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
            val ok = try { fetch(app, s, target) } catch (e: Exception) { AppLog.w(TAG, "pobranie czcionki", e); false }
            val callbacks = synchronized(waiting) {
                if (!ok) failed.add(s.fileName) else failed.remove(s.fileName)
                waiting.remove(s.fileName)
            }.orEmpty()
            Ui.main.post {
                if (callbacks.isNotEmpty()) {
                    val text = if (ok) "google_font_ready" else "google_font_failed"
                    Toast.makeText(app, AppUi.text(app, text, s.label), Toast.LENGTH_LONG).show()
                }
                callbacks.forEach { it(ok) }
            }
        }, "google-font").start()
    }

    /** Pobranie i sprawdzenie (nagłówek sfnt, wczytanie) – wątek roboczy, blokuje. */
    private fun fetch(c: Context, s: Spec, target: File): Boolean {
        val dir = target.parentFile ?: return false
        if (!dir.isDirectory && !dir.mkdirs()) return false
        if ((dir.list()?.size ?: 0) >= MAX_FILES) return false
        val r = FontsContract.fetchFonts(c, null, FontRequest(GmsFonts.AUTHORITY, GmsFonts.PACKAGE, query(s), GmsFonts.certs(c)))
        if (r.statusCode != FontsContract.FontFamilyResult.STATUS_OK) return false
        val uri = r.fonts.filter { it.resultCode == FontsContract.Columns.RESULT_CODE_OK && it.isItalic == s.italic }
            .minByOrNull { Math.abs(it.weight - s.weight) }?.uri ?: return false
        val tmp = File(dir, target.name + ".part")
        val input = c.contentResolver.openInputStream(uri) ?: return false
        try {
            input.use { st -> tmp.outputStream().use { out -> st.copyTo(out, 16 * 1024) } }
        } catch (e: java.io.IOException) { tmp.delete(); return false }
        val head = ByteArray(4)
        val ok = tmp.length() in 12..CustomFonts.MAX_BYTES && tmp.inputStream().use { it.read(head) } == 4 &&
            CustomFonts.kind(head) != null &&
            (try { Typeface.createFromFile(tmp) } catch (e: RuntimeException) { null }).let { it != null && it !== Typeface.DEFAULT }
        if (!ok) { tmp.delete(); return false }
        synchronized(cache) { cache.remove(s.fileName) }
        return tmp.renameTo(target)
    }
}
