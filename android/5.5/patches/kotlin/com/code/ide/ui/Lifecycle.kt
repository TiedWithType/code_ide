package com.code.ide.ui

import android.app.Activity
import android.app.Application
import android.os.Bundle

/** Wywołuje [run] raz, przy zamknięciu aktywności. */
fun Activity.onDestroyed(run: () -> Unit) = registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
    override fun onActivityDestroyed(a: Activity) = run()
    override fun onActivityCreated(a: Activity, b: Bundle?) {}
    override fun onActivityStarted(a: Activity) {}
    override fun onActivityResumed(a: Activity) {}
    override fun onActivityPaused(a: Activity) {}
    override fun onActivityStopped(a: Activity) {}
    override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
})
