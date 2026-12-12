package com.aor.droidedit

import android.content.ClipboardManager
import android.content.Context
import android.preference.PreferenceManager
import android.view.Menu
import android.view.MenuItem
import com.aor.droidedit.document.Document
import com.code.ide.compat.AppUi
import com.code.ide.compat.ReadOnlyGuard

/**
 * Menu paska akcji edytora (M5c; dawniej onOptionsItemSelected/onPrepareOptionsMenu w smali, ~1100 linii).
 * Pozycja menu → nazwa zasobu → [EditorActions]; przełączniki zapisują preferencje jak w 1.0.0.
 */
object EditorMenu {

    private fun id(a: DroidEditActivity, name: String) = AppUi.id(a, name, "id")

    private fun item(menu: Menu?, a: DroidEditActivity, name: String): MenuItem? =
        id(a, name).takeIf { it != 0 }?.let { menu?.findItem(it) }

    /** Wyłączona pozycja: przygaszona ikona (alfa 96), jak w 1.0.0. */
    private fun enable(menu: Menu?, a: DroidEditActivity, name: String, on: Boolean) {
        val it = item(menu, a, name) ?: return
        it.isEnabled = on
        it.icon?.alpha = if (on) 255 else 96
    }

    private fun check(menu: Menu?, a: DroidEditActivity, name: String, on: Boolean) {
        item(menu, a, name)?.isChecked = on
    }

    @Suppress("DEPRECATION")
    private fun prefs(a: DroidEditActivity) = PreferenceManager.getDefaultSharedPreferences(a.baseContext)

    @JvmStatic
    fun prepare(a: DroidEditActivity, menu: Menu) {
        val p = prefs(a)
        check(menu, a, "action_read_only", p.getBoolean("readOnly", false))
        check(menu, a, "action_writer_mode", p.getBoolean("spellCheck", false))
        check(menu, a, "action_extra_keys", p.getBoolean("extraKeys", false))
        enable(menu, a, "action_extra_keys", true)
        val d = a.compatDocument() as? Document ?: return
        enable(menu, a, "action_undo", d.canUndo())
        enable(menu, a, "action_redo", d.canRedo())
        enable(menu, a, "action_save", d.changed())
        val ext = d.getExtension()
        enable(menu, a, "action_preview", d.getPath() != null && !d.changed() && !d.isDropbox() && (ext == "html" || ext == "htm"))
        enable(menu, a, "action_share", !d.changed() && d.isLocal() && d.getPath() != null)
        enable(menu, a, "action_create_shortcut", d.getPath() != null)
    }

    @JvmStatic
    fun selected(a: DroidEditActivity, item: MenuItem) {
        val name = try { a.resources.getResourceEntryName(item.itemId) } catch (e: Exception) { return }
        when (name) {
            "action_text_actions" -> {   // podmenu „Tekst”: stan pozycji przed otwarciem
                val sub = item.subMenu
                val selection = a.textEditor.selectionStart != a.textEditor.selectionEnd
                enable(sub, a, "action_cut", selection)
                enable(sub, a, "action_copy", selection)
                val clip = (a.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                enable(sub, a, "action_paste", clip != null && clip.itemCount > 0 && !clip.getItemAt(0).coerceToText(a).isNullOrEmpty())
                enable(sub, a, "action_expand", a.canEmmetExpand())
            }
            "action_read_only" -> {
                toggle(a, item, "readOnly")
                ReadOnlyGuard.apply(a)
            }
            "action_writer_mode" -> {
                toggle(a, item, "spellCheck")
                a.updateSpellCheckerState()
            }
            "action_extra_keys" -> {
                a.extraKeys = toggle(a, item, "extraKeys")
                if (a.isVisibleSoftKeyboard()) a.showCustomKeyboard() else a.hideCustomKeyboard()
            }
            else -> EditorActions.run(a, name)
        }
    }

    private fun toggle(a: DroidEditActivity, item: MenuItem, key: String): Boolean {
        item.isChecked = !item.isChecked
        prefs(a).edit().putBoolean(key, item.isChecked).commit()
        return item.isChecked
    }
}
