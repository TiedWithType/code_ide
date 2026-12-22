package com.code.ide.editor

import android.app.AlertDialog
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.textops.Symbols
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import java.util.concurrent.atomic.AtomicBoolean

/** NAV1: okno listy symboli bieżącego pliku z filtrem; wybór przenosi kursor na symbol. */
object SymbolsDialog {
    @JvmStatic
    fun show(a: CodeActivity) {
        if (a.isFinishing) return
        val editor = a.textEditor
        val doc = a.compatDocument() as? Document
        val mode = doc?.getSyntaxName(a)
        val content = editor.text
        val snapshot: CharSequence = if (content.length > Symbols.MAX_CHARS) content.subSequence(0, Symbols.MAX_CHARS).toString() else content.toString()
        val density = a.resources.displayMetrics.density
        fun px(v: Int) = (v * density).toInt()

        var all: List<Symbols.Symbol> = emptyList()
        var depth = IntArray(0)
        var shown: List<Int> = emptyList()
        val secondary = Ui.appColor(a, "text_secondary", -0x555556)
        val adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(p: Int) = all[shown[p]]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, convert: View?, parent: ViewGroup?): View {
                val tv = (convert as? TextView) ?: TextView(a).apply {
                    textSize = 15f; minHeight = px(40); setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END
                    gravity = android.view.Gravity.CENTER_VERTICAL
                }
                val i = shown[p]; val s = all[i]
                tv.setPadding(px(24 + 14 * depth[i]), 0, px(24), 0)
                val b = SpannableStringBuilder()
                b.append(s.kind, ForegroundColorSpan(secondary), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                b.append("  ")
                b.append(s.name, StyleSpan(Typeface.BOLD), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                b.append("  ")
                b.append(":${s.line + 1}", ForegroundColorSpan(secondary), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                tv.text = b
                return tv
            }
        }
        fun refilter(q: String) {
            shown = all.indices.filter { q.isBlank() || all[it].name.contains(q.trim(), ignoreCase = true) }
            adapter.notifyDataSetChanged()
        }
        val filter = AppUi.search(a, AppUi.text(a, "symbols_filter")) { refilter(it) }
        val status = TextView(a).apply { text = AppUi.text(a, "symbols_working"); setPadding(px(24), px(8), px(24), px(8)) }
        val list = ListView(a).apply { this.adapter = adapter; divider = null }
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, px(8), 0, 0)
            addView(AppUi.labeled(filter).apply { setPadding(px(24), 0, px(24), 0) })
            addView(status)
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(420)))
        }
        AppUi.applyFont(box)
        val cancelled = AtomicBoolean(false)
        val dialog = AppUi.show(AlertDialog.Builder(a)
            .setTitle(AppUi.text(a, "symbols_title"))
            .setView(box)
            .setNegativeButton(AppUi.text(a, "generic_cancel"), null))
        dialog.setOnDismissListener { cancelled.set(true) }

        list.setOnItemClickListener { _, _, p, _ ->
            val s = all[shown[p]]
            dialog.dismiss()
            if (s.offset <= editor.text.length) {
                editor.requestFocus()
                editor.setSelection(s.offset)
            }
        }
        Thread({
            val found = try { Symbols.find(mode, snapshot) { cancelled.get() } } catch (e: Exception) { emptyList() }
            a.runOnUiThread {
                if (cancelled.get() || a.isFinishing) return@runOnUiThread
                all = found; depth = Symbols.depths(found)
                if (found.isEmpty()) status.text = AppUi.text(a, "symbols_none")
                else status.visibility = View.GONE
                refilter(filter.text.toString())
            }
        }, "CodeIDE-Symbols").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }.start()
    }
}
