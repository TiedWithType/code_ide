package com.code.ide.files

import android.app.Activity
import android.view.View
import android.widget.EditText
import com.code.ide.CodeActivity
import com.code.ide.editor.FileActions
import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.recent.RecentFileSystem
import com.code.ide.fs.tasks.FileOpTask
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice
import java.nio.file.FileAlreadyExistsException

/**
 * Operacje na pliku albo folderze po przytrzymaniu wiersza – szuflada (LeftDrawerManager) i okno plików (FileActivity): zmiana nazwy,
 * przeniesienie, kopia (w obrębie tego samego miejsca, bez nadpisywania) i usunięcie. [editor] – edytor z kartami, które idą za plikiem;
 * [keepTabs] – karty usuniętych plików zostają (okno zapisu: zapisywana karta jest jeszcze potrzebna); [done] po próbie, także nieudanej.
 */
class FileOps(
    private val a: Activity, private val editor: CodeActivity?, private val fs: FileSystem, private val folder: FSFolder,
    private val item: FSElement, private val keepTabs: Boolean, private val done: () -> Unit,
) {
    private val app = a.applicationContext
    private val name = item.getName()
    private fun t(key: String, vararg args: Any) = AppUi.text(a, key, *args)

    /** Menu przy wierszu; false = na tym wierszu („..”, „Ostatnie”) nie ma operacji. */
    fun menu(row: View): Boolean {
        if (fs is RecentFileSystem || name == "..") return false
        AppUi.dropdown(row, listOf(
            AppUi.Choice(t("generic_delete"), danger = true) { delete() },
            AppUi.Choice(t("file_rename")) { rename() },
            AppUi.Choice(t("file_move")) { pick(true) },
            AppUi.Choice(t("shortcut_copy")) { pick(false) }))
        return true
    }

    private fun rename() {
        val field = EditText(a).apply { hint = t(if (item is FSFolder) "folder_name_label" else "file_name_label"); setSingleLine(); setText(name) }
        AppUi.input(a, t("file_rename"), field) { dialog ->
            val new = field.text.toString().trim()
            if (new.isEmpty()) return@input
            dialog.dismiss()
            if (new != name) relocate(new, "file_renamed", "file_rename_failed") { fs.rename(app, item, new) }
        }
        val dot = if (item is FSFolder) -1 else name.lastIndexOf('.')
        field.post { field.setSelection(0, if (dot > 0) dot else name.length) }
    }

    private fun pick(move: Boolean) = FileDialog(a, FileDialog.DialogType.FOLDER, fs, folder)
        .pickFolder(t(if (move) "file_move_title" else "file_copy_title", name), t(if (move) "file_move_here" else "file_copy_here"), item) { to ->
            if (move) relocate(name, "file_moved", "file_move_failed") { fs.transfer(app, item, to, true) }
            else FileOpTask({ fs.transfer(app, item, to, false) }) { r -> finish(r, r.getOrNull()?.getName() ?: name, "file_copied", "file_copy_failed") }.execute()
        }

    /** Zmiana nazwy i przeniesienie: w tym samym zadaniu nowe miejsce plików z kart i „Ostatnich”. */
    private fun relocate(to: String, ok: String, failed: String, work: () -> FSElement?) {
        val open = editor?.let { e -> FileActions.openFiles(e) { fs.covers(item, it) } }.orEmpty()
        FileOpTask({
            work()?.let { new ->
                fun find(f: com.code.ide.fs.implementation.FSFile) = try { fs.relocated(app, item, new, f) } catch (e: Exception) { null }
                RecentFileSystem.update(app) { if (fs.covers(item, it)) find(it) else it }
                open.map { it to find(it) }
            }
        }) { r ->
            r.getOrNull()?.let { files -> if (alive(editor)) FileActions.moved(editor!!, files) }
            finish(r, to, ok, failed)
        }.execute()
    }

    private fun delete() {
        val folder = item is FSFolder
        AppUi.confirmDelete(a, t(if (folder) "folder_delete_title" else "file_delete_title", name), if (folder) t("folder_delete_note") else null) {
            FileOpTask({
                fs.delete(app, item).takeIf { it }?.also { RecentFileSystem.update(app) { f -> f.takeUnless { fs.covers(item, it) } } }
            }) { r ->
                if (r.getOrNull() != null && alive(editor)) FileActions.deleted(editor!!, keepTabs) { fs.covers(item, it) }
                finish(r, name, "file_deleted", "file_delete_failed")
            }.execute()
        }
    }

    private fun alive(x: Activity?) = x != null && !x.isFinishing && !x.isDestroyed

    private fun finish(r: Result<Any?>, shown: String, ok: String, failed: String) {
        Notice.show(app, when {
            r.getOrNull() != null -> AppUi.text(app, ok, shown)
            r.exceptionOrNull() is FileAlreadyExistsException -> AppUi.text(app, "file_name_taken", shown)
            else -> AppUi.text(app, failed, name)
        })
        if (alive(a)) done()
    }
}
