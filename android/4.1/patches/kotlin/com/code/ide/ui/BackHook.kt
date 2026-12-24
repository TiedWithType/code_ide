package com.code.ide.ui

import android.app.Activity
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/**
 * Przewidywany gest wstecz (manifest: enableOnBackInvokedCallback="true"): system nie woła wtedy
 * onBackPressed ani onKeyDown(KEYCODE_BACK). Własna obsługa wstecz jest zgłaszana tylko gdy potrzebna ([set] true –
 * np. otwarta szuflada, historia Pomocy, edycja motywu); w pozostałych chwilach system pokazuje podgląd powrotu.
 */
class BackHook(private val activity: Activity, private val handle: () -> Unit) {
    private var on = false
    private val callback = OnBackInvokedCallback { handle() }

    fun set(active: Boolean) {
        if (active == on) return
        on = active
        val d = activity.onBackInvokedDispatcher
        if (active) d.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        else d.unregisterOnBackInvokedCallback(callback)
    }
}
