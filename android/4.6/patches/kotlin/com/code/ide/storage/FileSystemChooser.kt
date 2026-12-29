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
        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val builder = AlertDialog.Builder(context)
            .setTitle(AppUi.text(context, "file_management_choose_filesystem"))
            .setView(ScrollView(context).apply { addView(body) })
            .setNegativeButton(AppUi.text(context, "generic_cancel"), null)
        var dialog: AlertDialog? = null
        fun pick(fs: FileSystem) { dialog?.dismiss(); then(fs) }

        val shared = all.filter { it is LocalFileSystem && (it is MediaFileSystem || it !is AppStorageFileSystem) }
        val folders = all.filter { it is SafFileSystem && it.tree != null }
        val add = all.filter { it is SafFileSystem && it.tree == null }
        val app = all.filter { it is AppStorageFileSystem && it !is MediaFileSystem }
        val recent = all.filter { it is RecentFileSystem }

        var open = false   // rozwinięta lista folderów; karty liczone od nowa, bo zmienia się ostatnia w grupie
        fun build() {
            body.removeAllViews()
            if (shared.isNotEmpty()) { header(body, "storage_shared"); shared.forEach { row(body, it, 0) { pick(it) } } }
            header(body, "storage_saf")
            if (folders.size <= 1) folders.forEach { row(body, it, 0) { pick(it) } }
            else {
                val names = folders.joinToString(", ") { FileSystems.label(context, it) }
                group(body, folders.size, names, open) { open = !open; build() }
                if (open) folders.forEach { row(body, it, 1) { pick(it) } }
            }
            add.forEach { row(body, it, 0) { pick(it) } }
            if (app.isNotEmpty()) { header(body, "storage_app"); app.forEach { row(body, it, 0) { pick(it) } } }
            if (recent.isNotEmpty()) { header(body, "file_system_recent"); recent.forEach { row(body, it, 0) { pick(it) } } }
            ListRows.cards(body)
            AppUi.applyFont(body)
        }
        build()
        dialog = AppUi.show(builder)
    }

    private fun header(parent: LinearLayout, key: String) = parent.addView(ListRows.header(parent.context, AppUi.text(parent.context, key)))

    private fun row(parent: LinearLayout, fs: FileSystem, level: Int, click: () -> Unit) {
        val c = parent.context
        line(parent, fs.getIcon(), FileSystems.label(c, fs), FileSystems.note(c, fs), level, null, click)
    }

    /** Karta rozwijająca listę [count] folderów; pod liczbą ich nazwy. Także w „Pamięć i foldery”. */
    fun group(parent: LinearLayout, count: Int, names: String, open: Boolean, click: () -> Unit) {
        val c = parent.context
        val chevron = ImageView(c).apply {
            setImageDrawable(com.code.ide.ui.Icons.get(c, "expand"))
            imageTintList = AppUi.tint(c)
            if (open) rotation = 180f
        }
        line(parent, "folder", AppUi.text(c, "fs_chooser_folders", count), names, 0, chevron, click)
            .sub.apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
    }

    fun indent(row: View, level: Int) = row.setPaddingRelative(row.paddingStart * (1 + level), row.paddingTop, row.paddingEnd, row.paddingBottom)

    /** Karta jak w ustawieniach, wcięta o [level]. */
    private fun line(parent: LinearLayout, icon: String, title: String, sub: String?, level: Int, widget: View?, click: () -> Unit) =
        ListRows.row(parent.context, icon, title, sub, widget, click = click).also {
            indent(it.view, level)
            parent.addView(it.view)
        }
}
