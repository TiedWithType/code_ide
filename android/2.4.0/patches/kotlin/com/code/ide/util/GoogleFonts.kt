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
 * FONT2: czcionki edytora DM Mono i Space Mono z Google Fonts (dostawca Usług Google Play, jak w [GmsFonts]). Nie są w APK:
 * przy pierwszym wyborze pobierane do `files/gfonts` (ukryte w Pamięci aplikacji) i wczytywane jak wbudowane. Bez Usług
 * Google Play albo sieci wybór się nie zapisuje, a użytkownik dostaje komunikat.
 */
object GoogleFonts {
    /** Nazwa na liście (ta sama wartość ustawienia, co dotąd) → nazwa pliku w `files/gfonts`. */
    private val FILES = linkedMapOf("DM Mono" to "dm-mono.ttf", "Space Mono" to "space-mono.ttf")
    private const val DIR = "gfonts"
    private const val TAG = "GoogleFonts"
    private val cache = HashMap<String, Typeface>()
    /** Trwające pobierania: rodzina → wywołania czekających na wynik (pusta lista = tylko w tle, bez komunikatów). */
    private val waiting = HashMap<String, MutableList<(Boolean) -> Unit>>()
    private var prefetchStarted = false

    @JvmStatic fun labels(): List<String> = FILES.keys.toList()

    @JvmStatic fun isGoogle(label: String): Boolean = FILES.containsKey(label)

    /** Zapytanie dostawcy dla rodziny (np. „name=DM Mono&weight=400”). */
    @JvmStatic fun query(label: String): String = "name=$label&weight=400"

    private fun file(c: Context, label: String): File? = FILES[label]?.let { File(File(c.filesDir, DIR), it) }

    /** Czcionka pobrana wcześniej albo null (jeszcze nie pobrana, błąd wczytania). */
    @JvmStatic
    fun typeface(c: Context, label: String): Typeface? = synchronized(cache) {
        cache[label]?.let { return it }
        val f = file(c, label)?.takeIf { it.isFile } ?: return null
        val face = try { Typeface.createFromFile(f) } catch (e: RuntimeException) { null }?.takeIf { it !== Typeface.DEFAULT }
        face?.also { cache[label] = it }
    }

    /**
     * Pierwsze uruchomienie procesu: pobranie wszystkich brakujących rodzin w tle, bez komunikatów. Nieudane pobranie
     * nie blokuje niczego – przy wyborze czcionki pobieranie zostanie ponowione z komunikatem.
     */
    @JvmStatic
    fun prefetch(c: Context) {
        val app = c.applicationContext
        val missing = synchronized(waiting) {
            if (prefetchStarted) return
            prefetchStarted = true
            labels().filter { typeface(app, it) == null && it !in waiting }.onEach { waiting[it] = mutableListOf() }
        }
        for (label in missing) startFetch(app, label)
    }

    /**
     * Wybór czcionki z listy: false, gdy nie ma czego pobierać (zwykła czcionka albo już pobrana). Inaczej pokazuje
     * komunikat, dołącza do trwającego pobierania (lub je uruchamia) i zwraca true; [done] na wątku UI dostaje wynik.
     */
    @JvmStatic
    fun gate(c: Context, label: String, done: (Boolean) -> Unit): Boolean {
        if (!isGoogle(label) || typeface(c, label) != null) return false
        val app = c.applicationContext
        val start = synchronized(waiting) {
            val list = waiting[label]
            if (list != null) { list.add(done); false } else { waiting[label] = mutableListOf(done); true }
        }
        Toast.makeText(app, AppUi.text(app, "google_font_downloading", label), Toast.LENGTH_LONG).show()
        if (start) startFetch(app, label)
        return true
    }

    /** Pobieranie w tle; wynik trafia do czekających (na wątku UI) i wyczyszczenie wpisu, by kolejny wybór mógł ponowić. */
    private fun startFetch(app: Context, label: String) {
        val target = file(app, label) ?: return
        Thread({
            val ok = try { fetch(app, label, target) } catch (e: Exception) { AppLog.w(TAG, "pobranie czcionki", e); false }
            val callbacks = synchronized(waiting) { waiting.remove(label) }.orEmpty()
            Ui.main.post {
                if (callbacks.isNotEmpty()) {
                    val text = if (ok) "google_font_ready" else "google_font_failed"
                    Toast.makeText(app, AppUi.text(app, text, label), Toast.LENGTH_LONG).show()
                }
                callbacks.forEach { it(ok) }
            }
        }, "google-font").start()
    }

    /** Pobranie i sprawdzenie (nagłówek sfnt, wczytanie) – wątek roboczy, blokuje. */
    private fun fetch(c: Context, label: String, target: File): Boolean {
        val r = FontsContract.fetchFonts(c, null, FontRequest(GmsFonts.AUTHORITY, GmsFonts.PACKAGE, query(label), GmsFonts.certs(c)))
        if (r.statusCode != FontsContract.FontFamilyResult.STATUS_OK) return false
        val uri = r.fonts.firstOrNull { it.resultCode == FontsContract.Columns.RESULT_CODE_OK && !it.isItalic && it.weight == 400 }?.uri
            ?: return false
        val dir = target.parentFile ?: return false
        if (!dir.isDirectory && !dir.mkdirs()) return false
        val tmp = File(dir, target.name + ".part")
        val input = c.contentResolver.openInputStream(uri) ?: return false
        input.use { s -> tmp.outputStream().use { out -> s.copyTo(out, 16 * 1024) } }
        val head = ByteArray(4)
        val ok = tmp.length() in 12..CustomFonts.MAX_BYTES && tmp.inputStream().use { it.read(head) } == 4 &&
            CustomFonts.kind(head) != null &&
            (try { Typeface.createFromFile(tmp) } catch (e: RuntimeException) { null }).let { it != null && it !== Typeface.DEFAULT }
        if (!ok) { tmp.delete(); return false }
        synchronized(cache) { cache.remove(label) }
        return tmp.renameTo(target)
    }
}
