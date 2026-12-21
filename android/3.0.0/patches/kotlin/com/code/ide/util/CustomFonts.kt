package com.code.ide.util

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.preference.PreferenceManager
import android.provider.OpenableColumns
import java.io.File

/**
 * Własne czcionki edytora: pliki TTF/OTF/TTC w `files/fonts` (do [MAX_FILES] plików po najwyżej [MAX_BYTES]). Wartość
 * ustawienia `fontFace` to [PREFIX] + nazwa pliku. Plik trafia do katalogu dopiero po sprawdzeniu: rozmiar, nagłówek
 * (WOFF/WOFF2 Android nie wczytuje) i faktyczne wczytanie przez [Typeface.createFromFile] – przy niepoprawnym pliku
 * zwraca ono [Typeface.DEFAULT]. Wczytanie fontu to parsowanie natywne, więc przed nim zapisywany jest znacznik: jeśli
 * proces padł w trakcie, następne uruchomienie usuwa winowajcę i wraca do czcionki domyślnej zamiast się zapętlić.
 */
object CustomFonts {
    const val PREFIX = "custom:"
    const val MAX_FILES = 10
    const val MAX_BYTES = 5L * 1024 * 1024
    private const val DIR = "fonts"
    private const val TMP = ".import.tmp"
    private const val GUARD = "custom_fonts_guard"
    private const val FONT_PREF = "fontFace"

    enum class Error { READ, TOO_BIG, WOFF, FORMAT, LIMIT }

    /** Wynik dodania: [file] (nazwa pliku w katalogu) albo [error]. */
    class Result(val file: String?, val error: Error?)

    private val cache = HashMap<String, Typeface>()

    fun dir(context: Context) = File(context.filesDir, DIR)

    /** Nazwy plików własnych czcionek (alfabetycznie, bez rozróżniania wielkości liter). */
    fun list(context: Context): List<String> {
        recover(context)
        return dir(context).listFiles { f -> f.isFile && extension(f.name) in EXTENSIONS }
            ?.map { it.name }?.sortedBy { it.lowercase() }?.take(MAX_FILES).orEmpty()
    }

    private val EXTENSIONS = setOf("ttf", "otf", "ttc")

    private fun extension(name: String) = name.substringAfterLast('.', "").lowercase()

    /** Nazwa do wyświetlenia: plik bez rozszerzenia. */
    @JvmStatic
    fun label(file: String): String = file.substringBeforeLast('.')

    /** Nazwa pliku z nazwy wyświetlanej: litery, cyfry, spacja, `_ - .` (bez ukośników i `..`), do 48 znaków. */
    @JvmStatic
    fun sanitize(raw: String?): String =
        (raw ?: "").replace(Regex("[^\\p{L}\\p{N} _.-]"), "").replace(Regex("\\.{2,}"), ".").trim().trim('.').take(48).trim()
            .ifEmpty { "font" }

    /** Rozszerzenie wg nagłówka pliku (`ttf`, `otf`, `ttc`) albo null, gdy to nie font sfnt. */
    @JvmStatic
    fun kind(head: ByteArray): String? {
        if (head.size < 4) return null
        val tag = String(head, 0, 4, Charsets.ISO_8859_1)
        return when {
            head[0].toInt() == 0 && head[1].toInt() == 1 && head[2].toInt() == 0 && head[3].toInt() == 0 -> "ttf"
            tag == "true" -> "ttf"
            tag == "OTTO" -> "otf"
            tag == "ttcf" -> "ttc"
            else -> null
        }
    }

    private fun fontName(f: File): String? = try {
        if (f.length() in 12..MAX_BYTES) nameOf(f.readBytes()) else null
    } catch (e: java.io.IOException) { null }

