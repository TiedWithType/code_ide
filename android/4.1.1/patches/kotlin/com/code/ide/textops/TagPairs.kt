package com.code.ide.textops

import android.app.Activity
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import java.util.Locale
import com.code.ide.document.UndoGroups
import com.code.ide.editor.EditorAssist
import com.code.ide.editor.ObservableEditText
import com.code.ide.emmet.EmmetFields
import com.code.ide.emmet.EmmetSnippets

/**
 * Para tagów HTML/XML: zmiana nazwy tagu otwierającego zmienia nazwę zamykającego (i odwrotnie).
 * Wyszukiwanie pary bez parsera: tokeny `<nazwa` / `</nazwa` (komentarze pomijane), zagnieżdżenie po nazwie;
 * tagi samozamykające (`/>`) i puste elementy HTML (br, img…) nie mają pary.
 */
object TagPairs {
    /** Zasięg szukania pary: cały dokument (pliki ≤ 1 MiB, `LargeFileGuard.HARD_CAP`); szukanie tylko na starcie zmiany nazwy. */
    const val WINDOW = 2_000_000
    private const val VOID = "|area|base|br|col|embed|hr|img|input|link|meta|param|source|track|wbr|"
    private const val MARKUP = "|html|xhtml|xml|svg|vue|php|jsp|shtml|rhtml|gsp|asp|xsl|"
    private val TOKEN = Regex("""<!--[\s\S]*?(?:-->|$)|<(/?)([A-Za-z][\w:.-]*)""")

    @JvmStatic
    fun supported(syntax: String?): Boolean = MARKUP.contains("|" + (syntax ?: "").lowercase(Locale.ROOT) + "|")

    fun isName(c: Char) = c.isLetterOrDigit() || c == '-' || c == '_' || c == ':' || c == '.'

    /** Nazwa tagu obejmująca [a, b): {początek, koniec, 1 = zamykający}; tylko w tagu zakończonym `>`. */
    @JvmStatic
    fun nameAt(text: CharSequence, a: Int, b: Int): IntArray? {
        if (a < 0 || b < a || b > text.length) return null
        for (i in a until b) if (!isName(text[i])) return null
        var s = a
        while (s > 0 && isName(text[s - 1])) s--
        var e = b
        while (e < text.length && isName(text[e])) e++
        if (e == s || !text[s].isLetter() || s == 0) return null
        val close = when {
            text[s - 1] == '<' -> false
            text[s - 1] == '/' && s >= 2 && text[s - 2] == '<' -> true
            else -> return null
        }
        return if (tagEnd(text, e, close) < 0) null else intArrayOf(s, e, if (close) 1 else 0)
    }

    /** Pozycja `>` kończącego tag (od [from], z pominięciem cudzysłowów); -1, gdy tag niedokończony. */
    private fun tagEnd(text: CharSequence, from: Int, close: Boolean): Int {
        var q = 0.toChar()
        val limit = minOf(text.length, from + 4096)
        var i = from
        while (i < limit) {
            val c = text[i]
            if (q.code != 0) { if (c == q) q = 0.toChar() }
            else if (c == '>') return i
            else if (c == '<') return -1
            else if (close && !c.isWhitespace()) return -1
            else if (c == '"' || c == '\'') q = c
            i++
        }
        return -1
    }

    private fun selfClosing(text: CharSequence, nameEnd: Int): Boolean {
        val gt = tagEnd(text, nameEnd, false)
        return gt < 0 || (gt > 0 && text[gt - 1] == '/')
    }

    /** Zakres nazwy w tagu do pary dla nazwy [s, e) albo null. [html]: nazwy bez rozróżniania wielkości liter. */
    @JvmStatic
    fun partner(text: CharSequence, s: Int, e: Int, close: Boolean, html: Boolean): IntArray? {
        val t = text as? String ?: text.toString()   // Editable.subSequence kopiuje spany – raz do String
        val name = t.subSequence(s, e).toString()
        fun same(n: String) = if (html) n.equals(name, ignoreCase = true) else n == name
        if (!close) {
            if (html && VOID.contains("|" + name.lowercase(Locale.ROOT) + "|")) return null
            if (selfClosing(t, e)) return null
            val end = minOf(t.length, e + WINDOW)
            var depth = 0
            for (m in TOKEN.findAll(t.subSequence(0, end), e)) {
                val g = m.groups[2] ?: continue
                if (!same(g.value)) continue
                if (m.groupValues[1].isEmpty()) { if (!selfClosing(t, g.range.last + 1)) depth++ }
                else if (depth == 0) return intArrayOf(g.range.first, g.range.last + 1) else depth--
            }
            return null
        }
        val begin = maxOf(0, s - WINDOW)
        val list = TOKEN.findAll(t.subSequence(begin, s - 2)).mapNotNull { m ->
            m.groups[2]?.let { g -> Triple(m.groupValues[1].isNotEmpty(), g.range.first + begin, g.range.last + 1 + begin) }
        }.toList()
        var depth = 0
        for ((isClose, a, b) in list.asReversed()) {
            if (!same(t.subSequence(a, b).toString())) continue
            if (isClose) depth++
            else if (!selfClosing(t, b)) { if (depth == 0) return intArrayOf(a, b) else depth-- }
        }
        return null
    }
}

