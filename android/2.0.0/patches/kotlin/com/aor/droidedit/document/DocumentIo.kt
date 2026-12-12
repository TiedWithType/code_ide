package com.aor.droidedit.document

import com.aor.droidedit.document.Encoding.BOM
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.file.Files

/** Pure parts of Document I/O (host-tested): BOM detection and bytes, charset names, atomic file replace. */
object DocumentIo {
    /** BOM at the start of [head] ([n] bytes read); same order of checks as 1.0.0 (UTF-32 before UTF-16). */
    @JvmStatic
    fun detectBom(head: ByteArray, n: Int): BOM {
        fun at(i: Int, v: Int) = head[i] == v.toByte()
        return when {
            n >= 4 && at(0, 0) && at(1, 0) && at(2, 0xFE) && at(3, 0xFF) -> BOM.UTF_32_BE
            n >= 4 && at(0, 0xFF) && at(1, 0xFE) && at(2, 0) && at(3, 0) -> BOM.UTF_32_LE
            n >= 3 && at(0, 0xEF) && at(1, 0xBB) && at(2, 0xBF) -> BOM.UTF_8
            n >= 2 && at(0, 0xFE) && at(1, 0xFF) -> BOM.UTF_16_BE
            n >= 2 && at(0, 0xFF) && at(1, 0xFE) -> BOM.UTF_16_LE
            else -> BOM.NONE
        }
    }

    /**
     * Bytes written before the text. 2.0.0: UTF-32 BE is 00 00 FE FF (1.0.0 wrote 00 00 FF 00 – two writes went to
     * the same index – so such files did not reopen as UTF-32).
     */
    @JvmStatic
    fun bomBytes(bom: BOM): ByteArray = when (bom) {
        BOM.UTF_16_BE -> byteArrayOf(0xFE.toByte(), 0xFF.toByte())
        BOM.UTF_16_LE -> byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        BOM.UTF_8 -> byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        BOM.UTF_32_BE -> byteArrayOf(0, 0, 0xFE.toByte(), 0xFF.toByte())
        BOM.UTF_32_LE -> byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0, 0)
        BOM.NONE -> ByteArray(0)
    }

    /** Java and human encoding names forced by a BOM found on load (null: keep the chosen encoding). */
    @JvmStatic
    fun encodingFor(bom: BOM): Array<String>? = when (bom) {
        BOM.UTF_16_BE -> arrayOf("UnicodeBigUnmarked", "UTF-16-BE")
        BOM.UTF_16_LE -> arrayOf("UnicodeLittleUnmarked", "UTF-16-LE")
        BOM.UTF_32_BE -> arrayOf("UTF_32BE", "UTF-32-BE")
        BOM.UTF_32_LE -> arrayOf("UTF_32LE", "UTF-32-LE")
        BOM.UTF_8 -> arrayOf("UTF8", "UTF-8 (BOM)")
        BOM.NONE -> null
    }

    private val canonical = mapOf(
        "UnicodeBigUnmarked" to "UTF-16BE", "UnicodeLittleUnmarked" to "UTF-16LE",
        "UTF_32BE" to "UTF-32BE", "UTF_32LE" to "UTF-32LE", "UTF8" to "UTF-8", "Unicode" to "UTF-16",
        "ISO8859_1" to "ISO-8859-1", "ISO8859_2" to "ISO-8859-2", "ISO8859_5" to "ISO-8859-5",
        "ISO8859_7" to "ISO-8859-7", "Cp1250" to "windows-1250", "Cp1251" to "windows-1251",
        "Cp1252" to "windows-1252", "Cp1253" to "windows-1253", "MS874" to "x-IBM874", "ASCII" to "US-ASCII",
    )

    /** True when [input] is valid UTF-8 (strict decoder, streamed in 64 KiB chunks; an empty stream is valid). */
    @JvmStatic
    @Throws(IOException::class)
    fun isUtf8(input: InputStream): Boolean {
        val dec = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        val bytes = ByteBuffer.allocate(65536)
        val chars = CharBuffer.allocate(65536)
        while (true) {
            val n = input.read(bytes.array(), bytes.position(), bytes.remaining())
            val eof = n < 0
            if (!eof) bytes.position(bytes.position() + n)
            bytes.flip()
            while (true) {
                val r = dec.decode(bytes, chars, eof)
                if (r.isError) return false
                chars.clear()
                if (r.isUnderflow) break
            }
            bytes.compact()
            if (eof) {
                while (!dec.flush(chars).isUnderflow) chars.clear()
                return true
            }
        }
    }

    /**
     * 2.0.0 has no encoding choice: files are UTF-8 (UTF-16/32 only with a BOM). A file that is not valid UTF-8 is
     * shown with the Windows code page of the user's language and opened read-only, so saving cannot damage it.
     */
    @JvmStatic
    fun legacyEncoding(language: String): Array<String> = when (language) {
        "pl", "cs", "sk", "hu", "sl", "hr", "bs", "ro", "sq" -> arrayOf("Cp1250", "Windows-1250")
        "ru", "uk", "be", "bg", "sr", "mk" -> arrayOf("Cp1251", "Windows-1251")
        "el" -> arrayOf("Cp1253", "Windows-1253")
        else -> arrayOf("Cp1252", "Windows-1252")
    }

    private val unicode = setOf("UTF8", "Unicode", "UnicodeBigUnmarked", "UnicodeLittleUnmarked", "UTF_32BE", "UTF_32LE")

    /** Document in an encoding other than Unicode (legacy file, or a tab saved by 1.x): read-only. */
    @JvmStatic
    fun isLegacy(javaName: String?): Boolean = javaName != null && javaName !in unicode

    /** Name usable with the runtime's charsets: the stored Java name, else its standard alias (Android/ICU lacks some). */
    @JvmStatic
    fun charsetName(javaName: String): String {
        val supported = try { Charset.isSupported(javaName) } catch (e: Exception) { false }
        return if (supported) javaName else canonical[javaName] ?: javaName
    }

    /**
     * Replaces [target] atomically: writes "name.codeide-save" next to it, fsync, rename. Falls back to writing the
     * file in place when the folder does not allow a new file or the rename fails (some storage providers), and
     * for symbolic links (a rename would replace the link, not the file it points to).
     */
    @JvmStatic
    @Throws(IOException::class)
    fun writeAtomically(target: File, body: (OutputStream) -> Unit) {
        val temp = File(target.parentFile, target.name + ".codeide-save")
        val direct = try { Files.isSymbolicLink(target.toPath()) } catch (e: Exception) { true }
        if (!direct) {
            // only a temp file that cannot be created leads to the in-place write; a failing body must not
            // truncate the target, so its exception propagates
            val out = try { FileOutputStream(temp) } catch (e: IOException) { null }
            if (out != null) {
                try {
                    out.use {
                        body(it)
                        it.flush()
                        it.fd.sync()
                    }
                    if (temp.renameTo(target)) return
                } finally {
                    if (temp.exists()) temp.delete()
                }
            }
        }
        FileOutputStream(target).use { out ->
            body(out)
            out.flush()
            try { out.fd.sync() } catch (e: IOException) {}
        }
    }
}
