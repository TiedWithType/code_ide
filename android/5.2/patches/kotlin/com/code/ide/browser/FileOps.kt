package com.code.ide.browser

import android.app.Activity
import android.app.AlertDialog
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.code.ide.CodeActivity
import com.code.ide.editor.FileActions
import com.code.ide.files.FSElement
import com.code.ide.files.FSFile
import com.code.ide.files.FSFolder
import com.code.ide.files.FileSystem
import com.code.ide.files.FilesEngine
import com.code.ide.files.RecentFileSystem
import com.code.ide.files.Trash
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import java.nio.file.FileAlreadyExistsException

/**
 * Operacje na pliku albo folderze po przytrzymaniu wiersza ([items] – jeden; kilka zaznaczonych: tylko przeniesienie i kopia) – szuflada (LeftDrawerManager) i okno plików (FileActivity): zmiana nazwy,
 * przeniesienie, kopia (w obrębie tego samego miejsca, bez nadpisywania) i usunięcie. [editor] – edytor z kartami, które idą za plikiem;
 * [keepTabs] – karty usuniętych plików zostają (okno zapisu: zapisywana karta jest jeszcze potrzebna); [done] po próbie, także nieudanej.
 */
class FileOps(
    private val a: Activity, private val editor: CodeActivity?, private val fs: FileSystem, private val folder: FSFolder,
    private val items: List<FSElement>, private val keepTabs: Boolean, private val done: () -> Unit,
) {
    private val app = a.applicationContext
    private val item = items.first()
    private val name = if (items.size == 1) item.getName() else AppUi.text(a, "files_many", items.size)
    private fun t(key: String, vararg args: Any) = AppUi.text(a, key, *args)

    /** Menu przy wierszu, [select] zaczyna zaznaczanie; false = na tym wierszu („..”, „Ostatnie”) nie ma operacji. */
    fun menu(row: View, select: () -> Unit): Boolean {
        if (fs is RecentFileSystem || name == "..") return false
        Dialogs.dropdown(row, listOf(
            Dialogs.Choice(t("generic_delete"), danger = true) { delete() },
            Dialogs.Choice(t("file_rename")) { rename() },
            Dialogs.Choice(t("file_move")) { pick(true) },
            Dialogs.Choice(t("shortcut_copy")) { pick(false) },
            Dialogs.Choice(t("file_select"), click = select)))
        return true
    }

    private fun rename() {
        val field = EditText(a).apply { hint = t(if (item is FSFolder) "folder_name_label" else "file_name_label"); setSingleLine(); setText(name) }
        Dialogs.input(a, t("file_rename"), field) { dialog ->
            val new = field.text.toString().trim()
            if (new.isEmpty()) return@input
            dialog.dismiss()
            if (new != name) relocate(new, "file_renamed", "file_rename_failed") { fs.rename(app, item, new) }
        }
        val dot = if (item is FSFolder) -1 else name.lastIndexOf('.')
        field.post { field.setSelection(0, if (dot > 0) dot else name.length) }
    }

    fun pick(move: Boolean) = FileDialog(a, FileDialog.DialogType.FOLDER, fs, folder)
        .pickFolder(t(if (move) "file_move_title" else "file_copy_title", name), t(if (move) "file_move_here" else "file_copy_here"), items) { to ->
            if (items.size > 1) transferAll(to, move)
            else if (move) relocate(name, "file_moved", "file_move_failed") { fs.transfer(app, item, to, true) }
            else run({ fs.transfer(app, item, to, false) }) { r -> finish(r, r.getOrNull()?.getName() ?: name, "file_copied", "file_copy_failed") }
        }

    /** Zmiana nazwy i przeniesienie: w tym samym zadaniu nowe miejsce plików z kart i „Ostatnich”. */
    private fun relocate(to: String, ok: String, failed: String, work: () -> FSElement?) {
        val open = openFiles()
        run({ carry(item, open, work) }) { r ->
            r.getOrNull()?.let { files -> if (alive(editor)) FileActions.moved(editor!!, files) }
            finish(r, to, ok, failed)
        }
    }

    private fun openFiles(): List<FSFile> = editor?.let { e -> FileActions.openFiles(e) { f -> items.any { fs.inPath(it, f) } } }.orEmpty()

    /** [work] zmienia miejsce [item]; wynik: pliki z kart [open] i ich nowe miejsca, null = nieudane. Wątek tła. */
    private fun carry(item: FSElement, open: List<FSFile>, work: () -> FSElement?): List<Pair<FSFile, FSFile?>>? {
        // zmienione na dysku przed operacją: karta ma o tym nadal ostrzec, więc zachowuje swój stary czas
        val stale = open.filter { it.isDownloaded && fs.inPath(item, it) && fs.lastModified(app, it) > it.lastModified }
        return work()?.let { new ->
            fun find(f: FSFile) = try { fs.relocated(app, item, new, f)?.also { if (f in stale) it.lastModified = f.lastModified } } catch (e: Exception) { null }
            RecentFileSystem.update(app) { if (fs.covers(item, it)) find(it) else it }
            open.filter { fs.covers(item, it) }.map { it to find(it) }
        }
    }

    /** Zaznaczone po kolei: błąd jednej pozycji nie zatrzymuje reszty; komunikat podaje liczbę udanych i pierwszy błąd. */
    private fun transferAll(to: FSFolder, move: Boolean) {
        val open = if (move) openFiles() else emptyList()
        run({
            items.map { one ->
                one to try {
                    Result.success(if (move) carry(one, open) { fs.transfer(app, one, to, true) }
                        else fs.transfer(app, one, to, false)?.let { emptyList() })
                } catch (e: Exception) {
                    AppLog.e("CodeIDE", "file operation", e)
                    Result.failure(e)
                }
            }
        }) { r ->
            val all = r.getOrDefault(emptyList())
            if (alive(editor)) FileActions.moved(editor!!, all.flatMap { it.second.getOrNull().orEmpty() })
            val bad = all.filter { it.second.getOrNull() == null }
            val failed = if (move) "file_move_failed" else "file_copy_failed"
            Notice.show(app, when {
                all.isEmpty() -> AppUi.text(app, failed, name)
                bad.isEmpty() -> AppUi.text(app, if (move) "file_moved" else "file_copied", name)
                else -> bad.first().let { (one, why) ->
                    AppUi.text(app, "files_part", all.size - bad.size, all.size, problem(why, one.getName(), one.getName(), failed))
                }
            }, ms = if (all.isNotEmpty() && bad.isEmpty()) Notice.SHORT else 0)
            if (alive(a)) done()
        }
    }

    /** Do kosza, a gdy to miejsce go nie ma albo się nie udało ([forever]) – na zawsze, po osobnym pytaniu. */
    private fun delete(forever: Boolean = Trash.folder(fs) == null) {
        val folder = item is FSFolder
        Dialogs.confirmDelete(a, t(if (folder) "folder_delete_title" else "file_delete_title", name),
            if (folder) t("folder_delete_note") else null, if (forever && Trash.folder(fs) != null) t("trash_refused") else null,
            undo = !forever, later = if (forever) null else t("trash_note", Trash.DAYS)) {
            val open = openFiles()
            var entry: Trash.Entry? = null
            run({
                val ok = if (forever) fs.delete(app, item) else Trash.move(fs, item).also { entry = it } != null
                // usunięte tylko częściowo: karty plików, których już nie ma, też nie mogą wyglądać na zapisane
                val gone = open.filter { fs.covers(item, it) && (ok || fs.missing(app, it)) }
                if (ok) RecentFileSystem.update(app) { f -> f.takeUnless { fs.covers(item, it) } }
                ok to gone
            }) { r ->
                val (ok, gone) = r.getOrNull() ?: (false to emptyList())
                if (alive(editor)) FileActions.deleted(editor!!, keepTabs || !ok) { it in gone }
                val moved = entry
                if (!forever && moved == null && alive(a)) return@run delete(true)
                if (moved != null) {
                    Notice.show(app, AppUi.text(app, "trash_moved", name), action = AppUi.text(app, "action_bar_undo")) { restore(moved) }
                    if (alive(a)) done()
                    return@run
                }
                finish(if (ok) r else Result.success(null), name, "file_deleted", "file_delete_failed")
            }
        }
    }

    private fun restore(entry: Trash.Entry) = FilesEngine.run("file operation", { entry.restore() }) { r ->
        Notice.show(app, r.getOrNull()?.let { AppUi.text(app, "trash_restored", it.name) } ?: AppUi.text(app, "trash_restore_failed", entry.name), ms = if (r.getOrNull() != null) Notice.SHORT else 0)
        if (alive(a)) done()
    }

    private fun <T> run(work: () -> T, then: (Result<T>) -> Unit) = busy(a, name, work, then)

    private fun alive(x: Activity?) = x != null && !x.isFinishing && !x.isDestroyed

    private fun finish(r: Result<Any?>, shown: String, ok: String, failed: String) {
        Notice.show(app, if (r.getOrNull() != null) AppUi.text(app, ok, shown) else problem(r, shown, name, failed), ms = if (r.getOrNull() != null) Notice.SHORT else 0)
        if (alive(a)) done()
    }

    private fun problem(r: Result<Any?>, shown: String, name: String, failed: String) = when (r.exceptionOrNull()) {
        is FileAlreadyExistsException -> AppUi.text(app, "file_name_taken", shown)
        is UnsupportedOperationException -> AppUi.text(app, "folder_copy_only", name)
        else -> AppUi.text(app, failed, name)
    }

    companion object {
        private const val SHOW_AFTER = 300L

        /**
         * [work] w tle pod oknem, którego nie da się zamknąć: zapis albo otwarcie pliku w trakcie trafiłoby w stare miejsce. Okno od razu
         * zatrzymuje dotyk i klawisze, a widać je dopiero po chwili (krótkie operacje nie migają).
         */
        fun <T> busy(a: Activity, name: CharSequence, work: () -> T, then: (Result<T>) -> Unit) {
            val wait = Dialogs.show(AlertDialog.Builder(a).setCancelable(false).setView(LinearLayout(a).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Ui.dp(a, 24), Ui.dp(a, 20), Ui.dp(a, 24), Ui.dp(a, 20))
                addView(ProgressBar(a), LinearLayout.LayoutParams(Ui.dp(a, 32), Ui.dp(a, 32)))
                addView(Ui.text(a, name, 14f, false, Ui.secondary(a)), LinearLayout.LayoutParams(-2, -2).apply { marginStart = Ui.dp(a, 16) })
                AppUi.applyFont(this)
            }))
            val window = wait.window
            window?.decorView?.alpha = 0f
            window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window?.decorView?.postDelayed({ if (wait.isShowing) { window.decorView.alpha = 1f; window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND) } }, SHOW_AFTER)
            FilesEngine.run("file operation", work) { r ->
                if (!a.isDestroyed && wait.isShowing) wait.dismiss()
                then(r)
            }
        }
    }
}
