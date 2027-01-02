package com.code.ide.browser

import android.content.Context
import android.content.Intent
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import com.code.ide.files.FSElement
import com.code.ide.files.FSFile
import com.code.ide.files.FSFolder
import com.code.ide.files.FileKinds
import com.code.ide.files.FileSystem
import com.code.ide.ui.AppText
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import com.code.ide.util.Prefs

fun interface FileSelectedListener {
    fun fileSelected(file: FSFile)
}

/**
 * Otwórz/Zapisz jako: okno to aktywność [FileActivity]. Parametry i odbiorca idą przez [FileActivity.Request] w pamięci procesu.
 */
class FileDialog(
    private val context: Context,
    private val type: DialogType,
    private val fileSystem: FileSystem,
    private val folder: FSFolder?,
) {
    enum class DialogType { OPEN, SAVE, FOLDER }

    private var listener: FileSelectedListener? = null
    private var suggestedName: String? = null
    private var pick: FileActivity.Pick? = null

    fun setOnFileSelectedListener(listener: FileSelectedListener?) { this.listener = listener }
    fun setSuggestedName(name: String?) { suggestedName = name }

    /** Wybór folderu docelowego dla [items]: [title] okna, [button] zatwierdza pokazywany folder. */
    fun pickFolder(title: String, button: String, items: List<FSElement>, picked: (FSFolder) -> Unit) {
        pick = FileActivity.Pick(title, button, items, picked)
        show()
    }

    fun show() {
        val start = folder ?: fileSystem.getLastFolder(context) ?: fileSystem.getDefaultFolder()
        val id = FileActivity.register(FileActivity.Request(context, type, fileSystem, start, suggestedName, listener, pick))
        context.startActivity(Intent(context, FileActivity::class.java).putExtra(FileActivity.EXTRA, id)
            .apply { if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }
}

/**
 * Lista plików (okno plików i szuflada): karty [ListRows], lista przez [ListRows.cardList]. Pliki, których edytor nie otworzy ([FileKinds]), są ukryte;
 * ostatni wiersz mówi ile i je pokazuje (wyszarzone), żeby dało się je przenieść albo usunąć.
 * [path] – ścieżka pokazywanego folderu, opis wiersza „..”; [foldersOnly] – wybór folderu: wszystkie pliki widoczne, wyszarzone i bez reakcji na dotyk; [selection] – zaznaczone pozycje.
 */
class FileAdapter(private val c: Context, private var all: List<FSElement>, private val path: String = "",
                  private val foldersOnly: Boolean = false, private val selection: FileSelection? = null) : BaseAdapter() {
    /** Pokazywane pozycje. */
    var files: List<FSElement> = emptyList()
        private set
    private var refused = 0   // pliki nieobsługiwane w tym folderze
    private var icons: FileIcons? = null

    private class Holder(val row: ListRows.Row, val size: TextView, val card: View)
    private val update = Runnable { arrange(); notifyDataSetChanged() }
    private val refresh = Runnable { Ui.main.removeCallbacks(update); Ui.main.post(update) }

    init { arrange() }

    /** Nowa zawartość tego samego folderu; przewinięcie zostaje. */
    fun show(files: List<FSElement>) { all = files; arrange(); notifyDataSetChanged() }

    private fun refused(item: FSElement) = item is FSFile && FileKinds.isBinary(item.getName(),
        item.localPath ?: item.getPath().takeIf { it.startsWith("/") }, item.lastModified, refresh)

    private fun arrange() {
        icons = FileIcons.of(c)
        val (bad, good) = if (foldersOnly) emptyList<FSElement>() to all else all.partition(::refused)
        refused = bad.size
        files = if (bad.isEmpty() || Prefs.of(c).getBoolean(SHOW_ALL, false)) all else good
    }

    override fun getCount(): Int = files.size + if (refused > 0) 1 else 0
    override fun getItem(position: Int): Any? = files.getOrNull(position)
    override fun getItemId(position: Int): Long = position.toLong()
    override fun areAllItemsEnabled(): Boolean = !foldersOnly && refused == 0
    override fun isEnabled(position: Int): Boolean = position < files.size && (!foldersOnly || files[position] is FSFolder)

    /** Kształt karty zależy od miejsca w liście, więc widok wraca tylko na takie samo miejsce: bit 1 = pierwszy, bit 2 = ostatni. */
    override fun getViewTypeCount(): Int = MORE + 1
    override fun getItemViewType(position: Int): Int = if (position == files.size) MORE else (if (position == 0) 1 else 0) + (if (position == files.lastIndex) 2 else 0)

    private fun create(type: Int): Holder {
        val size = TextView(c).apply { textSize = 13f; setTextColor(Ui.color(c, "text_secondary")); maxLines = 1 }
        val row = ListRows.row(c, "folder", "", null, size)
        for (v in listOf(row.title, row.sub)) { v.maxLines = 1; v.ellipsize = TextUtils.TruncateAt.MIDDLE }
        val card = ListRows.cardItem(row.view, first = type and 1 != 0, last = type and 2 != 0, top = type and 1 != 0)
        AppUi.applyFont(card)
        return Holder(row, size, card).also { card.tag = it }
    }

    /** Wiersz pod listą: ile plików jest ukrytych; dotknięcie pokazuje je albo ukrywa. */
    private fun more(old: View?): View = (old as? TextView ?: TextView(c).apply {
        textSize = 14f
        setTextColor(AppUi.fill(c))
        gravity = android.view.Gravity.CENTER
        minHeight = Ui.dp(c, 48)
        setPadding(Ui.dp(c, 16), 0, Ui.dp(c, 16), 0)
        background = ListRows.ripple(c, false)
        setOnClickListener {
            if (selection?.active == true) return@setOnClickListener   // ukryta pozycja zostałaby zaznaczona
            Prefs.of(c).run { edit().putBoolean(SHOW_ALL, !getBoolean(SHOW_ALL, false)).apply() }
            update.run()
        }
        AppUi.applyFont(this)
    }).apply { text = if (files.size == all.size) AppUi.text(c, "files_unsupported_hide") else AppUi.text(c, "files_unsupported_show", refused) }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        if (position == files.size) return more(convertView)
        val h = convertView?.tag as? Holder ?: create(getItemViewType(position))
        val item = files[position]
        val dim = item is FSFile && (foldersOnly || refused > 0 && refused(item))
        val chosen = selection != null && item in selection
        val accent = AppUi.fill(c)
        h.row.view.isSelected = chosen
        h.row.title.text = item.getName()
        h.row.title.setTextColor(if (chosen) accent else Ui.color(c, if (dim) "text_secondary" else "text_primary"))
        (h.row.view.getChildAt(0) as ImageView).apply { setImageDrawable(fileIcon(context, icons, item)); imageAlpha = if (dim && !chosen) 110 else 255
            imageTintList = if (chosen) android.content.res.ColorStateList.valueOf(accent) else null }
        h.size.text = item.getSize()
        h.size.visibility = if (item.getSize().isEmpty()) View.GONE else View.VISIBLE
        val date = item.getLastModified(DateFormat.getDateFormat(c)).isNotEmpty() || item.getSize().isNotEmpty()
        val up = item.getName() == ".."
        h.row.sub.ellipsize = if (up) TextUtils.TruncateAt.START else TextUtils.TruncateAt.MIDDLE
        h.row.sub.text = if (up) path else if (date) AppText.timeAgo(item.lastModified) else ""
        h.row.sub.visibility = if (h.row.sub.text.isEmpty()) View.GONE else View.VISIBLE
        return h.card
    }

    private companion object {
        const val SHOW_ALL = "showUnsupportedFiles"
        const val MORE = 4   // rodzaj wiersza pod listą
    }
}
