package com.code.ide.document

import android.content.Context
import android.util.Log
import android.widget.Toast
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import com.code.ide.ui.AppUi

/** Punkty kontrolne sesji (odzyskiwanie niezapisanych dokumentów). */
object StateIo {
    private var warned = false

    @JvmStatic
    fun read(context: Context, name: String): Any? = AtomicStore.read(context.getFileStreamPath(name))

    @JvmStatic
    fun write(context: Context, state: Any?, name: String) {
        try {
            AtomicStore.write(context.getFileStreamPath(name), state)
            warned = false
        } catch (e: Exception) {
            Log.e("CodeIDE", "Session checkpoint failed", e)
            if (!warned) {
                warned = true
                Toast.makeText(context, AppUi.text(context, "recovery_write_failed"), Toast.LENGTH_LONG).show()
            }
        }
    }
}

/**
 * Atomowy zapis obiektu: plik.new (fsync) -> rotacja poprzedniego poprawnego do plik.bak -> rename.
 * Odczyt: plik, a przy błędzie plik.bak.
 *
 * 2026.12.13: poprawność bieżącego pliku sprawdzana pełnym odczytem tylko wtedy, gdy nie jest to
 * plik zatwierdzony wcześniej w tym procesie (wcześniej: deserializacja całego stanu co 15 s).
 */
object AtomicStore {
    private data class Stamp(val length: Long, val modified: Long)
    private val committed = HashMap<String, Stamp>()

    /** Klasy dozwolone w zapisanym stanie: własne, standardowe (java.*, kotlin.*), tablice i typy proste – inne = błąd odczytu. */
    @JvmStatic
    fun allowed(name: String): Boolean {
        val n = name.trimStart('[')
        return n.length == 1 || (n.startsWith("L") && name.startsWith("[") && allowed(n.substring(1).removeSuffix(";"))) ||
            n.startsWith("com.code.ide.") || n.startsWith("java.") || n.startsWith("kotlin.")
    }

    private fun readOne(file: File): Any? =
        object : ObjectInputStream(FileInputStream(file)) {
            override fun resolveClass(desc: java.io.ObjectStreamClass): Class<*> {
                if (!allowed(desc.name)) throw java.io.InvalidClassException(desc.name, "niedozwolona klasa w stanie")
                return super.resolveClass(desc)
            }
        }.use { it.readObject() }

    private fun stamp(file: File) = Stamp(file.length(), file.lastModified())

    @JvmStatic
    @Synchronized
    fun read(file: File): Any? = try {
        readOne(file).also { committed[file.path] = stamp(file) }
    } catch (e: Exception) {
        try { readOne(File(file.path + ".bak")) } catch (e2: Exception) { null }
    }

    private fun valid(file: File): Boolean {
        if (!file.exists()) return false
        if (committed[file.path] == stamp(file)) return true
        return try { readOne(file); true } catch (e: Exception) { false }
    }

    @JvmStatic
    @Synchronized
    @Throws(IOException::class)
    fun write(file: File, state: Any?) {
        val next = File(file.path + ".new")
        val backup = File(file.path + ".bak")
        try {
            FileOutputStream(next).use { out ->
                val oos = ObjectOutputStream(out)
                oos.writeObject(state)
                oos.flush()
                out.fd.sync()
            }
            if (valid(file)) {
                if (backup.exists() && !backup.delete()) throw IOException("Cannot rotate recovery backup")
                if (!file.renameTo(backup)) throw IOException("Cannot retain previous snapshot")
            } else if (file.exists() && !file.delete()) {
                throw IOException("Cannot replace incomplete snapshot")
            }
            if (!next.renameTo(file)) throw IOException("Cannot commit recovery snapshot")
            committed[file.path] = stamp(file)
        } finally {
            if (next.exists()) next.delete()
        }
    }
}
