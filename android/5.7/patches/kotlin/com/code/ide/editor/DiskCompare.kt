package com.code.ide.editor

import android.app.Dialog
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowInsets
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.document.LargeFileGuard
import com.code.ide.fonts.FontsEngine
import com.code.ide.snippets.BlockHighlighter
import com.code.ide.syntax.SyntaxPreview
import com.code.ide.syntax.TokenMarker
import com.code.ide.text.Encoding
import com.code.ide.text.TabWidth
import com.code.ide.theme.ThemeCard
import com.code.ide.theme.ThemeEngine
import com.code.ide.theme.ThemeJson
import com.code.ide.ui.AppUi
import com.code.ide.ui.Icons
import com.code.ide.ui.ListRows
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.ui.onDestroyed
import com.code.ide.util.AppLog
import com.code.ide.util.worker
import java.io.File
import java.io.IOException

/**
 * Porównanie treści karty z plikiem na dysku: okno na cały ekran nad edytorem. „Przywróć” zmienia tekst w edytorze jednym krokiem cofania
 * ([LineDiff.revert]); pliku nie rusza, dopóki użytkownik nie zapisze.
 */
class DiskCompare private constructor(private val a: CodeActivity, private val d: Document, private val disk: CharSequence, private val closed: (Boolean) -> Unit) {
    /** Zestawienie policzone w tle dla wersji [version] dokumentu; barwy składni całych tekstów, od początku. */
    private class Result(val version: Long, val diff: LineDiff, val rows: List<LineDiff.Row>, val old: List<IntArray>, val new: List<IntArray>)

