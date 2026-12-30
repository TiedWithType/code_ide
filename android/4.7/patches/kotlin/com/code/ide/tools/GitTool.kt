package com.code.ide.tools

import android.content.Context
import com.code.ide.document.DocumentIo
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.util.Locale

/** GIT: zmiany od ostatniego commita. Repozytorium czyta skrypt rozszerzenia Git (android/tools/src/bun/git.js) uruchamiany Bunem; niczego nie zapisuje. */
object GitTool {
    const val STATUS = "status"
    const val FILE = "file"
    /** Większych plików nie porównuje (bajty; to samo w git.js). */
    const val MAX_FILE = 2 shl 20
    private const val LIMIT = 60_000L
    private const val MAX_PARENTS = 50

    /** Włączone narzędzie, gdy jest też Bun, który je uruchomi. */
    class Ready(val bun: Tools.Tool, val script: File)
    fun ready(c: Context): Ready? {
        val all = Tools.all(c)
        val git = all.firstOrNull { it.tool.run && it.name == "Git" && it.runs } ?: return null
        return Ready(all.firstOrNull { it.tool.program != null && it.runs } ?: return null, git.extension.scripts(git.tool).firstOrNull() ?: return null)
    }

    /** Najbliższy folder z `.git`, od [dir] w górę. Poza wątkiem interfejsu. */
    fun root(dir: File?): File? = generateSequence(dir?.absoluteFile) { it.parentFile }.take(MAX_PARENTS).firstOrNull { File(it, ".git").exists() }

    /** Zmienia się po commicie, przełączeniu gałęzi i pobraniu zmian. */
    fun stamp(root: File): String {
        val git = File(root, ".git")
        val dir = if (git.isFile && git.length() < 4096) git.readText().removePrefix("gitdir:").trim().let { if (it.startsWith("/")) File(it) else File(root, it) } else git
        return listOf("HEAD", "logs/HEAD", "index").joinToString { File(dir, it).lastModified().toString() }
    }

    fun status(c: Context, r: Ready, root: File, done: (ToolHost.Answer) -> Unit) = run(c, r, STATUS, JSONObject().put("root", root.path), done)
    fun file(c: Context, r: Ready, path: String, done: (ToolHost.Answer) -> Unit) = run(c, r, FILE, JSONObject().put("path", path), done)
    private fun run(c: Context, r: Ready, method: String, q: JSONObject, done: (ToolHost.Answer) -> Unit) = BunTool.run(c, r.bun, method, LIMIT, { q.put("script", r.script.path) }, done)

    /** Plik z ostatniego commita z odpowiedzi na [file]; null – nie było go tam albo błąd. */
    fun base(r: ToolHost.Answer): ByteArray? = (r.value as? JSONObject)?.takeIf { !it.isNull("base") }?.let { java.util.Base64.getDecoder().decode(it.getString("base")) }

    /** Powód, dla którego skrypt odmówił: klucz tekstu; null – odpowiedział. */
    fun refused(r: ToolHost.Answer): String? = (r.value as? JSONObject)?.optString("error")?.ifEmpty { null }?.let { if (it in listOf("git_none", "git_large")) it else "git_format" }

    /** Tekst w tym samym kodowaniu, w którym otwiera go edytor (Document.load); null – to nie tekst. */
    fun text(bytes: ByteArray): String? {
        val bom = DocumentIo.encodingFor(DocumentIo.detectBom(bytes, bytes.size))
        if (bom == null && 0.toByte() in bytes) return null
        val text = try { Charset.forName(DocumentIo.charsetName(bom?.get(0) ?: "UTF8")).newDecoder().decode(ByteBuffer.wrap(bytes)).toString() }
            catch (e: CharacterCodingException) { String(bytes, Charset.forName(DocumentIo.charsetName(DocumentIo.legacyEncoding(Locale.getDefault().language)[0]))) }
        return text.removePrefix("\uFEFF")
    }
}
