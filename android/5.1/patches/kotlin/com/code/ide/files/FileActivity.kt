package com.code.ide.files

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import com.code.ide.files.FileDialog.DialogType
import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.FsJson
import com.code.ide.fs.implementation.recent.RecentFileSystem
import com.code.ide.fs.tasks.CreateFolderTask
import com.code.ide.fs.tasks.listeners.CreateFolderListener
import com.code.ide.ui.AppText
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Screen
import com.code.ide.ui.Ui
import org.json.JSONObject

/**
 * Okno Otwórz / Zapisz jako / wybór folderu (M4b): osobna aktywność zamiast pełnoekranowego Dialogu.
 * Pasek ekranu (folder domowy, nowy folder), karty plików (ścieżka folderu pod „..”), przy zapisie pole nazwy na dole. Odbiorca wyniku żyje w pamięci procesu
 * ([register]); po śmierci procesu lub zamknięciu wywołującego okno po prostu się zamyka.
 */
class FileActivity : Screen() {
    class Request(
        val owner: Context, val type: DialogType, val fileSystem: FileSystem, val folder: FSFolder,
        val suggestedName: String?, val listener: FileSelectedListener?, val pick: Pick? = null,
    )

    /** Wybór folderu docelowego ([DialogType.FOLDER]): bez przenoszonych folderów ([items]), pliki wyszarzone, na dole [button]. */
    class Pick(val title: String, val button: String, val items: List<FSElement>, val picked: (FSFolder) -> Unit)

