package com.code.ide.emmet

import android.app.Activity
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import com.code.ide.editor.*
import org.json.JSONObject
import java.util.Collections
import java.util.WeakHashMap
import com.code.ide.textops.FieldRanges

/**
 * Przechodzenie między polami rozwinięcia klawiszem Tab (Shift+Tab – wstecz), Esc kończy.
 * Lustra bieżącego pola (ten sam numer pola) dostają jego tekst po każdej edycji.
 */
class EmmetFields private constructor(private val activity: Activity, private val editor: CodeField) : TextWatcher {
    private var ended = false
    private var syncing = false
    private var pending = false
    private val ranges = FieldRanges()

    private fun end() {
        if (ended) return
        ended = true
        editor.removeTextChangedListener(this)
        if (active[activity] === this) active.remove(activity)
    }

    private fun select() = editor.setSelection(ranges.start(), ranges.end())

    private fun next(back: Boolean): Boolean {
        val a = minOf(editor.selectionStart, editor.selectionEnd)
        val b = maxOf(editor.selectionStart, editor.selectionEnd)
        if (!ranges.contains(a, b)) { end(); return false }
        if (ranges.move(back)) { select(); return true }
        editor.setSelection(ranges.end())
        end()
        return true
    }

    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
        if (syncing) return
        if (!ranges.contains(start, start + count)) end()
    }

    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
        if (syncing || ended) return
        if (!ranges.edit(start, before, count)) end() else pending = true
    }

    override fun afterTextChanged(s: Editable?) {
        if (syncing || ended || !pending || s == null) return
        pending = false
        syncing = true
        try {
            for ((a, b, text) in ranges.mirrorEdits(s)) {
                s.replace(a, b, text)
                ranges.replaced(a, b, text.length)
            }
        } catch (e: Exception) {
            end()
        } finally {
            syncing = false
        }
    }

    companion object {
        private val active = WeakHashMap<Activity, EmmetFields>()
        private val swallowUp: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())

        /** Pola z wyniku silnika Emmet (JSON: fields[{start,end}] względem [offset]). */
        @JvmStatic
        fun start(activity: Activity, editor: CodeField, offset: Int, value: JSONObject) {
            val list = value.optJSONArray("fields") ?: return cancel(activity)
            val ranges = ArrayList<IntArray>()
            val mirrors = ArrayList<List<IntArray>>()
            for (i in 0 until list.length()) {
                val f = list.getJSONObject(i)
                ranges.add(intArrayOf(f.getInt("start") + offset, f.getInt("end") + offset))
                val m = f.optJSONArray("mirrors")
                mirrors.add(if (m == null) emptyList() else (0 until m.length()).map {
                    val o = m.getJSONObject(it); intArrayOf(o.getInt("start") + offset, o.getInt("end") + offset)
                })
            }
            start(activity, editor, ranges, mirrors)
        }

        /** Pola o bezwzględnych pozycjach w edytorze (bloki kodu); [mirrors] – lustra każdego pola (opcjonalnie). */
        @JvmStatic
        @JvmOverloads
        fun start(activity: Activity, editor: CodeField, ranges: List<IntArray>, mirrors: List<List<IntArray>> = emptyList()) {
            cancel(activity)
            if (ranges.isEmpty()) return
            val fields = EmmetFields(activity, editor)
            val len = editor.length()
            for ((i, r) in ranges.withIndex()) {
                if (r[0] < 0 || r[1] < r[0] || r[1] > len) return
                fields.ranges.add(r[0], r[1])
                for (m in mirrors.getOrNull(i).orEmpty()) {
                    if (m[0] < 0 || m[1] < m[0] || m[1] > len) return
                    fields.ranges.mirror(m[0], m[1])
                }
            }
            active[activity] = fields
            editor.addTextChangedListener(fields)
            fields.select()
        }

        @JvmStatic
        fun cancel(activity: Activity) {
            active[activity]?.end()
        }

        /** Czy w aktywności trwa edycja pól rozwinięcia (wtedy zmiana nazwy pary tagów czeka). */
        @JvmStatic
        fun isActive(activity: Activity): Boolean = active[activity]?.ended == false

        private fun find(view: View): EmmetFields? = active.values.firstOrNull { it.editor === view }

        @JvmStatic
        fun key(view: View, code: Int, event: KeyEvent): Boolean {
            if (code == KeyEvent.KEYCODE_TAB && event.action == KeyEvent.ACTION_UP && swallowUp.remove(view)) return true
            val fields = find(view) ?: return false
            if (code == KeyEvent.KEYCODE_ESCAPE) { fields.end(); return false }
            if (code != KeyEvent.KEYCODE_TAB || event.action != KeyEvent.ACTION_DOWN || event.isCtrlPressed ||
                event.isAltPressed || !fields.next(event.isShiftPressed)) return false
            swallowUp.add(view)
            return true
        }

        /** Tabulator z klawiatury ekranowej (commitText "\t"). */
        @JvmStatic
        fun text(editor: CodeField, text: CharSequence?): Boolean {
            val fields = find(editor.view) ?: return false
            return "\t".contentEquals(text) && fields.next(false)
        }
    }
}
