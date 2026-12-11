package com.code.ide.compat

import android.app.Activity
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import org.json.JSONObject
import java.util.Collections
import java.util.WeakHashMap

/** Przechodzenie między polami rozwinięcia klawiszem Tab (Shift+Tab – wstecz), Esc kończy. */
class EmmetFields private constructor(private val activity: Activity, private val editor: EditText) : TextWatcher {
    private var ended = false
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
        if (!ranges.contains(start, start + count)) end()
    }

    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
        if (!ended && !ranges.edit(start, before, count)) end()
    }

    override fun afterTextChanged(s: Editable?) {}

    companion object {
        private val active = WeakHashMap<Activity, EmmetFields>()
        private val swallowUp: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())

        /** Pola z wyniku silnika Emmet (JSON: fields[{start,end}] względem [offset]). */
        @JvmStatic
        fun start(activity: Activity, editor: EditText, offset: Int, value: JSONObject) {
            val list = value.optJSONArray("fields") ?: return cancel(activity)
            val ranges = ArrayList<IntArray>()
            for (i in 0 until list.length()) {
                val f = list.getJSONObject(i)
                ranges.add(intArrayOf(f.getInt("start") + offset, f.getInt("end") + offset))
            }
            start(activity, editor, ranges)
        }

        /** Pola o bezwzględnych pozycjach w edytorze (bloki kodu). */
        @JvmStatic
        fun start(activity: Activity, editor: EditText, ranges: List<IntArray>) {
            cancel(activity)
            if (ranges.isEmpty()) return
            val fields = EmmetFields(activity, editor)
            for (r in ranges) {
                if (r[0] < 0 || r[1] < r[0] || r[1] > editor.length()) return
                fields.ranges.add(r[0], r[1])
            }
            active[activity] = fields
            editor.addTextChangedListener(fields)
            fields.select()
        }

        @JvmStatic
        fun cancel(activity: Activity) {
            active[activity]?.end()
        }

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
        fun text(editor: EditText, text: CharSequence?): Boolean {
            val fields = find(editor) ?: return false
            return "\t".contentEquals(text) && fields.next(false)
        }
    }
}
