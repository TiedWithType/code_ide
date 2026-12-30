package com.code.ide.files

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.editor.GitMarks
import com.code.ide.fs.implementation.local.LocalFile
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.textops.LineDiff
import com.code.ide.theme.ThemeCard
import com.code.ide.tools.GitTool
import com.code.ide.tools.ToolHost
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Notice
import com.code.ide.ui.Screen
import com.code.ide.ui.Ui
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** GIT „Zmiany”: gałąź i pliki inne niż w ostatnim commicie, a z [PATH] – różnice jednego pliku; dotknięcie wiersza otwiera plik w tym miejscu. */
class GitActivity : Screen() {
    private class Change(val path: String, val state: String)
    /** Wiersz różnic; [kind] null – bez zmian, [line] – miejsce w obecnym pliku od zera. */
    private class Line(val text: String, val kind: GitMarks.Kind?, val number: Int, val line: Int)

    private lateinit var status: TextView
    private lateinit var place: ListRows.Row
    private val root by lazy { File(intent.getStringExtra(ROOT).orEmpty()) }
    private val path by lazy { intent.getStringExtra(PATH) }
    private val state by lazy { intent.getStringExtra(STATE).orEmpty() }
    private val adapter by lazy { Rows() }
    private var job: ToolHost.Job? = null
    private var run = 0

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = path?.substringAfterLast('/') ?: t("git_title")
        val list = ListView(this).apply {
            ListRows.cardList(this)
            adapter = this@GitActivity.adapter
            setOnItemClickListener { _, _, i, _ -> tap(this@GitActivity.adapter.items[i]) }
        }
        place = ListRows.row(this, if (path == null) "folder" else "file", path ?: root.name, path?.let { state(this.state) } ?: root.path)
        status = Ui.text(this, "", 14f, false, Ui.secondary(this)).apply { setPadding(dp(24), dp(4), dp(24), dp(8)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        val box = LinearLayout(this).apply {
            setPadding(dp(16), 0, dp(16), dp(4))
            addView(ListRows.cardItem(place.view, first = true, last = true, top = true), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) })
        }
        setContentView(page(list, box, status).also(AppUi::applyFont))
    }

    /** Po powrocie z edytora też: plik mógł się zmienić. */
    override fun onStart() { super.onStart(); load() }
    override fun onStop() { job?.cancel(); job = null; super.onStop() }

    private fun state(s: String) = t(when (s) { "new" -> "git_new"; "deleted" -> "git_deleted"; else -> "git_changed" })
    private fun say(text: String) { status.text = text; status.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE }

    private fun load() {
        val ready = GitTool.ready(this) ?: return finish()
        if (adapter.items.isEmpty()) say(t("git_reading"))
        val path = path
        job = if (path == null) GitTool.status(this, ready, root) { r -> answered(r) { files(r.value as JSONObject) } }
            else if (state == "new") null.also { compare(null) }
            else GitTool.file(this, ready, File(root, path).path) { r -> answered(r) { compare(GitTool.base(r)) } }
    }

    private fun answered(r: ToolHost.Answer, show: () -> Unit) {
        if (r.error == "cancelled" || isDestroyed) return
        job = null
        val refused = GitTool.refused(r)
        if (r.value != null && refused == null) return show()
        rows(emptyList())
        say(if (refused != null) t(refused) else t(if (r.error == "timeout") "tool_timeout" else "tool_failed", "Git"))
    }

    private fun rows(items: List<Any>) { adapter.items = items; adapter.notifyDataSetChanged() }

    private fun files(o: JSONObject) {
        val a = o.getJSONArray("files"); val all = (0 until a.length()).map { a.getJSONObject(it) }.map { Change(it.getString("path"), it.getString("state")) }
        place.sub.text = t("git_branch", o.getString("branch"))
        rows(all)
        say(if (all.isEmpty()) t("git_clean") else t(if (o.optBoolean("more")) "git_more" else "git_count", all.size))
    }

    /** [old] null – pliku nie było w commicie. */
    private fun compare(old: ByteArray?) {
        val file = File(root, path!!); val id = ++run
        Thread({
            var problem: String? = null
            val lines = try {
                // nazwy pochodzą z repozytorium, które może być cudze: tylko zwykłe pliki w jego folderze, także za dowiązaniami
                val now = if (old != null && !file.exists()) ByteArray(0) else if (!file.isFile || !file.canonicalFile.startsWith(root.canonicalFile)) throw IOException("outside") else if (file.length() > GitTool.MAX_FILE) throw IOException("large") else file.readBytes()
                val before = GitTool.text(old ?: ByteArray(0)); val after = GitTool.text(now)
                if (before == null || after == null) { problem = "git_binary"; emptyList() }
                else lines(LineDiff.lines(before), LineDiff.lines(after)).also { if (it.isEmpty()) problem = "git_same" }
            } catch (e: IOException) { problem = if (e.message == "large") "git_large" else "git_gone"; emptyList() }
            Ui.main.post {
                if (isDestroyed || id != run) return@post
                rows(lines)
                say(problem?.let { t(it) } ?: if (lines.size >= MAX_LINES) t("git_long", MAX_LINES) else "")
            }
        }, "git-diff").start()
    }

    /** Zmiany z kilkoma wierszami wokół; nagłówek (napis) przed każdą grupą. */
    private fun lines(old: List<String>, new: List<String>): List<Any> {
        val out = ArrayList<Any>(); val hunks = LineDiff.hunks(old, new); var next = 0
        fun same(until: Int) { while (next < until) { out.add(Line(new[next], null, next, next)); next++ } }
        for ((i, h) in hunks.withIndex()) {
            if (out.size >= MAX_LINES) break
            val from = maxOf(next, h.newFrom - AROUND)
            if (i == 0 || from > next) { next = from; out.add(t("git_line", minOf(from + 1, maxOf(new.size, 1)))) }
            same(h.newFrom)
            for (n in h.oldFrom until minOf(h.oldTo, h.oldFrom + MAX_LINES)) out.add(Line(old[n], GitMarks.Kind.DELETED, n, h.newFrom))
            for (n in h.newFrom until minOf(h.newTo, h.newFrom + MAX_LINES)) out.add(Line(new[n], GitMarks.Kind.ADDED, n, n))
            next = h.newTo
            same(minOf(new.size, next + AROUND, hunks.getOrNull(i + 1)?.newFrom ?: new.size))
        }
        return out.take(MAX_LINES)
    }

    private fun tap(item: Any) {
        if (item is Change) startActivity(intent(this, root).putExtra(PATH, item.path).putExtra(STATE, item.state))
        else if (item is Line && File(root, path!!).isFile) ResultsActivity.open(this, LocalFileSystem(), LocalFile(File(root, path!!)), item.line, 0, 0)
    }

    private inner class Rows : ListRows.DialogAdapter(this) {
        var items: List<Any> = emptyList()
        private val font by lazy { ThemeCard.editorFont(this@GitActivity) }
        override fun getCount() = items.size
        override fun isHeader(i: Int) = items[i] is String
        override fun item(i: Int): View {
            val c = this@GitActivity
            return when (val it = items[i]) {
                is Change -> ListRows.row(c, when (it.state) { "new" -> "add"; "deleted" -> "delete"; else -> "edit" }, it.path.substringAfterLast('/'),
                    listOfNotNull(state(it.state), it.path.substringBeforeLast('/', "").ifEmpty { null }).joinToString(" · ")).view.also(AppUi::applyFont)
                is Line -> TextView(c).apply {
                    val sign = when (it.kind) { GitMarks.Kind.ADDED -> "+"; GitMarks.Kind.DELETED -> "−"; else -> " " }
                    text = (it.number + 1).toString() + " " + sign + " " + it.text.take(MAX_LENGTH)
                    contentDescription = listOfNotNull(it.kind?.let { k -> t(if (k == GitMarks.Kind.ADDED) "git_added" else "git_deleted") }, (it.number + 1).toString(), it.text.take(MAX_LENGTH)).joinToString(" ")
                    tag = AppUi.KEEP_FONT
                    typeface = font.first; textSize = 13f
                    setTextColor(Ui.primary(c))
                    setPadding(dp(12), dp(3), dp(12), dp(3))
                    foreground = it.kind?.let { k -> android.graphics.drawable.ColorDrawable(Color.argb(0x30, Color.red(k.color), Color.green(k.color), Color.blue(k.color))) }
                }
                else -> ListRows.header(c, it as String).also(AppUi::applyFont)
            }
        }
    }

    companion object {
        private const val ROOT = "root"
        private const val PATH = "path"
        private const val STATE = "state"
        private const val AROUND = 3
        private const val MAX_LINES = 3000
        private const val MAX_LENGTH = 1000

        private fun intent(a: Activity, root: File) = Intent(a, GitActivity::class.java).putExtra(ROOT, root.path)

        /** Repozytorium bieżącego pliku albo folderu, który pokazują szukanie i problemy projektu. */
        fun open(a: CodeActivity) {
            val d = a.compatDocument() as? Document
            val file = if (d?.isLocal() == true) d.getPath()?.let { File(it).parentFile } else null
            val dir = file ?: FolderResults.place(a).let { (fs, folder) -> if (fs is LocalFileSystem) File(folder.getPath()) else null }
            val root = GitTool.root(dir) ?: return Notice.show(a, AppUi.text(a, "git_none"))
            a.startActivity(intent(a, root))
        }
    }
}
