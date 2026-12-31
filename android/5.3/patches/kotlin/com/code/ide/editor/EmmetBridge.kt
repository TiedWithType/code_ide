package com.code.ide.editor

import android.app.Activity
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import com.code.ide.extension.AppParts
import com.code.ide.snippets.CodeBlocks
import com.code.ide.snippets.EmmetEngine
import com.code.ide.snippets.SnippetsEngine
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import java.util.Locale
import java.util.WeakHashMap
import org.json.JSONObject

/**
 * Rozwijanie skrótów w edytorze: najpierw własne bloki kodu (dowolny język, bez silnika – [CodeBlocks]), potem [EmmetEngine].
 * Do silnika trafia okno tekstu wokół kursora (≤ 64 Ki znaków przed nim, do końca linii).
 */
object EmmetBridge {
    private const val WINDOW = 0x10000
    private const val MAX_DOCUMENT = 512 * 1024
    private val active = WeakHashMap<Activity, Request>()
    @JvmStatic
    fun canExpand(editor: CodeView?, syntax: String?): Boolean {
        if (editor == null) return false
        val start = editor.selectionStart
        val end = editor.selectionEnd
        val position = start >= 0 && end >= 0 && (start != end || start > 0)
        if (!EmmetEngine.supported(syntax)) return position && SnippetsEngine.blocks(editor.context, syntax).isNotEmpty()
        (editor.context as? Activity)?.let { EmmetEngine.warm(it) }
        return position
    }

    @JvmStatic
    fun cancel(activity: Activity) {
        EmmetFields.cancel(activity)
        EditorAssist.dismiss(activity)
        active[activity]?.close()
    }

    @JvmStatic
    fun expand(activity: Activity, editor: CodeView, syntax: String?, indent: String?) {
        if (!LineActions.writable(editor)) return
        val blocks = SnippetsEngine.blocks(activity, syntax)
        CodeBlocks.expand(editor.text, editor.selectionStart, editor.selectionEnd, blocks, indent ?: "    ", syntax)?.let {
            cancel(activity)
            insert(activity, editor, it.start, it.end, it.text, it.fields, it.select, it.mirrors)
            return
        }
        if (!EmmetEngine.supported(syntax)) { message(activity, if (blocks.isEmpty()) "syntax" else "no_snippet"); return }
        if (!canExpand(editor, syntax)) { message(activity, "empty"); return }
        if (EmmetEngine.page(activity) == null) { missing(activity); return }
        if (editor.length() > MAX_DOCUMENT) { message(activity, "size"); return }
        cancel(activity)
        val request = Request(activity, editor, syntax ?: "", indent ?: "    ")
        active[activity] = request
        request.start()
    }

    /**
     * Owiń zaznaczenie skrótem Emmet (np. `ul>li*` – każda zaznaczona linia w osobnym `<li>`): okno z polem skrótu
     * (pamięta ostatni), potem rozwinięcie z zaznaczeniem jako tekstem (android/emmet/src/expand.ts: `wrap`).
     */
    @JvmStatic
    fun wrap(activity: Activity, editor: CodeView?, syntax: String?, indent: String?) {
        if (editor == null || !LineActions.writable(editor)) return
        val s = editor.selectionStart
        val e = editor.selectionEnd
        if (s < 0 || s == e) { message(activity, "wrap_selection"); return }
        if (!EmmetEngine.supported(syntax)) { message(activity, "syntax"); return }
        if (EmmetEngine.page(activity) == null) { missing(activity); return }
        if (editor.length() > MAX_DOCUMENT) { message(activity, "size"); return }
        EmmetEngine.warm(activity)
        val prefs = activity.getSharedPreferences(WRAP_PREFS, 0)
        val input = EditText(activity).apply {
            setSingleLine()
            hint = AppUi.text(activity, "emmet_wrap_hint")
            setText(prefs.getString("last", ""))
            selectAll()
        }
        var busy = false
        Dialogs.input(activity, AppUi.text(activity, "emmet_wrap_title"), input) { dialog ->
            if (busy) return@input
            val abbr = input.text.toString().trim()
            if (abbr.isEmpty() || activity.isFinishing) { dialog.dismiss(); return@input }
            busy = true
            input.error = null
            prefs.edit().putString("last", abbr).apply()
            cancel(activity)
            editor.setSelection(minOf(s, editor.length()), minOf(e, editor.length()))
            // błędny skrót: okno zostaje otwarte z komunikatem przy polu, poprawny – okno zamknięte
            val request = Request(activity, editor, syntax ?: "", indent ?: "    ", abbr) { error ->
                busy = false
                if (error == null || !dialog.isShowing) { dialog.dismiss(); editor.requestFocus() }
                else { input.error = text(activity, error); input.requestFocus() }
            }
            active[activity] = request
            request.start()
        }
    }

