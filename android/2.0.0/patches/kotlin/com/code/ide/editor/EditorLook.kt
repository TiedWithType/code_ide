package com.code.ide.editor

import com.code.ide.CodeActivity

import android.app.AlertDialog
import android.preference.PreferenceManager
import android.text.InputType.*
import com.code.ide.document.Document
import com.code.ide.theme.Theme
import com.code.ide.util.FontTypes
import com.code.ide.util.FontUtils
import com.code.ide.compat.AppUi

/**
 * Wygląd edytora (M5x; dawniej changeTheme, updateSpellCheckerState/setSpellCheckerState i changeSyntax z $56,
 * $56$1, $56$2): kolory motywu, czcionka, sprawdzanie pisowni i ręczny wybór składni.
 */
object EditorLook {
    /** Tekst wielowierszowy z autokorektą (0x28001). */
    private const val SPELL = TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_MULTI_LINE or TYPE_TEXT_FLAG_AUTO_CORRECT
    /** Bez podpowiedzi: widoczne hasło + bez sugestii + autouzupełnianie edytora (0xb0091, jak w 1.0.0). */
    private const val PLAIN = TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or TYPE_TEXT_FLAG_MULTI_LINE or
        TYPE_TEXT_FLAG_AUTO_COMPLETE or TYPE_TEXT_FLAG_NO_SUGGESTIONS

    /** Motyw o numerze z preferencji na tło, tekst, numery linii i kolor nawiasów; zwraca go do pola currentTheme. */
    @JvmStatic fun theme(a: CodeActivity, id: String?): Theme {
        val t = Theme.getTheme(id?.trim()?.toIntOrNull() ?: 0, a.applicationContext)
        val bg = t.getBackground()
        val fg = t.getDefaultStyle().getForeground()
        a.editorInnerLayout.setBackgroundColor(bg)
        a.editorOuterLayout.setBackgroundColor(bg)
        AppUi.windowBackground(a, bg)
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
        val tf = FontUtils.getTypeface(a.applicationContext, p.getString("fontFace", FontTypes.DroidSans))
        if (tf != a.textEditor.typeface) {
            FontUtils.setFont(a.textEditor, tf)
            FontUtils.setFont(a.lineNumbers, tf)
        }
    }

    /** Wybór składni bieżącej karty; dla pliku z rozszerzeniem pytanie, czy zapamiętać ją dla tego rozszerzenia. */
    @JvmStatic fun changeSyntax(a: CodeActivity) {
        val types = Theme.getSyntaxTypes(a)
        val names = Theme.getSyntaxNames(a)
        fun s(name: String) = AppUi.id(a, name, "string")
        AppUi.show(AlertDialog.Builder(a).setTitle(s("syntax_change")).setItems(names) { _, which ->
            val d = a.compatDocument() as? Document ?: return@setItems
            val apply = {
                d.setTokenMarker(types[which], a)
                EditorToolbar.tabs(a)
                spellAndFont(a)
                a.syntaxHighlight(0, d.getText().length, true)
            }
            val ext = d.getExtension() ?: return@setItems apply()
            val msg = a.getText(s("syntax_always_open")).toString()
                .replace("\$extension\$", ext).replace("\$language\$", names[which] ?: "")
            AppUi.show(AlertDialog.Builder(a).setTitle(s("syntax_save")).setMessage(msg)
                .setPositiveButton(s("generic_yes")) { _, _ ->
                    @Suppress("DEPRECATION")
                    val e = PreferenceManager.getDefaultSharedPreferences(a.applicationContext).edit()
                    val type = types[which]
                    if (type == null) e.remove("syntax.$ext") else e.putString("syntax.$ext", type)
                    e.apply()
                    apply()
                }
                .setNegativeButton(s("generic_no")) { _, _ -> apply() })
        })
    }
}
