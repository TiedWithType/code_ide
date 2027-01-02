package com.code.ide.tools

import android.content.Context
import android.os.Build
import com.code.ide.extension.ExtensionTool.Program
import com.code.ide.extension.ExtensionsEngine
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import com.code.ide.update.UpdateInfo
import com.code.ide.util.AppLog
import com.code.ide.util.Https
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * Programy narzędzi (BUN-RUN): część instalacji rozszerzenia – ZIP z wydania, SHA-256 z manifestu, rozpakowanie, próbne uruchomienie; usuwane razem z nim.
 * `no_backup/programs/<początek SHA-256>/<plik>`; obok `.part` przerwanego pobierania, od którego zaczyna się następne, i `.new` w trakcie rozpakowania.
 */
object Programs {
    private const val FOLDER = "programs"
    private const val PART = ".part"
    private const val NEW = ".new"
    private const val TRASH = ".trash"
    private const val FILE = "bun"
    /** Wolne miejsce ponad rozmiar programu. */
    private const val SPARE = 64L shl 20
    private const val TRIES = 5

    /** Trwające pobieranie; [percent] = 100 – rozpakowanie i sprawdzanie. */
    class Job(val program: Program, internal val scripts: List<File>, @Volatile internal var changed: (Job) -> Unit, internal var done: (String?) -> Unit) {
        @Volatile var percent = 0
        @Volatile var cancelled = false
    }

    /** Jedno pobieranie naraz: zatrzymane kończy zapis, zanim zacznie się następne. */
    private val lock = Any()

    private class Failure(val key: String, vararg val args: Any?) : Exception(key)

    /** Tylko wątek interfejsu. */
    var job: Job? = null
        private set

    fun root(c: Context) = File(c.noBackupFilesDir, FOLDER)
    private fun dir(p: Program) = p.sha256.take(16)
    fun file(c: Context, p: Program) = File(root(c), dir(p) + "/" + FILE)
    private fun part(c: Context, p: Program) = File(root(c), dir(p) + PART)

    /** Nazwę ostateczną plik dostaje dopiero po sprawdzeniu, więc wystarczy, że jest. */
    fun ready(c: Context, p: Program) = file(c, p).length() == p.unpacked

    private fun started(c: Context, p: Program): Int = (part(c, p).length() * 100 / p.size).toInt().coerceAtMost(99)

    /** Procesor ma architekturę i cechy, których program wymaga; nieczytelny /proc/cpuinfo rozstrzyga próbne uruchomienie. */
    fun supported(p: Program): Boolean {
        if (p.abi !in Build.SUPPORTED_ABIS) return false
        if (Build.SUPPORTED_ABIS.first() != p.abi) return true   // tłumacz (emulator): cechy w cpuinfo dotyczą innego procesora
        val info = try { File("/proc/cpuinfo").readText() } catch (e: IOException) { return true }
        return hasFeatures(info, p.cpu)
    }

    /** Każdy rdzeń z wierszem `Features` ma wszystkie [need]; bez takich wierszy – true. */
    internal fun hasFeatures(cpuinfo: String, need: Set<String>): Boolean = cpuinfo.lines().filter { it.startsWith("Features") }
        .all { it.substringAfter(':').trim().split(Regex("\\s+")).containsAll(need) }

    /** [scripts] – z instalowanego rozszerzenia, do próbnego uruchomienia; [changed] – nowy postęp, [done] – null albo opis błędu; oba w wątku interfejsu i nie po [cancel]. Poprzednie pobieranie jest zatrzymywane. */
    fun download(c: Context, p: Program, scripts: List<File>, changed: (Job) -> Unit, done: (String?) -> Unit) {
        cancel()
        val app = c.applicationContext
        val j = Job(p, scripts, changed, done).also { it.percent = started(app, p) }
        job = j
        changed(j)
        Thread({
            val failure = try { synchronized(lock) { fetch(app, p, j); test(app, p, j) }; null } catch (e: Failure) { e } catch (e: Exception) {
                AppLog.w("CodeIDE", "program", e); Failure("program_network")
            }
            Ui.main.post {
                if (job !== j) return@post
                job = null
                j.done(failure?.let { AppUi.text(app, it.key, *it.args) })
            }
        }, "program-download").start()
    }

    /** Ekran odtworzony albo otwarty ponownie przejmuje trwające pobieranie [p]. */
    fun follow(p: Program, changed: (Job) -> Unit, done: (String?) -> Unit) {
        val j = job?.takeIf { it.program.sha256 == p.sha256 } ?: return
        j.changed = changed; j.done = done
        changed(j)
    }

    /** Pobrana część zostaje na następny raz. */
    fun cancel() {
        job?.cancelled = true
        job = null
    }