    /**
     * Nazwa czcionki z tabeli `name` (sfnt; w kolekcji TTC – pierwsza czcionka): pełna nazwa (nameID 4, bez końcówki „ Regular”), a bez
     * niej rodzina (nameID 1). Kolejność platform: Windows (3) po angielsku, Windows, Unicode (0), Mac Roman (1). Null przy błędzie.
     */
    @JvmStatic
    fun nameOf(b: ByteArray): String? {
        fun u16(o: Int) = if (o < 0 || o + 2 > b.size) -1 else ((b[o].toInt() and 0xff) shl 8) or (b[o + 1].toInt() and 0xff)
        fun u32(o: Int): Long = if (o < 0 || o + 4 > b.size) -1 else (u16(o).toLong() shl 16) or u16(o + 2).toLong()
        var font = 0
        if (b.size >= 16 && String(b, 0, 4, Charsets.ISO_8859_1) == "ttcf") font = u32(12).takeIf { it in 0..Int.MAX_VALUE }?.toInt() ?: return null
        val tables = u16(font + 4)
        if (tables <= 0) return null
        var name = -1
        for (i in 0 until tables) {
            val r = font + 12 + i * 16
            if (r + 16 > b.size) return null
            if (String(b, r, 4, Charsets.ISO_8859_1) == "name") { name = u32(r + 8).takeIf { it in 0 until b.size }?.toInt() ?: return null; break }
        }
        if (name < 0) return null
        val count = u16(name + 2)
        val strings = name + u16(name + 4)
        if (count <= 0) return null
        var best: String? = null
        var bestRank = Int.MAX_VALUE
        for (i in 0 until count) {
            val r = name + 6 + i * 12
            if (r + 12 > b.size) break
            val platform = u16(r); val encoding = u16(r + 2); val lang = u16(r + 4); val id = u16(r + 6)
            val len = u16(r + 8); val off = strings + u16(r + 10)
            if (id != 4 && id != 1 || len <= 0 || off + len > b.size) continue
            val p = when {
                platform == 3 && (encoding == 1 || encoding == 10) && lang == 0x409 -> 0
                platform == 3 && (encoding == 1 || encoding == 10) -> 1
                platform == 0 -> 2
                platform == 1 && encoding == 0 -> 3
                else -> continue
            }
            val rank = (if (id == 4) 0 else 10) + p
            if (rank >= bestRank) continue
            val text = (if (platform == 1) String(b, off, len, Charsets.ISO_8859_1) else String(b, off, len and 1.inv(), Charsets.UTF_16BE))
                .replace(Regex("[\\p{Cntrl}\\x{FFFD}]"), "").trim()
            if (text.isNotEmpty()) { best = text; bestRank = rank }
        }
        return best?.removeSuffix(" Regular")?.trim()?.ifEmpty { null }
    }

    /** WOFF i WOFF2 – popularne w sieci, ale Android ich nie wczytuje. */
    @JvmStatic
    fun isWoff(head: ByteArray): Boolean =
        head.size >= 4 && String(head, 0, 4, Charsets.ISO_8859_1).let { it == "wOFF" || it == "wOF2" }