    private var result: Result? = null
    private var steps = 0   // przywrócone zmiany, które można tu cofnąć
    private val dialog = Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar)
    private val theme = ThemeEngine.current(a)
    private val back = theme.getBackground()
    private val plain = theme.getColor(0)
    private val accent = AppUi.fill(a)
    private val secondary = Ui.color(a, "text_secondary")
    private val fonts = ThemeCard.editorFont(a)
    private val face: Typeface = FontsEngine.themeTypeface(a, theme.getFonts()) {} ?: fonts.first
    private val head = BlockHighlighter.blend(back, 0x14FFFFFF)
    private val info = Ui.text(a, "", 13f, false, secondary)
    private val list = ListView(a)
    private val rows = Rows()
    private lateinit var undo: ImageButton
    private lateinit var previous: ImageButton
    private lateinit var next: ImageButton

    private fun t(id: String, vararg args: Any?) = AppUi.text(a, id, *args)
    private fun dp(v: Int) = Ui.dp(a, v)

    private fun show(first: Result) {
        undo = ListRows.iconButton(a, "undo", t("action_bar_undo")) { if (a.compatDocument() !== d) dialog.dismiss() else if (steps > 0) { steps--; EditorChanges.undo(a); compute() } }
        previous = ListRows.iconButton(a, "expand", t("compare_previous")) { jump(-1) }.apply { rotation = 180f }
        next = ListRows.iconButton(a, "expand", t("compare_next")) { jump(1) }
        val title = Ui.text(a, d.getName(), 18f, false, Ui.color(a, "text_primary")).apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.MIDDLE }
        val bar = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(ListRows.iconButton(a, "back", t("assist_close")) { dialog.dismiss() })
            addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, dp(8), 0); addView(title); addView(info) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(undo); addView(previous); addView(next)
        }
        list.apply { adapter = rows; divider = null; selector = ColorDrawable(0); setBackgroundColor(back); contentDescription = t("compare_title") }
        val legend = LinearLayout(a).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
            for ((id, color) in listOf("compare_disk" to OLD, "compare_editor" to NEW)) {
                addView(View(a).apply { background = GradientDrawable().apply { cornerRadius = dp(3).toFloat(); setColor(BlockHighlighter.blend(back, STRONG or color)) } },
                    LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginStart = dp(12); marginEnd = dp(8) })
                addView(Ui.text(a, t(id), 14f, false, secondary).apply { setPadding(0, 0, dp(12), 0) })
            }
        }
        val all = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(AppUi.BACK)
            addView(bar)
            addView(View(a).apply { setBackgroundColor(accent) }, LinearLayout.LayoutParams(MATCH_PARENT, dp(1)))
            addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(legend)
            setOnApplyWindowInsetsListener { v, insets ->
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left, b.top, b.right, b.bottom)
                WindowInsets.CONSUMED
            }
        }
        AppUi.applyFont(all)
        set(first)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setTitle(t("compare_title"))   // dla TalkBack
        dialog.setContentView(all)
        dialog.window?.apply { setBackgroundDrawable(ColorDrawable(AppUi.BACK)); setLayout(MATCH_PARENT, MATCH_PARENT) }
        dialog.setOnDismissListener { closed(result?.diff?.changes?.isNotEmpty() == true) }
        a.onDestroyed(dialog::dismiss)
        dialog.show()
    }

    private fun set(r: Result) {
        result = r
        val n = r.diff.changes.size
        info.text = if (n == 0) t("compare_same") else SpannableStringBuilder(t("compare_count", n)).append(" · ")
            .append("+${r.diff.added}", ForegroundColorSpan(0xFF6CC792.toInt()), 0).append(" ").append("−${r.diff.removed}", ForegroundColorSpan(0xFFF2848C.toInt()), 0)
        for ((b, on) in listOf(undo to (steps > 0), previous to (n > 1), next to (n > 1))) { b.isEnabled = on; b.alpha = if (on) 1f else 0.38f }
        rows.notifyDataSetChanged()
    }

    /** Liczy zestawienie od nowa po zmianie tekstu; wynik starszej wersji przepada. */
    private fun compute() = compute(a, d, disk) { r -> if (dialog.isShowing && r.version == d.textVersion()) set(r) }

    private fun restore(change: Int) {
        val r = result ?: return
        val c = r.diff.changes.getOrNull(change) ?: return
        // pole edytora musi pokazywać dokładnie tekst, z którego policzono pozycje
        if (r.version != d.textVersion() || a.compatDocument() !== d || a.textEditor.length() != r.diff.new.length) return
        LineActions.apply(a.textEditor, r.diff.revert(c))
        steps++
        compute()
    }

    private fun jump(by: Int) {
        val all = result?.rows ?: return
        val at = list.firstVisiblePosition + if (by < 0 && (list.getChildAt(0)?.top ?: 0) < 0) 1 else 0
        val to = if (by > 0) (at + 1 until all.size).firstOrNull { all[it].kind == LineDiff.HEAD } else (at - 1 downTo 0).firstOrNull { all[it].kind == LineDiff.HEAD }
        list.setSelection(to ?: return)
    }

    /** „Linia 5”, „Linie 5–7” albo miejsce usuniętych wierszy – numery z edytora. */
    private fun label(c: LineDiff.Change) = when {
        c.newStart == c.newEnd -> if (c.newStart == 0) t("compare_removed_start") else t("compare_removed", c.newStart)
        c.newEnd - c.newStart == 1 -> t("compare_line", c.newEnd)
        else -> t("compare_lines", c.newStart + 1, c.newEnd)
    }

    private inner class Rows : BaseAdapter() {
        override fun getCount() = result?.rows?.size ?: 0
        override fun getItem(position: Int) = result!!.rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = false
        override fun getViewTypeCount() = 3
        override fun getItemViewType(position: Int) = when (getItem(position).kind) { LineDiff.HEAD -> 1; LineDiff.GAP -> 2; else -> 0 }

        override fun getView(position: Int, old: View?, parent: ViewGroup): View {
            val row = getItem(position)
            return when (getItemViewType(position)) {
                1 -> ((old ?: header()) as LinearLayout).apply {
                    val place = label(result!!.diff.changes[row.change])
                    (getChildAt(0) as TextView).text = place
                    getChildAt(1).apply {
                        contentDescription = t("compare_restore") + ", " + place
                        visibility = if (d.isLocked() || !LineActions.writable(a.textEditor)) View.GONE else View.VISIBLE
                        setOnClickListener { restore(row.change) }
                    }
                }
                2 -> ((old ?: Ui.text(a, "", 13f, false, secondary).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)); setBackgroundColor(head); AppUi.applyFont(this) }) as TextView)
                    .apply { text = t("compare_gap", row.line) }
                else -> ((old ?: code()) as LinearLayout).apply { bind(this, row) }
            }
        }

        private fun header() = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(head)
            addView(Ui.text(a, "", 14f, false, secondary).apply { setPadding(dp(14), 0, dp(8), 0) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(Ui.text(a, t("compare_restore"), 14f, false, accent).apply {
                gravity = Gravity.CENTER
                minHeight = dp(48)
                setPadding(dp(14), 0, dp(14), 0)
                compoundDrawablePadding = dp(6)
                setCompoundDrawablesRelative(Icons.get(a, "undo")?.apply { setBounds(0, 0, dp(18), dp(18)); setTint(accent) }, null, null, null)
                background = ListRows.ripple(a, false)
            })
            AppUi.applyFont(this)
        }

        private fun code() = LinearLayout(a).apply {
            fun part(size: Float) = TextView(a).apply { typeface = face; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); tag = AppUi.KEEP_FONT }
            addView(part(fonts.second).apply { gravity = Gravity.END; setPadding(dp(8), dp(1), dp(6), dp(1)); setTextColor(secondary) })
            addView(part(fonts.second).apply { setPadding(0, dp(1), dp(8), dp(1)); setTextColor(plain) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }

        private fun bind(v: LinearLayout, row: LineDiff.Row) {
            val r = result!!; val diff = r.diff
            val removed = row.kind == LineDiff.OLD
            val lines = if (removed) diff.oldLines else diff.newLines
            val from = lines.start(row.line); val length = minOf(lines.length(row.line), MAX_LINE)
            val text = SpannableString((if (removed) diff.old else diff.new).subSequence(from, from + length).toString())
            val color = when (row.kind) { LineDiff.OLD -> OLD; LineDiff.NEW -> NEW; else -> null }
            if (color != null) diff.inner(row)?.let { (start, oldEnd, newEnd) ->
                val end = minOf(if (removed) oldEnd else newEnd, length)
                if (start < end) text.setSpan(BackgroundColorSpan(BlockHighlighter.blend(back, STRONG or color)), start, end, 0)
            }
            val spans = if (removed) r.old else r.new
            var i = spans.binarySearch { if (it[2] <= from) -1 else 1 }.let { if (it < 0) -it - 1 else it }
            while (i < spans.size && spans[i][1] < from + length) {
                val (id, s, e) = spans[i++]
                if (id in 1 until ThemeJson.SLOTS) text.setSpan(ForegroundColorSpan(theme.getColor(id)), maxOf(s - from, 0), minOf(e - from, length), 0)
            }
            val number = v.getChildAt(0) as TextView; val code = v.getChildAt(1) as TextView
            TabWidth.apply(text, code.paint, a.textEditor.tabSize)
            code.text = text
            val sign = when (row.kind) { LineDiff.OLD -> "−"; LineDiff.NEW -> "+"; else -> " " }
            number.text = (row.line + 1).toString() + sign
            number.minWidth = number.paint.measureText("0".repeat(maxOf(diff.oldLines.count(), diff.newLines.count()).toString().length + 1)).toInt() + number.paddingLeft + number.paddingRight
            v.setBackgroundColor(if (color == null) back else BlockHighlighter.blend(back, WEAK or color))
            v.contentDescription = when (row.kind) { LineDiff.OLD -> t("compare_disk") + ": "; LineDiff.NEW -> t("compare_editor") + ": "; else -> "" } + text
        }
    }

    companion object {
        private const val OLD = 0xE5485D
        private const val NEW = 0x35B46F
        private const val WEAK = 0x46 shl 24
        private const val STRONG = 0x8C shl 24
        /** Dłuższy wiersz (plik zminifikowany) jest pokazany do tego miejsca. */
        private const val MAX_LINE = 5_000
        /** Większe teksty bez barw składni. */
        private const val MAX_COLORED = 500_000
        private val background = worker("compare")

        /** Ma z czym porównać: karta z plikiem, który istnieje na dysku. */
        fun suits(d: Document?): Boolean = d?.getFile()?.fileSystem != null

        /** Czyta plik i pokazuje różnice; [closed] po zamknięciu okna (true – różnice zostały) albo gdy treść jest ta sama. */
        fun show(a: CodeActivity, closed: (Boolean) -> Unit = {}) {
            val d = a.compatDocument() ?: return
            val file = d.getFile() ?: return
            val fs = file.fileSystem ?: return
            fun live() = !a.isFinishing && !a.isDestroyed && a.compatDocument() === d
            fun failed(e: Throwable) { AppLog.e("CodeIDE", "", e as? Exception ?: IOException(e)); LargeFileGuard.report(a.applicationContext, e as? Exception ?: IOException(e), AppUi.text(a, "error_open_failed_msg")) }
            EditorDrawer.progress(a, true)
            background.execute {
                val disk = runCatching { read(a, fs, file) }
                Ui.main.post {
                    EditorDrawer.progress(a, false)
                    if (!live()) return@post
                    val loaded = disk.getOrElse { return@post failed(it) }
                    val text = loaded.getTextSequence()
                    compute(a, d, text) { r ->
                        if (!live()) return@compute
                        if (r.diff.changes.isEmpty()) { if (!d.changed()) d.takeFormat(loaded); Notice.show(a, AppUi.text(a, "compare_same")); closed(false) }
                        else DiskCompare(a, d, text, closed).show(r)
                    }
                }
            }
        }

        /** Plik z jego miejsca, tak jak wczytałby go edytor (kodowanie, końce wierszy). */
        private fun read(a: CodeActivity, fs: com.code.ide.files.FileSystem, file: com.code.ide.files.FSFile): Document {
            if (!fs.isInitialized(a)) fs.initialize(a, false)
            val copy = File.createTempFile("compare", null, a.cacheDir)
            try {
                (fs.read(a, file) ?: throw IOException("no stream")).use { input -> copy.outputStream().use(input::copyTo) }
                return Document(null, Encoding.utf8()).apply { load(a, copy.path) }
            } finally { copy.delete() }
        }

        private fun compute(a: CodeActivity, d: Document, disk: CharSequence, done: (Result) -> Unit) {
            val version = d.textVersion(); val text = d.getTextSequence()
            val marker: TokenMarker? = d.tokenMarker(a)
            background.execute {
                val diff = LineDiff(disk, text)
                fun spans(t: CharSequence) = if (marker == null || diff.changes.isEmpty() || t.length > MAX_COLORED) emptyList() else SyntaxPreview.spans(marker, t)
                val r = Result(version, diff, diff.rows(), spans(disk), spans(text))
                Ui.main.post { done(r) }
            }
        }
    }
}
