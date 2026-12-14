package com.code.ide.document

import android.content.Context
import android.preference.PreferenceManager
import java.io.IOException
import java.io.Writer
import com.code.ide.compat.PieceTable

/** Zapis dokumentu strumieniowo (bez budowania całego Stringa) z wybranymi końcami linii. */
object DocumentStreamWriter {
    private const val CHUNK = 8192

    @JvmStatic
    @Throws(IOException::class)
    fun write(text: PieceTable, writer: Writer, context: Context) {
        @Suppress("DEPRECATION")
        write(text, writer, PreferenceManager.getDefaultSharedPreferences(context).getString("lineBreak", "linux"))
    }

    /**
     * 2026.12.13: „mac” zapisuje CR. Wcześniej zapisywane było LF+CR (odziedziczone po oryginale),
     * co przy ponownym odczycie dawało pustą linię po każdej linii.
     */
    @JvmStatic
    @Throws(IOException::class)
    fun write(text: CharSequence, writer: Writer, lineBreak: String?) {
        val eol = when (lineBreak) { "windows" -> "\r\n"; "mac" -> "\r"; else -> null }
        val buf = CharArray(CHUNK)
        val length = text.length
        var pos = 0
        while (pos < length) {
            val n = minOf(CHUNK, length - pos)
            if (text is PieceTable) text.getChars(pos, pos + n, buf, 0)
            else for (i in 0 until n) buf[i] = text[pos + i]
            if (eol == null) {
                writer.write(buf, 0, n)
            } else {
                var run = 0
                for (i in 0 until n) {
                    if (buf[i] == '\n') {
                        writer.write(buf, run, i - run)
                        writer.write(eol)
                        run = i + 1
                    }
                }
                writer.write(buf, run, n - run)
            }
            pos += n
        }
    }
}
