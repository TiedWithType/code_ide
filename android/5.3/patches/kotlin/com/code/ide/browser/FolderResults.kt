package com.code.ide.browser

import android.app.Activity
import android.content.Context
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.editor.CodeEngine
import com.code.ide.editor.SearchReplace
import com.code.ide.files.AppStorageFileSystem
import com.code.ide.files.FSFile
import com.code.ide.files.FSFolder
import com.code.ide.files.FileSystem
import com.code.ide.files.FilesEngine
import com.code.ide.files.FolderSearch
import com.code.ide.files.FolderWalk
import com.code.ide.files.FsJson
import com.code.ide.files.LocalFile
import com.code.ide.files.Replacement
import com.code.ide.files.ResultRow
import com.code.ide.files.StorageAccess
import com.code.ide.tools.BunTool
import com.code.ide.tools.Problem
import com.code.ide.tools.ToolHost
import com.code.ide.tools.ToolsEngine
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.Prefs
import java.io.File
import java.util.regex.Pattern
import org.json.JSONArray
import org.json.JSONObject

/** Wyniki szukania, sprawdzania folderu ([tool]) albo użycia nazwy ([rename]); żyją dłużej niż ekran, więc obrót i powrót z pliku nic nie gubią. Wątek interfejsu. */
internal class FolderResults(private val app: Context, var fs: FileSystem, var folder: FSFolder, val tool: ToolsEngine.Tool?, val rename: Rename? = null) {
    /** Nazwa [old] w [start] tekstu [text] pliku [path] ma się nazywać [new]; null = same użycia. [files] – niezapisane inne pliki. */
    class Rename(val path: String, val text: String, val start: Int, val old: String, val new: String?, val files: JSONObject = JSONObject())

    class Group(val path: String, val file: FSFile, val rows: List<ResultRow>, /** Skrót przeszukanej treści. */ val seen: Int = 0) { /** Wybrany do zamiany. */ var on = true; /** Nie UTF-8: zapis zniszczyłby znaki. */ var odd = false }

    var groups: List<Group> = emptyList()
        private set
    var status: String = ""
        private set
    var running = false
        private set
    var query: String? = null
        private set
    /** Pokazany ekran. */
    var changed: (() -> Unit)? = null
    private var pattern: Pattern? = null
    /** Tekst zamiany w podglądzie; null = zwykłe wyniki. */
    var with: String? = null
        private set
    /** Limit plików albo trafień: zamiana też obejmie tylko część. */
    private var partial = false
    private var run = 0
    @Volatile private var active = 0
    private var job: ToolHost.Job? = null
    private var asked: JSONObject? = null
    /** Niezapisane karty szuka się po tym, co widać w edytorze. */
    var unsaved: Map<String, String> = emptyMap()

    private fun t(key: String, vararg args: Any) = AppUi.text(app, key, *args)

    private fun begin(text: String): Int {
        stop()
        groups = emptyList(); with = null; partial = false; running = true; status = text
        changed?.invoke()
        return run.also { active = it }
    }

    private fun end(id: Int, found: List<Group>, text: String) {
        if (id != run) return
        groups = found; running = false; status = text
        changed?.invoke()
    }

    fun stop() {
        run++; active = 0
        job?.cancel(); job = null
        asked?.let(CodeEngine::cancel); asked = null
        if (running) { running = false; status = t("search_stopped"); changed?.invoke() }
    }

