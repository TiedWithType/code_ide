package com.code.ide.browser

import android.app.AlertDialog
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.code.ide.CodeActivity
import com.code.ide.editor.FileActions
import com.code.ide.files.FileKinds
import com.code.ide.files.FolderWalk
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Fields
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import java.util.concurrent.atomic.AtomicBoolean

/** Szybkie otwieranie: pliki folderu projektu według części nazwy albo ścieżki; Enter otwiera pierwszy. */
object QuickOpen {
    private const val SHOWN = 100

    fun show(a: CodeActivity) {
        if (a.isFinishing) return
        val (fs, folder) = FolderResults.place(a)
        val cancelled = AtomicBoolean(false)
        val icons = FileIcons.of(a)
        var all: List<FolderWalk.Entry> = emptyList()
        var shown: List<FolderWalk.Entry> = emptyList()
        val adapter = object : ListRows.DialogAdapter(a) {
            override fun getCount() = shown.size
            override fun item(i: Int): View = shown[i].let { e -> ListRows.row(a, "file", e.file.getName(), e.path.substringBeforeLast('/', "")).view.also {
                AppUi.applyFont(it)
                (it.getChildAt(0) as ImageView).apply { imageTintList = null; setImageDrawable(fileIcon(a, icons, e.file)) }
            } }
        }
        val status = TextView(a).apply { text = AppUi.text(a, "symbols_working"); setPadding(Ui.dp(a, 24), Ui.dp(a, 8), Ui.dp(a, 24), Ui.dp(a, 8)) }
        val list = ListRows.dialogList(a, adapter)
        fun filter(q: String) {
            shown = all.mapNotNull { e -> FolderWalk.rank(e.path, q.trim())?.let { it to e } }.sortedBy { it.first }.take(SHOWN).map { it.second }
            adapter.notifyDataSetChanged()
            list.setSelection(0)
        }
        val field = Dialogs.search(a, AppUi.text(a, "quick_open_hint")) { filter(it) }
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(a, 8), 0, 0)
            addView(Fields.labeled(field).apply { setPadding(Ui.dp(a, 24), 0, Ui.dp(a, 24), 0) })
            addView(status)
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 420)))
        }
        AppUi.applyFont(box)
        val dialog = Dialogs.show(AlertDialog.Builder(a).setTitle(AppUi.text(a, "quick_open_in", FolderResults.title(folder))).setView(box)
            .setNegativeButton(AppUi.text(a, "generic_cancel"), null))
        dialog.setOnDismissListener { cancelled.set(true) }
        Dialogs.showKeyboard(dialog, field)
        fun open(e: FolderWalk.Entry) { dialog.dismiss(); FileActions.open(a, fs, e.file) }
        list.setOnItemClickListener { _, _, i, _ -> open(shown[i]) }
        field.setOnEditorActionListener { _, _, e -> if (e == null || e.action == android.view.KeyEvent.ACTION_UP) shown.firstOrNull()?.let(::open); true }
        val app = a.applicationContext
        Thread({
            val found = ArrayList<FolderWalk.Entry>()
            val whole = try { FolderWalk.walk(app, fs, folder, cancelled::get) { if (FileKinds.byName(it.file.getName()) != FileKinds.Kind.BINARY) found.add(it); true } } catch (e: Exception) { null }
            Ui.main.post {
                if (cancelled.get() || a.isFinishing) return@post
                all = found
                status.text = AppUi.text(a, when { whole == null -> "folder_unreadable"; found.isEmpty() -> "problems_project_no_files"; else -> "search_limit" }, folder.getPath())
                status.visibility = if (whole == true && found.isNotEmpty()) View.GONE else View.VISIBLE
                filter(field.text.toString())
            }
        }, "CodeIDE-quick-open").apply { isDaemon = true }.start()
    }
}
