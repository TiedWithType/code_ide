package com.code.ide.files

import android.content.Context
import com.code.ide.document.DocumentIo
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.FsJson
import com.code.ide.storage.AppSpace
import com.code.ide.util.AppLog
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.security.MessageDigest

/**
 * Zmiana wielu plików naraz (zamiana w folderze, zmiana nazwy w projekcie), którą można cofnąć w całości także po ponownym uruchomieniu.
 * Najpierw kopie wszystkich plików, potem zapis; w pamięci aplikacji zostaje tylko ostatnia zmiana. Wątek tła.
 */
internal class Replacement(private val dir: File, private val read: (FSFile) -> InputStream?,
                           private val log: (Exception) -> Unit = {}, private val write: (FSFile, ByteArray) -> Unit) {
    /** [change] dostaje bieżącą treść (bez BOM, końce linii jak w pliku); null = plik jest już inny niż w podglądzie. */
    class Item(val path: String, val file: FSFile, val change: (String) -> String?)
    /** Ścieżki plików: zmienione, pominięte (inna treść niż w podglądzie albo po zamianie) i te, których nie dało się zapisać. */
    class Report(val done: List<String>, val skipped: List<String>, val failed: List<String>)
    private class Saved(val path: String, val file: FSFile, val copy: File, /** Skrót treści po zmianie. */ val after: String,
                        /** Zapis się urwał, więc w pliku może być cokolwiek: „Cofnij” przywraca go zawsze. */ var torn: Boolean = false)

    fun run(items: List<Item>): Report {
        val skipped = ArrayList<String>(); val failed = ArrayList<String>(); val done = ArrayList<Saved>()
        val ready = ArrayList<Pair<Saved, Item>>()
        // kopie najpierw obok: dopóki nie ma wszystkich, poprzednią zamianę nadal można cofnąć
        val next = File(dir.path + ".new")
        AppSpace.delete(next)
        try {
            if (!next.mkdirs()) throw IOException("mkdir")
            for (item in items) {
                val old = try { bytes(item.file) } catch (e: Exception) { log(e); failed.add(item.path); continue }
                val new = changed(old, item.change)
                if (new == null) { skipped.add(item.path); continue }
                val name = "${ready.size}"
                DocumentIo.writeAtomically(File(next, name)) { it.write(old) }   // bez miejsca na kopię wyjątek przerywa całość, zanim cokolwiek się zmieni
                ready.add(Saved(item.path, item.file, File(dir, name), hash(new)) to item)
            }
            if (ready.isEmpty()) return Report(emptyList(), skipped, failed)
            remember(ready.map { it.first }, next)
            forget()
            if (!next.renameTo(dir)) throw IOException("rename")
        } finally { AppSpace.delete(next) }
        for ((saved, item) in ready) { var started = false; try {
            val now = bytes(saved.file)
            val new = if (hash(now) == hash(saved.copy.readBytes())) changed(now, item.change) else null
            if (new == null) { skipped.add(saved.path); continue }
            File(dir, WRITING).writeText(saved.copy.name)
            started = true
            write(saved.file, new)
            done.add(saved)
        } catch (e: Exception) {
            log(e)
            failed.add(saved.path)
            if (started && !restored(saved)) { saved.torn = true; done.add(saved) }
        } }
        keep(done)
        return Report(done.map { it.path }.filter { it !in failed }, skipped, failed)
    }

    /** Po zapisie plików błąd spisu niczego już nie przerywa: zostaje poprzedni, z tymi samymi kopiami. */
    private fun keep(files: List<Saved>) {
        try { if (files.isEmpty()) forget() else remember(files, dir) } catch (e: IOException) { log(e); return }
        File(dir, WRITING).delete()
    }

    /** Przywraca kopie w plikach, których nikt od zamiany nie zmienił; te, których nie dało się zapisać, zostają do następnej próby. */
    fun undo(resolve: (JSONObject) -> FSFile?): Report {
        val done = ArrayList<String>(); val skipped = ArrayList<String>(); val left = ArrayList<Saved>()
        for (s in saved(resolve)) try {
            val now = hash(bytes(s.file)); val old = s.copy.readBytes()
            if (now != hash(old)) {
                if (now != s.after && !s.torn) { skipped.add(s.path); continue }
                write(s.file, old)
            }
            done.add(s.path)
        } catch (e: Exception) { log(e); left.add(s) }
        keep(left)
        return Report(done, skipped, left.map { it.path })
    }

    fun forget() { AppSpace.delete(dir) }

    /** Po nieudanym zapisie: czy w pliku jest stara treść (w razie potrzeby jeszcze raz zapisana). */
    private fun restored(s: Saved): Boolean = try {
        val old = s.copy.readBytes()
        if (!bytes(s.file).contentEquals(old)) write(s.file, old)
        true
    } catch (e: Exception) { false }

    private fun bytes(f: FSFile): ByteArray = (read(f) ?: throw IOException("read")).use { it.readBytes() }

    private fun remember(files: List<Saved>, to: File) {
        val list = JSONArray()
        for (s in files) list.put(JSONObject().put("path", s.path).put("copy", s.copy.name).put("after", s.after).put("torn", s.torn).put("file", FsJson.encode(s.file)))
        DocumentIo.writeAtomically(File(to, LIST)) { it.write(JSONObject().put("files", list).toString().toByteArray()) }
    }

    private fun saved(resolve: (JSONObject) -> FSFile?): List<Saved> = try {
        val list = JSONObject(File(dir, LIST).readText()).getJSONArray("files")
        val writing = try { File(dir, WRITING).readText() } catch (e: IOException) { null }   // aplikacja zamknięta w trakcie zapisu
        (0 until list.length()).map { list.getJSONObject(it) }.mapNotNull { o ->
            resolve(o.getJSONObject("file"))?.let { Saved(o.getString("path"), it, File(dir, File(o.getString("copy")).name), o.getString("after"), o.optBoolean("torn") || o.getString("copy") == writing) }
        }
    } catch (e: IOException) { emptyList() } catch (e: JSONException) { emptyList() }

    companion object {
        private const val LIST = "list.json"
        private const val WRITING = "writing"
        private const val FOLDER = ".replaced"   // kropka: niewidoczny w „Pamięci aplikacji”

        private fun hash(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

        /** Nowa treść pliku z tym samym BOM; null = nie UTF-8 (zapis zniszczyłby znaki), inny niż w podglądzie albo bez zmian. */
        fun changed(old: ByteArray, change: (String) -> String?): ByteArray? {
            val text = try { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(old)).toString() } catch (e: CharacterCodingException) { return null }
            val body = text.removePrefix("\uFEFF")
            val new = change(body)?.takeIf { it != body } ?: return null
            return ((if (body.length < text.length) "\uFEFF" else "") + new).toByteArray()
        }

        private fun folder(c: Context) = File(c.filesDir, FOLDER)

        /** Czy jest co cofnąć. */
        fun undoable(c: Context) = File(folder(c), LIST).isFile

        /** [touched]: kopia robocza → czas zapisu, żeby otwarte karty wczytały nową treść bez pytania. */
        private fun of(c: Context, fs: (FSFile) -> FileSystem, touched: MutableMap<String, Long>) = Replacement(folder(c), { fs(it).read(c, it) }, { AppLog.w("CodeIDE", "replace", it) }) { f, new ->
            val at = fs(f)
            f.fileSystem = at
            at.updateLocalPath(c, f)
            val local = File(f.localPath!!); val had = local.exists()
            DocumentIo.writeAtomically(local) { ByteArrayInputStream(new).copyTo(it) }
            try { at.upload(c, f, null) } finally { if (!had) { local.delete(); f.isDownloaded = false } }
            touched[local.path] = f.lastModified
        }

        fun run(c: Context, fs: FileSystem, items: List<Item>, touched: MutableMap<String, Long>): Report {
            for (i in items) i.file.fileSystem = fs   // „Cofnij” znajduje po tym miejsce pliku
            return of(c, { fs }, touched).run(items)
        }

        fun undo(c: Context, touched: MutableMap<String, Long>): Report =
            of(c, { it.fileSystem ?: throw IOException("fs") }, touched).undo { FsJson.decode(it, FsJson.resolver(c)) as? FSFile }
    }
}
