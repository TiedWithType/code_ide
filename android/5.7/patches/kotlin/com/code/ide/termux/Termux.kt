package com.code.ide.termux

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import com.code.ide.tools.ToolsEngine
import com.code.ide.util.AppLog
import java.io.File

/**
 * Termux jako terminal aplikacji (TERMUX): polecenie RUN_COMMAND uruchamia w nim most z rozszerzenia, a [TermuxSession] łączy się z nim na tym telefonie.
 * Potrzebne są trzy zgody użytkownika ([TermuxActivity]): folder Termuksa, w nim `allow-external-apps`, i uprawnienie [PERMISSION].
 */
object Termux {
    const val PKG = "com.termux"
    const val HOME = "/data/data/com.termux/files/home"
    const val PERMISSION = "com.termux.permission.RUN_COMMAND"
    private const val RUN = "com.termux.RUN_COMMAND"
    private const val BASH = "/data/data/com.termux/files/usr/bin/bash"
    private const val DOCUMENTS = "com.termux.documents"
    private const val ALLOW = "allow-external-apps"

    /** Włączone rozszerzenie Termux Integration: terminal i „Uruchom” są w Termuksie. */
    fun on(c: Context) = tool(c) != null
    private fun tool(c: Context) = ToolsEngine.all(c).firstOrNull { it.tool.terminal && it.runs }
    /** Skrypt mostu; null – rozszerzenie wyłączone w międzyczasie. */
    fun bridge(c: Context): File? = tool(c)?.let { it.extension.scripts(it.tool).firstOrNull() }

    fun installed(c: Context) = try { c.packageManager.getPackageInfo(PKG, 0); true } catch (e: PackageManager.NameNotFoundException) { false }
    fun allowed(c: Context) = c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED
    /** Folder Termuksa wskazany przez użytkownika; po ponownej instalacji Termuksa trzeba go wskazać jeszcze raz. */
    fun tree(c: Context): Uri? = c.contentResolver.persistedUriPermissions.firstOrNull { it.uri.authority == DOCUMENTS && it.isWritePermission }?.uri
    fun ready(c: Context) = installed(c) && allowed(c) && tree(c) != null

    /** Wybór folderu, otwarty od razu na folderze domowym Termuksa. */
    fun pick(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildRootUri(DOCUMENTS, HOME))

    /** Zachowuje dostęp do [tree] i pozwala w ustawieniach Termuksa na polecenia z innych aplikacji; poza wątkiem interfejsu. false – to nie jest folder domowy Termuksa. */
    fun link(c: Context, tree: Uri): Boolean {
        if (tree.authority != DOCUMENTS || DocumentsContract.getTreeDocumentId(tree) != HOME) return false
        c.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        allow(c, tree)
        return true
    }

    private fun document(tree: Uri, path: String) = DocumentsContract.buildDocumentUriUsingTree(tree, path)

    /** Rzuca wyjątki dostawcy plików. */
    private fun allow(c: Context, tree: Uri) {
        val r = c.contentResolver
        fun read(path: String): String? = try { r.openInputStream(document(tree, path))?.use { it.readBytes().decodeToString() } } catch (e: java.io.FileNotFoundException) { null }
        val dir = "$HOME/.termux"
        val path = FILES.firstOrNull { read(it) != null }   // Termux czyta pierwszy istniejący
        val old = path?.let(::read)
        val new = allowed(old.orEmpty())
        if (new == old) return
        val file = if (path != null) document(tree, path) else {
            val exists = r.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, HOME), arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
                ?.use { q -> generateSequence { if (q.moveToNext()) q.getString(0) else null }.any { it == dir } } == true
            val folder = if (exists) document(tree, dir) else DocumentsContract.createDocument(r, document(tree, HOME), DocumentsContract.Document.MIME_TYPE_DIR, ".termux")
            DocumentsContract.createDocument(r, folder ?: throw java.io.IOException(dir), "application/octet-stream", "termux.properties") ?: throw java.io.IOException(dir)
        }
        (r.openOutputStream(file, "wt") ?: throw java.io.IOException(dir)).use { it.write(new.toByteArray()) }
    }

    private val FILES = listOf("$HOME/.termux/termux.properties", "$HOME/.config/termux/termux.properties")
    private val LINE = Regex("(?m)^[ \\t]*" + Regex.escape(ALLOW) + "[ \\t]*[=:].*$")

    /** Ustawienia Termuksa [text] z włączonym `allow-external-apps`; reszta bez zmian. */
    internal fun allowed(text: String): String {
        val on = "$ALLOW = true"
        val lines = LINE.findAll(text).toList()
        if (lines.isNotEmpty()) return if (lines.last().value.substringAfter(ALLOW).trim(' ', '\t', '=', ':') == "true") text else LINE.replace(text, on)
        return (if (text.isEmpty() || text.endsWith("\n")) text else text + "\n") + on + "\n"
    }

    /** Polecenie `cd`, gdy powłoka jest w innym folderze niż [dir], i [command]; Ctrl+E Ctrl+U usuwa to, co było zaczęte w wierszu. */
    internal fun line(command: String, dir: String, cwd: String?) =
        "\u0005\u0015" + (if (cwd == dir) "" else "cd " + com.code.ide.tools.BunRun.quote(dir) + " && ") + command

    /** Uruchamia [script] w bashu Termuksa; [input] na standardowe wejście, wynik w [result]. Tylko z widocznego ekranu. */
    fun run(c: Context, script: String, args: List<String>, input: String, result: PendingIntent) {
        val i = Intent(RUN).setClassName(PKG, "$PKG.app.RunCommandService")
            .putExtra(RUN + "_PATH", BASH).putExtra(RUN + "_ARGUMENTS", (listOf("-c", script, "code-ide") + args).toTypedArray())
            .putExtra(RUN + "_STDIN", input).putExtra(RUN + "_BACKGROUND", true).putExtra(RUN + "_WORKDIR", HOME).putExtra(RUN + "_PENDING_INTENT", result)
        c.startForegroundService(i)
    }

    fun launch(c: Context) { try { c.packageManager.getLaunchIntentForPackage(PKG)?.let(c::startActivity) } catch (e: RuntimeException) { AppLog.w("CodeIDE", "Termux", e) } }
}
