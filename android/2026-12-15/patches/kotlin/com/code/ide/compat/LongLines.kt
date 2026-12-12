package com.code.ide.compat

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.aor.droidedit.highlighting.base.Segment
import com.aor.droidedit.highlighting.syntax.TokenHandler
import com.aor.droidedit.highlighting.syntax.TokenMarker
import java.io.IOException
import java.io.InputStream

/**
 * Bardzo długie linie (np. zminifikowany JSON w jednej linii).
 * - Nie są kolorowane: każdy token to jeden span, a każdy span przelicza układ całego akapitu w edytorze.
 * - JSON z linią dłuższą niż [MAX_HIGHLIGHT] jest przy wczytywaniu formatowany (JsonFormat): edytor Androida
 *   nie radzi sobie z akapitem o milionach znaków (zawieszanie przy ruchu kursora, awaria przy kilku MB).
 */
object LongLines {
    const val MAX_HIGHLIGHT = 10_000
    const val INDENT = "  "

    @JvmStatic
    fun markTokens(marker: TokenMarker, context: TokenMarker.LineContext?, handler: TokenHandler, line: Segment): TokenMarker.LineContext? =
        if (line.count > MAX_HIGHLIGHT) context else marker.markTokens(context, handler, line)

    /** Zamiennik LargeFileGuard.readSequence w Document.load. */
    @JvmStatic
    @Throws(IOException::class)
    fun read(context: Context, input: InputStream, length: Long, charset: String): CharSequence {
        val text = LargeFileGuard.readSequence(context, input, length, charset)
        val formatted = formatJson(text) ?: return text
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, AppUi.text(context, "long_line_json_formatted"), Toast.LENGTH_LONG).show()
        }
        return formatted
    }

    /** Sformatowany JSON albo null, gdy tekst nie ma długiej linii, nie jest JSON-em lub brakuje pamięci. */
    internal fun formatJson(text: CharSequence): CharSequence? {
        if (!JsonFormat.longestLine(text, MAX_HIGHLIGHT) || !JsonFormat.valid(text)) return null
        return try {
            val b = ChunkedCharSequence.Builder()
            JsonFormat.format(text, INDENT) { b.append(it) }
            b.build()
        } catch (e: OutOfMemoryError) {
            null
        }
    }
}
