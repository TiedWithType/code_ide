package com.code.ide.storage

import com.code.ide.ui.Ui
import android.app.AlertDialog
import android.content.Context
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.fs.implementation.recent.RecentFileSystem
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows

/**
 * Wybór systemu plików (Otwórz, Zapisz jako): tytuł bez ikony, sekcje jak w „Pamięć i foldery” – pamięć
 * współdzielona, foldery z innych aplikacji (więcej niż jeden = rozwijana lista), pamięć aplikacji – i Ostatnie.
 */
object FileSystemChooser {
    @JvmStatic
    fun show(context: Context, then: (FileSystem) -> Unit) {
        val all = FileSystems.list(context)
        // 8 dp + margines wiersza 16 dp = równo z tytułem okna
        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(context, 8), 0, dp(context, 8), dp(context, 8)) }
        val builder = AlertDialog.Builder(context)
            .setTitle(AppUi.text(context, "file_management_choose_filesystem"))
            .setView(ScrollView(context).apply { addView(body) })
            .setNegativeButton(AppUi.text(context, "generic_cancel"), null)
        var dialog: AlertDialog? = null
        fun pick(fs: FileSystem) { dialog?.dismiss(); then(fs) }

        val shared = all.filter { it is LocalFileSystem && it !is AppStorageFileSystem }
        val folders = all.filter { it is SafFileSystem && it.tree != null }
        val add = all.filter { it is SafFileSystem && it.tree == null }
        val app = all.filter { it is AppStorageFileSystem }
        val recent = all.filter { it is RecentFileSystem }

        if (shared.isNotEmpty()) { header(body, "storage_shared"); shared.forEach { row(body, it, 0) { pick(it) } } }
        header(body, "storage_saf")
        if (folders.size <= 1) folders.forEach { row(body, it, 0) { pick(it) } }
        else {
            val children = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
            folders.forEach { row(children, it, 1) { pick(it) } }
            val names = folders.joinToString(", ") { FileSystems.label(context, it) }
            val chevron = ImageView(context).apply {
                setImageResource(Ui.drawable(context, "ic_fs_expand"))
                imageTintList = AppUi.tint(context)
            }
            line(body, "ic_fs_saf", AppUi.text(context, "fs_chooser_folders", folders.size), names, 0, chevron) {
                val open = children.visibility != View.VISIBLE
                children.visibility = if (open) View.VISIBLE else View.GONE
                chevron.rotation = if (open) 180f else 0f
            }.sub.apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
            body.addView(children)
        }
        add.forEach { row(body, it, 0) { pick(it) } }
        if (app.isNotEmpty()) { header(body, "storage_app"); app.forEach { row(body, it, 0) { pick(it) } } }
        if (recent.isNotEmpty()) { header(body, "file_system_recent"); recent.forEach { row(body, it, 0) { pick(it) } } }
        dialog = AppUi.show(builder)
    }

    private fun dp(c: Context, v: Int) = Ui.dp(c, v)

    private fun header(parent: LinearLayout, key: String) = parent.addView(ListRows.header(parent.context, AppUi.text(parent.context, key)))

    private fun row(parent: LinearLayout, fs: FileSystem, level: Int, click: () -> Unit) {
        val c = parent.context
        line(parent, c.resources.getResourceEntryName(fs.getIcon()), FileSystems.label(c, fs), null, level, null, click)
    }

    /** Wiersz ustawień bez karty (w oknie), wcięty o [level]. */
    private fun line(parent: LinearLayout, icon: String, title: String, sub: String?, level: Int, widget: View?, click: () -> Unit) =
        ListRows.row(parent.context, icon, title, sub, widget, click = click).also {
            it.view.setPaddingRelative(it.view.paddingStart * (1 + level), it.view.paddingTop, it.view.paddingEnd, it.view.paddingBottom)
            it.view.background = ListRows.ripple(parent.context, false)
            parent.addView(it.view)
        }
}
