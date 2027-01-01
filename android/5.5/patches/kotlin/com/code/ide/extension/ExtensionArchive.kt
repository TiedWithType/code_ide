package com.code.ide.extension

import com.code.ide.util.Config
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** ZIP albo pack.bin rozszerzenia → katalog na dysku i z powrotem; treść sprawdza [ExtensionCheck]. */
object ExtensionArchive {
    /** Wpisy paczki po kolei: nazwa i treść, którą można czytać tylko w trakcie wywołania. */
    fun interface Entries { fun forEach(entry: (String, InputStream) -> Unit) }

    const val MAX_ZIP = 32L shl 20
    const val MAX_UNPACKED = 64L shl 20
    const val MAX_ENTRIES = 500
    const val MAX_MANIFEST = 64 * 1024
    private const val MANIFEST = Config.Extensions.MANIFEST
    private const val STAGING = ".staging"

    /** Rozpakowuje do pustego [dir] tylko pliki z manifestu i waliduje całość; po błędzie [dir] nie istnieje. */
    fun unpack(entries: Entries, dir: File, env: ExtensionEnv): ExtensionContent {
        require(dir.list().isNullOrEmpty()) { "dir: $dir" }   // po błędzie kasujemy całość, więc nie może tam być nic cudzego
        var done = false
        try {
            extract(entries, dir)
            return ExtensionCheck.check(dir, env).also { done = true }
        } catch (e: ExtensionError) {
            throw e
        } catch (e: Exception) {
            throw ExtensionError("zip_bad", detail = e.message ?: "")
        } finally {
            if (!done) dir.deleteRecursively()
        }
    }

    /** Liczy bajty w locie, żeby przerwać bombę zanim trafi na dysk. */
    internal class Limited(input: InputStream, private val max: Long, private val what: String) : FilterInputStream(input) {
        private var total = 0L
        private fun count(n: Long) { total += n; if (total > max) throw ExtensionError("limit", detail = what) }
        override fun read(): Int = super.read().also { if (it >= 0) count(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count(it.toLong()) }
        override fun skip(n: Long): Long = super.skip(n).also { count(it) }
    }

    /** Wpisy ZIP-a; katalogi mają nazwę zakończoną ukośnikiem. */
    fun zip(input: InputStream) = Entries { entry ->
        val source = Limited(input, MAX_ZIP, "zip")
        val zip = ZipInputStream(source)
        while (true) entry((zip.nextEntry ?: break).name, zip)
        val rest = ByteArray(16 * 1024)
        while (source.read(rest) >= 0) {}   // katalog centralny też liczy się do rozmiaru ZIP-a
    }

    /** Brak miejsca to co innego niż zły plik ([unpack] zgłasza go jako `zip_bad`). */
    private fun <T> saving(work: () -> T): T = try { work() } catch (e: IOException) { throw ExtensionError("save") }

    /**
     * Manifest może być ostatnim wpisem, więc kandydaci trafiają najpierw do [STAGING] pod numerami
     * (nazwa z ZIP-a nigdy nie jest ścieżką na dysku), a potem pod nazwy z manifestu.
     */
    private fun extract(entries: Entries, dir: File) {
        val staging = File(dir, STAGING)
        if (!staging.mkdirs()) throw ExtensionError("zip_bad", detail = "mkdir")
        val candidates = LinkedHashMap<String, File>()
        val names = HashSet<String>()
        val top = HashSet<String>()
        var unpacked = 0L
        val buffer = ByteArray(16 * 1024)
        entries.forEach { name, input ->
            if (names.size >= MAX_ENTRIES) throw ExtensionError("limit", detail = "entries")
            val parts = name.split('/')
            if (name.startsWith("/") || '\\' in name || ".." in parts) throw ExtensionError("zip_path", name)
            if (!names.add(name.lowercase(Locale.ROOT))) throw ExtensionError("zip_duplicate", name)
            val junk = parts[0] == "__MACOSX" || parts.last() == ".DS_Store"
            if (!junk) top.add(parts[0])
            val keep = !junk && !name.endsWith('/') && parts.size <= 3 &&
                (parts.last().equals(MANIFEST, ignoreCase = true) && parts.size <= 2 ||
                    parts.size >= 2 && parts[parts.size - 2].lowercase(Locale.ROOT) in ExtensionCatalog.TYPES)
            val target = if (keep) File(staging, candidates.size.toString()).also { candidates[name] = it } else null
            val out = target?.let { saving { it.outputStream() } }
            out.use {
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    unpacked += n
                    if (unpacked > MAX_UNPACKED) throw ExtensionError("limit", detail = "unpacked")
                    if (out != null) saving { out.write(buffer, 0, n) }
                }
            }
        }
        if (names.isEmpty()) throw ExtensionError("zip_bad")

        fun find(path: String): File? = candidates[path] ?: candidates.entries.singleOrNull { it.key.equals(path, ignoreCase = true) }?.value
        var root = ""
        var manifest = find(MANIFEST)
        if (manifest == null) {
            root = (top.singleOrNull() ?: throw ExtensionError("manifest_missing")) + "/"
            manifest = find(root + MANIFEST) ?: throw ExtensionError("manifest_missing")
        }
        val files = ExtensionManifest.parse(ExtensionCheck.text(manifest, MAX_MANIFEST, "manifest", MANIFEST), install = true).files()
        saving { manifest.copyTo(File(dir, MANIFEST)) }
        for (path in files) {
            val from = find(root + path) ?: continue   // brak zgłosi [ExtensionCheck]
            saving { from.copyTo(File(dir, path)) }
        }
        staging.deleteRecursively()
    }

    /** Eksport: manifest.json i pliki z [ExtensionManifest.files]; [out] zamyka wywołujący. */
    fun write(out: OutputStream, manifest: ExtensionManifest, open: (String) -> InputStream) {
        val zip = ZipOutputStream(out)
        zip.putNextEntry(ZipEntry(MANIFEST))
        zip.write(manifest.toJson().toByteArray())
        zip.closeEntry()
        for (path in manifest.files()) {
            zip.putNextEntry(ZipEntry(path))
            open(path).use { it.copyTo(zip) }
            zip.closeEntry()
        }
        zip.finish()
    }
}
