package com.aor.droidedit

import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.Toast
import android.widget.AdapterView
import android.view.View
import com.aor.droidedit.filedialog.LeftDrawerManager
import com.aor.droidedit.fs.adapter.FileSystemAdapter
import com.aor.droidedit.fs.implementation.FileSystem
import com.aor.droidedit.fs.implementation.local.LocalFileSystem
import com.aor.droidedit.fs.tasks.InitializationTask
import com.aor.droidedit.fs.tasks.listeners.InitializationListener
import com.code.ide.compat.AppUi
import com.code.ide.ui.RefreshListView
import com.code.ide.ui.SideDrawer

/**
 * Lewa szuflada plików (M5y; dawniej initializeLeftDrawer, $32, $33, GenericDrawerAction z $1) i pasek postępu
 * pobierania/zapisu zdalnego pliku (updateProgress z $43).
 */
object EditorDrawer {

    @JvmStatic fun attach(a: DroidEditActivity) {
        fun <T : View> v(name: String): T = a.findViewById(AppUi.id(a, name, "id"))
        val spinner: Spinner = v("filesystem_spinner")
        val systems = FileSystem.getFileSystems(a)
        spinner.adapter = FileSystemAdapter(a, AppUi.id(a, "item_row", "layout"), AppUi.id(a, "text1", "id"), systems.toTypedArray())
        val manager = LeftDrawerManager(a, v<RefreshListView>("file_list"), v<ImageView>("home_folder"))
        manager.setFileSystem(LocalFileSystem())
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) =
                Open(a, manager, systems[position]).execute()
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        manager.setOnFileSelectedListener { file ->
            FileActions.open(a, file)
            v<SideDrawer>("drawer_layout").closeDrawers()
        }
    }

    /** Wybór systemu plików: najpierw inicjalizacja (logowanie, uprawnienia); WAIT → ponowienie po powrocie. */
    private class Open(val a: DroidEditActivity, val manager: LeftDrawerManager, val fs: FileSystem) : DroidEditActivity.Action {
        override fun execute() {
            manager.clearFiles()
            if (fs.isInitialized(a)) return manager.setFileSystem(fs)
            InitializationTask(a, fs, true, object : InitializationListener {
                override fun initializationResult(result: FileSystem.INIT) {
                    when (result) {
                        FileSystem.INIT.SUCCESS -> execute()
                        FileSystem.INIT.WAIT -> a.mWaitingAction = this@Open
                        FileSystem.INIT.FAILED -> Toast.makeText(a, AppUi.text(a, "error_connecting"), Toast.LENGTH_SHORT).show()
                        FileSystem.INIT.CANCELED -> {}
                    }
                }
            }).execute()
        }
    }

    /** Postęp pobierania/zapisu (wątek tła → wątek UI); [done] z [total]. */
    @JvmStatic fun progress(a: DroidEditActivity, visible: Boolean, done: Int, total: Int) {
        val bar: ProgressBar = a.mProgress
        bar.handler?.post {
            bar.max = total
            bar.progress = done
            bar.visibility = if (visible) View.VISIBLE else View.GONE
        }
    }
}
