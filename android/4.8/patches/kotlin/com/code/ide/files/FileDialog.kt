package com.code.ide.files

import android.content.Context
import android.content.Intent
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.util.StringFormatter
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui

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

/** Lista plików (okno plików i szuflada): karty [ListRows], lista przez [ListRows.cardList]. */
/** [path] – ścieżka pokazywanego folderu, opis wiersza „..”; [foldersOnly] – wybór folderu: pliki wyszarzone, bez reakcji na dotyk; [selection] – zaznaczone pozycje. */
class FileAdapter(private val c: Context, files: List<FSElement>, private val path: String = "",
                  private val foldersOnly: Boolean = false, private val selection: FileSelection? = null) : BaseAdapter() {
    /** Nowa zawartość tego samego folderu; przewinięcie zostaje. */
    var files: List<FSElement> = files
        set(value) { field = value; notifyDataSetChanged() }

    private class Holder(val row: ListRows.Row, val size: TextView, val card: View)
    private val refresh = Runnable { Ui.main.post { notifyDataSetChanged() } }

    override fun getCount(): Int = files.size
    override fun getItem(position: Int): Any = files[position]
    override fun getItemId(position: Int): Long = position.toLong()
    override fun areAllItemsEnabled(): Boolean = !foldersOnly
    override fun isEnabled(position: Int): Boolean = !foldersOnly || files[position] is FSFolder

    /** Kształt karty zależy od miejsca w liście, więc widok wraca tylko na takie samo miejsce: bit 1 = pierwszy, bit 2 = ostatni. */
    override fun getViewTypeCount(): Int = 4
    override fun getItemViewType(position: Int): Int = (if (position == 0) 1 else 0) + (if (position == files.lastIndex) 2 else 0)

    private fun create(type: Int): Holder {
        val size = TextView(c).apply { textSize = 13f; setTextColor(ListRows.color(c, "text_secondary", android.R.attr.textColorSecondary)); maxLines = 1 }
        val row = ListRows.row(c, "folder", "", null, size)
        for (v in listOf(row.title, row.sub)) { v.maxLines = 1; v.ellipsize = TextUtils.TruncateAt.MIDDLE }
        val card = ListRows.cardItem(row.view, first = type and 1 != 0, last = type and 2 != 0, top = type and 1 != 0)
        AppUi.applyFont(card)
        return Holder(row, size, card).also { card.tag = it }
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val h = convertView?.tag as? Holder ?: create(getItemViewType(position))
        val item = files[position]
        // nazwa w kolorze tekstu; wyszarzone pliki, które nie są tekstem (FileKinds), a przy wyborze folderu wszystkie
        val dim = item is FSFile && (foldersOnly || FileKinds.isBinary(item.getName(),
            item.localPath ?: item.getPath().takeIf { it.startsWith("/") }, item.lastModified, refresh))
        val chosen = selection != null && item in selection
        val accent = AppUi.fill(c)
        h.row.view.isSelected = chosen
        h.row.title.text = item.getName()
        h.row.title.setTextColor(if (chosen) accent else ListRows.color(c, if (dim) "text_secondary" else "text_primary", android.R.attr.textColorPrimary))
        (h.row.view.getChildAt(0) as ImageView).apply { setImageDrawable(com.code.ide.ui.Icons.get(context, item.getIcon())); imageAlpha = if (dim && !chosen) 110 else 255
            imageTintList = if (chosen) android.content.res.ColorStateList.valueOf(accent) else AppUi.tint(context) }
        h.size.text = item.getSize()
        h.size.visibility = if (item.getSize().isEmpty()) View.GONE else View.VISIBLE
        val date = item.getLastModified(DateFormat.getDateFormat(c)).isNotEmpty() || item.getSize().isNotEmpty()
        val up = item.getName() == ".."
        h.row.sub.ellipsize = if (up) TextUtils.TruncateAt.START else TextUtils.TruncateAt.MIDDLE
        h.row.sub.text = if (up) path else if (date) StringFormatter.getTimeAgo(item.lastModified) else ""
        h.row.sub.visibility = if (h.row.sub.text.isEmpty()) View.GONE else View.VISIBLE
        return h.card
    }
}