    private const val WRAP_PREFS = "emmet_wrap"

    /** Wstawia rozwinięcie jako jedną, odwracalną zmianę i uruchamia pola (pozycje względem [start]). */
    @JvmStatic
    @JvmOverloads
    fun insert(activity: Activity, editor: CodeView, start: Int, end: Int, text: String, fields: List<IntArray>, select: IntArray,
               mirrors: List<List<IntArray>> = emptyList()) {
        editor.begin()
        try {
            editor.text.replace(start, end, text)
            editor.setSelection(start + select[0], start + select[1])
            EmmetFields.start(activity, editor, fields.map { intArrayOf(it[0] + start, it[1] + start) },
                mirrors.map { l -> l.map { intArrayOf(it[0] + start, it[1] + start) } })
        } finally {
            editor.end()
        }
    }

    /** Początek linii nie dalej niż 64 Ki znaków przed [lo]; bez końca linii – zwykłe okno 64 Ki. */
    @JvmStatic
    fun windowStart(text: CharSequence, lo: Int): Int {
        if (lo <= WINDOW) return 0
        var i = lo - WINDOW
        while (i < lo) {
            if (text[i - 1] == '\n') return i
            i++
        }
        return lo - WINDOW
    }

    /**
     * Stan HTML tuż przed oknem [offset] (tekst odcięty przez okno 64 Ki): `comment` (niezamknięte `<!--`),
     * `script`/`style` (otwarty blok) albo null. Skan wstecz do pierwszego znacznika, komentarze pomijane.
     */
    @JvmStatic
    fun before(text: CharSequence, offset: Int): String? {
        var i = offset - 1
        while (i >= 0) {
            val c = text[i]
            if (c == '>' && i >= 2 && text[i - 1] == '-' && text[i - 2] == '-') {
                // koniec komentarza: przeskocz do jego początku
                var j = i - 3
                while (j >= 0 && !at(text, j, "<!--")) j--
                if (j < 0) return null
                i = j - 1; continue
            }
            if (c == '<') {
                if (at(text, i, "<!--")) return "comment"
                if (tag(text, i, "</script") || tag(text, i, "</style")) return null
                if (tag(text, i, "<script")) return "script"
                if (tag(text, i, "<style")) return "style"
            }
            i--
        }
        return null
    }

    private fun at(text: CharSequence, i: Int, s: String): Boolean {
        if (i + s.length > text.length) return false
        for (k in s.indices) if (text[i + k] != s[k]) return false
        return true
    }

    /** `<script`/`</style` itp. bez rozróżniania wielkości liter, zakończone spacją, `>` albo `/`. */
    private fun tag(text: CharSequence, i: Int, s: String): Boolean {
        if (i + s.length > text.length) return false
        for (k in s.indices) if (text[i + k].lowercaseChar() != s[k]) return false
        val n = i + s.length
        return n == text.length || text[n].isWhitespace() || text[n] == '>' || text[n] == '/'
    }

    /** Koniec bieżącej linii (najwyżej 64 Ki znaków za [hi]). */
    @JvmStatic
    fun windowEnd(text: CharSequence, hi: Int): Int {
        val limit = minOf(text.length, hi + WINDOW)
        var i = hi
        while (i < limit && text[i] != '\n') i++
        return i
    }

    /** Czy edytor nadal zawiera [text] od pozycji [offset]. */
    @JvmStatic
    fun same(editor: CodeView, offset: Int, text: String): Boolean {
        if (offset < 0) return false
        val content = editor.text
        val end = offset + text.length
        if (end > content.length) return false
        return text.contentEquals(content.subSequence(offset, end))
    }

