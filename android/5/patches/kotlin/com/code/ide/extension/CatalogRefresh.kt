package com.code.ide.extension

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.drawable.RotateDrawable
import android.os.SystemClock
import android.view.Menu
import android.view.MenuItem
import android.view.animation.LinearInterpolator
import com.code.ide.ui.AppUi
import com.code.ide.ui.Icons

/** Przycisk „Odśwież” na pasku: pobiera spisy włączonych repozytoriów i obraca ikonę; [changed] – początek i koniec pobierania. */
internal class CatalogRefresh(private val a: Activity, private val changed: () -> Unit) {
    var running = false; private set
    /** Adres → klucz napisu z powodem ostatniego nieudanego pobrania. */
    var errors: Map<String, String> = emptyMap(); private set

    private val icon by lazy { RotateDrawable().apply { drawable = Icons.get(a, "refresh") } }
    /** Po pobraniu kończy bieżący obrót, więc ikona nie przeskakuje. */
    private val spin by lazy {
        ObjectAnimator.ofInt(icon, "level", 0, 10000).apply {
            duration = 900; interpolator = LinearInterpolator(); repeatCount = ValueAnimator.INFINITE
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationRepeat(animation: Animator) { if (!running) animation.end() }
            })
        }
    }

    fun add(menu: Menu) {
        menu.add(AppUi.text(a, "catalog_refresh")).setIcon(icon).setIconTintList(AppUi.tint(a))
            .setOnMenuItemClickListener { start(); true }
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
    }

    fun start() {
        if (running) return
        running = true; errors = emptyMap()
        if (!spin.isStarted) spin.start()
        changed()
        ExtensionRepos.refresh(a, ExtensionRepos.enabled(a)) {
            running = false; errors = it
            if (it.isEmpty()) last = SystemClock.elapsedRealtime()
            if (!a.isFinishing && !a.isDestroyed) changed()
        }
    }

    /** Lista zainstalowanych i szczegóły: spisy sprzed chwili wystarczą. */
    fun startIfOld() {
        if (!ExtensionRepos.refreshing && (last == 0L || SystemClock.elapsedRealtime() - last > FRESH_MS)) start()
    }

    fun stop() = spin.cancel()

    private companion object {
        const val FRESH_MS = 10 * 60_000L
        var last = 0L
    }
}