    fun search(text: String, regex: Boolean, ignoreCase: Boolean) {
        val pattern = SearchReplace.pattern(text, ignoreCase, regex)
        val fs = fs; val folder = folder; val unsaved = unsaved
        query = text; this.pattern = pattern
        val id = begin(t("symbols_working"))
        Thread({
            val out = ArrayList<Group>(); var rows = 0; var files = 0
            var whole = true
            val error = try {
                whole = FolderWalk.walk(app, fs, folder, { active != id }) { e ->
                    val content = unsaved[key(fs, e.file)] ?: try { FolderSearch.text(e.file.getName()) { fs.read(app, e.file) ?: throw java.io.IOException() } }
                        catch (x: java.io.IOException) { null } catch (x: RuntimeException) { null }
                    if (content != null) {
                        files++
                        val found = FolderSearch.find(content, pattern, FolderSearch.MAX_ROWS - rows) { active != id }
                        if (found.isNotEmpty()) { out.add(Group(e.path, e.file, found, content.hashCode()).apply { odd = '\uFFFD' in content }); rows += found.size }
                    }
                    rows < FolderSearch.MAX_ROWS
                }
                null
            } catch (e: InterruptedException) { return@Thread
            } catch (e: StackOverflowError) { t("find_bad_pattern")
            } catch (e: Exception) { AppLog.w("CodeIDE", "search", e); t("folder_unreadable", folder.getPath()) }
            Ui.main.post {
                if (id == run) partial = !whole
                end(id, out, error ?: when {
                    rows == 0 && whole -> t("search_none", files)
                    whole -> t("search_found", rows, out.size)
                    else -> t("search_found", rows, out.size) + ". " + t("search_limit")
                })
            }
        }, "CodeIDE-search").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }.start()
    }

    /** Podgląd zamiany trafień na [text]; false = błędny tekst zamiany. null kończy podgląd. */
    fun preview(text: String?): Boolean {
        val p = pattern
        if (text != null && (p == null || groups.isEmpty() || groups.any { g -> g.rows.any { FolderSearch.preview(it, p, text) == null } })) return false
        with = text
        status = part(if (text != null) t("replace_preview") else t("search_found", groups.sumOf { it.rows.size }, groups.size))
        changed?.invoke()
        return true
    }

    fun preview(r: ResultRow): String? = r.new ?: pattern?.let { p -> with?.let { FolderSearch.preview(r, p, it) } }

    private fun part(text: String) = if (partial) text.trimEnd('.') + ". " + t("search_limit") else text

    /** Powód, dla którego pliku nie da się zamienić (klucz tekstu): na dysku jest co innego niż w podglądzie albo to nie UTF-8. */
    fun locked(g: Group): String? = if (key(fs, g.file) in unsaved) "replace_unsaved" else if (g.odd) "replace_encoding" else null

    val chosen: List<Group> get() = groups.filter { it.on && locked(it) == null }

    /** Zamiana w wybranych plikach; na liście zostają te, których nie zmieniono. */
    fun replace(a: Activity) {
        val with = with ?: return; val pattern = pattern; val picked = chosen
        change(a, t("replace_working")) { touched ->
            Replacement.run(app, fs, picked.map { g -> Replacement.Item(g.path, g.file) { text ->
                if (text.hashCode() != g.seen) null else if (pattern == null) FolderSearch.apply(text, g.rows) else FolderSearch.replace(text, pattern, with, g.rows.size)
            } }, touched)
        }
    }

    fun undo(a: Activity) = change(a, t("replace_undo_working")) { Replacement.undo(app, it) }

    private fun change(a: Activity, name: String, work: (MutableMap<String, Long>) -> Replacement.Report) {
        if (changing) return
        changing = true
        val touched = HashMap<String, Long>()
        FileOps.busy(a, name, { work(touched) }) { result ->
            changing = false
            ResultsActivity.fresh += touched
            val r = result.getOrNull()
            if (r != null) {
                val done = r.done.toSet()
                val was = with != null
                groups = if (was && rename == null) groups.filter { it.path !in done } else emptyList()
                with = null
                val rows = listOfNotNull(t(if (was) "replace_done" else "replace_undone", r.done.size),
                    if (r.skipped.isNotEmpty()) t("replace_skipped", r.skipped.joinToString()) else null,
                    if (r.failed.isNotEmpty()) t("replace_failed", r.failed.joinToString()) else null)
                status = (if (was && partial) rows + t("search_limit") else rows).joinToString("\n")
            } else status = t("replace_error")
            changed?.invoke()
        }
    }

    fun check() {
        val tool = tool ?: return
        val root = File(folder.getPath()); val fs = fs
        val storage = fs is AppStorageFileSystem && root.path == fs.getDefaultFolder().getPath()
        val id = begin(t("problems_project_working"))
        job = BunTool.run(app, tool, BunTool.PROJECT, LIMIT, { ToolsEngine.request(tool, "", "typescript", "", root.path, "", 4, 0, 0).put("storage", if (storage) JSONArray(AppStorageFileSystem.INTERNAL) else null) }) { r ->
            if (id != run) return@run
            job = null
            val o = r.value as? JSONObject
            val problems = o?.optJSONArray("problems")
            if (problems == null) return@run end(id, emptyList(), (o?.opt("error") as? String)?.let(Problem::message) ?: t(when (r.error) { "timeout" -> "tool_timeout"; BunTool.OLD -> "nav_old_tool"; else -> "tool_failed" }, tool.name))
            var errors = 0
            val rows = (0 until problems.length()).map { problems.getJSONObject(it) }.groupBy { it.getString("file") }.map { (path, list) ->
                Group(path, LocalFile(File(root, path)), list.map {
                    val error = it.optString("severity") != "warning"
                    if (error) errors++
                    ResultRow(it.getInt("line"), it.getInt("column"), 0, Problem.message(it.optString("message")), error = error, rule = it.opt("rule") as? String)
                })
            }
            end(id, rows, listOfNotNull(
                when {
                    o.optInt("files") == 0 -> t("problems_project_no_files", title(folder))
                    problems.length() == 0 -> t("problems_project_none", o.optInt("files"))
                    else -> t("problems_project_found", errors, problems.length() - errors, o.optInt("files"))
                },
                if (o.optBoolean("partial")) t("problems_project_partial") else null,
                if (o.optBoolean("more")) t("search_limit") else null).joinToString(". "))
        }
    }

    /** Użycia nazwy w plikach JS i TS folderu, przy zmianie nazwy od razu jako jej podgląd. */
    fun uses() {
        val tool = tool ?: return; val r = rename ?: return
        val root = File(folder.getPath())
        val id = begin(t("symbols_working"))
        val request = JSONObject().put("root", root.path).put("path", r.path).put("text", r.text).put("start", r.start).put("files", r.files).put("name", r.new)
        asked = request
        val unsaved = if (r.new == null) unsaved else emptyMap(); val fs = fs
        CodeEngine.ask(app, tool, if (r.new == null) "uses" else "rename", request, quiet = false) { o, why ->
            if (id != run) return@ask
            asked = null
            val edits = o?.optJSONArray("edits") ?: return@ask end(id, emptyList(), when (o?.optString("error")) {
                "rename_bad" -> t("rename_bad", r.new ?: "")
                "rename_not_here" -> t("rename_not_here", r.old)
                "uses_none" -> t("nav_no_uses", r.old)
                else -> t(if (why == "timeout") "tool_timeout" else "tool_failed", tool.name)
            })
            val old = o.optString("name"); val partial = o.optBoolean("partial")
            Thread({
                val found = try {
                    (0 until edits.length()).map { edits.getJSONObject(it) }.groupBy { it.getString("file") }.toSortedMap().map { (path, list) ->
                        val file = LocalFile(File(root, path)); val text = unsaved[key(fs, file)] ?: FolderSearch.text(file.getName()) { File(root, path).inputStream() } ?: throw java.io.IOException()
                        val rows = FolderSearch.edits(text, old.takeIf { r.new != null }, list.map {
                            FolderSearch.Edit(it.getInt("line"), it.getInt("column"), if (r.new == null) it.getInt("length") else old.length, r.new?.let { new -> it.getString("before") + new + it.getString("after") })
                        })
                        Group(path, file, rows ?: throw java.io.IOException(), text.hashCode())
                    }
                } catch (e: java.io.IOException) { AppLog.w("CodeIDE", "rename", e); null }
                Ui.main.post {
                    if (id == run && found != null) { with = r.new; this.partial = partial }
                    end(id, found.orEmpty(), if (found == null) t("rename_changed") else listOfNotNull(if (r.new != null) t("replace_preview") else null, t("search_found", edits.length(), found.size), if (partial) t("search_limit") else null).joinToString(". "))
                }
            }, "CodeIDE-rename").start()
        }
    }

    companion object {
        private const val FOLDER = "search_folder"
        /** Trwa zamiana albo jej cofanie; okno, które blokuje ekran, znika, gdy system tworzy go od nowa. */
        var changing = false
            private set
        private const val LIMIT = 180_000L

        /** Nazwa folderu; do nadrzędnego okno wyboru prowadzi wierszem „..”. */
        fun title(f: FSFolder): String = f.getName().takeIf { it.isNotEmpty() && it != ".." } ?: f.getDisplayPath().trimEnd('/').substringAfterLast('/').ifEmpty { f.getPath() }

        fun key(fs: FileSystem, f: FSFile) = fs.getUID() + "|" + f.getPath()

        fun unsaved(a: CodeActivity): Map<String, String> = a.openDocuments.mapNotNull { d ->
            val doc = d as? Document ?: return@mapNotNull null
            val f = doc.getFile() ?: return@mapNotNull null
            if (!doc.changed()) null else key(f.fileSystem ?: return@mapNotNull null, f) to CodeEngine.text(doc)
        }.toMap()

        /**
         * Folder projektu bieżącego pliku, a bez niego wybrany wcześniej, folder pliku albo ostatnio otwarty. Przy szukaniu ([search]) wybrany
         * wcześniej jest pierwszy, jeśli obejmuje bieżący plik.
         */
        fun place(a: CodeActivity, search: Boolean = false): Pair<FileSystem, FSFolder> {
            val json = Prefs.of(a.applicationContext).getString(FOLDER, null)
            val saved = json?.let { try { FsJson.decode(JSONObject(it), FsJson.resolver(a)) as? FSFolder } catch (e: org.json.JSONException) { null } }
                ?.let { f -> f.fileSystem?.let { it to f } }
            val file = (a.compatDocument() as? Document)?.getFile(); val fs = file?.fileSystem
            if (!search && file != null && fs != null) FolderWalk.project(fs, file, marked = true)?.let { return fs to it }
            if (saved != null && (file == null || saved.first.inPath(saved.second, file))) return saved
            if (file != null && fs != null) FolderWalk.project(fs, file)?.let { return fs to it }
            if (saved != null) return saved
            val any = FilesEngine.list(a).first { StorageAccess.missing(a, it) == 0 }
            return any to (any.getLastFolder(a) ?: any.getDefaultFolder())
        }

        fun remember(c: Context, fs: FileSystem, folder: FSFolder) {
            folder.fileSystem = fs
            Prefs.of(c.applicationContext).edit().putString(FOLDER, FsJson.encode(folder)?.toString()).apply()
        }
    }
}
