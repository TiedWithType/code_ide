package com.code.ide.document

import android.content.Context
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.FsJson
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice
import com.code.ide.util.AppLog
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/**
 * Otwarte karty między uruchomieniami: `tabs.dat` w katalogu aplikacji (razem z niezapisanymi zmianami i historią cofania).
 * Format: „CIDT”, wersja (1 B), bieżąca karta i liczba kart (po 4 B), karty ([Document.save]). Pola są w stałej kolejności, bez nazw klas:
 * zmiana zapisu karty = nowa [VERSION], a plik z inną wersją jest pomijany.
 */
object TabsFile {
    class Tabs(val list: ArrayList<Document>, val current: Int)

    private const val NAME = "tabs.dat"
    private const val MAGIC = 0x43494454   // „CIDT”
    private const val VERSION = 1
    private var warned = false

    /** null = brak pliku, inny format albo uszkodzony. */
    fun read(c: Context): Tabs? = try { File(c.filesDir, NAME).takeIf { it.exists() }?.let { read(it, FsJson.resolver(c)) } }
        catch (e: Exception) { AppLog.w("CodeIDE", "tabs.dat", e); null }

    @Throws(IOException::class)
    internal fun read(file: File, fileSystem: (String) -> FileSystem?): Tabs? = DataInputStream(file.inputStream().buffered(BUFFER)).use { inp ->
        if (inp.readInt() != MAGIC || inp.readUnsignedByte() != VERSION) return null
        val current = inp.readInt(); val list = ArrayList<Document>()
        repeat(inp.readInt()) { list.add(Document.restore(inp, fileSystem)) }
        Tabs(list, current)
    }

    fun write(c: Context, list: List<Document>, current: Int) { try {
        write(File(c.filesDir, NAME), list, current)
        warned = false
    } catch (e: Exception) {
        AppLog.e("CodeIDE", "Session checkpoint failed", e)
        if (!warned) { warned = true; Notice.show(c, AppUi.text(c, "recovery_write_failed")) }
    } }

    /** Nieudany zapis zostawia poprzedni plik. */
    internal fun write(file: File, list: List<Document>, current: Int) = DocumentIo.writeAtomically(file) { stream ->
        val out = DataOutputStream(stream.buffered(BUFFER))
        out.writeInt(MAGIC); out.writeByte(VERSION); out.writeInt(current); out.writeInt(list.size)
        list.forEach { it.save(out) }
        out.flush()
    }

    private const val BUFFER = 65536
}
