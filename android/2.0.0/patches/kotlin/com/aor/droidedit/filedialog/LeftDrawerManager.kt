package com.aor.droidedit.filedialog

import android.content.Context
import android.widget.ImageView
import com.aor.droidedit.fs.implementation.FSElement
import com.aor.droidedit.fs.implementation.FSFile
import com.aor.droidedit.fs.implementation.FSFolder
import com.aor.droidedit.fs.implementation.FileSystem
import com.aor.droidedit.fs.implementation.recent.RecentFileSystem
import com.aor.droidedit.fs.tasks.ListFilesTask
import com.aor.droidedit.fs.tasks.listeners.FileListingListener
import com.aor.droidedit.util.Buttonizer
import com.code.ide.ui.RefreshListView

/**
 * Lista plików w lewej szufladzie (M5y; dawniej smali LeftDrawerManager i $1–$4): folder bieżący systemu plików,
 * odświeżanie przeciągnięciem, przycisk folderu domowego, wybór pliku.
 */
class LeftDrawerManager(private val context: Context, private val list: RefreshListView, private val homeUp: ImageView) {
    private var fileSystem: FileSystem? = null
    private var folder: FSFolder? = null
    private var listener: FileSelectedListener? = null

    init {
        homeUp.setOnTouchListener(Buttonizer())
        list.setOnItemClickListener { _, _, position, _ ->
            when (val item = list.adapter.getItem(position) as FSElement?) {
                is FSFolder -> changeFolder(item)
                is FSFile -> listener?.let { l ->
                    val fs = fileSystem
                    if (fs !is RecentFileSystem) item.fileSystem = fs
                    item.fileSystem?.updateLocalPath(context, item)
                    l.fileSelected(item)
                }
                else -> {}
            }
        }
        list.setOnRefreshListener { changeFolder(folder) }
        homeUp.setOnClickListener { changeFolder(fileSystem?.getDefaultFolder()) }
    }

    private fun changeFolder(target: FSFolder?) {
        val fs = fileSystem ?: return
        val f = target ?: return
        folder = f
        list.prepareForRefresh()
        ListFilesTask(context, fs, f, object : FileListingListener {
            override fun listingComplete(files: List<FSElement>) {
                list.adapter = FileAdapter(context, files)
                if (files.isNotEmpty()) fs.saveLastFolder(context, f)
                list.onRefreshComplete()
            }

            override fun listingFailed() {
                fs.forgetLastFolder(context)
                list.onRefreshComplete()
            }
        }).execute()
    }

    fun clearFiles() {
        list.adapter = FileAdapter(context, ArrayList())
    }

    fun setFileSystem(fs: FileSystem) {
        fileSystem = fs
        homeUp.visibility = if (fs.hasDefaultFolder()) ImageView.VISIBLE else ImageView.GONE
        changeFolder(fs.getLastFolder(context) ?: fs.getDefaultFolder())
    }

    fun setOnFileSelectedListener(l: FileSelectedListener?) {
        listener = l
    }
}
