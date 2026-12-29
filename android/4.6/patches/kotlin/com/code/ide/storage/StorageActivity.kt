package com.code.ide.storage

import com.code.ide.ui.Notice
import com.code.ide.ui.Screen
import com.code.ide.ui.Ui
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.EditText
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows

/**
 * Ustawienia → Pamięć i foldery: stan dostępu do pamięci współdzielonej, foldery SAF
 * (dodawanie, własna nazwa, odłączanie), pamięć aplikacji: zajętość, czyszczenie pamięci podręcznej i wszystkich danych.
 */
class StorageActivity : Screen() {

    private var open = false   // rozwinięta lista folderów

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = t("storage_title")
        showList()
    }

    override fun onResume() {
        super.onResume()
        rebuild()
    }

    private fun rebuild() {
        list.removeAllViews()
        header("storage_shared")
        val granted = StorageAccess.hasStorage(this)
        val media = MediaFileSystem.of(this)
        row(media.getIcon(), t("file_system_media"), media.getDefaultFolder().getPath() + "\n" + t("storage_media_note"), click = null)
        row("sd_card", t("file_system_local"),
            t(if (granted) "storage_all_files_on" else "storage_phone_off")) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    .setData(Uri.fromParts("package", packageName, null)))
            } catch (e: RuntimeException) {
                toast(t("storage_saf_unavailable"))
            }
        }

        header("storage_saf")
        val trees = SafTrees.list(this)
        val many = trees.size > 1
        if (many) FileSystemChooser.group(list, trees.size, trees.joinToString(", ") { SafTrees.label(this, it) }, open) { open = !open; rebuild() }
        if (open || !many) for (tree in trees) {
            row("folder", SafTrees.label(this, tree), SafTrees.describe(tree), action = "close",
                onAction = { confirmRemove(tree) }) { rename(tree) }.also { if (many) FileSystemChooser.indent(it.view, 1) }
        }
        row("add_folder", t("file_system_saf_add"), t("storage_saf_add_summary")) {
            StorageAccess.pickTree(this, null)
        }

        header("trash_title")
        val bin = row("delete", t("trash_title"), t("storage_counting")) { startActivity(Intent(this, com.code.ide.files.TrashActivity::class.java)) }
        header("storage_app")
        row("app_storage", t("file_system_app"), filesDir.absolutePath, click = null)
        // STOR3: zajętość liczona w tle, czyszczenie z potwierdzeniem
        val counting = t("storage_counting")
        val cache = row(null, t("storage_cache"), counting) { confirmClearCache() }
        val all = row(null, t("storage_clear_all"), counting) { confirmClearAll() }
        val app = applicationContext
        Thread({
            val c = AppSpace.cacheSize(app); val d = AppSpace.dataSize(app)
            val trash = com.code.ide.files.TrashActivity.entries(app)
            Ui.main.post {
                if (isFinishing || isDestroyed) return@post
                bin.sub.text = if (trash.isEmpty()) t("trash_empty") else t("files_many", trash.size)
                cache.sub.text = t("storage_cache_summary", SafTrees.size(c))
                all.sub.text = t("storage_clear_all_summary", SafTrees.size(d))
            }
        }, "app-space").start()
        styleList()
    }

    private fun confirmClearCache() {
        AppUi.confirm(this, t("storage_cache_clear_title"), t("storage_cache_clear_message"), t("storage_clear"), danger = false) {
            val app = applicationContext
            Thread({
                val freed = AppSpace.clearCache(app)
                Ui.main.post {
                    Notice.show(app, AppUi.text(app, "storage_cache_cleared", SafTrees.size(freed)))
                    if (!isFinishing && !isDestroyed) rebuild()
                }
            }, "app-space-clear").start()
        }
    }

    /** Ostrzeżenie: znika wszystko (karty z niezapisanymi zmianami, ustawienia, motywy, czcionki, foldery); system zamyka aplikację. */
    private fun confirmClearAll() {
        AppUi.confirm(this, t("storage_clear_all_title"), t("storage_clear_all_message"), t("storage_clear_all_confirm")) {
            if (!AppSpace.clearAll(this)) toast(t("storage_clear_failed"))
        }
    }

    private fun confirmRemove(tree: Uri) {
        AppUi.confirmDelete(this, t("storage_saf_remove_title")) {
            SafTrees.remove(this, tree)
            rebuild()
        }
    }

    /** Własna nazwa folderu na liście (np. „Termux” zamiast „home”); puste pole przywraca nazwę dostawcy. */
    private fun rename(tree: Uri) {
        val input = EditText(this).apply {
            setSingleLine()
            filters = arrayOf(android.text.InputFilter.LengthFilter(SafTrees.MAX_NAME))
            hint = t("theme_name")
            setText(SafTrees.label(this@StorageActivity, tree))
            selectAll()
        }
        AppUi.input(this, t("storage_saf_rename_title"), input, message = t("storage_saf_rename_message", SafTrees.providerLabel(this, tree))) { dialog ->
            dialog.dismiss()
            SafTrees.rename(this, tree, input.text.toString())
            rebuild()
        }
    }

    @Deprecated("Activity API")
    override fun onActivityResult(request: Int, code: Int, data: Intent?) {
        super.onActivityResult(request, code, data)
        if (StorageAccess.result(this, request, code, data)) rebuild()
    }

    private fun row(icon: String?, title: String, sub: String?, action: String? = null, onAction: (() -> Unit)? = null,
                    click: (() -> Unit)?): ListRows.Row {
        val button = if (action == null || onAction == null) null else ListRows.iconButton(this, action, t("storage_saf_remove")) { onAction() }
        val r = ListRows.row(this, icon, title, sub, button, endPadding = 8, click = click)
        if (click == null) r.sub.setTextIsSelectable(true)
        list.addView(r.view)
        return r
    }
}
