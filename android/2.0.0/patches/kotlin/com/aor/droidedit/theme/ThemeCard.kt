package com.aor.droidedit.theme

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.preference.PreferenceManager
import android.text.TextUtils
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.aor.droidedit.util.FontTypes
import com.aor.droidedit.util.FontUtils
import com.code.ide.compat.AppUi

/**
 * Wspólna karta motywu: nazwa + podgląd kodu (TypeScript, silnik składni – [EditTheme.sample]) na tle motywu,
 * czcionką i rozmiarem z ustawień edytora. Ten sam widok w wyborze motywu (karuzela), na liście motywów
 * użytkownika i w edytorze motywu (podgląd na żywo).
 */
class ThemeCard(context: Context) : LinearLayout(context) {
    private val title = TextView(context)
    private val code = TextView(context)
    private val frame = GradientDrawable()
    private val accent = context.getColor(AppUi.id(context, "accent_primary", "color"))

    init {
        orientation = VERTICAL
        setPadding(dp(14), dp(10), dp(14), dp(12))
        frame.cornerRadius = dp(16).toFloat()
        background = frame
        // dotyk: fala przycięta do zaokrąglonej karty (tło karty zostaje kolorem motywu)
        foreground = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF), null,
            GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(-1) })
        title.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        addView(title)
        code.apply {
            val (face, size) = editorFont(context)
            typeface = face
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setHorizontallyScrolling(true)
        }
        addView(code, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    /** Nazwa, kolory i zaznaczenie (obwódka w kolorze akcentu i ✓). Wywoływane też po każdej zmianie koloru w edytorze. */
    fun bind(theme: Theme, name: CharSequence, selected: Boolean = false): ThemeCard {
        frame.setColor(theme.getBackground())
        if (selected) frame.setStroke(dp(3), accent) else frame.setStroke(dp(1), 0x33FFFFFF)
        title.text = if (selected) "✓ $name" else name
        title.setTextColor(if (selected) accent else theme.getColor(0))
        code.text = EditTheme.sample(context, theme)
        contentDescription = name
        return this
    }

    private fun dp(v: Int) = (resources.displayMetrics.density * v + 0.5f).toInt()

    companion object {
        /** Rozmiar w sp z ustawienia fontSize dokładnie jak w edytorze: przycięcie do 4–60, potem parseInt(…, 12). */
        @JvmStatic
        fun sizeSp(raw: String?): Float = try {
            val n = (raw ?: "12").toInt()
            (when { n > 60 -> "60"; n < 4 -> "4"; else -> raw!! }).toInt(12).toFloat()
        } catch (e: NumberFormatException) { 14f }

        /**
         * Czcionka i rozmiar jak w edytorze (DroidEditActivity: klucze fontFace/fontSize, wartość 4–60, odczyt rozmiaru
         * jak w 1.x – Integer.parseInt(…, 12), np. „12” = 14 sp).
         */
        @JvmStatic
        fun editorFont(context: Context): Pair<Typeface, Float> {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val face = FontUtils.getTypeface(context, prefs.getString("fontFace", FontTypes.DroidSans))
            return face to sizeSp(prefs.getString("fontSize", "12"))
        }
    }
}
