package com.code.ide.compat

import android.app.Activity
import android.inputmethodservice.Keyboard
import android.inputmethodservice.KeyboardView
import android.preference.Preference
import android.preference.PreferenceManager
import com.aor.droidedit.custom.CustomSwitchPreference

/**
 * Akcje edycji w wierszu dodatkowych klawiszy (ustawienie „actionKeys”, domyślnie wyłączone): za symbolami
 * przenieś linie, wielkość liter, sortuj, powtórzone, komentarz, Emmet, owiń – jeden wiersz przewijany w bok
 * (ScrollKeyboardView), żeby z paskiem podpowiedzi nie zajmować dwóch wierszy. Kody -101…-108 obsługuje
 * DroidEditActivity.extraRowKey (łatka smali).
 */
object ExtraRow {
    const val PREF = "actionKeys"

    /** Wołane w onStart: sam wiersz symboli albo symbole + akcje, przewijane (bez zmiany, gdy już ustawiony). */
    @JvmStatic
    fun apply(view: KeyboardView?) {
        if (view == null) return
        val ctx = view.context
        val name = if (PreferenceManager.getDefaultSharedPreferences(ctx).getBoolean(PREF, false)) "keyboard_actions" else "keyboard"
        if (view.tag == name) return
        val res = AppUi.id(ctx, name, "xml")
        if (res == 0) return
        (view as? ScrollKeyboardView)?.scrollable = name == "keyboard_actions"
        view.keyboard = Keyboard(ctx.applicationContext, res)
        view.tag = name
    }

    /** Przełącznik pod „Dodatkowe klawisze” (dodawany ze smali Preferences, jak pozostałe przełączniki ekranu). */
    @JvmStatic
    fun preference(activity: Activity): Preference = CustomSwitchPreference(activity).apply {
        key = PREF
        title = AppUi.text(activity, "pref_action_keys")
        summaryOn = AppUi.text(activity, "pref_action_keys_active")
        summaryOff = AppUi.text(activity, "pref_action_keys_inactive")
        setDefaultValue(false)
        AppUi.id(activity, "pref_yes", "string").let { if (it != 0) setSwitchTextOn(it) }
        AppUi.id(activity, "pref_no", "string").let { if (it != 0) setSwitchTextOff(it) }
    }
}
