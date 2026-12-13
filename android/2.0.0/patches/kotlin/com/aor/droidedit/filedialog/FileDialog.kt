package com.aor.droidedit.filedialog

import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import com.aor.droidedit.fs.implementation.FSElement
import com.aor.droidedit.fs.implementation.FSFile
import com.aor.droidedit.fs.implementation.FSFolder
import com.aor.droidedit.fs.implementation.FileSystem
import com.aor.droidedit.util.StringFormatter
import com.code.ide.compat.AppUi
import com.code.ide.files.FileActivity
import com.code.ide.files.FileKinds

fun interface FileSelectedListener {
    fun fileSelected(file: FSFile)
}

/**
 * Dawny dialog Otwórz/Zapisz jako; API bez zmian dla wywołań w smali, ale okno to teraz
 * aktywność [FileActivity]. Parametry i odbiorca idą przez [FileActivity.Request] w pamięci procesu.
 */
class DroidEditFileDialog(
    private val context: Context,
    private val type: DialogType,
    private val fileSystem: FileSystem,
    private val folder: FSFolder?,
) {
    enum class DialogType { OPEN, SAVE }

    private var listener: FileSelectedListener? = null
    private var suggestedName: String? = null

    fun setOnFileSelectedListener(listener: FileSelectedListener?) { this.listener = listener }
    fun setSuggestedName(name: String?) { suggestedName = name }

    fun show() {
        val start = folder ?: fileSystem.getLastFolder(context) ?: fileSystem.getDefaultFolder()
        val id = FileActivity.register(FileActivity.Request(context, type, fileSystem, start, suggestedName, listener))
        context.startActivity(Intent(context, FileActivity::class.java).putExtra(FileActivity.EXTRA, id)
            .apply { if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }
}

/** Wiersz listy plików (okno plików i szuflada). */
class FileAdapter(private val mContext: Context, private val mFiles: List<FSElement>) : BaseAdapter() {
    private val inflater = LayoutInflater.from(mContext)
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private val refresh = Runnable { ui.post { notifyDataSetChanged() } }

    private fun color(name: String): Int {
        val id = AppUi.id(mContext, name, "color")
        return if (id != 0) mContext.getColor(id) else android.graphics.Color.GRAY
    }

    override fun getCount(): Int = mFiles.size
    override fun getItem(position: Int): Any = mFiles[position]
    override fun getItemId(position: Int): Long = position.toLong()
    fun getItemName(position: Int): String = mFiles[position].getName()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val view = convertView ?: inflater.inflate(AppUi.id(mContext, "file_row", "layout"), parent, false)
        val item = mFiles[position]
        fun <T : View> v(name: String): T = view.findViewById(AppUi.id(mContext, name, "id"))
        // nazwa w kolorze tekstu; wyszarzone tylko pliki, które nie są tekstem (FileKinds)
        val dim = item is FSFile && FileKinds.isBinary(item.getName(),
            item.localPath ?: item.getPath().takeIf { it.startsWith("/") }, item.lastModified, refresh)
        v<TextView>("file_name").apply {
            text = getItemName(position)
            setTextColor(color(if (dim) "text_secondary" else "text_primary"))
        }
        v<ImageView>("file_image").apply { setImageResource(item.getIcon()); imageAlpha = if (dim) 110 else 255 }
        val data = v<View>("file_data")
        val size = item.getSize()
        if (size.isEmpty() && item.getLastModified(DateFormat.getDateFormat(mContext)).isEmpty()) {
            data.visibility = View.GONE
        } else {
            data.visibility = View.VISIBLE
            v<TextView>("file_date").text = StringFormatter.getTimeAgo(item.lastModified)
            v<TextView>("file_size").text = size
        }
        return view
    }
}
