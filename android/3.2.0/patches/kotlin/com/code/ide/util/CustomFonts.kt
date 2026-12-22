package com.code.ide.util

import android.content.Context
import android.graphics.Typeface
import android.preference.PreferenceManager
import java.io.File

/**
 * Pliki czcionek spoza APK: z pluginów i zaimportowane w 2.x (`files/fonts`; nowych tam nie przybywa), wartość ustawienia `fontFace`
 * to [PREFIX] + nazwa pliku. Czcionka jest przyjmowana po sprawdzeniu nagłówka i faktycznym wczytaniu przez
 * [Typeface.createFromFile] – przy niepoprawnym pliku zwraca ono [Typeface.DEFAULT]. Wczytanie to parsowanie natywne, więc przed
 * nim zapisywany jest znacznik: jeśli proces padł w trakcie, następne uruchomienie usuwa winowajcę (plugin wyłącza) i wraca do
 * czcionki domyślnej zamiast się zapętlić.
 */
object CustomFonts {
    const val PREFIX = "custom:"
    const val MAX_FILES = 10
    const val MAX_BYTES = 5L * 1024 * 1024
    private const val DIR = "fonts"
    private const val TMP = ".import.tmp"
    private const val GUARD = "custom_fonts_guard"
    private const val FONT_PREF = "fontFace"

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

    /** Plik czcionki instalowanego pluginu: nagłówek i próbne wczytanie. */
    fun valid(context: Context, f: File): Boolean {
        val head = ByteArray(4)
        return f.length() in 12..MAX_BYTES && f.inputStream().use { it.read(head) } == 4 && kind(head) != null && load(context, f, TMP) != null
    }

    /** Czcionka z pluginu; [ref] – klucz pamięci podręcznej i winowajca w razie awarii wczytania. */
    fun typeface(context: Context, f: File, ref: String): Typeface? {
        recover(context)
        val key = f.path + ":" + f.lastModified()
        synchronized(cache) { cache[key]?.let { return it } }
        if (!f.isFile || f.length() > MAX_BYTES) return null
        return load(context, f, ref)?.also { synchronized(cache) { cache[key] = it } }
    }

    /** Czcionka Google: jak [load], z obsługą poprzedniej awarii. */
    internal fun guarded(context: Context, f: File, name: String): Typeface? = load(context, f, name)

    /** Czcionka wczytana przez system albo null (z znacznikiem na czas wczytania; niepoprawny plik daje Typeface.DEFAULT). */
    private fun load(context: Context, f: File, name: String): Typeface? {
        recover(context)   // przed własnym znacznikiem
        val prefs = context.getSharedPreferences(GUARD, 0)
        prefs.edit().putString("loading", name).commit()
        val face = try { Typeface.createFromFile(f) } catch (e: Exception) { null }
        prefs.edit().remove("loading").commit()
        return face?.takeIf { it !== Typeface.DEFAULT }
    }

    private val guardLock = Any()
    private var recovered = false

    /**
     * Poprzednie wczytanie czcionki nie skończyło się (awaria): plik trafia do usunięcia, wybór wraca do domyślnej.
     * Raz na proces, przed pierwszym wczytaniem: późniejszy znacznik to czcionka wczytywana właśnie w innym wątku (pobieranie), a nie awaria.
     */
    private fun recover(context: Context) = synchronized(guardLock) {
        if (recovered) return@synchronized
        recovered = true
        val prefs = context.getSharedPreferences(GUARD, 0)
        val name = prefs.getString("loading", null) ?: return@synchronized
        prefs.edit().remove("loading").commit()
        val plugin = com.code.ide.plugin.Plugins.parseRef(name)
        when {
            plugin != null -> try {   // plik jest częścią pluginu: wyłączamy cały
                com.code.ide.plugin.Plugins.setEnabled(context, plugin.first, false)
            } catch (e: java.io.IOException) { AppLog.e("CodeIDE", "czcionka pluginu", e) }
            name.startsWith(GoogleFonts.DIR + "/") && ".." !in name -> File(context.filesDir, name).delete()
            name == TMP -> File(dir(context), TMP).delete()
            else -> remove(context, name)
        }
    }
}
