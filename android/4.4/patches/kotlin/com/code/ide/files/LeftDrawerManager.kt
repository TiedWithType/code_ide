package com.code.ide.files

import android.content.Context
import android.os.Parcelable
import android.widget.ImageView
import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.recent.RecentFileSystem
import com.code.ide.util.Buttonizer
import com.code.ide.ui.RefreshListView

/**
 * Lista plików w lewej szufladzie: folder bieżący systemu plików,
 * odświeżanie przeciągnięciem, przycisk folderu domowego, wybór pliku.
 */
class LeftDrawerManager(private val context: Context, private val list: RefreshListView, private val homeUp: ImageView) {
    private var fileSystem: FileSystem? = null
    private var folder: FSFolder? = null
    private var listener: FileSelectedListener? = null
    // AUD2-8: wynik listy tylko dla żywej aktywności (jak w oknie plików)
    private val lister = FolderLister(context) { (context as? android.app.Activity)?.let { !it.isFinishing && !it.isDestroyed } ?: true }

    init {
        homeUp.imageTintList = com.code.ide.ui.AppUi.tint(context)
        homeUp.setOnTouchListener(Buttonizer())
        com.code.ide.ui.ListRows.cardList(list)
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
        list.setOnItemLongClickListener { _, row, position, _ ->
            val a = context as? com.code.ide.CodeActivity
            val fs = fileSystem
            val at = folder
            val item = list.adapter.getItem(position) as? FSElement
            a != null && fs != null && at != null && item != null &&
                FileOps(a, a, fs, at, item, false) { if (fileSystem === fs) changeFolder(folder, list.onSaveInstanceState()) }.menu(row)
        }
        list.setOnRefreshListener { changeFolder(folder) }
        homeUp.setOnClickListener { changeFolder(fileSystem?.getDefaultFolder()) }
    }

    private fun changeFolder(target: FSFolder?, place: Parcelable? = null) {
        val fs = fileSystem ?: return
        val f = target ?: return
        folder = f
        list.prepareForRefresh()
        lister.list(fs, f, { files -> list.adapter = FileAdapter(context, files); place?.let(list::onRestoreInstanceState); list.onRefreshComplete() },
            { list.onRefreshComplete() })
    }

    fun clearFiles() {
        lister.cancel()
        list.onRefreshComplete()   // AUD6: anulowane listowanie nie zgłosi końca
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