    private fun message(context: Context, key: String) {
        text(context, key)?.let { Notice.show(context, it) }
    }

    /** Emmet jest rozszerzeniem: powiadomienie z przyciskiem do jego okna. */
    private fun missing(activity: Activity) =
        Notice.show(activity, AppUi.text(activity, if (AppParts.off(activity, AppParts.EMMET)) "emmet_off" else "emmet_missing"), action = AppParts.action(activity, AppParts.EMMET)) { AppParts.get(activity, AppParts.EMMET) }

    private fun text(context: Context, key: String): String? = com.code.ide.ui.Texts.get(context, "emmet_$key")

    private class Request(
        val activity: Activity,
        val editor: CodeView,
        val syntax: String,
        val indent: String,
        val wrap: String? = null,
        /** Wynik dla okna owijania: null = wstawiono (albo przerwano), inaczej klucz błędu zamiast powiadomienia. */
        val done: ((String?) -> Unit)? = null,
    ) : TextWatcher {
        val selectionStart = editor.selectionStart
        val selectionEnd = editor.selectionEnd
        val offset: Int
        val original: String
        val handler = com.code.ide.ui.Ui.main
        var closed = false
        private val cutOff: String?

        init {
            val text = editor.text
            val lo = minOf(selectionStart, selectionEnd)
            val hi = maxOf(selectionStart, selectionEnd)
            offset = windowStart(text, lo)
            original = text.subSequence(offset, windowEnd(text, hi)).toString()
            cutOff = if (offset > 0) before(text, offset) else null
        }

        fun start() {
            try {
                editor.addTextChangedListener(this)
                val request = JSONObject()
                    .put("text", original)
                    .put("start", selectionStart - offset)
                    .put("end", selectionEnd - offset)
                    .put("syntax", syntax)
                    .put("indent", indent)
                    .put("lang", Locale.getDefault().language)
                    .put("snippets", SnippetsEngine.get(activity))
                if (cutOff != null) request.put("before", cutOff)
                if (wrap != null) request.put("wrap", wrap)
                // limit czasu działa także po przerwaniu żądania (pisaniem): zawieszony silnik i tak trzeba zamknąć
                EmmetEngine.expand(activity, request) { r, error -> if (error != null) fail(error) else apply(r) }
            } catch (ex: Exception) {
                fail("engine")
            }
        }

        private fun apply(result: String?) {
            if (closed) return
            try {
                if (activity.isFinishing || activity.isDestroyed ||
                    editor.selectionStart != selectionStart || editor.selectionEnd != selectionEnd ||
                    !same(editor, offset, original)
                ) { close(); return }
                val value = JSONObject(result ?: "null")
                if (!value.optBoolean("ok")) {
                    var error = value.optString("error", "invalid")
                    if (error !in setOf("syntax", "size", "empty", "context")) error = "invalid"
                    fail(error); return
                }
                var start = value.getInt("start")
                var end = value.getInt("end")
                val replacement = value.getString("text")
                val from = value.getInt("selectionStart")
                val to = value.getInt("selectionEnd")
                if (start < 0 || end < start || end > original.length || from < 0 || to < from ||
                    to > replacement.length || replacement.length > 256 * 1024
                ) { fail("invalid"); return }
                start += offset
                end += offset
                close() // przed jedną, odwracalną zamianą
                editor.begin()
                try {
                    editor.text.replace(start, end, replacement)
                    editor.setSelection(start + from, start + to)
                    EmmetFields.start(activity, editor, start, value)
                } finally {
                    editor.end()
                }
            } catch (ex: Exception) {
                fail("invalid")
            }
        }

        private var reported = false

        /** Jedno zgłoszenie do okna: błąd z [fail] albo zakończenie (wstawiono/przerwano). */
        private fun finished(error: String? = null) {
            if (reported) return
            reported = true
            done?.invoke(error)
        }

        fun fail(key: String) {
            if (closed) return
            if (done != null) finished(key) else message(activity, key)
            close()
        }

        fun close() {
            if (closed) return
            closed = true
            if (done != null) handler.post { finished() }
            editor.removeTextChangedListener(this)
            if (active[activity] === this) active.remove(activity)
        }

        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { close() }
        override fun afterTextChanged(s: Editable?) {}
    }
}
