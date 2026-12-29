package com.code.ide.fs.implementation

import android.content.Context
import com.code.ide.fs.implementation.local.LocalFile
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.fs.implementation.local.LocalFolder
import com.code.ide.fs.implementation.recent.RecentFileSystem
import com.code.ide.storage.AppStorageFileSystem
import com.code.ide.storage.MediaFileSystem
import com.code.ide.storage.SafFile
import com.code.ide.storage.SafFileSystem
import com.code.ide.storage.SafFolder
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * JSON form of files and folders kept between sessions ("recent" list, last folder of each file system), 2.0.0.
 * Unlike Java serialization it does not depend on class layout. Open tabs (tabs.dat) and home-screen
 * shortcuts still use Java serialization. Unknown types encode to null and are dropped.
 */
object FsJson {
    const val FORMAT = 1

    @JvmStatic
    fun encode(e: FSElement?): JSONObject? {
        val o = JSONObject()
        when (e) {
            is SafFile -> {
                o.put("t", "saf-file").put("tree", e.tree).put("name", e.getName()).put("size", e.sizeBytes)
                e.documentId?.let { o.put("doc", it) }
                e.parent?.let { o.put("parent", encode(it)) }
            }
            is SafFolder -> {
                o.put("t", "saf-folder").put("tree", e.tree).put("doc", e.documentId).put("title", e.folderTitle)
                e.parentLink?.let { o.put("link", it) }
                e.parent?.let { o.put("parent", encode(it)) }
            }
            is LocalFile -> o.put("t", "local-file").put("path", e.getPath())
            is LocalFolder -> {
                o.put("t", "local-folder").put("path", e.file.path)
                e.shownName?.let { o.put("name", it) }
            }
            else -> return null
        }
        o.put("mod", e.lastModified)
        e.fileSystem?.let { o.put("fs", it.getUID()) }
        if (e is FSFile) {
            e.localPath?.let { o.put("local", it) }
            if (e.isDownloaded) o.put("dl", true)
        }
        return o
    }

    /** [fileSystem]: file system for a UID (null: element without one). Null for unknown or damaged entries. */
    @JvmStatic
    fun decode(o: JSONObject?, fileSystem: (String) -> FileSystem?): FSElement? = try {
        if (o == null) null else decodeOrThrow(o, fileSystem)
    } catch (e: Exception) {
        null
    }

    private fun folder(o: JSONObject?, fileSystem: (String) -> FileSystem?): SafFolder? =
        if (o == null) null else decodeOrThrow(o, fileSystem) as SafFolder

    private fun decodeOrThrow(o: JSONObject, fileSystem: (String) -> FileSystem?): FSElement {
        val mod = o.optLong("mod", 0L)
        val e: FSElement = when (o.getString("t")) {
            "saf-file" -> SafFile(o.getString("tree"), if (o.has("doc")) o.getString("doc") else null, o.getString("name"),
                folder(o.optJSONObject("parent"), fileSystem), mod, o.optLong("size", -1L))
            "saf-folder" -> SafFolder(o.getString("tree"), o.getString("doc"), o.getString("title"),
                folder(o.optJSONObject("parent"), fileSystem), if (o.has("link")) o.getString("link") else null)
            "local-file" -> LocalFile(File(o.getString("path")))
            "local-folder" -> LocalFolder(File(o.getString("path")), if (o.has("name")) o.getString("name") else null)
            else -> throw IllegalArgumentException(o.getString("t"))
        }
        e.lastModified = mod
        if (o.has("fs")) e.fileSystem = fileSystem(o.getString("fs"))
        if (e is FSFile) {
            if (o.has("local")) e.localPath = o.getString("local")
            e.isDownloaded = o.optBoolean("dl", false)
        }
        return e
    }

    @JvmStatic
    fun encodeList(items: List<FSElement>): String {
        val a = JSONArray()
        for (e in items) encode(e)?.let { a.put(it) }
        return JSONObject().put("format", FORMAT).put("items", a).toString()
    }

    @JvmStatic
    fun decodeList(json: String?, fileSystem: (String) -> FileSystem?): List<FSElement> {
        val a = try { JSONObject(json ?: return emptyList()).optJSONArray("items") } catch (e: Exception) { null }
            ?: return emptyList()
        val out = ArrayList<FSElement>(a.length())
        for (i in 0 until a.length()) decode(a.optJSONObject(i), fileSystem)?.let { out.add(it) }
        return out
    }

    /** File systems by UID, as FileSystems.list creates them. */
    @JvmStatic
    fun resolver(context: Context): (String) -> FileSystem? = { uid ->
        when {
            uid == "LOCAL" -> LocalFileSystem()
            uid == "MEDIA" -> MediaFileSystem.of(context)
            uid == "APP" -> AppStorageFileSystem.of(context)
            uid == "RECENT" -> RecentFileSystem()
            uid == "SAF" -> SafFileSystem(null)
            uid.startsWith("SAF:") -> SafFileSystem(uid.substring(4))
            else -> null
        }
    }
}
