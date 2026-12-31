package com.code.ide.browser

import android.content.Context
import android.os.Bundle
import android.text.format.DateUtils
import com.code.ide.files.FilesEngine
import com.code.ide.files.LocalFileSystem
import com.code.ide.files.StorageAccess
import com.code.ide.files.Trash
import com.code.ide.ui.Dialogs
import com.code.ide.ui.ListRows
import com.code.ide.ui.Screen

/** Ustawienia → Pamięć i foldery → Kosz: usunięte pliki z obu miejsc; dotknięcie wiersza – przywróć albo usuń na zawsze. */
class TrashActivity : Screen() {
    private var entries: List<Trash.Entry> = emptyList()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = t("trash_title")
        showList()
    }

    override fun onResume() { super.onResume(); load() }

    private fun load(): Unit = FilesEngine.run("file operation", { entries(applicationContext) }) { r ->
        if (isDestroyed) return@run
        entries = r.getOrDefault(emptyList())
        list.removeAllViews()
        list.addView(ListRows.note(this, t(if (entries.isEmpty()) "trash_empty_note" else "trash_about", Trash.DAYS)))
        if (entries.isNotEmpty()) row("delete", t("trash_clear"), t("files_many", entries.size)) {
            Dialogs.confirmDelete(this, t("trash_clear")) { remove(entries) }
        }
        if (entries.isNotEmpty()) list.addView(ListRows.gap(this))
        for (e in entries) {
            val ago = DateUtils.getRelativeTimeSpanString(e.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            lateinit var line: ListRows.Row
            line = row(if (e.folder) "folder" else "file", e.name, "$ago · ${e.path}") {
                Dialogs.dropdown(line.view, listOf(
                    Dialogs.Choice(t("trash_restore")) { restore(e) },
                    Dialogs.Choice(t("trash_forever"), danger = true) { Dialogs.confirmDelete(this, e.name) { remove(listOf(e)) } }))
            }
        }
        styleList()
    }

    private fun restore(e: Trash.Entry): Unit = FilesEngine.run("file operation", { e.restore() }) { r ->
        toast(r.getOrNull()?.let { t("trash_restored", it.name) } ?: t("trash_restore_failed", e.name))
        if (!isDestroyed) load()
    }

    private fun remove(all: List<Trash.Entry>): Unit = FilesEngine.run("file operation", { all.filterNot { it.delete() } }) { r ->
        val left = r.getOrDefault(all)
        toast(if (left.isEmpty()) t("file_deleted", if (all.size == 1) all[0].name else t("files_many", all.size)) else t("file_delete_failed", left[0].name))
        if (!isDestroyed) load()
    }

    companion object {
        /** Wątek tła. */
        fun entries(c: Context): List<Trash.Entry> = FilesEngine.list(c).filter { it is LocalFileSystem && StorageAccess.missing(c, it) == 0 }
            .flatMap { Trash.list(Trash.folder(it)!!) }.sortedByDescending { it.time }
    }
}