/** Obserwator edytora: edycja nazwy tagu kopiowana do nazwy tagu do pary (sesja jak pole lustrzane). */
class TagRename private constructor(activity: Activity, editor: EditText) : TextWatcher {
    // AUD4: słabe odwołania – wartość WeakHashMap nie może trzymać klucza (edytora), inaczej wpis nigdy nie znika
    private val activityRef = java.lang.ref.WeakReference(activity)
    private val editorRef = java.lang.ref.WeakReference(editor)
    private val editor: EditText get() = editorRef.get() ?: throw IllegalStateException("editor")
    private var ranges: FieldRanges? = null
    private var syncing = false
    private var pending = false
    private var group = 0L
    private val refresh = Runnable { updateMirror() }

    /** TAG2: nowa sesja edycji pary (null – koniec); zmiany zapisane w historii w trakcie sesji mają wspólną grupę undo/redo. */
    private fun setRanges(r: FieldRanges?) {
        ranges = r
        if (r == null) {
            if (UndoGroups.current == group) UndoGroups.current = 0L
            group = 0L
        } else {
            group = UndoGroups.next()
            UndoGroups.current = group
        }
    }

    /** TAG2: drugi kursor – ten sam punkt w nazwie tagu do pary; liczony z opóźnieniem, by nie spowalniać strzałek. */
    private fun moved() {
        val e = editorRef.get() ?: return
        e.removeCallbacks(refresh)
        // TAG2b: od razu (po bieżącym zdarzeniu) w zwykłych plikach; z opóźnieniem tylko w dużych
        if (e.length() <= MIRROR_NOW) e.post(refresh) else e.postDelayed(refresh, MIRROR_DELAY)
    }

    private fun updateMirror() {
        val editor = editorRef.get() ?: return
        var at = -1
        try {
            val e = editor.text
            val a = editor.selectionStart
            if (a >= 0 && a == editor.selectionEnd && e.length <= MIRROR_MAX && !blocked() && TagPairs.supported(EditorAssist.syntax(editor))) {
                val n = TagPairs.nameAt(e, a, a)
                if (n != null) {
                    val html = EditorAssist.syntax(editor).lowercase() !in setOf("xml", "svg", "xsl")
                    partnerNear(e, n[0], n[1], n[2] == 1, html)?.let { p -> at = p[0] + (a - n[0]).coerceIn(0, p[1] - p[0]) }
                }
            }
        } catch (_: Exception) {
            at = -1
        }
        (editor as? ObservableEditText)?.setMirrorCaret(at)
    }

    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
        if (syncing || s == null || s.length > MIRROR_MAX) return   // bez toString() całego dużego pola na wątku UI
        val r = ranges
        if (r != null && r.contains(start, start + count) && !blocked()) return
        setRanges(null)
        if (blocked()) return
        val n = TagPairs.nameAt(s, start, start + count) ?: return
        val syntax = EditorAssist.syntax(editor)
        if (!TagPairs.supported(syntax)) return
        val html = syntax.lowercase() !in setOf("xml", "svg", "xsl")
        val p = partnerNear(s, n[0], n[1], n[2] == 1, html) ?: return
        setRanges(FieldRanges().apply { add(n[0], n[1]); mirror(p[0], p[1]) })
    }

    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
        cached = null
        if (syncing || s == null) return
        val r = ranges ?: return
        for (i in start until start + count) if (!TagPairs.isName(s[i])) { setRanges(null); return }
        if (!r.edit(start, before, count)) { setRanges(null); return }
        pending = true
    }

    override fun afterTextChanged(s: Editable?) {
        if (syncing || !pending || s == null) return
        pending = false
        val r = ranges ?: return
        syncing = true
        try {
            for ((a, b, text) in r.mirrorEdits(s)) {
                s.replace(a, b, text)
                r.replaced(a, b, text.length)
            }
        } catch (e: Exception) {
            setRanges(null)
        } finally {
            syncing = false
            moved()   // TAG2b: drugi kursor po skopiowaniu zmiany do tagu do pary
        }
    }

    private fun blocked(): Boolean {
        val activity = activityRef.get() ?: return true
        val editor = editorRef.get() ?: return true
        return EditorAssist.automatic(editor) || EmmetFields.isActive(activity) || !EmmetSnippets.enabled(activity, "pairs")
    }

    /** AUD4: kopia tekstu (String) używana ponownie, dopóki tekst się nie zmieni – ruch kursora nie kopiuje całego pola. */
    private var cached: String? = null

    private fun partnerNear(s: CharSequence, a: Int, b: Int, close: Boolean, html: Boolean): IntArray? {
        val t = cached?.takeIf { it.length == s.length } ?: s.toString().also { cached = it }
        return TagPairs.partner(t, a, b, close, html)
    }

    companion object {
        private val watchers = java.util.WeakHashMap<EditText, TagRename>()
        private const val MIRROR_DELAY = 100L
        private const val MIRROR_MAX = 400_000
        private const val MIRROR_NOW = 100_000

        /** TAG2: kursor edytora się przesunął – odśwież drugi kursor (wywołuje [ObservableEditText]). */
        @JvmStatic
        fun moved(editor: EditText) { watchers[editor]?.moved() }

        @JvmStatic
        fun start(activity: Activity, editor: EditText) {
            if (watchers[editor] != null) return
            val w = TagRename(activity, editor)
            watchers[editor] = w
            editor.addTextChangedListener(w)
        }

        @JvmStatic
        fun stop(editor: EditText) {
            watchers.remove(editor)?.let {
                editor.removeTextChangedListener(it)
                editor.removeCallbacks(it.refresh)
                it.setRanges(null)
                (editor as? ObservableEditText)?.setMirrorCaret(-1)
            }
        }
    }
}
