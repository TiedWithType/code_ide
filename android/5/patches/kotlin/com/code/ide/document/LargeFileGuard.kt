package com.code.ide.document

import com.code.ide.ui.Notice
import android.content.Context
import com.code.ide.util.Prefs
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Locale
import com.code.ide.compat.ChunkedCharSequence
import com.code.ide.ui.AppUi

/** Odczyt plików z kontrolą pamięci; końce linii CR/CRLF zamieniane na LF. */
object LargeFileGuard {
    /**
     * BUF3: wolna sterta ≥ FACTOR × rozmiar. Po BUF3 tekst jest w pamięci raz (ChunkedCharSequence współdzielony przez
     * Document i PieceTableEditable, 2 B/znak), do tego indeks linii, układ TextView, spany, cofanie i chwilowe kopie
     * (szukanie, zapis) – 6× z zapasem.
     */
    internal const val FACTOR = 6
    /** Własny edytor układa tylko widoczne wiersze, więc zwykle ogranicza go wcześniej pamięć ([FACTOR]). */
    internal const val HARD_CAP = 32L * 1024 * 1024
    /** Dawny edytor: układ TextView dużego pliku na wątku UI trwa zbyt długo. */
    internal const val OLD_CAP = 1L * 1024 * 1024

    private fun cap(context: Context?) =
        if (context == null || Prefs.of(context).getBoolean(com.code.ide.editor.EditorController.NEW, true)) HARD_CAP else OLD_CAP

    class TooBigException(message: String) : IOException(message)

    @JvmStatic
    @Throws(IOException::class)
    fun readSequence(context: Context, input: InputStream, length: Long, charset: String): ChunkedCharSequence =
        readSequence(context, input, length, charset, false)

    /** Reader; [strict] zgłasza błędne bajty (MalformedInputException) zamiast wstawiać U+FFFD. */
    @JvmStatic
    fun reader(input: InputStream, charset: String, strict: Boolean): InputStreamReader =
        if (!strict) InputStreamReader(input, charset)
        else InputStreamReader(input, java.nio.charset.Charset.forName(charset).newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT))

    /** [strict]: błędna sekwencja bajtów → MalformedInputException (wykrywanie UTF-8 w jednym czytaniu, CR2); [breaks] liczy końce linii (EOL1). */
    @JvmStatic
    @Throws(IOException::class)
    fun readSequence(context: Context?, input: InputStream, length: Long, charset: String, strict: Boolean,
                     breaks: LineBreaks? = null): ChunkedCharSequence {
        var reader: InputStreamReader? = null
        try {
            check(context, length)
            reader = reader(input, charset, strict)
            val out = ChunkedCharSequence.Builder()
            val buf = CharArray(8192)
            val tmp = CharArray(8193)   // +1: zaległy LF po CR z poprzedniego bloku
            var cr = false
            var lfs = 0; var crlfs = 0; var crs = 0
            while (true) {
                val n = reader.read(buf)
                if (n == -1) break
                // BUF3: blokowo; CR/CRLF → LF w buforze pośrednim (bez dopisywania po znaku)
                var k = 0
                for (i in 0 until n) {
                    val c = buf[i]
                    if (cr) {
                        tmp[k++] = '\n'
                        cr = false
                        if (c == '\n') { crlfs++; continue }
                        crs++
                    }
                    if (c == '\r') cr = true else { if (c == '\n') lfs++; tmp[k++] = c }
                }
                out.append(tmp, 0, k)
            }
            if (cr) { out.append('\n'); crs++ }
            breaks?.run { lf = lfs; crlf = crlfs; this.cr = crs }
            return out.build()
        } catch (e: OutOfMemoryError) {
            throw tooBig(context, length)
        } finally {
            try { (reader ?: input).close() } catch (e: IOException) {}
        }
    }

    @JvmStatic
    @Throws(TooBigException::class)
    internal fun check(context: Context?, length: Long) {
        if (length > cap(context)) throw tooBig(context, length)
        val need = FACTOR * length
        if (need > available()) {
            System.gc()
            if (need > available()) throw tooBig(context, length)
        }
    }

    internal fun maxFileSize(context: Context? = null): Long = minOf(cap(context), maxOf(0L, available() / FACTOR))

    private fun available(): Long {
        val r = Runtime.getRuntime()
        return r.maxMemory() - (r.totalMemory() - r.freeMemory())
    }

    private fun tooBig(context: Context?, length: Long): TooBigException {
        val size = mb(length)
        val max = mb(maxFileSize(context))
        val text = if (context != null) AppUi.text(context, "large_file_too_big", size, max)
        else "The file ($size) is too large for the editor (about $max can be opened)."
        return TooBigException(text)
    }

    internal fun mb(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / 1048576.0)

    @JvmStatic
    fun report(context: Context, e: Exception, fallback: String) {
        if (e is TooBigException) Notice.show(context, e.message.orEmpty())
        else Notice.show(context, fallback)
    }
}
