package com.code.ide.files

import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.storage.AppSpace
import com.code.ide.util.AppLog
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

/**
 * Kosz: usunięte pliki i foldery czekają [DAYS] dni w ukrytym folderze [FOLDER] na początku tego samego miejsca (pamięć telefonu albo aplikacji),
 * więc usunięcie i przywrócenie to zmiana ścieżki, bez kopiowania. Element: folder `<id>` z zawartością i opis `<id>.json`.
 * Foldery wybrane przez system (SAF) kosza nie mają. Wszystko w wątku tła.
 */
object Trash {
    const val FOLDER = ".code-ide-trash"
    const val DAYS = 30
    private const val DAY = 86_400_000L
    private val ID = Regex("[0-9]{1,19}")

    class Entry(private val dir: File, private val info: File, /** Skąd usunięto. */ val path: String, val time: Long) {
        val item: File get() = File(dir, File(path).name)
        val name: String get() = File(path).name
        val folder: Boolean get() = item.isDirectory

        /** Wraca na miejsce, a gdy jest zajęte – obok, pod wolną nazwą; null = nieudane. */
        fun restore(): File? {
            val at = File(path); val parent = at.parentFile ?: return null
            if (!parent.isDirectory && !parent.mkdirs()) return null
            val to = File(parent, FileSystem.freeName(at.name, folder) { exists(File(parent, it)) })
            if (!item.renameTo(to)) return null
            drop()
            return to
        }

        /** Usuwa na zawsze; false = coś zostało (wpis też, żeby dało się spróbować jeszcze raz). */
        fun delete(): Boolean {
            AppSpace.delete(dir)
            if (exists(dir)) return false
            info.delete()
            return true
        }

        private fun drop() { dir.delete(); info.delete() }
    }

    private fun exists(f: File) = Files.exists(f.toPath(), LinkOption.NOFOLLOW_LINKS)

    fun folder(fs: FileSystem): File? = if (fs is LocalFileSystem) File(fs.getDefaultFolder().getPath(), FOLDER) else null

    /** Przenosi [item] do kosza; null = nie da się (np. inna partycja) i nic się nie zmieniło. */
    fun move(fs: FileSystem, item: FSElement, now: Long = System.currentTimeMillis()): Entry? {
        val root = folder(fs) ?: return null
        val from = File(item.getPath())
        if (item.getName() == ".." || !(fs as LocalFileSystem).removable(item) || !exists(from)) return null
        clean(root, now)
        val id = generateSequence(now) { it + 1 }.first { !exists(File(root, "$it")) && !exists(File(root, "$it.json")) }
        val dir = File(root, "$id"); val info = File(root, "$id.json")
        try {
            if (!dir.mkdirs()) return null
            info.writeText(JSONObject().put("path", from.path).put("time", now).toString())
            if (from.renameTo(File(dir, from.name))) return Entry(dir, info, from.path, now)
        } catch (e: IOException) { AppLog.w("CodeIDE", "trash", e) }
        info.delete(); dir.delete()
        return null
    }

    /** Zawartość kosza, od ostatnio usuniętych; starsze niż [DAYS] dni znikają. */
    fun list(root: File, now: Long = System.currentTimeMillis()): List<Entry> { clean(root, now); return entries(root) }

    private fun entries(root: File): List<Entry> = root.listFiles().orEmpty().filter { it.name.endsWith(".json") }.mapNotNull { info ->
        val o = try { JSONObject(info.readText()) } catch (e: IOException) { null } catch (e: JSONException) { null }
        val path = o?.optString("path").orEmpty()
        val id = info.name.removeSuffix(".json"); val time = o?.optLong("time") ?: 0
        // opis mógł zmienić ktoś inny: wpis to tylko folder z numerem wprost w koszu, bo jego usunięcie kasuje wszystko w środku
        if (!ID.matches(id) || !path.startsWith("/") || File(path).name.let { it.isEmpty() || it == "." || it == ".." } || time <= 0) null else Entry(File(root, id), info, path, time)
    }.filter { exists(it.item) }.sortedByDescending { it.time }

    private fun clean(root: File, now: Long) { for (e in entries(root)) if (now - e.time > DAYS * DAY) e.delete() }
}
