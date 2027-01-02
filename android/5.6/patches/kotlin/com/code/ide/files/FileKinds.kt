package com.code.ide.files

import com.code.ide.util.worker
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Czy plik jest tekstem do edycji (lista plików: nie-tekst ukryty albo wyszarzony). Najpierw rozszerzenie (obrazy, archiwa,
 * multimedia, pliki wykonywalne itd. = BINARY; znane rozszerzenia kodu = TEXT), potem dla nieznanych plików
 * lokalnych zawartość: pierwsze 4 KiB ([sniff]) w tle, wynik w pamięci podręcznej.
 */
object FileKinds {
    enum class Kind { TEXT, BINARY, UNKNOWN }

    private val BINARY = setOf(
        // obrazy, multimedia
        "png", "jpg", "jpeg", "gif", "webp", "bmp", "ico", "heic", "heif", "avif", "tif", "tiff", "psd", "xcf", "raw",
        "mp3", "wav", "ogg", "oga", "opus", "flac", "aac", "m4a", "amr", "mid", "midi",
        "mp4", "m4v", "mkv", "webm", "avi", "mov", "3gp", "wmv", "flv",
        // archiwa, pakiety
        "zip", "jar", "war", "apk", "apks", "aab", "xapk", "obb", "gz", "tgz", "bz2", "xz", "lz", "lz4", "zst", "7z",
        "rar", "tar", "cab", "iso", "img", "dmg", "deb", "rpm",
        // kod skompilowany, biblioteki, pliki wykonywalne
        "dex", "odex", "vdex", "oat", "art", "class", "so", "o", "a", "ko", "dll", "exe", "msi", "bin", "elf", "pyc",
        "pyo", "wasm", "beam",
        // dokumenty, czcionki, bazy
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "epub", "mobi",
        "ttf", "otf", "woff", "woff2", "eot", "db", "sqlite", "sqlite3", "realm", "keystore", "jks", "p12", "pfx", "der",
    )
    private val TEXT = setOf(
        "txt", "md", "markdown", "rst", "adoc", "log", "csv", "tsv", "json", "jsonc", "json5", "xml", "html", "htm",
        "xhtml", "css", "scss", "sass", "less", "js", "mjs", "cjs", "ts", "tsx", "jsx", "vue", "svelte", "svg",
        "java", "kt", "kts", "groovy", "gradle", "scala", "c", "h", "cc", "cpp", "cxx", "hpp", "hh", "m", "mm",
        "cs", "go", "rs", "swift", "dart", "py", "rb", "php", "pl", "pm", "lua", "r", "jl", "hs", "ml", "ex", "exs",
        "erl", "clj", "lisp", "el", "scm", "sql", "sh", "bash", "zsh", "fish", "nu", "ps1", "bat", "cmd", "ini",
        "cfg", "conf", "toml", "yaml", "yml", "properties", "env", "gitignore", "gitattributes", "editorconfig",
        "dockerfile", "makefile", "cmake", "mk", "smali", "proto", "graphql", "tex", "bib", "diff", "patch", "srt",
        "vtt", "nix", "tf", "hcl", "zig", "zon", "v", "sv", "vhd", "asm", "s", "mli", "fs", "fsi", "fsx", "nim", "nims", "nimble",
        "glsl", "vert", "frag", "wgsl", "cu", "cuh", "sol", "elm", "mmd", "mermaid", "hbs", "handlebars", "mustache", "j2", "jinja",
        "njk", "twig", "liquid", "asciidoc", "pls",
    )

    /** Rodzaj po nazwie (bez zaglądania do pliku). */
    fun byName(name: String): Kind {
        val lower = name.lowercase()
        val dot = lower.lastIndexOf('.')
        if (dot <= 0) return if (lower in TEXT) Kind.TEXT else Kind.UNKNOWN   // „Makefile”, „.bashrc”
        val ext = lower.substring(dot + 1)
        return when (ext) {
            in BINARY -> Kind.BINARY
            in TEXT -> Kind.TEXT
            else -> Kind.UNKNOWN
        }
    }

