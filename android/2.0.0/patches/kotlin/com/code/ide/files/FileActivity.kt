package com.code.ide.files

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.code.ide.files.FileDialog.DialogType
import com.code.ide.files.FileAdapter
import com.code.ide.files.FileSelectedListener
import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.recent.RecentFileSystem
import com.code.ide.fs.tasks.CreateFolderTask
import com.code.ide.fs.tasks.ListFilesTask
import com.code.ide.fs.tasks.listeners.CreateFolderListener
import com.code.ide.fs.tasks.listeners.FileListingListener
import com.code.ide.util.Buttonizer
import com.code.ide.compat.AppText
import com.code.ide.compat.AppUi

/**
 * Okno Otwórz / Zapisz jako (M4b): osobna aktywność zamiast pełnoekranowego Dialogu.
 * Układ `file_dialog` i zachowanie jak w 1.0.0. Odbiorca wyniku żyje w pamięci procesu
 * ([register]); po śmierci procesu lub zamknięciu wywołującego okno po prostu się zamyka.
 */
class FileActivity : Activity() {
    class Request(
        val owner: Context, val type: DialogType, val fileSystem: FileSystem, val folder: FSFolder,
        val suggestedName: String?, val listener: FileSelectedListener?,
    )

    private var request: Request? = null
    private lateinit var fs: FileSystem
    private lateinit var folder: FSFolder
    private lateinit var list: ListView
    private lateinit var progress: ImageView
    private var listing: Int = 0
    private var finished = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val req = pending[intent.getIntExtra(EXTRA, -1)]
        if (req == null) { finish(); return }
        request = req
        fs = req.fileSystem
        folder = state?.getSerializable(STATE_FOLDER) as? FSFolder ?: req.folder
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(AppUi.id(this, "file_dialog", "layout"))
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        title = AppUi.text(this, if (req.type == DialogType.OPEN) "file_management_open_file" else "file_management_save_file")
        list = v("file_list")
        progress = v("getfilesprogress")
        val create = v<Button>("new_file_button")
        val name = v<EditText>("new_file_name")
        val addFolder = v<ImageView>("add_folder")
        val home = v<ImageView>("home_folder")
        val up = v<ImageView>("home_up")
        for (b in listOf(addFolder, home, up)) b.setOnTouchListener(Buttonizer())

        if (req.type == DialogType.OPEN) {
            v<View>("new_file_layout").visibility = View.GONE
            addFolder.visibility = View.GONE
        } else if (state == null) {
            val n = req.suggestedName ?: AppText.untitled() + ".txt"
            name.setText(n)
            // po pokazaniu okna (fokus zaznacza wtedy cały tekst): tylko część przed rozszerzeniem
            name.post { name.requestFocus(); n.lastIndexOf('.').let { dot -> if (dot > 0) name.setSelection(0, dot) } }
        }

        list.setOnItemClickListener { _, _, position, _ -> open(list.adapter.getItem(position) as FSElement) }
        if (fs.hasDefaultFolder()) home.setOnClickListener { changeFolder(fs.getDefaultFolder()) }
        else home.visibility = View.GONE
        if (fs.canCreateFolders() && req.type == DialogType.SAVE) {
            if (state?.getBoolean(STATE_FOLDER_MODE) == true) toggleFolderMode(addFolder, name, clear = false)
            addFolder.setOnClickListener { toggleFolderMode(addFolder, name, clear = true) }
        } else addFolder.visibility = View.GONE
        create.setOnClickListener { create(name) }
        up.setOnClickListener { finish() }
        changeFolder(folder)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        if (request == null) return
        try { out.putSerializable(STATE_FOLDER, folder) } catch (e: RuntimeException) { }
        out.putBoolean(STATE_FOLDER_MODE, v<EditText>("new_file_name").tag == true)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) pending.remove(intent.getIntExtra(EXTRA, -1))
    }

    @Deprecated("Back: najpierw folder wyżej (wiersz „..”), potem zamknięcie")
    override fun onBackPressed() {
        val first = if (list.count > 0) list.getItemAtPosition(0) else null
        if (first is FSFolder && first.getName() == "..") changeFolder(first)
        else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun <T : View> v(name: String): T = findViewById(AppUi.id(this, name, "id"))

    private fun open(item: FSElement) {
        if (item is FSFolder) { changeFolder(item); return }
        val file = item as FSFile
        if (fs !is RecentFileSystem) file.fileSystem = fs
        file.fileSystem?.updateLocalPath(this, file)
        deliver(file)
    }

    private fun create(name: EditText) {
        val text = name.text.toString()
        if (name.tag == true) {
            CreateFolderTask(this, fs, folder, text, object : CreateFolderListener {
                override fun failed() {
                    if (!isFinishing) Toast.makeText(this@FileActivity, AppUi.text(this@FileActivity, "error_failed_add_folder"), Toast.LENGTH_SHORT).show()
                }
                override fun folderCreated(folder: FSFolder) { if (!isFinishing) changeFolder(folder) }
            }).execute()
            return
        }
        val file = fs.createFile(folder, text)
        if (file == null) {
            Toast.makeText(this, AppUi.text(this, "error_save_failed"), Toast.LENGTH_SHORT).show()
            return
        }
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

    private fun toggleFolderMode(button: ImageView, name: EditText, clear: Boolean) {
        val label = v<TextView>("name_mode_label")
        if (clear) name.setText("")
        if (name.tag == true) {
            name.tag = null
            label.text = AppUi.text(this, "file_name_label")
            button.setImageResource(AppUi.id(this, "add_folder", "drawable"))
        } else {
            name.tag = true
            label.text = AppUi.text(this, "folder_name_label")
            button.setImageResource(AppUi.id(this, "new_file", "drawable"))
        }
        name.requestFocus()
    }

    private val back = com.code.ide.compat.BackHook(this) { @Suppress("DEPRECATION") onBackPressed() }

    private fun changeFolder(target: FSFolder) {
        folder = target
        val token = ++listing
        progress.visibility = View.VISIBLE
        ListFilesTask(this, fs, target, object : FileListingListener {
            override fun listingComplete(files: List<FSElement>) {
                if (isFinishing || token != listing) return
                list.adapter = FileAdapter(this@FileActivity, files)
                back.set((files.firstOrNull() as? FSFolder)?.getName() == "..")   // wstecz = folder wyżej
                progress.visibility = View.INVISIBLE
                v<TextView>("current_path").text = target.getDisplayPath()
                if (files.isNotEmpty()) fs.saveLastFolder(this@FileActivity, target)
            }

            override fun listingFailed() {
                fs.forgetLastFolder(this@FileActivity)
                if (isFinishing || token != listing) return
                AppUi.show(AlertDialog.Builder(this@FileActivity)
                    .setTitle(AppUi.text(this@FileActivity, "error_failed_getting_files"))
                    .setPositiveButton(AppUi.text(this@FileActivity, "generic_retry")) { _, _ -> changeFolder(target) }
                    .setNegativeButton(AppUi.text(this@FileActivity, "generic_cancel")) { _, _ -> progress.visibility = View.GONE })
            }
        }).execute()
    }

    companion object {
        const val EXTRA = "com.code.ide.files.request"
        private const val STATE_FOLDER = "folder"
        private const val STATE_FOLDER_MODE = "folder_mode"
        private val pending = HashMap<Int, Request>()
        private var next = 0

        @JvmStatic
        fun register(request: Request): Int {
            pending.clear()   // jedno okno naraz; porzucone żądania nie trzymają starej aktywności
            pending[++next] = request
            return next
        }
    }
}
