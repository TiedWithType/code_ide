package com.code.ide.storage

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.aor.droidedit.fs.implementation.FileSystem
import com.aor.droidedit.fs.implementation.local.LocalFileSystem
import com.aor.droidedit.fs.implementation.recent.RecentFileSystem
import com.code.ide.compat.AppUi

/**
 * Wybór systemu plików (Otwórz, Zapisz jako): tytuł bez ikony, sekcje jak w „Pamięć i foldery” – pamięć
 * współdzielona, foldery z innych aplikacji (więcej niż jeden = rozwijana lista), pamięć aplikacji – i Ostatnie.
 */
object FileSystemChooser {
    @JvmStatic
    fun show(context: Context, then: (FileSystem) -> Unit) {
        val all = FileSystems.list(context)
        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(context, 4), 0, dp(context, 8)) }
        val builder = AlertDialog.Builder(context)
            .setTitle(AppUi.text(context, "file_management_choose_filesystem"))
            .setView(ScrollView(context).apply { addView(body) })
            .setNegativeButton(AppUi.text(context, "generic_cancel"), null)
        var dialog: AlertDialog? = null
        fun pick(fs: FileSystem) { dialog?.dismiss(); then(fs) }

        val shared = all.filter { it is LocalFileSystem && it !is AppStorageFileSystem }
        val folders = all.filter { it is SafFileSystem && it.tree != null }
        val add = all.filter { it is SafFileSystem && it.tree == null }
        val app = all.filter { it is AppStorageFileSystem }
        val recent = all.filter { it is RecentFileSystem }

        if (shared.isNotEmpty()) { header(body, "storage_shared"); shared.forEach { row(body, it, 0) { pick(it) } } }
        header(body, "storage_saf")
        if (folders.size <= 1) folders.forEach { row(body, it, 0) { pick(it) } }
        else {
            val children = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
            folders.forEach { row(children, it, 1) { pick(it) } }
            val names = folders.joinToString(", ") { FileSystems.label(context, it) }
            val chevron = ImageView(context)
            val group = line(context, "ic_fs_saf", AppUi.text(context, "fs_chooser_folders", folders.size), names, 0) {
                val open = children.visibility != View.VISIBLE
                children.visibility = if (open) View.VISIBLE else View.GONE
                chevron.rotation = if (open) 180f else 0f
            }
            chevron.setImageResource(AppUi.id(context, "ic_fs_expand", "drawable"))
            chevron.imageTintList = ColorStateList.valueOf(color(context, "text_secondary"))
            group.addView(chevron, LinearLayout.LayoutParams(dp(context, 24), dp(context, 24)))
            body.addView(group)
            body.addView(children)
        }
        add.forEach { row(body, it, 0) { pick(it) } }
        if (app.isNotEmpty()) { header(body, "storage_app"); app.forEach { row(body, it, 0) { pick(it) } } }
        if (recent.isNotEmpty()) { header(body, "file_system_recent"); recent.forEach { row(body, it, 0) { pick(it) } } }
        dialog = AppUi.show(builder)
    }

    private fun dp(c: Context, v: Int) = (c.resources.displayMetrics.density * v + 0.5f).toInt()

    private fun color(c: Context, name: String): Int {
        val id = AppUi.id(c, name, "color")
        return if (id != 0) c.getColor(id) else android.graphics.Color.GRAY
    }

    private fun header(parent: LinearLayout, key: String) {
        val c = parent.context
        parent.addView(TextView(c).apply {
            text = AppUi.text(c, key)
            textSize = 13f
            setTextColor(color(c, "accent_primary"))
            setPadding(dp(c, 24), dp(c, 14), dp(c, 24), dp(c, 4))
        })
    }

    private fun row(parent: LinearLayout, fs: FileSystem, level: Int, click: () -> Unit) {
        val c = parent.context
        parent.addView(line(c, null, FileSystems.label(c, fs), null, level, click).apply {
            (getChildAt(0) as ImageView).setImageResource(fs.getIcon())
        })
    }

    private fun line(c: Context, icon: String?, title: String, sub: String?, level: Int, click: () -> Unit): LinearLayout {
        val l = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(c, 52)
            setPadding(dp(c, 24 + 24 * level), dp(c, 6), dp(c, 24), dp(c, 6))
            val a = c.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            background = a.getDrawable(0); a.recycle()
            setOnClickListener { click() }
        }
        l.addView(ImageView(c).apply {
            if (icon != null) setImageResource(AppUi.id(c, icon, "drawable"))
            imageTintList = ColorStateList.valueOf(color(c, "text_secondary"))
        }, LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)).apply { marginEnd = dp(c, 20) })
        val texts = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(c).apply { text = title; textSize = 16f; setTextColor(color(c, "text_primary")) })
        if (!sub.isNullOrEmpty()) texts.addView(TextView(c).apply {
            text = sub; textSize = 13f; maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(color(c, "text_secondary"))
        })
        l.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return l
    }
}
