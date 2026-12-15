package com.code.ide.editor

import com.code.ide.CodeActivity

import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.Toast
import android.widget.AdapterView
import android.view.View
import com.code.ide.files.LeftDrawerManager
import com.code.ide.fs.adapter.FileSystemAdapter
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.fs.tasks.InitializationTask
import com.code.ide.fs.tasks.listeners.InitializationListener
import com.code.ide.ui.AppUi
import com.code.ide.ui.RefreshListView
import com.code.ide.ui.SideDrawer

/**
 * Lewa szuflada plików i pasek postępu
 * pobierania/zapisu zdalnego pliku (updateProgress z $43).
 */
object EditorDrawer {

    @JvmStatic fun attach(a: CodeActivity) {
        fun <T : View> v(name: String): T = a.findViewById(AppUi.id(a, name, "id"))
        val spinner: Spinner = v("filesystem_spinner")
        val systems = FileSystem.getFileSystems(a)
        spinner.adapter = FileSystemAdapter(a, AppUi.id(a, "item_row", "layout"), AppUi.id(a, "text1", "id"), systems.toTypedArray())
        // AUD1-1/2: lista rozwija się pod polem wyboru (nie zasłania nagłówka) i ma tło szuflady, nie motywu systemowego
        spinner.setPopupBackgroundResource(AppUi.id(a, "app_background", "color"))
        spinner.addOnLayoutChangeListener { view, _, top, _, bottom, _, _, _, _ ->
            if (bottom - top > 0) (view as Spinner).dropDownVerticalOffset = bottom - top
        }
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
    private class Open(val a: CodeActivity, val manager: LeftDrawerManager, val fs: FileSystem) : CodeActivity.Action {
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
    @JvmStatic fun progress(a: CodeActivity, visible: Boolean, done: Int, total: Int) {
        val bar: ProgressBar = a.mProgress
        bar.handler?.post {
            bar.max = total
            bar.progress = done
            bar.visibility = if (visible) View.VISIBLE else View.GONE
        }
    }
}