    private fun fetch(c: Context, p: Program, j: Job) {
        val part = part(c, p)
        part.parentFile!!.mkdirs()
        if (part.length() > p.size) part.delete()
        val need = p.size - part.length() + p.unpacked + SPARE
        if (c.noBackupFilesDir.usableSpace < need) throw Failure("program_space", size(c, need))
        var tries = 0
        while (part.length() < p.size) {
            val before = part.length()
            var error: IOException? = null
            try { resume(p, part, j) } catch (e: IOException) { error = e }
            if (j.cancelled) throw IOException("cancelled")
            if (part.length() == p.size) break
            tries = if (part.length() > before) 0 else tries + 1   // bez limitu prób, dopóki przybywa danych
            if (tries >= TRIES) throw error ?: IOException("no data")
            Thread.sleep(1000L * (tries + 1))
        }
        progress(j, 100)
        if (Https.sha256(part) != p.sha256) { part.delete(); throw Failure("program_checksum") }
    }

    private fun resume(p: Program, part: File, j: Job) {
        val conn = Https.open(p.url, 30000, from = part.length()) { UpdateInfo.allowedHost(it) } ?: throw Failure("program_network")
        try {
            val code = conn.responseCode
            if (code == 416) { part.delete(); return }
            if (code != 200 && code != 206) throw IOException("HTTP $code")
            var done = if (code == 206) part.length() else 0L
            FileOutputStream(part, code == 206).use { out ->
                conn.inputStream.use { i ->
                    try {
                        Https.copy(i, object : java.io.OutputStream() {
                            override fun write(b: Int) = throw UnsupportedOperationException()
                            override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); done += len; progress(j, (done * 100 / p.size).toInt().coerceAtMost(99)) }
                        }, p.size - done) { j.cancelled }
                    } catch (e: Https.TooLarge) { part.delete(); throw Failure("program_checksum") }
                }
            }
        } finally { conn.disconnect() }
    }

    private fun progress(j: Job, percent: Int) {
        if (j.percent == percent) return
        j.percent = percent
        Ui.main.post { if (job === j) j.changed(j) }
    }

    /** Ostatni sprawdzian procesora i systemu: `--version` musi podać (samą albo po nazwie) wersję z manifestu; dopiero wtedy plik dostaje swoją nazwę. */
    private fun test(c: Context, p: Program, j: Job) {
        val part = part(c, p)
        val new = File(root(c), dir(p) + NEW)
        try {
            try { unpack(part, new, p.unpacked) { j.cancelled } } catch (e: ZipException) { part.delete(); throw Failure("program_checksum") }
            val r = Bun.run(c, new, listOf("--version"), root(c), 30000, scripts = j.scripts)
            if (j.cancelled) throw IOException("cancelled")
            if (r.code != 0 || p.version !in r.output.trim().split(' ')) { part.delete(); throw Failure("program_start", r.code) }
            val file = file(c, p)
            file.parentFile!!.mkdirs()
            if (!new.renameTo(file)) throw IOException("rename")
            part.delete()
        } finally { new.delete() }
    }

    /** Pierwszy plik z [zip], dokładnie [size] bajtów; inny ZIP = [ZipException]. */
    internal fun unpack(zip: File, out: File, size: Long, cancelled: () -> Boolean) {
        ZipInputStream(zip.inputStream().buffered()).use { z ->
            var e = z.nextEntry
            while (e != null && e.isDirectory) e = z.nextEntry
            if (e == null) throw ZipException("empty")
            val length = try { out.outputStream().use { Https.copy(z, it, size, cancelled) } } catch (e: Https.TooLarge) { throw ZipException("size") }
            if (length != size) throw ZipException("size")
        }
    }

    /** Po usunięciu albo aktualizacji rozszerzenia: programy, których nikt już nie używa. */
    fun deleteUnused(c: Context) = clean(c, installed(c))

    private fun installed(c: Context): Set<String> = ExtensionsEngine.store(c).list().flatMap { it.manifest.tools.values }.mapNotNullTo(HashSet()) { t -> t.program?.let(::dir) }

    /** Zostają programy [keep] i ich niedokończone pobrania; bez żadnego – także pamięć podręczna i pliki pomocnicze Buna. */
    private fun clean(c: Context, keep: Set<String>) {
        val root = root(c)
        if (!root.exists()) return
        job?.let { if (dir(it.program) !in keep) cancel() }
        for (f in unused(root.list().orEmpty().toList(), keep)) File(root, f).renameTo(File(root, "$TRASH-$f-" + System.nanoTime()))   // od razu nieczynne, kasowanie w tle
        Thread({ root.listFiles { f -> f.name.startsWith(TRASH) }.orEmpty().forEach { com.code.ide.files.AppSpace.delete(it) } }, "program-delete").start()
    }

    /** Nazwy do usunięcia z folderu programów. */
    internal fun unused(names: List<String>, keep: Set<String>): List<String> {
        val program = Regex("[0-9a-f]{16}(" + Regex.escape(PART) + "|" + Regex.escape(NEW) + ")?")
        val left = names.filter { program.matches(it) && it.removeSuffix(PART).removeSuffix(NEW) in keep }
        return names.filter { !it.startsWith(TRASH) && (if (program.matches(it)) it !in left else left.isEmpty()) }
    }

    fun size(c: Context, bytes: Long): String = android.text.format.Formatter.formatShortFileSize(c, bytes)
}
