package com.code.ide.compat

import com.code.ide.util.AppLog
import android.content.Context
import android.os.SystemClock
import android.text.Editable
import android.util.Log
import android.widget.TextView
import java.io.File

/**
 * Duże dokumenty (≥ 256 Ki znaków) dostają bufor PieceTableEditable zamiast SpannableStringBuilder.
 * Próg: SpannableStringBuilder przesuwa przy każdej edycji całą lukę i tablicę spanów, co od ok. 256 Ki znaków
 * daje odczuwalne opóźnienie pisania; poniżej koszt PieceTable (materializacja String, indeks linii) nie zwraca się.
 * Wartość do potwierdzenia pomiarem na urządzeniu (BACKLOG AUD1-11); inne progi: LargeFileGuard (ostrzeżenie, limit 1 MiB).
 */
class PieceTableFactory private constructor() : Editable.Factory() {
    override fun newEditable(source: CharSequence?): Editable =
        if (source != null && source.length >= THRESHOLD) PieceTableEditable(source) else super.newEditable(source)

    companion object {
        const val THRESHOLD = 262144

        @JvmField
        val INSTANCE: Editable.Factory = PieceTableFactory()

        @JvmStatic
        fun install(view: TextView) {
            prepareStateDir(view.context)
            if (PieceTable.materializeListener == null) {
                PieceTable.materializeListener = object : PieceTable.MaterializeListener {
                    private var last = 0L
                    override fun onMaterialize(chars: Int, total: Int) {
                        val now = SystemClock.elapsedRealtime()
                        if (now - last > 2000) {
                            last = now
                            Log.d("CodeIDE", "PieceTable: full String rebuild ($chars chars), total $total")
                        }
                    }
                }
            }
            view.setEditableFactory(INSTANCE)
        }

        /** Katalog plików wymiany bufora; pliki starsze niż 7 dni są usuwane. */
        private fun prepareStateDir(context: Context) {
            if (PieceTable.spillDir != null) return
            try {
                val dir = File(context.applicationContext.filesDir, "state")
                PieceTable.spillDir = dir
                val old = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
                dir.listFiles()?.forEach { if (it.name.startsWith("spill_") && it.lastModified() < old) it.delete() }
            } catch (t: Throwable) {
                AppLog.w("CodeIDE", "PieceTable: spill dir cleanup failed", t)
            }
        }
    }
}
