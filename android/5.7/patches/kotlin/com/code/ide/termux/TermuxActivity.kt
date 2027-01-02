package com.code.ide.termux

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.code.ide.ui.ListRows
import com.code.ide.ui.Screen
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog

/** Połączenie z Termuksem krok po kroku: aplikacja, jej folder i uprawnienie Androida. Każdy krok pokazuje, czy jest gotowy. */
class TermuxActivity : Screen() {
    override val prefix = "termux_"

    override fun onCreate(state: Bundle?) { super.onCreate(state); title = t("setup"); showList() }
    override fun onResume() { super.onResume(); show() }

    private fun show() {
        list.removeAllViews()
        val installed = Termux.installed(this)
        val linked = Termux.tree(this) != null
        val allowed = Termux.allowed(this)
        ListRows.note(this, t(if (Termux.ready(this)) "ready" else "steps")).let(list::addView)
        step("app_storage", "1. ", "app", installed, true) { if (installed) Termux.launch(this) else get() }
        step("folder", "2. ", "folder", installed && linked, installed) { pick() }
        step("keys", "3. ", "permission", installed && allowed, installed) { if (!allowed) ask() }
        ListRows.note(this, t("note")).let(list::addView)
        styleList()
    }

    private fun step(icon: String, number: String, key: String, done: Boolean, on: Boolean, click: () -> Unit) =
        row(icon, number + t(key), if (done) "✓ " + t("done") else t(key + "_note")) { click() }.also { it.view.isEnabled = on; it.view.alpha = if (on) 1f else 0.5f }

    private fun get() {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PAGE)).addCategory(Intent.CATEGORY_BROWSABLE)) } catch (e: ActivityNotFoundException) { toast(PAGE) }
    }

    @Suppress("DEPRECATION")
    private fun pick() { try { startActivityForResult(Termux.pick(), FOLDER) } catch (e: ActivityNotFoundException) { toast(t("folder_failed")) } }

    private fun ask() = requestPermissions(arrayOf(Termux.PERMISSION), PERMISSION)

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val tree = data?.data
        if (request != FOLDER || result != RESULT_OK || tree == null) return
        Thread({
            val error = try { if (Termux.link(this, tree)) null else "folder_wrong" } catch (e: Exception) { AppLog.w("CodeIDE", "Termux", e); "folder_failed" }
            Ui.main.post {
                if (isDestroyed) return@post
                if (error != null) toast(t(error)) else if (!Termux.allowed(this)) ask()
                show()
            }
        }, "termux-link").start()
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<out String>, results: IntArray) {
        // po drugiej odmowie Android nie pyta już wcale: zostają ustawienia aplikacji
        if (request == PERMISSION && !Termux.allowed(this) && !shouldShowRequestPermissionRationale(Termux.PERMISSION))
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        show()
    }

    private companion object {
        const val PAGE = "https://f-droid.org/packages/com.termux/"
        const val FOLDER = 1
        const val PERMISSION = 2
    }
}
