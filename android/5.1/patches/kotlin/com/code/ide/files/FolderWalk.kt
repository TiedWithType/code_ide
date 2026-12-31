package com.code.ide.files

import android.content.Context
import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.fs.implementation.local.LocalFolder
import com.code.ide.storage.SafFile
import java.io.File
import java.nio.file.Files

/** Pliki folderu razem z podfolderami, w kolejności nazw: szukanie w folderze i szybkie otwieranie. */
object FolderWalk {
    /** [path] – względem folderu, od którego zaczyna się przechodzenie. */
    class Entry(val file: FSFile, val path: String)

    const val MAX_FILES = 20_000
    private const val MAX_DEPTH = 40
    /** Paczki, historia i pamięci podręczne: nie kod projektu, a bywa w nich najwięcej plików. */
    private val SKIP = setOf("node_modules", "bower_components", ".git", ".hg", ".svn", ".gradle", ".idea", ".cache", "__pycache__", ".venv", Trash.FOLDER)
    private val PROJECT = setOf("package.json", "tsconfig.json", "jsconfig.json", "composer.json", "Cargo.toml", "go.mod", "pyproject.toml", "build.gradle", "build.gradle.kts", "settings.gradle", "pom.xml", "Makefile")

    /** Folder, w którym nie ma czego szukać; dowiązanie pominięte, bo prowadzi gdzie indziej albo w kółko. */
    private fun skipped(f: FSFolder) = f.getName() == ".." || f.getName() in SKIP || f is LocalFolder && Files.isSymbolicLink(f.file.toPath())

    /** Woła [visit] dla plików [root]; false = przerwane przez [stop], limit albo samo [visit]. Nieczytelny podfolder jest pomijany, [root] – wyjątek. */
    fun walk(root: FSFolder, list: (FSFolder) -> List<FSElement>, stop: () -> Boolean, visit: (Entry) -> Boolean): Boolean {
        class Step(val folder: FSFolder, val path: String, val depth: Int)
        val left = ArrayDeque(listOf(Step(root, "", 0)))
        var count = 0
        while (left.isNotEmpty()) {
            val step = left.removeFirst()
            if (stop()) return false
            val (folders, files) = try { list(step.folder) } catch (e: Exception) { if (step.depth == 0) throw e else continue }
                .sortedBy { it.getName().lowercase() }.partition { it is FSFolder }
            for (f in files) {
                if (stop() || ++count > MAX_FILES || !visit(Entry(f as FSFile, step.path + f.getName()))) return false
            }
            if (step.depth < MAX_DEPTH) left.addAll(0, folders.map { it as FSFolder }.filterNot(::skipped).map { Step(it, step.path + it.getName() + "/", step.depth + 1) })
        }
        return true
    }

    /** Pliki na dysku pod [root] ze ścieżkami względem niego, bez pomijanych folderów i tych, które wskaże [skip]. */
    fun files(root: File, skip: (File, String) -> Boolean, visit: (File, String) -> Boolean): Boolean {
        var count = 0
        fun go(dir: File, path: String, depth: Int): Boolean {
            val all = (dir.listFiles() ?: return true).sortedBy { it.name.lowercase() }
            for (f in all) if (f.isFile && !skip(f, path + f.name) && (++count > MAX_FILES || !visit(f, path + f.name))) return false
            for (f in all) if (depth < MAX_DEPTH && f.isDirectory && f.name !in SKIP && !Files.isSymbolicLink(f.toPath()) && !skip(f, path + f.name) && !go(f, path + f.name + "/", depth + 1)) return false
            return true
        }
        return go(root, "", 0)
    }

    fun walk(c: Context, fs: FileSystem, root: FSFolder, stop: () -> Boolean, visit: (Entry) -> Boolean) = walk(root, { fs.getFiles(c, it) }, stop) { it.file.fileSystem = fs; visit(it) }

    /** Folder projektu pliku: najbliższy z historią Gita, potem z plikiem projektu, a bez nich folder pliku ([marked] – null). */
    fun project(fs: FileSystem, file: FSFile, marked: Boolean = false): FSFolder? {
        if (file is SafFile) return if (marked) null else file.parent
        if (fs !is LocalFileSystem) return null
        val top = File(fs.getDefaultFolder().getPath())
        val dir = File(file.getPath()).parentFile ?: return null
        val up = generateSequence(dir) { d -> if (d == top) null else d.parentFile }.take(MAX_DEPTH).toList()
        return LocalFolder(up.firstOrNull { File(it, ".git").exists() } ?: up.firstOrNull { d -> PROJECT.any { File(d, it).isFile } } ?: if (marked) return null else dir)
    }

    /** Miejsce [path] wśród wyników dla wpisanego [query] (części po spacji albo „/”), mniejsze = lepsze; null = nie pasuje. */
    fun rank(path: String, query: String): Int? {
        val name = path.substringAfterLast('/')
        val parts = query.split(' ', '/').filter { it.isNotEmpty() }
        if (parts.any { !path.contains(it, ignoreCase = true) } && !letters(name, parts.joinToString(""))) return null
        val last = parts.lastOrNull() ?: return 0
        return when {
            name.equals(last, ignoreCase = true) || name.substringBeforeLast('.').equals(last, ignoreCase = true) -> 0
            name.startsWith(last, ignoreCase = true) -> 1
            name.contains(last, ignoreCase = true) -> 2
            path.contains(last, ignoreCase = true) -> 3
            else -> 4
        } * 10_000 + minOf(path.length, 9_999)
    }

    /** Litery [q] po kolei w nazwie: „fopts” znajduje FileOps.kt. */
    private fun letters(name: String, q: String): Boolean {
        var at = 0
        for (c in q) at = name.indexOf(c, at, ignoreCase = true).also { if (it < 0) return false } + 1
        return true
    }
}
