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

    private val selection = FileSelection(list, ::ops)

    init {
        homeUp.imageTintList = com.code.ide.ui.AppUi.tint(context)
        homeUp.setOnTouchListener(Buttonizer())
        com.code.ide.ui.ListRows.cardList(list)
        list.setOnItemClickListener { _, _, position, _ ->
            val item = list.adapter.getItem(position) as FSElement?
            if (item == null || !selection.active || !selection.toggle(item)) when (item) {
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
            val item = list.adapter.getItem(position) as? FSElement
            if (item == null) false
            else if (selection.active) selection.toggle(item)
            else ops(listOf(item))?.menu(row) { selection.toggle(item) } == true
        }
        list.setOnRefreshListener { changeFolder(folder) }
        homeUp.setOnClickListener { changeFolder(fileSystem?.getDefaultFolder()) }
    }

    private fun ops(items: List<FSElement>): FileOps? {
        val a = context as? com.code.ide.CodeActivity ?: return null
        val fs = fileSystem ?: return null
        return FileOps(a, a, fs, folder ?: return null, items, false) { if (fileSystem === fs) changeFolder(folder, list.onSaveInstanceState()) }
    }

    /** Wstecz przy otwartej szufladzie: true = odznaczono pozycje, szuflada zostaje. */
    fun back(): Boolean = selection.clear()

    private fun changeFolder(target: FSFolder?, place: Parcelable? = null) {
        val fs = fileSystem ?: return
        val f = target ?: return
        folder = f
        selection.clear()
        list.prepareForRefresh()
        lister.list(fs, f, { files -> selection.clear(); list.adapter = FileAdapter(context, files, selection = selection); place?.let(list::onRestoreInstanceState); list.onRefreshComplete() },
            { list.onRefreshComplete() })
    }

    fun clearFiles() {
        selection.clear()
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
