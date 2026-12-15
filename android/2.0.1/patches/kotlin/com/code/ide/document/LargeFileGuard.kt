package com.code.ide.document

import android.content.Context
import android.widget.Toast
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Locale
import com.code.ide.compat.ChunkedCharSequence
import com.code.ide.ui.AppUi

/** Odczyt plików z kontrolą pamięci; końce linii CR/CRLF zamieniane na LF. */
object LargeFileGuard {
    internal const val FACTOR = 16
    /** Pliki > 1 MiB są odrzucane: edytor Androida nie radzi sobie z nimi płynnie (szczególnie z długimi liniami). */
    internal const val HARD_CAP = 1L * 1024 * 1024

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

    /** [strict]: błędna sekwencja bajtów → MalformedInputException (wykrywanie UTF-8 w jednym czytaniu, CR2). */
    @JvmStatic
    @Throws(IOException::class)
    fun readSequence(context: Context?, input: InputStream, length: Long, charset: String, strict: Boolean): ChunkedCharSequence {
        var reader: InputStreamReader? = null
        try {
            check(context, length)
            reader = reader(input, charset, strict)
            val out = ChunkedCharSequence.Builder()
            val buf = CharArray(8192)
            var cr = false
            while (true) {
                val n = reader.read(buf)
                if (n == -1) break
                for (i in 0 until n) {
                    val c = buf[i]
                    if (cr) {
                        out.append('\n')
                        cr = false
                        if (c == '\n') continue
                    }
                    if (c == '\r') cr = true else out.append(c)
                }
            }
            if (cr) out.append('\n')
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
        if (length > HARD_CAP) throw tooBig(context, length)
        val need = FACTOR * length
        if (need > available()) {
            System.gc()
            if (need > available()) throw tooBig(context, length)
        }
    }

    internal fun maxFileSize(): Long = minOf(HARD_CAP, maxOf(0L, available() / FACTOR))

    private fun available(): Long {
        val r = Runtime.getRuntime()
        return r.maxMemory() - (r.totalMemory() - r.freeMemory())
    }

    private fun tooBig(context: Context?, length: Long): TooBigException {
        val size = mb(length)
        val max = mb(maxFileSize())
        val text = if (context != null) AppUi.text(context, "large_file_too_big", size, max)
        else "The file ($size) is too large for the editor (about $max can be opened)."
        return TooBigException(text)
    }

    internal fun mb(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / 1048576.0)

    @JvmStatic
    fun report(context: Context, e: Exception, fallback: Int) {
        if (e is TooBigException) Toast.makeText(context, e.message, Toast.LENGTH_LONG).show()
        else Toast.makeText(context, fallback, Toast.LENGTH_SHORT).show()
    }
}
