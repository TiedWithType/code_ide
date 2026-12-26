package com.code.ide.syntax

import android.content.res.AssetManager
import com.code.ide.util.Config
import java.io.DataInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

/**
 * Tryby składni w jednym pliku `assets/syntax/modes.bin` (AUD1-9, od 2.1.0): w APK kompresowany jako całość
 * (−88 KB względem 223 osobnych plików). Format (apply.py pack_modes): "CIDP", u8 wersja 1, u16 liczba wpisów,
 * wpisy (u16 długość nazwy, nazwa UTF-8, u32 przesunięcie, u32 długość), dane. Odczyt jednego trybu: nagłówek,
 * pominięcie danych do przesunięcia, strumień ograniczony do długości wpisu – nadal leniwie, bez całego pliku w pamięci.
 * Bez modes.bin (narzędzia, starsze APK) – zwykłe pliki `assets/syntax/modes/…`.
 */
object ModePack {
    const val PACK = Config.Assets.MODES
    private const val MAGIC = 0x43494450   // "CIDP"
    private const val MAX_NAME = 1000

    /** [path] względem `syntax/`, np. `modes/catalog`, `modes/java.xml`. */
    @JvmStatic
    @Throws(IOException::class)
    fun open(assets: AssetManager, path: String): InputStream =
        open({ name -> try { assets.open(name) } catch (e: IOException) { null } }, path)
            ?: throw java.io.FileNotFoundException("syntax/$path")

    /** Rdzeń bez Androida (testy hosta): [opener] zwraca strumień zasobu albo null. */
    @JvmStatic
    fun open(opener: (String) -> InputStream?, path: String): InputStream? {
        val pack = opener(PACK) ?: return opener("syntax/$path")
        val name = path.removePrefix("modes/")
        val input = DataInputStream(pack.buffered(16384))
        try {
            if (input.readInt() != MAGIC || input.readUnsignedByte() != 1) throw IOException("$PACK: zły format")
            val count = input.readUnsignedShort()
            var header = 7
            var found: Pair<Long, Int>? = null
            repeat(count) {
                val n = ByteArray(input.readUnsignedShort()).also { input.readFully(it) }
                val offset = input.readInt().toLong() and 0xffffffffL
                val length = input.readInt()
                header += 2 + n.size + 8
                if (found == null && String(n, Charsets.UTF_8) == name) found = offset to length
            }
            val (offset, length) = found ?: run { input.close(); return null }
            skipFully(input, offset)
            return Bounded(input, length)
        } catch (e: IOException) {
            input.close(); throw e
        }
    }

    /**
     * Nagłówek paczki: nazwy i długości wpisów; dalej w [input] są ich dane, po kolei i bez przerw. Paczka może pochodzić z internetu
     * (pack.bin rozszerzenia), więc każda liczba jest sprawdzana, zanim posłuży jako rozmiar.
     */
    @Throws(IOException::class)
    fun header(input: DataInputStream, maxEntries: Int = 0xFFFF): List<Pair<String, Int>> {
        if (input.readInt() != MAGIC || input.readUnsignedByte() != 1) throw IOException("pack: zły format")
        val count = input.readUnsignedShort()
        if (count > maxEntries) throw IOException("pack: $count")
        var end = 0L
        return List(count) {
            val n = input.readUnsignedShort()
            if (n > MAX_NAME) throw IOException("pack: nazwa $n")
            val name = String(ByteArray(n).also { input.readFully(it) }, Charsets.UTF_8)
            val offset = input.readInt(); val length = input.readInt()
            if (length < 0 || offset.toLong() != end) throw IOException("pack: $name")
            end += length
            name to length
        }
    }

    /** Cała paczka (np. assets/extensions.bin, help.bin): nazwa → dane, w kolejności wpisów. */
    @JvmStatic
    @Throws(IOException::class)
    fun readAll(stream: InputStream): LinkedHashMap<String, ByteArray> = DataInputStream(stream.buffered()).use { input ->
        header(input).associateTo(LinkedHashMap()) { (name, length) -> name to ByteArray(length).also { input.readFully(it) } }
    }

    private fun skipFully(input: InputStream, n: Long) {
        var left = n
        while (left > 0) {
            val k = input.skip(left)
            if (k > 0) left -= k else if (input.read() < 0) throw IOException("$PACK: koniec danych") else left--
        }
    }

    private class Bounded(input: InputStream, private var left: Int) : FilterInputStream(input) {
        override fun read(): Int = if (left <= 0) -1 else super.read().also { if (it >= 0) left-- }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = super.read(b, off, minOf(len, left))
            if (n > 0) left -= n
            return n
        }
        override fun skip(n: Long): Long = super.skip(minOf(n, left.toLong())).also { left -= it.toInt() }
        override fun available(): Int = minOf(super.available(), left)
        override fun markSupported() = false
    }
}
