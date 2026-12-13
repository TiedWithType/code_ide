package com.code.ide.compat

import com.code.ide.CodeActivity

import android.inputmethodservice.Keyboard
import android.inputmethodservice.KeyboardView
import android.preference.PreferenceManager

/**
 * Akcje edycji w wierszu dodatkowych klawiszy (ustawienie „actionKeys”, domyślnie włączone): za symbolami
 * przenieś linie, wielkość liter, sortuj, powtórzone, komentarz, Emmet, owiń – jeden wiersz przewijany w bok
 * (ScrollKeyboardView), żeby z paskiem podpowiedzi nie zajmować dwóch wierszy. Kody -101…-108 obsługuje
 * CodeActivity.extraRowKey (łatka smali).
 */
object ExtraRow {
    const val PREF = "actionKeys"

    /** Wołane w onStart: sam wiersz symboli albo symbole + akcje, przewijane (bez zmiany, gdy już ustawiony). */
    @JvmStatic
    fun apply(view: KeyboardView?) {
        if (view == null) return
        val ctx = view.context
        val name = if (PreferenceManager.getDefaultSharedPreferences(ctx).getBoolean(PREF, true)) "keyboard_actions" else "keyboard"
        if (view.tag == name) return
        val res = AppUi.id(ctx, name, "xml")
        if (res == 0) return
        (view as? ScrollKeyboardView)?.scrollable = name == "keyboard_actions"
        view.keyboard = Keyboard(ctx.applicationContext, res)
        view.tag = name
    }
}
