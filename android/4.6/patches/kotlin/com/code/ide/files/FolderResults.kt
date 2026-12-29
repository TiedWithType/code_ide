package com.code.ide.files

import android.content.Context
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.editor.SearchReplace
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.FsJson
import com.code.ide.fs.implementation.local.LocalFile
import com.code.ide.storage.FileSystems
import com.code.ide.storage.StorageAccess
import com.code.ide.tools.BunTool
import com.code.ide.tools.Problem
import com.code.ide.tools.ToolHost
import com.code.ide.tools.Tools
import com.code.ide.storage.AppStorageFileSystem
import com.code.ide.storage.MediaFileSystem
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.Prefs
import org.json.JSONObject
import java.io.File

/** Wyniki szukania albo sprawdzania folderu ([tool]); żyją dłużej niż ekran, więc obrót i powrót z pliku nic nie gubią. Wątek interfejsu. */
internal class FolderResults(private val app: Context, var fs: FileSystem, var folder: FSFolder, val tool: Tools.Tool?) {
    class Group(val path: String, val file: FSFile, val rows: List<ResultRow>)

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
    private var run = 0
    @Volatile private var active = 0
    private var job: ToolHost.Job? = null
    /** Niezapisane karty szuka się po tym, co widać w edytorze. */
    var unsaved: Map<String, String> = emptyMap()

    private fun t(key: String, vararg args: Any) = AppUi.text(app, key, *args)

    private fun begin(text: String): Int {
        stop()
        groups = emptyList(); running = true; status = text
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
        if (running) { running = false; status = t("search_stopped"); changed?.invoke() }
    }

    fun search(text: String, regex: Boolean, ignoreCase: Boolean) {
        val pattern = SearchReplace.pattern(text, ignoreCase, regex)
        val fs = fs; val folder = folder; val unsaved = unsaved
        query = text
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
                        if (found.isNotEmpty()) { out.add(Group(e.path, e.file, found)); rows += found.size }
                    }
                    rows < FolderSearch.MAX_ROWS
                }
                null
            } catch (e: InterruptedException) { return@Thread
            } catch (e: StackOverflowError) { t("find_bad_pattern")
            } catch (e: Exception) { AppLog.w("CodeIDE", "search", e); t("folder_unreadable", folder.getPath()) }
            Ui.main.post {
                end(id, out, error ?: when {
                    rows == 0 && whole -> t("search_none", files)
                    whole -> t("search_found", rows, out.size)
                    else -> t("search_found", rows, out.size) + ". " + t("search_limit")
                })
            }
        }, "CodeIDE-search").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }.start()
    }

    fun check() {
        val tool = tool ?: return
        val root = File(folder.getPath()); val fs = fs
        val storage = fs is AppStorageFileSystem && fs !is MediaFileSystem && root.path == fs.getDefaultFolder().getPath()
        val id = begin(t("problems_project_working"))
        job = BunTool.run(app, tool, BunTool.PROJECT, LIMIT, { Tools.request(tool, "", "typescript", "", root.path, "", 4, 0, 0).put("storage", storage) }) { r ->
            if (id != run) return@run
            job = null
            val o = r.value as? JSONObject
            val problems = o?.optJSONArray("problems")
            if (problems == null) return@run end(id, emptyList(), (o?.opt("error") as? String)?.let(Problem::message) ?: t(if (r.error == "timeout") "tool_timeout" else "tool_failed", tool.name))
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

    companion object {
        private const val FOLDER = "search_folder"
        private const val LIMIT = 180_000L

        /** Nazwa folderu; do nadrzędnego okno wyboru prowadzi wierszem „..”. */
        fun title(f: FSFolder): String = f.getName().takeIf { it.isNotEmpty() && it != ".." } ?: f.getDisplayPath().trimEnd('/').substringAfterLast('/').ifEmpty { f.getPath() }

        fun key(fs: FileSystem, f: FSFile) = fs.getUID() + "|" + f.getPath()

        fun unsaved(a: CodeActivity): Map<String, String> = a.openDocuments.mapNotNull { d ->
            val doc = d as? Document ?: return@mapNotNull null
            val f = doc.getFile() ?: return@mapNotNull null
            if (!doc.changed()) null else key(f.fileSystem ?: return@mapNotNull null, f) to doc.getTextSequence().toString()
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
            val any = FileSystems.list(a).first { StorageAccess.missing(a, it) == 0 }
            return any to (any.getLastFolder(a) ?: any.getDefaultFolder())
        }

        fun remember(c: Context, fs: FileSystem, folder: FSFolder) {
            folder.fileSystem = fs
            Prefs.of(c.applicationContext).edit().putString(FOLDER, FsJson.encode(folder)?.toString()).apply()
        }
    }
}
