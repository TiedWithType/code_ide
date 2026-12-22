package com.code.ide.editor

import com.code.ide.CodeActivity

import android.app.AlertDialog
import android.graphics.Color
import android.preference.PreferenceManager
import android.text.InputType.*
import android.view.WindowInsetsController
import android.view.WindowManager
import com.code.ide.document.Document
import com.code.ide.theme.Theme
import com.code.ide.util.FontTypes
import com.code.ide.util.FontUtils
import com.code.ide.util.GoogleFonts
import com.code.ide.ui.AppUi

/**
 * Wygląd edytora: kolory motywu, czcionka, sprawdzanie pisowni i ręczny wybór składni.
 */
object EditorLook {
    /** Tekst wielowierszowy z autokorektą (0x28001). */
    private const val SPELL = TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_MULTI_LINE or TYPE_TEXT_FLAG_AUTO_CORRECT
    /** Bez podpowiedzi: widoczne hasło + bez sugestii + autouzupełnianie edytora (0xb0091, jak w 1.0.0). */
    private const val PLAIN = TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or TYPE_TEXT_FLAG_MULTI_LINE or
        TYPE_TEXT_FLAG_AUTO_COMPLETE or TYPE_TEXT_FLAG_NO_SUGGESTIONS

    /**
     * Pasek systemowy musi używać tego samego tła co edytor. W przeciwnym razie Android
     * pozostawia kolor zadeklarowany w bazowym motywie APK (zwykle czarny).
     *
     * Aplikacja ma minSdk 31, więc natywny WindowInsetsController jest dostępny.
     * Wyłączamy systemowy scrim kontrastu, aby Android nie nakładał własnej warstwy
     * na kolor paska w nawigacji trzema przyciskami.
     */
    @Suppress("DEPRECATION")
    private fun applyNavigationBar(a: CodeActivity, color: Int) {
        val window = a.window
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

    /** Wybrany motyw na tło, tekst, numery linii i kolor nawiasów; zwraca go do pola currentTheme. */
    @JvmStatic fun theme(a: CodeActivity): Theme {
        val t = Theme.current(a.applicationContext)
        val bg = t.getBackground()
        val fg = t.getDefaultStyle().getForeground()
        a.editorInnerLayout.setBackgroundColor(bg)
        a.editorOuterLayout.setBackgroundColor(bg)
        AppUi.windowBackground(a, bg)
        applyNavigationBar(a, bg)
        a.textEditor.setBackgroundColor(bg)
        a.lineNumbers.setBackgroundColor(bg)
        a.textEditor.setTextColor(fg)
        a.lineNumbers.setTextColor(fg)
        a.lineDivider.setBackgroundColor(fg)
        a.textEditor.setBracketSpanColor(EditCommands.inverseColor(bg))
        return t
    }

    /** „Tryb pisania” (podpowiedzi i autokorekta klawiatury) oraz czcionka edytora i numerów linii. */
    @Suppress("DEPRECATION")
    @JvmStatic fun spellAndFont(a: CodeActivity) {
        val p = PreferenceManager.getDefaultSharedPreferences(a.baseContext)
        a.textEditor.inputType = if (p.getBoolean("spellCheck", false)) SPELL else PLAIN
        val app = a.applicationContext
        val again = { if (!a.isFinishing && !a.isDestroyed) spellAndFont(a) }
        val selected = FontUtils.selected(app)
        val editorFont = FontUtils.getTypeface(app, selected)
        // czcionka motywu: pierwsza dostępna z listy fonts; brak – czcionka edytora
        val tf = (a.currentTheme as? Theme)?.let { FontUtils.themeTypeface(app, it.getFonts()) { again() } }
            // wybrana czcionka Google bez pliku (plugin wrócił po usunięciu, wcześniej brak sieci): pobranie, raz na proces
            ?: editorFont.also { FontUtils.spec(app, selected)?.let { s -> GoogleFonts.requestAny(app, listOf(s)) { again() } } }
        if (tf != a.textEditor.typeface) {
            FontUtils.setFont(a.textEditor, tf)
            FontUtils.setFont(a.lineNumbers, tf)
        }
    }

    /** Wybór składni bieżącej karty; dla pliku z rozszerzeniem pytanie, czy zapamiętać ją dla tego rozszerzenia. */
    @JvmStatic fun changeSyntax(a: CodeActivity) {
        val doc = a.compatDocument() as? Document ?: return
        fun s(name: String) = AppUi.id(a, name, "string")
        SyntaxPicker.show(a, doc.getSyntaxName(a)) { type, label ->
            val d = a.compatDocument() as? Document ?: return@show
            val apply = {
                d.setTokenMarker(type, a)
                EditorToolbar.tabs(a)
                spellAndFont(a)
                a.syntaxHighlight(0, d.textLength(), true)
            }
            val ext = d.getExtension() ?: return@show apply()
            val msg = a.getText(s("syntax_always_open")).toString()
                .replace("\$extension\$", ext).replace("\$language\$", label)
            AppUi.show(AlertDialog.Builder(a).setTitle(s("syntax_save")).setMessage(msg)
                .setPositiveButton(s("generic_yes")) { _, _ ->
                    @Suppress("DEPRECATION")
                    val e = PreferenceManager.getDefaultSharedPreferences(a.applicationContext).edit()
                    if (type == null) e.remove("syntax.$ext") else e.putString("syntax.$ext", type)
                    e.apply()
                    apply()
                }
                .setNegativeButton(s("generic_no")) { _, _ -> apply() })
        }
    }
}
