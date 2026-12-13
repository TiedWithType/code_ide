package com.code.ide.compat

import android.app.Activity
import android.os.Build
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/**
 * Przewidywany gest wstecz (Android 13+, manifest: enableOnBackInvokedCallback="true"): system nie woła wtedy
 * onBackPressed ani onKeyDown(KEYCODE_BACK). Własna obsługa wstecz jest zgłaszana tylko gdy potrzebna ([set] true –
 * np. otwarta szuflada, historia Pomocy, edycja motywu); w pozostałych chwilach system pokazuje podgląd powrotu.
 * Poniżej Androida 13 nic nie robi – działa dotychczasowe onBackPressed/onKeyDown.
 */
class BackHook(private val activity: Activity, private val handle: () -> Unit) {
    private var on = false
    private var callback: Any? = null

    fun set(active: Boolean) {
        if (Build.VERSION.SDK_INT < 33 || active == on) return
        on = active
        val cb = (callback ?: OnBackInvokedCallback { handle() }.also { callback = it }) as OnBackInvokedCallback
        val d = activity.onBackInvokedDispatcher
        if (active) d.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
        else d.unregisterOnBackInvokedCallback(cb)
    }
}
