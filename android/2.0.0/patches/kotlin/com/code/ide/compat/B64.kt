package com.code.ide.compat

import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.zip.GZIPInputStream

/**
 * Zastępuje dawną kopię iharder `com.aor.droidedit.util.Base64` (6,9 tys. wierszy smali) tym samym zachowaniem dla
 * wywołań z aplikacji: `encodeBytes(byte[])` – standardowy alfabet, z dopełnieniem, bez łamania linii;
 * `decode(String)` – pomija białe znaki, a dane zaczynające się od nagłówka GZIP rozpakowuje (jak iharder bez DONT_GUNZIP).
 */
object B64 {
    @JvmStatic
    fun encodeBytes(source: ByteArray): String = java.util.Base64.getEncoder().encodeToString(source)

    @JvmStatic
    @Throws(IOException::class)
    fun decode(s: String): ByteArray {
        val bytes = try {
            java.util.Base64.getMimeDecoder().decode(s)
        } catch (e: IllegalArgumentException) {
            throw IOException("Bad Base64 input", e)
        }
        if (bytes.size >= 4 && (bytes[0].toInt() and 0xff) == 0x1f && (bytes[1].toInt() and 0xff) == 0x8b) {
            try {
                return GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
            } catch (e: IOException) {
                // jak iharder: niepoprawny GZIP → surowe bajty
            }
        }
        return bytes
    }
}
