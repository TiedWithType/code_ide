package com.code.ide.theme

import com.code.ide.ui.Ui
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.preference.PreferenceManager
import android.text.TextUtils
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.code.ide.util.FontTypes
import com.code.ide.util.FontUtils
import com.code.ide.ui.AppUi

/**
 * Wspólna karta motywu: nazwa + podgląd kodu (TypeScript, silnik składni – [EditTheme.sample]) na tle motywu,
 * czcionką i rozmiarem z ustawień edytora. Ten sam widok w wyborze motywu (karuzela), na liście motywów
 * użytkownika i w edytorze motywu (podgląd na żywo).
 */
class ThemeCard(context: Context) : LinearLayout(context) {
    private val title = TextView(context)
    private val authorView = TextView(context)
    private val head = LinearLayout(context)
    private val code = TextView(context)
    private val frame = GradientDrawable()
    private val accent = context.getColor(AppUi.id(context, "accent_primary", "color"))

    init {
        orientation = VERTICAL
        setPadding(dp(14), dp(10), dp(14), dp(12))
        val radius = AppUi.radius(context)   // jak pola tekstowe
        frame.cornerRadius = radius
        background = frame
        // dotyk: fala przycięta do zaokrąglonej karty (tło karty zostaje kolorem motywu)
        foreground = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(AppUi.CARD_FRAME), null,
            GradientDrawable().apply { cornerRadius = radius; setColor(-1) })
        title.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        authorView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            alpha = 0.7f
        }
        head.apply {
            orientation = VERTICAL   // autor pod nazwą motywu
            addView(title, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(authorView, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(1) })
        }
        addView(head)
        code.apply {
            tag = AppUi.KEEP_FONT   // czcionka edytora, nie aplikacji
            val (face, size) = editorFont(context)
            typeface = face
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setHorizontallyScrolling(true)
        }
        addView(code, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    /** Nazwa, kolory i zaznaczenie (obwódka w kolorze akcentu). Wywoływane też po każdej zmianie koloru w edytorze. */
    fun bind(theme: Theme, name: CharSequence, selected: Boolean = false, showTitle: Boolean = true, author: CharSequence? = null): ThemeCard {
        head.visibility = if (showTitle) VISIBLE else GONE
        authorView.text = author ?: ""
        (code.layoutParams as? LayoutParams)?.topMargin = if (showTitle) dp(8) else 0
        frame.setColor(theme.getBackground())
        if (selected) frame.setStroke(dp(3), accent) else frame.setStroke(dp(1), AppUi.CARD_FRAME)
        title.text = name
        title.setTextColor(if (selected) accent else theme.getColor(0))
        authorView.setTextColor(theme.getColor(0))
        authorView.visibility = if (author.isNullOrEmpty()) GONE else VISIBLE
        code.text = EditTheme.sample(context, theme)
        val face = themeFont(theme)
        code.typeface = face
        setFontPreservingSize(face)
        contentDescription = if (author.isNullOrEmpty()) name else "$name, $author"
        return this
    }

    /**
     * Ta sama karta z własnym tekstem zamiast próbki (podgląd snippetu): bez nagłówka, linie zawijane, barwa i tło motywu.
     * Barwy składni i znaczniki pól są w [code] (Spannable).
     */
    fun bindCode(theme: Theme, code: CharSequence): ThemeCard {
        head.visibility = GONE
        (this.code.layoutParams as? LayoutParams)?.topMargin = 0
        frame.setColor(theme.getBackground())
        frame.setStroke(dp(1), AppUi.CARD_FRAME)
        this.code.setHorizontallyScrolling(false)
        this.code.setTextColor(theme.getColor(0))
        this.code.text = code
        return this
    }

    private fun dp(v: Int) = Ui.dp(context, v)

    private fun themeFont(theme: Theme): Typeface {
        val font = theme.getFont()
        if (!font.isNullOrBlank()) {
            if (font.startsWith(com.code.ide.util.CustomFonts.PREFIX)) {
                return com.code.ide.util.CustomFonts.typeface(context, font.removePrefix(com.code.ide.util.CustomFonts.PREFIX))
                    ?: Typeface.MONOSPACE
            }
            return FontUtils.getTypeface(context, font)
        }
        return editorFont(context).first
    }

    private fun setFontPreservingSize(face: Typeface) {
        val size = code.textSize / context.resources.displayMetrics.scaledDensity
        code.typeface = face
        code.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
    }

    companion object {
        /**
         * Czcionka i rozmiar jak w edytorze (klucz fontFace, rozmiar – [FontUtils.textSizeSp]).
         */
        @JvmStatic
        fun editorFont(context: Context): Pair<Typeface, Float> {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val face = FontUtils.getTypeface(context, prefs.getString("fontFace", FontTypes.DroidSans))
            return face to FontUtils.textSizeSp(context)
        }
    }
}
