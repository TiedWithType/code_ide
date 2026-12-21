package com.code.ide.editor

import com.code.ide.CodeActivity

import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.view.View
import com.code.ide.files.LeftDrawerManager
import com.code.ide.storage.FileSystemChooser
import com.code.ide.storage.FileSystems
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
        // AUD1-4: źródło wybierane w tym samym oknie co Otwórz/Zapisz (FileSystemChooser) – lista zawsze aktualna
        // (nowe foldery SAF bez restartu), bez rozwijanej listy nad nagłówkiem szuflady
        val source: TextView = v("filesystem_source")
        val manager = LeftDrawerManager(a, v<RefreshListView>("file_list"), v<ImageView>("home_folder"))
        source.compoundDrawableTintList = AppUi.tint(a)
        fun show(fs: FileSystem) {
            source.text = FileSystems.label(a, fs)
            source.setCompoundDrawablesRelativeWithIntrinsicBounds(fs.getIcon(), 0, AppUi.id(a, "ic_fs_expand", "drawable"), 0)
        }
        val local = LocalFileSystem()
        manager.setFileSystem(local)
        show(local)
        source.setOnClickListener {
            FileSystemChooser.show(a) { fs -> show(fs); Open(a, manager, fs).execute() }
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
