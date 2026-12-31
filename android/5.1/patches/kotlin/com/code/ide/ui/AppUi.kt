package com.code.ide.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.TextView

/** Wspólne elementy wyglądu: czcionka aplikacji (Quicksand), okna dialogowe, napisy po nazwie zasobu. */
object AppUi {
    private var font: Typeface? = null

    /** Kolor przycisku destrukcyjnego: Material 3, rola „error” w ciemnym schemacie. */
    const val ERROR = 0xFFF2B8B5.toInt()
    /** Tekst na tle [ERROR] (rola onError ciemnego schematu M3) – czytelny także w jasnym motywie. */
    const val ON_ERROR = 0xFF601410.toInt()
    /** Linia podziału i obrys pól kodu (szary, półprzezroczysty – czytelny na jasnym i ciemnym tle). */
    const val DIVIDER = 0x33808080
    /** Obrys karty motywu i fala dotyku na niej (tło karty ma kolor motywu). */
    const val CARD_FRAME = 0x33FFFFFF
    /** NEUTRAL-BG: tła stałe, jak app_background w zasobach: `system_neutral*` przy żywej palecie systemu mają odcień. Kolor systemu ma tylko akcent i tekst. */
    const val BACK = 0xFF1B1B1B.toInt()
    const val CARD = 0xFF303030.toInt()
    const val CARD_HIGH = 0xFF474747.toInt()
    const val CARD_ON = 0xFF5E5E5E.toInt()

    /** Promień zaokrągleń jak w polach tekstowych (6 dp) – karty, pola kodu, paski. */
    @JvmStatic
    fun radius(c: Context): Float = 6 * c.resources.displayMetrics.density

    @JvmStatic
    fun id(context: Context, name: String, type: String): Int =
        context.resources.getIdentifier(name, type, context.packageName)

    /** Napis po nazwie ([Texts]); nieznana nazwa = sama nazwa (zamiast wyjątku). */
    @JvmStatic
    fun text(context: Context, name: String): String = Texts.get(context, name) ?: name

    @JvmStatic
    fun text(context: Context, name: String, vararg args: Any?): String = Texts.format(context, name, args) ?: name

    @JvmStatic
    fun font(context: Context): Typeface? {
        if (font == null) {
            val id = id(context, "google_sans", "font")
            if (id != 0) font = try { context.resources.getFont(id) } catch (e: Exception) { null }
        }
        return font
    }

    @JvmStatic
    fun applyFont(dialog: AlertDialog) {
        val f = font(dialog.context) ?: return
        dialog.window?.let { fonts(it.decorView, f) }
    }

    @JvmStatic
    fun applyFont(view: View) {
        font(view.context)?.let { fonts(view, it) }
    }

    /** Kolor paska nawigacyjnego zgodny z tłem danego ekranu, także poza edytorem. */
    @JvmStatic
    @Suppress("DEPRECATION")
    fun applyNavigationBar(activity: android.app.Activity, color: Int) {
        val window = activity.window
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.navigationBarColor = color
        window.navigationBarDividerColor = color
        window.isNavigationBarContrastEnforced = false

        val lightBar = Color.luminance(color) > 0.179f
        val appearance = if (lightBar) WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS else 0
        window.insetsController?.setSystemBarsAppearance(
            appearance,
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        )
    }

    /**
     * targetSdk 35+: od Androida 15 system nie odsuwa już treści od pasków, wcięcia ekranu i klawiatury (przezroczyste paski pokazują tło okna).
     * Bez [place] odstęp dostaje cała treść ekranu. Starsze systemy odsuwają ją same.
     */
    fun fitBars(activity: android.app.Activity, place: ((android.graphics.Insets) -> Unit)? = null) {
        if (android.os.Build.VERSION.SDK_INT < 35) return
        val content = activity.findViewById<View>(android.R.id.content) ?: return
        content.setOnApplyWindowInsetsListener { v, insets ->
            val type = android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout() or android.view.WindowInsets.Type.ime()
            val b = insets.getInsets(type)
            if (place == null) v.setPadding(b.left, b.top, b.right, b.bottom) else place(b)
            android.view.WindowInsets.CONSUMED
        }
        content.requestApplyInsets()
    }

