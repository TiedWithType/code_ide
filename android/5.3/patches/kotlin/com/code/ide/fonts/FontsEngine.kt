package com.code.ide.fonts

import android.content.Context
import android.graphics.Typeface
import com.code.ide.util.Prefs

/** Editor font names as stored in preferences. */
object FontTypes {
    @JvmField val DroidSans = "System Default"
}

object FontsEngine {
    /**
     * Czcionka motywu (GFONT1): pierwsza dostępna z listy `fonts` w kolejności listy (wybór w edytorze motywu przesuwa wpis
     * na początek). Wpis `google:<Rodzina>[:<grubość>[:italic]]` (albo `nerdfonts:`) – po pobraniu (niepobrane przed pierwszą dostępną są pobierane
     * w tle, a [onReady] wywoła się po pobraniu, by zastosować motyw ponownie); wpis lokalny – nazwa z rozszerzenia
     * („DM Mono”, także „DM Mono.ttf”). Żadna niedostępna → null (czcionka edytora).
     */
    @JvmStatic
    fun themeTypeface(context: Context, fonts: List<String>, onReady: (() -> Unit)? = null): Typeface? {
        if (fonts.isEmpty() || com.code.ide.theme.ThemeFonts.usesEditorFont(fonts)) return null   // TFONT1: „Przywróć domyślną”
        fun local(f: String): Typeface? = resolve(context, f) ?: f.substringBeforeLast('.').takeIf { it != f }?.let { resolve(context, it) }
        // kolejność listy decyduje (wybór w edytorze motywu przesuwa wpis na początek); niepobrane czcionki Google przed
        // pierwszą dostępną są pobierane w tle i po pobraniu [onReady] stosuje motyw ponownie
        val pending = ArrayList<GoogleFonts.Spec>()
        for (f in fonts) {
            val spec = spec(context, f)
            if (spec != null) { GoogleFonts.typeface(context, spec)?.let { return it }; pending.add(spec); continue }
            local(f)?.let { face ->
                if (onReady != null && pending.isNotEmpty()) GoogleFonts.requestAny(context, pending, onReady)
                return face
            }
        }
        if (onReady != null && pending.isNotEmpty()) GoogleFonts.requestAny(context, pending, onReady)
        return null
    }

    /** Wartość ustawienia `fontFace`. */
    @JvmStatic
    fun selected(context: Context): String =
        Prefs.of(context).getString("fontFace", null) ?: FontTypes.DroidSans

    /** Plik czcionki rozszerzenia, wpis `google:…` albo null (inna czcionka). */
    private fun extensionSource(context: Context, name: String): Any? = when {
        name == FontTypes.DroidSans -> null
        name.startsWith(com.code.ide.extension.ExtensionsEngine.PREFIX) -> com.code.ide.extension.ExtensionsEngine.fontSource(context, name)
        else -> com.code.ide.extension.ExtensionsEngine.fontNamed(context, name)?.let { com.code.ide.extension.ExtensionsEngine.fontSource(context, it) }
    }

    /** Czcionka Google do pobrania dla nazwy z ustawień albo wpisu motywu; null, gdy to zwykła czcionka. */
    @JvmStatic
    fun spec(context: Context, name: String?): GoogleFonts.Spec? {
        if (name == null) return null
        if (GoogleFonts.remote(name)) return GoogleFonts.parse(name)
        return (extensionSource(context, name) as? String)?.let { GoogleFonts.parse(it) }
    }

    /** Czcionka z rozszerzenia o tej nazwie albo null, gdy nie istnieje lub jest niepobrana. */
    @JvmStatic
    fun resolve(context: Context, name: String?): Typeface? {
        if (name == null) return null
        spec(context, name)?.let { return GoogleFonts.typeface(context, it) }
        return (extensionSource(context, name) as? java.io.File)?.let { CustomFonts.typeface(context, it, name) }
    }

    @JvmStatic
    fun getTypeface(context: Context, name: String?): Typeface = resolve(context, name) ?: Typeface.MONOSPACE

    const val SIZE_KEY = "fontSize"
    const val SIZE_DEFAULT = "14"
    const val SIZE_MIN = 4
    const val SIZE_MAX = 72

    /** Rozmiar czcionki edytora w sp (dziesiętnie, 4–72). */
    @JvmStatic
    fun textSizeSp(context: Context): Float =
        sizeSp(Prefs.of(context).getString(SIZE_KEY, SIZE_DEFAULT))

    /** Rozmiar w sp z ustawienia (dziesiętnie, przycięty do [SIZE_MIN]–[SIZE_MAX]; niepoprawny = domyślny). */
    @JvmStatic
    fun sizeSp(raw: String?): Float =
        (raw?.trim()?.toIntOrNull() ?: SIZE_DEFAULT.toInt()).coerceIn(SIZE_MIN, SIZE_MAX).toFloat()
}