    /**
     * Rodzaj po zawartości (pierwsze bajty): NUL albo więcej niż 10% znaków sterujących (poza \t \n \r \f ESC)
     * albo błędny UTF-8 (poza uciętym znakiem na końcu próbki) = BINARY. Pusty plik = TEXT.
     */
    fun sniff(b: ByteArray, n: Int = b.size): Kind {
        if (n <= 0) return Kind.TEXT
        var control = 0
        var i = 0
        while (i < n) {
            val c = b[i].toInt() and 0xFF
            if (c == 0) return Kind.BINARY
            if (c < 0x20 && c != 9 && c != 10 && c != 13 && c != 12 && c != 27) control++
            if (c < 0x80) { i++; continue }
            val len = when {
                c in 0xC2..0xDF -> 2
                c in 0xE0..0xEF -> 3
                c in 0xF0..0xF4 -> 4
                else -> return Kind.BINARY
            }
            if (i + len > n) break   // znak ucięty granicą próbki
            for (k in 1 until len) if ((b[i + k].toInt() and 0xC0) != 0x80) return Kind.BINARY
            i += len
        }
        return if (control * 10 > n) Kind.BINARY else Kind.TEXT
    }

    /**
     * FILE1: czy plik nie wolno otworzyć w edytorze (ten sam wniosek co wyszarzenie na liście). Wywołać po pobraniu pliku
     * na urządzenie ([localPath]); dla nieznanego rozszerzenia czyta pierwsze 4 KiB synchronicznie (mały odczyt).
     */
    fun refusesOpen(name: String, localPath: String?): Boolean = when (byName(name)) {
        Kind.BINARY -> true
        Kind.TEXT -> false
        Kind.UNKNOWN -> {
            val f = localPath?.let { File(it) }
            if (f == null || !f.isFile || !f.canRead()) false
            else try { FileInputStream(f).use { val b = ByteArray(4096); sniff(b, maxOf(0, it.read(b))) } == Kind.BINARY }
            catch (e: java.io.IOException) { false }
        }
    }

    private const val MAX_CACHE = 2048
    private const val MAX_READ = 300
    private val cache = ConcurrentHashMap<String, Kind>()
    private val pending = ConcurrentHashMap.newKeySet<String>()
    private val worker = worker("FileKinds")

    /** W tle, przed pokazaniem listy: zawartość pierwszych [MAX_READ] nieznanych plików lokalnych, żeby nie znikały dopiero po chwili. */
    fun prepare(files: List<FSElement>) {
        var left = MAX_READ
        for (f in files) {
            if (left == 0) return
            val path = (f as? FSFile)?.let { it.localPath ?: it.getPath().takeIf { p -> p.startsWith("/") } } ?: continue
            val key = "$path@${f.lastModified}"
            if (byName(f.getName()) == Kind.UNKNOWN && !cache.containsKey(key)) { read(path, key); left-- }
        }
    }

    private fun read(path: String, key: String): Kind {
        val kind = try {
            val f = File(path)
            if (!f.isFile || !f.canRead()) Kind.UNKNOWN
            else FileInputStream(f).use { val b = ByteArray(4096); sniff(b, maxOf(0, it.read(b))) }
        } catch (e: Exception) { Kind.UNKNOWN }
        if (cache.size >= MAX_CACHE) cache.clear()   // AUD-D: bez nieograniczonego wzrostu (klucz zawiera czas modyfikacji)
        cache[key] = kind
        return kind
    }

    /**
     * Czy ukryć (wyszarzyć) plik [name]; [localPath] (plik lokalny) pozwala sprawdzić zawartość nieznanych rozszerzeń.
     * Wynik zawartości przychodzi później: [changed] na wątku roboczym (wywołujący przełącza na UI).
     */
    fun isBinary(name: String, localPath: String?, lastModified: Long, changed: Runnable?): Boolean {
        when (byName(name)) {
            Kind.BINARY -> return true
            Kind.TEXT -> return false
            Kind.UNKNOWN -> {}
        }
        val path = localPath ?: return false
        val key = "$path@$lastModified"
        cache[key]?.let { return it == Kind.BINARY }
        if (pending.add(key)) worker.execute {
            val kind = read(path, key)
            pending.remove(key)
            if (kind == Kind.BINARY) changed?.run()
        }
        return false
    }
}