    /** Tło okna w kolorze motywu edytora (M7): przy przejściach i obrocie nie mignie inne tło. */
    @JvmStatic
    fun windowBackground(activity: android.app.Activity, color: Int) {
        activity.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color))
    }

    /** Znacznik (View.tag) widoku z własną czcionką, np. kod w czcionce edytora – [applyFont] go pomija. */
    const val KEEP_FONT = "keep-font"

    private fun fonts(view: View, typeface: Typeface) {
        if (view.tag == KEEP_FONT) return
        if (view is TextView) view.typeface = Typeface.create(typeface, view.typeface?.style ?: Typeface.NORMAL)
        if (view is ViewGroup) for (i in 0 until view.childCount) fonts(view.getChildAt(i), typeface)
    }

    /** Napis w kroju [face] (null = bez zmian); [applyFont] go nie nadpisuje. */
    fun inFace(text: CharSequence, face: Typeface?): CharSequence = if (face == null) text else android.text.SpannableString(text).apply {
        setSpan(android.text.style.TypefaceSpan(face), 0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    /**
     * Ten sam odcień co [color], ale jasność (L* 50) i nasycenie jak na włączonym przełączniku ustawień; wzorzec ze zrzutu:
     * akcent #c8bde8 (nasycenie 25) → tor #7a6ac2 (49). Model CAM16, z którego system buduje paletę (warunki domyślne HCT).
     * Szara paleta (nasycenie < 4) zostaje szara.
     */
    @JvmStatic
    fun vivid(color: Int): Int {
        val fl = 0.3884814537800353; val nbb = 1.0169191804458755; val aw = 29.980997194447333
        val cz = 0.69 * 1.909169568483652; val base = Math.pow(1.64 - Math.pow(0.29, 0.18418651851244416), 0.73)
        val dr = 1.02117770275752; val dg = 0.9863077294280124; val db = 0.9339605082802299
        fun lin(shift: Int): Double {
            val v = (color shr shift and 0xFF) / 255.0
            return 100 * if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        fun adapt(v: Double): Double {
            val f = Math.pow(fl * Math.abs(v) / 100, 0.42)
            return Math.signum(v) * 400 * f / (f + 27.13)
        }
        fun restore(v: Double) =
            Math.signum(v) * 100 / fl * Math.pow(Math.max(0.0, 27.13 * Math.abs(v) / (400 - Math.abs(v))), 1 / 0.42)
        val r = lin(16); val g = lin(8); val b = lin(0)
        val x = 0.41233895 * r + 0.35762064 * g + 0.18051042 * b
        val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
        val z = 0.01932141 * r + 0.11916382 * g + 0.95034478 * b
        val ra = adapt(dr * (0.401288 * x + 0.650173 * y - 0.051461 * z))
        val ga = adapt(dg * (-0.250268 * x + 1.204414 * y + 0.045854 * z))
        val ba = adapt(db * (-0.002079 * x + 0.048952 * y + 0.953127 * z))
        val p = (11 * ra - 12 * ga + ba) / 11; val q = (ra + ga - 2 * ba) / 9
        val hue = Math.atan2(q, p)
        val p1 = 50000.0 / 13 * 0.25 * (Math.cos(hue + 2) + 3.8) * nbb
        val j = 100 * Math.pow((40 * ra + 20 * ga + ba) / 20 * nbb / aw, cz)
        val t = p1 * Math.hypot(p, q) / ((20 * ra + 20 * ga + 21 * ba) / 20 + 0.305)
        val own = Math.pow(t, 0.9) * base * Math.sqrt(j / 100)
        val chroma = if (own < 4) own else Math.min(1.92 * own, 48.7)   // CAM16 daje szarościom śladowe nasycenie (ok. 2)
        // jasność J w CAM16 dla L* 50 (Y = 18,42) szukana połowieniem
        var lo = 1.0; var hi = 100.0
        var out = doubleArrayOf(0.0, 0.0, 0.0)
        repeat(30) {
            val mid = (lo + hi) / 2
            val tt = Math.pow(chroma / Math.sqrt(mid / 100) / base, 1 / 0.9)
            val p2 = aw * Math.pow(mid / 100, 1 / cz) / nbb
            val gamma = 23 * (p2 + 0.305) * tt / (23 * p1 + 11 * tt * Math.cos(hue) + 108 * tt * Math.sin(hue))
            val u = gamma * Math.cos(hue); val v = gamma * Math.sin(hue)
            val rf = restore((460 * p2 + 451 * u + 288 * v) / 1403) / dr
            val gf = restore((460 * p2 - 891 * u - 261 * v) / 1403) / dg
            val bf = restore((460 * p2 - 220 * u - 6300 * v) / 1403) / db
            out = doubleArrayOf(1.86206786 * rf - 1.01125463 * gf + 0.14918677 * bf,
                0.38752654 * rf + 0.62144744 * gf - 0.00897398 * bf, -0.01584150 * rf - 0.03412294 * gf + 1.04996444 * bf)
            if (out[1] < 18.42) lo = mid else hi = mid
        }
        fun channel(v: Double): Int {
            val c = v / 100
            return Math.round(255 * if (c <= 0.0031308) c * 12.92 else 1.055 * Math.pow(c, 1 / 2.4) - 0.055).toInt().coerceIn(0, 255)
        }
        val (x2, y2, z2) = out
        return (0xFF shl 24) or (channel(3.2413774792 * x2 - 1.5376652402 * y2 - 0.4988536626 * z2) shl 16) or
            (channel(-0.9691452513 * x2 + 1.8758853451 * y2 + 0.0415658500 * z2) shl 8) or
            channel(0.0556203500 * x2 - 0.2039552460 * y2 + 1.0571799111 * z2)
    }

    /** Wypełnienie w kolorze systemu, wspólne dla przełączników, tła przycisków i ramek pól; tekst na nim biały. */
    @JvmStatic
    fun fill(c: Context): Int = vivid(c.getColor(android.R.color.system_accent1_200))

    /** [fill] dla ikon (imageTintList). */
    @JvmStatic
    fun tint(c: Context): android.content.res.ColorStateList = android.content.res.ColorStateList.valueOf(fill(c))

    const val BTN_PRIMARY = 0
    const val BTN_DESTRUCTIVE = 1
    const val BTN_OUTLINED = 2
    const val BTN_TONAL = 3

    internal fun color(context: Context, name: String): Int =
        id(context, name, "color").takeIf { it != 0 } ?: android.R.color.white
}