    private fun displayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    } catch (e: Exception) { null }

    /** Dodaje czcionkę wybraną przez użytkownika (SAF). Blokuje – wołać poza głównym wątkiem. */
    @Synchronized fun import(context: Context, uri: Uri): Result {
        recover(context)
        val d = dir(context)
        if (!d.isDirectory && !d.mkdirs()) return Result(null, Error.READ)
        val tmp = File(d, TMP)
        try {
            val input = context.contentResolver.openInputStream(uri) ?: return Result(null, Error.READ)
            input.use { s ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val n = s.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) return Result(null, Error.TOO_BIG)
                        out.write(buf, 0, n)
                    }
                }
            }
            // FONT1: nazwa zapisana w pliku czcionki (tabela `name`), nazwa pliku tylko jako zapas
            val base = sanitize(fontName(tmp) ?: displayName(context, uri)?.substringBeforeLast('.'))
            val existing = list(context)
            if (existing.none { label(it).equals(base, ignoreCase = true) } && existing.size >= MAX_FILES) return Result(null, Error.LIMIT)
            return commit(context, d, tmp, base)
        } catch (e: java.io.IOException) {
            return Result(null, Error.READ)
        } catch (e: SecurityException) {
            return Result(null, Error.READ)
        } finally {
            tmp.delete()
        }
    }

    /** Sprawdza plik tymczasowy (nagłówek, wczytanie) i zastępuje czcionkę o tej samej nazwie; wspólne dla SAF i paczki motywu. */
    private fun commit(context: Context, d: File, tmp: File, base: String): Result {
        val head = ByteArray(4)
        val read = tmp.inputStream().use { it.read(head) }
        if (read < 4) return Result(null, Error.FORMAT)
        val ext = kind(head) ?: return Result(null, if (isWoff(head)) Error.WOFF else Error.FORMAT)
        if (load(context, tmp, TMP) == null) return Result(null, Error.FORMAT)
        val target = File(d, "$base.$ext")
        for (other in d.listFiles().orEmpty()) {   // ta sama nazwa w innym rozszerzeniu = wymiana
            if (other != tmp && other.isFile && label(other.name).equals(base, ignoreCase = true)) other.delete()
        }
        if (!tmp.renameTo(target)) return Result(null, Error.READ)
        synchronized(cache) { cache.clear() }
        return Result(target.name, null)
    }

    /** Dodaje czcionkę z bajtów (paczka motywu); nazwa pliku decyduje o nazwie czcionki. */
    @Synchronized fun importBytes(context: Context, fileName: String, data: ByteArray): Result {
        recover(context)
        if (data.size > MAX_BYTES) return Result(null, Error.TOO_BIG)
        val d = dir(context)
        if (!d.isDirectory && !d.mkdirs()) return Result(null, Error.READ)
        val base = sanitize(fileName.substringBeforeLast('.'))
        val existing = list(context)
        if (existing.none { label(it).equals(base, ignoreCase = true) } && existing.size >= MAX_FILES) return Result(null, Error.LIMIT)
        val tmp = File(d, TMP)
        return try {
            tmp.writeBytes(data)
            commit(context, d, tmp, base)
        } catch (e: java.io.IOException) {
            Result(null, Error.READ)
        } finally {
            tmp.delete()
        }
    }

    fun remove(context: Context, file: String): Boolean {
        if (!safeName(file)) return false
        synchronized(cache) { cache.clear() }
        val ok = File(dir(context), file).delete()
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        if (prefs.getString(FONT_PREF, null) == PREFIX + file) prefs.edit().putString(FONT_PREF, FontTypes.DroidSans).apply()
        return ok
    }

    private fun safeName(file: String) = file.isNotEmpty() && '/' !in file && '\\' !in file && !file.startsWith(".")

    /** Czcionka z pliku albo null (brak, za duży, uszkodzony). Wynik w pamięci podręcznej do zmiany pliku. */
    fun typeface(context: Context, file: String): Typeface? {
        recover(context)
        if (!safeName(file)) return null
        val f = File(dir(context), file)
        if (!f.isFile || f.length() > MAX_BYTES || extension(file) !in EXTENSIONS) return null
        val key = file + ":" + f.lastModified()
        synchronized(cache) { cache[key]?.let { return it } }
        val face = load(context, f, file) ?: return null
        synchronized(cache) { cache[key] = face }
        return face
    }

    /** Czcionka wczytana przez system albo null (z znacznikiem na czas wczytania; niepoprawny plik daje Typeface.DEFAULT). */
    private fun load(context: Context, f: File, name: String): Typeface? {
        val prefs = context.getSharedPreferences(GUARD, 0)
        prefs.edit().putString("loading", name).commit()
        val face = try { Typeface.createFromFile(f) } catch (e: Exception) { null }
        prefs.edit().remove("loading").commit()
        return face?.takeIf { it !== Typeface.DEFAULT }
    }

    /** Poprzednie wczytanie czcionki nie skończyło się (awaria): plik trafia do usunięcia, wybór wraca do domyślnej. */
    private val guardLock = Any()   // osobna blokada: import (długi odczyt z SAF) nie może blokować wątku UI przy typeface()

    private fun recover(context: Context) = synchronized(guardLock) {
        val prefs = context.getSharedPreferences(GUARD, 0)
        val name = prefs.getString("loading", null) ?: return@synchronized
        prefs.edit().remove("loading").commit()
        if (name == TMP) File(dir(context), TMP).delete() else remove(context, name)
    }
}
