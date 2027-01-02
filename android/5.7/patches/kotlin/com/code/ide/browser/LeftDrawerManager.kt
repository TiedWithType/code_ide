package com.code.ide.browser

import android.content.Context
import android.os.FileObserver
import android.os.Parcelable
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import com.code.ide.files.FSElement
import com.code.ide.files.FSFile
import com.code.ide.files.FSFolder
import com.code.ide.files.FileSystem
import com.code.ide.files.FolderLister
import com.code.ide.files.LocalFolder
import com.code.ide.files.RecentFileSystem
import com.code.ide.files.RefreshGate
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui

/**
 * Lista plików w lewej szufladzie: folder bieżący systemu plików,
 * przycisk folderu domowego, wybór pliku. Lista odświeża się sama: przy otwarciu szuflady, powrocie do aplikacji i zmianie w folderze lokalnym.
 */
class LeftDrawerManager(private val context: Context, private val list: ListView, private val homeUp: ImageView) {
    private var fileSystem: FileSystem? = null
    private var folder: FSFolder? = null
    private var listener: FileSelectedListener? = null
    // AUD2-8: wynik listy tylko dla żywej aktywności (jak w oknie plików)
    private val lister = FolderLister(context) { (context as? android.app.Activity)?.let { !it.isFinishing && !it.isDestroyed } ?: true }

    private val selection = FileSelection(list, ::ops) { active -> if (!active) gate.retry() }
    private val gate: RefreshGate by lazy { RefreshGate({ !shown || touched || selection.active }, { Ui.main.postDelayed(it, DELAY) }, ::reload) }
    private var touched = false
    private var watcher: FileObserver? = null

    /** Pasek wczytywania w odstępie nad pierwszą kartą – nie zasłania ani nie przesuwa listy. */
    private val loading = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        isIndeterminate = true
        indeterminateTintList = AppUi.tint(context)
        visibility = View.INVISIBLE
        translationZ = 1f
    }
    private val showLoading = Runnable { loading.visibility = View.VISIBLE }

    /** Czy szuflada jest na ekranie: tylko wtedy lista się odświeża i śledzi zmiany w folderze. */
    var shown = false
        set(value) {
            if (field == value) return
            field = value
            watch()
            if (value) gate.now()
        }

    init {
        (list.parent as LinearLayout).let {
            it.addView(loading, it.indexOfChild(list), LinearLayout.LayoutParams(-1, Ui.dp(context, 3)).apply { bottomMargin = -height })
        }
        list.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) touched = true
            else if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) { touched = false; gate.retry() }
            false
        }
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
        gate.begin()
        selection.clear()
        watch()
        Ui.main.removeCallbacks(showLoading)
        Ui.main.postDelayed(showLoading, DELAY)
        lister.list(fs, f, { files -> selection.clear(); list.adapter = FileAdapter(context, files, selection = selection); place?.let(list::onRestoreInstanceState); loaded() }, ::loaded)
    }

    private fun loaded() {
        Ui.main.removeCallbacks(showLoading)
        loading.visibility = View.INVISIBLE
        gate.end()
    }

    /** Ciche odświeżenie tego samego folderu; usunięty folder lokalny zastępuje domowy. */
    private fun reload() {
        val fs = fileSystem
        val f = folder
        if (fs == null || f == null || !fs.isInitialized(context)) return gate.end()
        lister.refresh(fs, f) { files ->
            val adapter = list.adapter as? FileAdapter
            when {
                files == null -> if (f is LocalFolder && !f.file.isDirectory) return@refresh changeFolder(fs.getDefaultFolder())
                touched || selection.active -> gate.request()   // zmiana pod palcem otworzyłaby inny plik
                adapter != null -> {
                    val first = list.firstVisiblePosition
                    val top = list.getChildAt(0)?.top ?: 0
                    val old = adapter.files
                    adapter.show(files)
                    val place = RefreshGate.place(old, adapter.files, first)
                    if (place != null) list.setSelectionFromTop(place, top - list.paddingTop)
                }
                else -> list.adapter = FileAdapter(context, files, selection = selection)
            }
            gate.end()
        }
    }

    private fun watch() {
        watcher?.stopWatching()
        watcher = (folder as? LocalFolder)?.takeIf { shown }?.let { f ->
            object : FileObserver(f.file, CREATE or DELETE or MOVED_FROM or MOVED_TO or CLOSE_WRITE or DELETE_SELF or MOVE_SELF) {
                override fun onEvent(event: Int, path: String?) { Ui.main.post { if (watcher === this) gate.request() } }
            }.also { it.startWatching() }
        }
    }

    fun clearFiles() {
        selection.clear()
        lister.cancel()
        loaded()   // AUD6: anulowane listowanie nie zgłosi końca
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

    private companion object {
        /** Tyle czekają zmiany w folderze, żeby odświeżyć listę raz, i pasek, żeby nie migał przy szybkich folderach. */
        const val DELAY = 300L
    }
}

/** Tło przycisku-obrazka podczas dotyku. */
private class Buttonizer : View.OnTouchListener {
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        val image = v as? ImageView ?: return false
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                image.setBackgroundColor(0xFF999999.toInt())
                image.invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                image.setBackgroundColor(0)
                image.invalidate()
            }
        }
        return false
    }
}