    private var request: Request? = null
    private lateinit var fs: FileSystem
    private lateinit var folder: FSFolder
    private val files by lazy { ListView(this) }
    private val lister = FolderLister(this) { !isFinishing }
    private var finished = false
    private var up = false   // lista ma wiersz „..”
    private val selection by lazy { FileSelection(files, ::ops) { active -> back.set(up || active) } }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val req = pending[intent.getIntExtra(EXTRA, -1)]
        if (req == null) { finish(); return }
        request = req
        fs = req.fileSystem
        folder = state?.getString(STATE_FOLDER)?.let { FsJson.decode(JSONObject(it), FsJson.resolver(this)) } as? FSFolder ?: req.folder
        val open = req.type == DialogType.OPEN
        val pick = req.pick
        title = pick?.title ?: t(if (open) "file_management_open_file" else "file_management_save_file")
        ListRows.cardList(files)
        files.setOnItemClickListener { _, _, position, _ ->
            val item = files.adapter.getItem(position) as FSElement
            if (!selection.active || !selection.toggle(item)) open(item)
        }
        if (pick == null) files.setOnItemLongClickListener { _, row, position, _ ->
            val item = files.adapter.getItem(position) as FSElement
            if (selection.active) selection.toggle(item) else ops(listOf(item))?.menu(row) { selection.toggle(item) } == true
        }
        val page = page(files)
        if (pick != null) page.addView(AppUi.bottomBar(this, Ui.button(this, pick.button) { picked(pick) }))
        else if (!open) page.addView(nameBar(state == null, req.suggestedName ?: AppText.untitled() + ".txt"))
        AppUi.applyFont(page)
        setContentView(page)
        changeFolder(folder)
    }

    private fun ops(items: List<FSElement>): FileOps? = request?.let { req ->
        FileOps(this, req.owner as? com.code.ide.CodeActivity, fs, folder, items, req.type != DialogType.OPEN) {
            changeFolder(folder, files.onSaveInstanceState())
        }
    }

    /** Pole nazwy i „Utwórz” pod listą; [fill] – nazwa startowa z zaznaczoną częścią przed rozszerzeniem. */
    private fun nameBar(fill: Boolean, start: String): View {
        val name = EditText(this).apply {
            id = android.R.id.edit   // stały identyfikator: tekst wraca po odtworzeniu ekranu
            hint = t("file_name_label")
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            setOnEditorActionListener { _, _, event -> if (event == null || event.action == android.view.KeyEvent.ACTION_UP) create(text.toString()); true }
        }
        if (fill) {
            name.setText(start)
            // po pokazaniu okna (fokus zaznacza wtedy cały tekst): tylko część przed rozszerzeniem
            name.post { name.requestFocus(); start.lastIndexOf('.').let { dot -> if (dot > 0) name.setSelection(0, dot) } }
        }
        val button = Button(this).apply {
            text = t("generic_create")
            AppUi.styleButton(this, AppUi.BTN_PRIMARY)
            setOnClickListener { create(name.text.toString()) }
        }
        return LinearLayout(this).apply {
            gravity = Gravity.BOTTOM
            isBaselineAligned = false
            setPadding(dp(16), dp(8), dp(16), dp(12))
            addView(AppUi.labeled(name, background = AppUi.BACK), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(button, LinearLayout.LayoutParams(WRAP_CONTENT, dp(40)).apply { marginStart = dp(12); bottomMargin = dp(4) })
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        if (request == null) return false
        fun add(id: Int, label: String, icon: String) = menu.add(0, id, 0, t(label)).setIcon(com.code.ide.ui.Icons.get(this, icon))
            .setIconTintList(AppUi.tint(this)).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        if (fs.hasDefaultFolder()) add(M_HOME, "file_home", "home")
        if (fs.canCreateFolders()) add(M_FOLDER, "file_new_folder", "add_folder")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            M_HOME -> changeFolder(fs.getDefaultFolder())
            M_FOLDER -> newFolder()
            android.R.id.home -> finish()   // strzałka zamyka okno, folder wyżej to gest wstecz albo wiersz „..”
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        if (request == null) return
        FsJson.encode(folder)?.let { out.putString(STATE_FOLDER, it.toString()) }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) pending.remove(intent.getIntExtra(EXTRA, -1))
    }

    @Deprecated("Back: najpierw zaznaczenie, potem folder wyżej (wiersz „..”), potem zamknięcie")
    override fun onBackPressed() {
        if (selection.clear()) return
        val first = if (files.count > 0) files.getItemAtPosition(0) else null
        if (first is FSFolder && first.getName() == "..") changeFolder(first)
        else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun open(item: FSElement) {
        if (item is FSFolder) { changeFolder(item); return }
        val file = item as FSFile
        if (fs !is RecentFileSystem) file.fileSystem = fs
        file.fileSystem?.updateLocalPath(this, file)
        deliver(file)
    }

    private fun newFolder() {
        val field = EditText(this).apply { hint = t("folder_name_label"); setSingleLine() }
        AppUi.input(this, t("file_new_folder"), field, t("generic_create")) { dialog ->
            val name = field.text.toString().trim()
            if (name.isEmpty()) return@input
            dialog.dismiss()
            CreateFolderTask(this, fs, folder, name, object : CreateFolderListener {
                override fun failed() { if (!isFinishing) toast(t("error_failed_add_folder")) }
                override fun folderCreated(folder: FSFolder) { if (!isFinishing) changeFolder(folder) }
            }).execute()
        }
    }

    private fun create(name: String) {
        val file = fs.createFile(folder, name) ?: return toast(t("error_save_failed"))
        fs.updateLocalPath(this, file)
        deliver(file)
    }

    /** Wynik do wywołującego, o ile ten jeszcze żyje (zamknięta aktywność = brak akcji zamiast awarii). */
    private fun deliver(file: FSFile) {
        if (finished) return
        finished = true
        val req = request
        finish()
        val owner = req?.owner
        if (req?.listener != null && !(owner is Activity && (owner.isFinishing || owner.isDestroyed))) req.listener.fileSelected(file)
    }

    private fun picked(pick: Pick) {
        if (finished) return
        finished = true
        val owner = request?.owner as? Activity
        finish()
        if (owner != null && !owner.isDestroyed) pick.picked(folder)
    }

    private val back = com.code.ide.ui.BackHook(this) { @Suppress("DEPRECATION") onBackPressed() }

    private fun changeFolder(target: FSFolder, place: android.os.Parcelable? = null) {
        folder = target
        selection.clear()
        lister.list(fs, target, { all ->
            selection.clear()   // zaznaczone w starej liście, gdy trwało czytanie
            val moving = request?.pick?.items?.map { it.getPath() }
            val found = if (moving == null) all else all.filter { it !is FSFolder || it.getName() == ".." || it.getPath() !in moving }
            files.adapter = FileAdapter(this, found, target.getDisplayPath(), moving != null, selection)
            place?.let(files::onRestoreInstanceState)
            up = (found.firstOrNull() as? FSFolder)?.getName() == ".."
            back.set(up)   // wstecz = folder wyżej
        }, {
            AppUi.show(AlertDialog.Builder(this)
                .setTitle(t("error_failed_getting_files"))
                .setPositiveButton(t("generic_retry")) { _, _ -> changeFolder(target) }
                .setNegativeButton(t("generic_cancel"), null))
        })
    }

    companion object {
        const val EXTRA = "com.code.ide.files.request"
        private const val STATE_FOLDER = "folder"
        private const val M_HOME = 1
        private const val M_FOLDER = 2
        private val pending = HashMap<Int, Request>()
        private var next = 0

        @JvmStatic
        fun register(request: Request): Int {
            if (request.pick == null) pending.clear()   // jedno okno naraz (nad nim tylko wybór folderu); porzucone żądania nie trzymają starej aktywności
            pending[++next] = request
            return next
        }
    }
}
