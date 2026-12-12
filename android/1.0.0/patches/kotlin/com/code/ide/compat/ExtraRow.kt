package com.code.ide.compat

import android.app.Activity
import android.inputmethodservice.Keyboard
import android.inputmethodservice.KeyboardView
import android.preference.CheckBoxPreference
import android.preference.Preference
import android.preference.PreferenceManager

/**
 * Wiersz akcji edycji nad wierszem dodatkowych klawiszy (ustawienie „actionKeys”, domyślnie wyłączone):
 * przenieś linie, wielkość liter, sortuj, powtórzone, komentarz, Emmet, owiń. Klawisze mają kody -101…-108,
 * obsługuje je DroidEditActivity.extraRowKey (łatka smali).
 */
object ExtraRow {
    const val PREF = "actionKeys"

    /** Wołane w onResume: układ z jednym albo dwoma wierszami (bez zmiany, gdy już ustawiony). */
    @JvmStatic
    fun apply(view: KeyboardView?) {
        if (view == null) return
        val ctx = view.context
        val name = if (PreferenceManager.getDefaultSharedPreferences(ctx).getBoolean(PREF, false)) "keyboard_actions" else "keyboard"
        if (view.tag == name) return
        val res = AppUi.id(ctx, name, "xml")
        if (res == 0) return
        view.keyboard = Keyboard(ctx.applicationContext, res)
        view.tag = name
    }

    /** Pozycja ustawień pod „Dodatkowe klawisze” (dodawana ze smali Preferences). */
    @JvmStatic
    fun preference(activity: Activity): Preference = CheckBoxPreference(activity).apply {
        key = PREF
        title = AppUi.text(activity, "pref_action_keys")
        summaryOn = AppUi.text(activity, "pref_action_keys_active")
        summaryOff = AppUi.text(activity, "pref_action_keys_inactive")
        setDefaultValue(false)
    }
}
