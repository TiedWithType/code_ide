package com.code.ide.fonts

import android.content.Context
import android.graphics.Typeface
import com.code.ide.util.AppLog
import java.io.File

/**
 * Pliki czcionek spoza APK (z rozszerzeń i pobrane). Czcionka jest przyjmowana po sprawdzeniu nagłówka i faktycznym wczytaniu przez
 * [Typeface.createFromFile] – przy niepoprawnym pliku zwraca ono [Typeface.DEFAULT]. Wczytanie to parsowanie natywne, więc przed
 * nim zapisywany jest znacznik: jeśli proces padł w trakcie, następne uruchomienie usuwa winowajcę (rozszerzenie wyłącza) i wraca do
 * czcionki domyślnej zamiast się zapętlić.
 */
object CustomFonts {
    const val MAX_BYTES = 5L * 1024 * 1024
    private const val TMP = ".import.tmp"
    private const val GUARD = "custom_fonts_guard"

    private val cache = HashMap<String, Typeface>()

    /** Rozszerzenie wg nagłówka pliku (`ttf`, `otf`, `ttc`) albo null, gdy to nie font sfnt. */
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

    /** Plik czcionki instalowanego rozszerzenia: nagłówek i próbne wczytanie. */
    fun valid(context: Context, f: File, max: Long = MAX_BYTES, name: String = TMP): Boolean {
        val head = ByteArray(4)
        return f.length() in 12..max && f.inputStream().use { it.read(head) } == 4 && kind(head) != null && load(context, f, name) != null
    }

    /** Czcionka z rozszerzenia; [ref] – klucz pamięci podręcznej i winowajca w razie awarii wczytania. */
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
        return synchronized(loadLock) {   // znacznik jest jeden, więc jedno wczytanie naraz
            prefs.edit().putString("loading", name).commit()
            val face = try { Typeface.createFromFile(f) } catch (e: Exception) { null }
            prefs.edit().remove("loading").commit()
            face?.takeIf { it !== Typeface.DEFAULT }
        }
    }

    private val guardLock = Any()
    private val loadLock = Any()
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
        val extension = com.code.ide.extension.ExtensionsEngine.parseRef(name)
        when {
            extension != null -> try {   // plik jest częścią rozszerzenia: wyłączamy cały
                com.code.ide.extension.ExtensionsEngine.setEnabled(context, extension.first, false)
            } catch (e: java.io.IOException) { AppLog.e("CodeIDE", "czcionka rozszerzenia", e) }
            name.startsWith(GoogleFonts.DIR + "/") && ".." !in name -> File(context.filesDir, name).delete()
        }
    }
}
