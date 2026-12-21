package com.code.ide.storage

import android.app.Activity
import android.content.Intent
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * IMPORT1: jedno miejsce na wybór pliku (SAF), odczyt z limitem i zapis eksportu. Aktywność bez widoków; pochodne
 * (Preferences, ThemePreferences, SnippetListActivity) wołają [pickFile] / [createFile] i dostają wynik w [onPicked] /
 * [onCreated]; logika formatów zostaje w klasach domenowych. Odczyt i zapis idą w tle (wątek nie trzyma aktywności,
 * tylko applicationContext), wynik wraca na wątek interfejsu.
 */
abstract class FileTransferActivity : Activity() {

    /** Wybrano plik do importu (żądanie z [pickFile]). */
    protected open fun onPicked(request: Int, uri: Uri) {}

    /** Wybrano miejsce eksportu (żądanie z [createFile]). */
    protected open fun onCreated(request: Int, uri: Uri) {}

    /** Selektor zamknięty bez wyniku (anulowanie albo błąd) – miejsce na wyczyszczenie stanu oczekującego żądania. */
    protected open fun onTransferCancelled(request: Int) {}

    protected fun pickFile(request: Int, mimeTypes: Array<String>? = null): Boolean = start(request,
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").also {
            if (mimeTypes != null) it.putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
        })

    protected fun createFile(request: Int, title: String, mime: String = "application/json"): Boolean = start(request or CREATE,
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE, title))

    private fun start(request: Int, intent: Intent): Boolean = try {
        @Suppress("DEPRECATION") startActivityForResult(intent, request)
        true
    } catch (e: Exception) { false }   // brak selektora dokumentów

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        val create = requestCode and CREATE != 0   // rodzaj żądania w kodzie (bez stanu: przetrwa odtworzenie aktywności)
        val request = requestCode and CREATE.inv()
        if (resultCode != RESULT_OK || uri == null) { onTransferCancelled(request); return }
        if (create) onCreated(request, uri) else onPicked(request, uri)
    }

    /** Odczyt w tle z limitem [max] bajtów; [done] na wątku interfejsu (nie wołane, gdy ekran już zamknięty i [always] = false). */
    protected fun readAsync(uri: Uri, max: Int, always: Boolean = false, done: (Read) -> Unit) = readThen(uri, max, always, { it }, done)

    /** Jak [readAsync], ale [work] (np. walidacja) też idzie w tle; na wątek interfejsu wraca jego wynik. */
    protected fun <T> readThen(uri: Uri, max: Int, always: Boolean, work: (Read) -> T, done: (T) -> Unit) {
        val app = applicationContext
        Thread({
            val r = work(read({ app.contentResolver.openInputStream(uri) }, max))
            runOnUiThread { if (always || !(isFinishing || isDestroyed)) done(r) }
        }, "FileRead").start()
    }

    /** Zapis w tle; [done] dostaje true, gdy się udało (komunikat w aplikacji, także po zamknięciu ekranu). */
    protected fun writeAsync(uri: Uri, bytes: ByteArray, done: (Boolean) -> Unit) {
        val app = applicationContext
        Thread({
            val ok = try {
                UriBridge.openForWrite(app.contentResolver, uri)?.use { it.write(bytes); it.flush() } != null
            } catch (e: Throwable) { false }
            runOnUiThread { done(ok) }
        }, "FileWrite").start()
    }

    /** Wynik odczytu: [bytes] albo [tooBig] (plik większy niż limit) albo nic z tego = błąd odczytu. */
    class Read(@JvmField val bytes: ByteArray?, @JvmField val tooBig: Boolean)

    companion object {
        /** Bit kodu żądania oznaczający eksport (CREATE_DOCUMENT); kody pochodnych muszą być mniejsze niż 0x8000. */
        const val CREATE = 0x8000

        @JvmStatic fun read(open: () -> InputStream?, max: Int): Read = try {
            val s = open()
            if (s == null) Read(null, false) else s.use { in0 ->
                val b = readLimited(in0, max)
                Read(b, b == null)
            }
        } catch (e: Exception) { Read(null, false) }

        /** Bajty strumienia albo null, gdy dłuższy niż [max]. */
        @JvmStatic fun readLimited(s: InputStream, max: Int): ByteArray? {
            val buf = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            while (buf.size() <= max) {
                val n = s.read(chunk, 0, minOf(chunk.size, max + 1 - buf.size()))
                if (n < 0) break
                buf.write(chunk, 0, n)
            }
            return if (buf.size() > max) null else buf.toByteArray()
        }
    }
}
