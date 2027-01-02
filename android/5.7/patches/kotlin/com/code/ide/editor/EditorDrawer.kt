package com.code.ide.editor

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import com.code.ide.CodeActivity
import com.code.ide.browser.LeftDrawerManager
import com.code.ide.files.FileSystem
import com.code.ide.files.FileSystemChooser
import com.code.ide.files.FilesEngine
import com.code.ide.files.LocalFileSystem
import com.code.ide.files.StorageAccess
import com.code.ide.ui.AppUi
import com.code.ide.ui.Icons
import com.code.ide.ui.Notice
import com.code.ide.ui.SideDrawer

/** Lewa szuflada plików i pasek pracy nad dużym plikiem. */
object EditorDrawer {

    fun attach(a: CodeActivity) {
        fun <T : View> v(name: String): T = a.findViewById(AppUi.id(a, name, "id"))
        // AUD1-4: źródło wybierane w tym samym oknie co Otwórz/Zapisz (FileSystemChooser) – lista zawsze aktualna
        // (nowe foldery SAF bez restartu), bez rozwijanej listy nad nagłówkiem szuflady
        val source: TextView = v("filesystem_source")
        val home = v<ImageView>("home_folder").apply { setImageDrawable(Icons.get(a, "home")) }
        val manager = LeftDrawerManager(a, v<ListView>("file_list"), home)
        val drawer = v<SideDrawer>("drawer_layout")
        drawer.getChildAt(1).accessibilityPaneTitle = AppUi.text(a, "drawer_files")
        a.textEditor.extraActions = mapOf(AppUi.id(a, "drawer_layout", "id") to (AppUi.text(a, "drawer_open") to drawer::openDrawer))
        var open = false
        var started = true
        fun shown() { manager.shown = open && started }
        drawer.onBack = manager::back
        drawer.onShown = { open = it; shown() }
        a.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(x: Activity) { started = true; shown() }
            override fun onActivityStopped(x: Activity) { started = false; shown() }
            override fun onActivityCreated(x: Activity, state: Bundle?) {}
            override fun onActivityResumed(x: Activity) {}
            override fun onActivityPaused(x: Activity) {}
            override fun onActivitySaveInstanceState(x: Activity, state: Bundle) {}
            override fun onActivityDestroyed(x: Activity) {}
        })
        source.compoundDrawableTintList = AppUi.tint(a)
        fun show(fs: FileSystem) {
            source.text = FilesEngine.label(a, fs)
            source.setCompoundDrawablesRelativeWithIntrinsicBounds(Icons.get(a, fs.getIcon()), null, Icons.get(a, "expand"), null)
        }
        val local = LocalFileSystem()
        manager.setFileSystem(local)
        show(local)
        source.setOnClickListener {
            FileSystemChooser.show(a) { fs -> Open(a, manager, fs, ::show).execute() }
        }
        manager.setOnFileSelectedListener { file ->
            FileActions.open(a, file)
            drawer.closeDrawers()
        }
    }

    /** Wybór systemu plików: najpierw inicjalizacja (logowanie, uprawnienia); WAIT → ponowienie po powrocie. */
    private class Open(val a: CodeActivity, val manager: LeftDrawerManager, val fs: FileSystem, val show: (FileSystem) -> Unit) : StorageAccess.Waiting {
        override fun execute() {
            manager.clearFiles()
            show(fs)   // także po powrocie: dodany folder ma już nazwę
            if (fs.isInitialized(a)) return manager.setFileSystem(fs)
            FilesEngine.initialize(a, fs) {
                when (it) {
                    FileSystem.INIT.SUCCESS -> execute()
                    FileSystem.INIT.WAIT -> a.mWaitingAction = this
                    FileSystem.INIT.FAILED -> Notice.show(a, AppUi.text(a, "error_connecting"))
                }
            }
        }
    }

    /** Pasek pracy nad dużym plikiem (z dowolnego wątku). */
    fun progress(a: CodeActivity, visible: Boolean) {
        val bar: ProgressBar = a.mProgress
        bar.handler?.post { bar.visibility = if (visible) View.VISIBLE else View.GONE }
    }
}
