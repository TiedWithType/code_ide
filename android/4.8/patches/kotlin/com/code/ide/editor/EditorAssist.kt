package com.code.ide.editor

import com.code.ide.ui.Notice
import android.app.Activity
import android.content.Context
import android.view.inputmethod.InputMethodManager
import android.content.ContextWrapper
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import com.code.ide.CodeActivity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.WeakHashMap
import com.code.ide.document.Document
import com.code.ide.emmet.CodeBlocks
import com.code.ide.emmet.EmmetBridge
import com.code.ide.emmet.EmmetFields
import com.code.ide.emmet.EmmetSnippets
import com.code.ide.textops.Indents
import com.code.ide.syntax.KeywordMap
import com.code.ide.textops.LineActions
import com.code.ide.textops.LineText
import com.code.ide.textops.PairRules
import com.code.ide.textops.TagRename
import com.code.ide.tools.CodeEngine
import com.code.ide.ui.AppUi
import com.code.ide.ui.Icons
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui

/**
 * Asystent pisania: domykanie par, Backspace usuwający pustą parę oraz pasek podpowiedzi
 * (bloki kodu i skróty Emmet) nad klawiaturą.
 *
 * 2026.12.13 (Kotlin): karta w kolorach aplikacji (Material You, Quicksand), ikony „Ukryj” i „Zamknij”
 * z opisami dla czytników ekranu zamiast nagłówka-napisu, ikony rodzaju podpowiedzi i podgląd
 * rozwinięcia; bezpośrednie wywołania CodeActivity zamiast refleksji przy każdym klawiszu;
 * silnik Emmet współdzielony z EmmetBridge.
 *
 * 2.0.0 (M4d): pasek jest stałym oknem – nie znika przy każdym klawiszu ani przy ruchu kursora, tylko
 * odświeża zawartość w miejscu; wraca też po cofnięciu tekstu (Backspace). Znika po wyborze podpowiedzi,
 * rozwinięciu skrótem klawiszy, „Zamknij”/„Ukryj”, zaznaczeniu tekstu albo gdy dla słowa nic nie pasuje.
 *
 * 4.2: także słowa z otwartych kart i słowa kluczowe składni ([Words]);
 * 4.8: w JS i TS zamiast słów są podpowiedzi z typów ([Typed]) i parametry wywołania; podaje je silnik z rozszerzenia Bun ([CodeEngine]).
 * Bloki, Emmet, słowa i nazwy z typów to jedna przewijana lista (kolejność: [Words.merge]), a parametry stoją w jej nagłówku.
 * Tab zatwierdza zaznaczoną podpowiedź, strzałki góra/dół wybierają, Esc zamyka, [open] otwiera na żądanie.
 */
class EditorAssist private constructor(private val activity: Activity, private val editor: EditText) : TextWatcher {
    private val handler = com.code.ide.ui.Ui.main
    private var generation = 0
    private var busy = false
    private var closed = false
    private var popup: PopupWindow? = null
    /** Początek słowa, dla którego użytkownik zamknął pasek – nie pokazujemy go ponownie dla tego słowa. */
    private var dismissedAt = -1
    private val pending = Runnable { request() }
    /** Pozycja kursora, dla której pokazano obecną listę (ruch kursora w tym miejscu jej nie odświeża). */
    private var anchor = -1
    /** Dolna granica i szerokość okna edytora, dla których ustawiono listę. */
    private var limit = 0
    private var screen = 0
    private val follow = ViewTreeObserver.OnGlobalLayoutListener { followKeyboard() }

    /** Podpowiedź: blok, Emmet albo słowo ([word]; [kind] – rodzaj z typów); [apply] zwraca false, gdy tekst zmienił się od pokazania. */
    private class Suggestion(val name: String, val preview: String, val block: Boolean, val word: Words.Item? = null, val kind: String? = null, val apply: () -> Boolean) {
        fun echo() = !block && word == null && preview.startsWith(name) && preview.drop(name.length).all { it in ": ;" }
    }

    /** Pokazane podpowiedzi z widokami; [selected] zatwierdza Tab, [chosen] = wybrana strzałkami. */
    private var shown = emptyList<Suggestion>()
    private var views = emptyList<View>()
    private var selected = 0
    private var chosen = false
    private var shownStart = -1
    /** Wpisane słowo jest już całe: spacja go nie zamienia. */
    private var complete = false

    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
    override fun afterTextChanged(s: Editable?) {}

    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
        generation++
        handler.removeCallbacks(pending)
        if (busy || closed || count >= 130 || before >= 130 || automatic(editor) ||
            !anyEnabled(activity) || hidden[activity] == true) {
            hide()
            return
        }
        handler.postDelayed(pending, DELAY)   // także po usunięciu znaków: powrót do skrótu przywraca listę
    }

    /** Ruch kursora: zaznaczenie chowa pasek, przejście w inne miejsce odświeża listę (bez znikania okna). */
    private fun cursorMoved() {
        val start = editor.selectionStart
        if (start != editor.selectionEnd) { generation++; handler.removeCallbacks(pending); hide(); return }
        if (start == anchor || busy || closed) return
        if (popup == null) return   // bez otwartej listy sam ruch kursora niczego nie pokazuje
        generation++
        handler.removeCallbacks(pending)
        handler.postDelayed(pending, DELAY)
    }

    /** [force]: na żądanie (skrót klawiszy) – także bez wpisanych znaków i po zamknięciu listy dla tego słowa. */
    private fun request(force: Boolean = false) {
        if (closed || activity.isFinishing) return
        if (!editor.hasFocus()) { hide(); return }
        val cursor = editor.selectionStart
        if (cursor != editor.selectionEnd || cursor < 0 || cursor == 0 && !force || editor.length() > MAX_TEXT) { hide(); return }
        val text = editor.text
        val snippets = EmmetSnippets.enabled(activity, "suggestions")
        val prefix = if (snippets) CodeBlocks.prefix(text, cursor) else ""
        val syntax = syntax(editor)
        val blocks = if (snippets) EmmetSnippets.blocks(activity, syntax) else emptyMap()
        val found = if (snippets) CodeBlocks.suggest(text, cursor, blocks.keys) else null
        val query = query(text, cursor, force)
        val a = host(editor)
        // za średnikiem nic się nie zaczyna
        val code = if (a == null || !force && prefix.isEmpty() && query == null && text.subSequence(maxOf(0, cursor - 20), cursor).trimEnd(' ').endsWith(';')) null else CodeEngine.quiet(a)
        val name = CodeEngine.nameStart(text, cursor)   // -1 = kursor w środku nazwy: tylko parametry
        if (code == null || typed?.doc !== code.doc) typed = null
        if (prefix.isEmpty() && found == null && query == null && code == null) { dismissedAt = -1; hide(); return }
        val wordStart = found?.first ?: if (prefix.isNotEmpty() || query == null && code == null) cursor - prefix.length else query?.start ?: if (name < 0) cursor else name
        val quiet = wordStart == dismissedAt && !force
        if (quiet && code == null) { hide(); return }
        if (!quiet) dismissedAt = -1
        val indent = indent(editor)
        val gen = generation
        val list = ArrayList<Suggestion>()
        var words = emptyList<Suggestion>()
        var types: List<Suggestion>? = null   // null albo pusta = zostają słowa
        var waiting = 1
        // lista i słowa liczą się osobno: jedno odświeżenie, gdy gotowe są oba, a gdy jedno się spóźnia – to, co już jest
        // Emmet dla nieznanej właściwości CSS dokleja tylko „: ;” – niedokończone słowo („backgr”) uzupełniają wtedy słowa
        fun ready() { if (gen == generation) {
            val line = types.orEmpty().ifEmpty { words }
            // w JSX sama nazwa z typów (np. komponent) jest ważniejsza niż zgadywany znacznik; skrót z operatorami to na pewno Emmet
            val own = list.filterNot { it.echo() && line.isNotEmpty() && !complete || !types.isNullOrEmpty() && !it.block && it.name.none { c -> c in OPERATORS } }
            val now = text.subSequence(wordStart, cursor).toString()
            val markup = syntax !in SCRIPTS && EmmetBridge.suggests(syntax)
            show(if (quiet) emptyList() else Words.merge(own, line.filterNot { w -> own.any { it.name == w.name } }, markup) { it.name == now }, wordStart, cursor, typed?.sign)
        } }
        fun done() { if (--waiting == 0) ready() }
        if (query != null && !quiet) {
            waiting++
            search(query, cursor) { result ->
                if (gen != generation) return@search
                if (types.isNullOrEmpty()) complete = result.complete
                words = result.items.map { item -> Suggestion(item.word, "", false, item) { applyWord(item) } }
                done()
            }
        }
        var known = false
        if (code != null) {
            val from = if (name < 0) cursor else name
            val now = text.subSequence(from, cursor).toString()
            fun take(t: Typed) {
                if (name < 0) return
                val items = t.items(now)
                if (items.isNotEmpty()) complete = items.any { it.name == now }
                types = items.filter { it.name != now }.map { i -> Suggestion(if (i.call) i.name + "()" else i.name, i.from, false, Words.Item(i.name, i.start, i.kind == "keyword"), i.kind) { applyTyped(t, i) } }
            }
            val old = typed?.takeIf { it.fits(text, from, cursor) }
            if (old != null) { known = true; take(old) }
            if (old == null || old.more || force) {
                if (!known) waiting++
                val whole = text.toString()
                CodeEngine.ask(a!!, code, "complete", whole, cursor, quiet = true, more = JSONObject().put("limit", MAX_TYPED).put("force", force)) { o, _ ->
                    if (closed) return@ask
                    val fresh = o?.let { Typed(code.doc, whole, from, cursor, it) }
                    if (fresh != null) typed = fresh
                    if (gen != generation) return@ask
                    if (fresh != null) take(fresh) else if (!known) typed = null
                    if (known) ready() else done()
                }
            }
        }
        // słowa, które zaraz zastąpią podpowiedzi z typów, tylko by mignęły
        handler.postDelayed({ if (waiting > 0 && list.size + words.size > 0) ready() }, if (code != null && !known) LATE_TYPES else LATE)
        if (quiet) return done()
        found?.second?.take(MAX_ROWS)?.forEach { c ->
            val entry = blocks[c.key] ?: return@forEach
            val p = CodeBlocks.pattern(c.key)
            val body = if (p == null) entry.body else CodeBlocks.bind(entry.body, p, c.values)
            val name = if (p != null && c.values != null && null !in c.values) text.subSequence(wordStart, cursor).toString() else CodeBlocks.label(c.key)
            list.add(Suggestion(name, firstLine(CodeBlocks.render(body, "", indent).text.toString()), true) { applyBlock(gen, wordStart, cursor, body, indent) })
        }
        if (!snippets || prefix.isEmpty() && found == null || !EmmetBridge.suggests(syntax) || list.size >= MAX_ROWS) {
            done()
            return
        }
        val offset = EmmetBridge.windowStart(text, cursor)
        val window = text.subSequence(offset, EmmetBridge.windowEnd(text, cursor)).toString()
        val req = JSONObject().put("text", window).put("start", cursor - offset).put("end", cursor - offset)
            .put("syntax", syntax).put("indent", indent).put("lang", Locale.getDefault().language)
            .put("snippets", EmmetSnippets.get(activity))
        if (offset > 0) EmmetBridge.before(text, offset)?.let { req.put("before", it) }
        EmmetBridge.suggest(activity, req) { result ->
            if (closed || gen != generation || cursor != editor.selectionStart || cursor != editor.selectionEnd ||
                !EmmetBridge.same(editor, offset, window)) return@suggest
            try {
                val arr = JSONArray(result ?: "[]")
                for (i in 0 until arr.length()) {
                    if (list.size >= MAX_ROWS) break
                    val o = arr.getJSONObject(i)
                    val name = o.getString("name")
                    if (list.any { it.name == name }) continue
                    val value = o.getJSONObject("value")
                    list.add(Suggestion(name, firstLine(value.getString("text")), false) { applyEmmet(gen, offset, window, cursor, value) })
                }
            } catch (e: Exception) {
            }
            done()
        }
    }

    // ---------------------------------------------------------------- słowa

    private class Query(val start: Int, val dash: Boolean, val doc: Document, val words: Boolean, val keywords: KeywordMap?)

    /** Słowo przed kursorem do uzupełnienia; null = wyłączone albo nie ma czego uzupełniać. */
    private fun query(text: CharSequence, cursor: Int, force: Boolean): Query? {
        val words = EmmetSnippets.enabled(activity, WORDS)
        val keys = EmmetSnippets.enabled(activity, KEYWORDS)
        if (!words && !keys || !force && !Words.wordChar(text[cursor - 1], true)) return null
        val doc = host(editor)?.compatDocument() ?: return null
        if (doc.textLength() != text.length) return null
        val rules = doc.rulesAt(cursor, text, activity)
        val dash = rules != null && '-' in rules.getNoWordSep()
        val start = Words.start(text, cursor, dash)
        if (start < 0 || !force && cursor - start < Words.MIN_PREFIX) return null
        return Query(start, dash, doc, words, if (keys) rules?.getKeywords() else null)
    }

    // ---------------------------------------------------------------- podpowiedzi z typów

    /** Parametry wywołania, w którym stoi kursor: [now] – bieżący, [at] – początek argumentów. */
    private class Sign(val at: Int, val before: String, val now: String, val after: String, val note: String)

    /** Odpowiedź silnika dla nazwy [from]..[to] w tekście [text]; kolejne litery tej nazwy tylko zawężają listę, chyba że jest dłuższa ([more]). */
    private class Typed(val doc: Document, private val text: String, private val from: Int, private val to: Int, o: JSONObject) {
        class Item(val name: String, val kind: String, val insert: String, val start: Int, val from: String, val source: JSONObject?) {
            val call = kind == "method" || kind == "function" || kind == "local function"
        }
        val more = o.optBoolean("more")
        private val all = o.optJSONArray("items").let { l -> List(l?.length() ?: 0) { l!!.getJSONObject(it) } }.map { i ->
            Item(i.getString("name"), i.optString("kind"), i.getString("insert"), i.getInt("start"), i.optString("from"),
                if (i.has("source")) JSONObject().put("name", i.getString("name")).put("source", i.get("source")).put("data", i.opt("data")) else null)
        }
        val sign = o.optJSONObject("sign")?.let { Sign(it.getInt("at"), it.optString("before"), it.optString("now"), it.optString("after"), it.optString("note")) }

        /** Czy [now] różni się tylko dłuższą nazwą przed kursorem. */
        fun fits(now: CharSequence, start: Int, cursor: Int) = start == from && cursor >= to && now.length - cursor == text.length - to &&
            TextUtils.regionMatches(now, 0, text, 0, to) && TextUtils.regionMatches(now, cursor, text, to, text.length - to)

        /** Pasujące do nazwy [typed]; kolejność silnika, ale zgodny początek przed środkiem. */
        fun items(typed: String): List<Item> = if (typed.length == to - from) all else all.map { it to it.name.trimStart('"', '\'', '`').indexOf(typed, ignoreCase = true) }
            .filter { it.second >= 0 }.sortedBy { it.second > 0 }.map { it.first }
    }

    private var typed: Typed? = null
    /** Wywołanie, dla którego użytkownik zamknął parametry. */
    private var signOff = -1

    private fun applyTyped(t: Typed, item: Typed.Item): Boolean {
        val cursor = editor.selectionStart; val before = editor.text.toString()
        val from = CodeEngine.nameStart(before, cursor)
        if (closed || cursor != editor.selectionEnd || from < 0 || !LineActions.writable(editor) || !t.fits(before, from, cursor) || !item.name.contains(before.substring(from, cursor), ignoreCase = true)) return false
        put(item.start, cursor, item.insert)
        val a = host(editor); val place = if (item.source == null || a == null) null else CodeEngine.quiet(a)
        if (place != null) CodeEngine.ask(a!!, place, "import", before, cursor, more = item.source!!) { o, _ ->
            // miejsca dotyczą tekstu sprzed wstawienia; import stoi przed nazwą, a tam nic nie powinno się zmienić; cofnięta nazwa albo inna karta – bez importu
            val edit = o?.optJSONArray("edits")?.let { CodeEngine.merge(before, it) }
            if (closed) return@ask
            val name = item.start + item.insert.length
            if (edit == null || edit.end > item.start || !place.open(a) || editor.length() < name || !TextUtils.regionMatches(editor.text, 0, before, 0, item.start) ||
                !TextUtils.regionMatches(editor.text, item.start, item.insert, 0, item.insert.length)) Notice.show(activity, AppUi.text(activity, "assist_no_import", item.name))
            else own { change(editor, edit) }
        }
        return true
    }

    /** Szukanie w tle; słowa innych kart zostają w pamięci do zmiany ich treści. */
    private fun search(q: Query, cursor: Int, done: (Words.Found) -> Unit) {
        val text = q.doc.getTextSequence()
        class Source(val doc: Document, val version: Long, val text: CharSequence?)
        val others = if (!q.words) emptyList() else host(editor)!!.openDocuments.filter { it !== q.doc && it.textLength() <= MAX_TEXT }.map { d ->
            val known = synchronized(indexed) { indexed[d] }
            val version = d.textVersion()
            Source(d, version, if (known?.version == version && known.dash == q.dash) null else d.getTextSequence())
        }
        worker.execute {
            val found = try {
                val lists = others.mapNotNull { o ->
                    if (o.text != null) Words.collect(o.text, q.dash).also { synchronized(indexed) { indexed[o.doc] = Indexed(o.version, q.dash, it) } }
                    else synchronized(indexed) { indexed[o.doc]?.words }
                }
                Words.find(text, q.start, cursor, q.dash, if (q.words) text else null, lists, q.keywords)
            } catch (e: RuntimeException) { Words.Found(emptyList(), false) }
            handler.post { done(found) }
        }
    }

    /** Zamienia pisane słowo; sprawdza treść, a nie moment pokazania, bo Tab bywa szybszy niż odświeżenie listy. */
    private fun applyWord(item: Words.Item): Boolean {
        val cursor = editor.selectionStart
        if (closed || cursor != editor.selectionEnd || cursor < item.start || !LineActions.writable(editor) ||
            !item.word.startsWith(editor.text.subSequence(item.start, cursor).toString(), ignoreCase = true)) return false
        put(item.start, cursor, item.word)
        return true
    }

    private fun put(start: Int, end: Int, text: String) {
        generation++
        handler.removeCallbacks(pending)
        dismissedAt = shownStart   // dłuższe słowa z tym początkiem nie wracają od razu na listę
        hide()
        own {
            editor.text.replace(start, end, text)
            editor.setSelection(start + text.length)
        }
    }

    /** Własna zmiana tekstu: nie odświeża podpowiedzi. */
    private fun own(change: () -> Unit) {
        val composing = endComposing()
        busy = true
        try { change() } finally {
            busy = false
            if (composing) restartInput()
        }
    }

    private fun accept(): Boolean = popup != null && !EmmetFields.isActive(activity) && shown.getOrNull(selected)?.apply?.invoke() == true

    /** Zatwierdzanie spacją (ustawienie): tylko słowa z aktualnej listy; całe słowo zamienia dopiero wybór strzałkami. */
    private fun space() {
        if (popup == null || editor.selectionStart != anchor || complete && !chosen || shown.getOrNull(selected)?.word?.let { it.start < anchor } != true ||
            !activity.getSharedPreferences(EmmetSnippets.PREFS, 0).getBoolean(SPACE, false)) return
        accept()
    }

    private fun move(by: Int) {
        chosen = true
        select((selected + by + shown.size) % shown.size)
    }

    private fun select(index: Int) {
        selected = index
        for ((i, v) in views.withIndex()) v.isSelected = i == index
        val v = views.getOrNull(index) ?: return
        if (index > 0 || chosen) v.post { v.requestRectangleOnScreen(Rect(0, 0, v.width, v.height), true) }
    }

    private fun dismissWord() {
        dismissedAt = shownStart
        if (shown.isEmpty()) signOff = typed?.sign?.at ?: -1
        generation++
        handler.removeCallbacks(pending)
        hide()
    }

    private fun stillValid(gen: Int, cursor: Int) =
        !closed && gen == generation && editor.selectionStart == cursor && editor.selectionEnd == cursor

    private fun applyBlock(gen: Int, start: Int, cursor: Int, body: String, indent: String): Boolean {
        if (!stillValid(gen, cursor)) return false   // lista zaraz się odświeży dla nowej pozycji
        hide()
        val composing = endComposing()
        val unit = Indents.unitFor(syntax(editor), indent)
        val r = CodeBlocks.render(CodeBlocks.tabs(body, syntax(editor), unit), LineText.indentPrefix(editor.text, start), unit)
        busy = true
        try {
            EmmetBridge.cancel(activity)
            EmmetBridge.insert(activity, editor, start, cursor, r.text, r.fields, r.select, r.mirrors)
        } finally {
            busy = false
            if (composing) restartInput()
        }
        return true
    }

    private fun applyEmmet(gen: Int, offset: Int, window: String, cursor: Int, value: JSONObject): Boolean {
        if (!stillValid(gen, cursor) || !EmmetBridge.same(editor, offset, window)) return false
        hide()
        val composing = endComposing()
        busy = true
        try {
            EmmetBridge.cancel(activity)
            val start = value.getInt("start") + offset
            val end = value.getInt("end") + offset
            editor.beginBatchEdit()
            try {
                editor.text.replace(start, end, value.getString("text"))
                editor.setSelection(value.getInt("selectionStart") + start, value.getInt("selectionEnd") + start)
                EmmetFields.start(activity, editor, start, value)
            } finally {
                editor.endBatchEdit()
            }
        } catch (e: Exception) {
        } finally {
            busy = false
            if (composing) restartInput()
        }
        return true
    }

    /** Słowo w kompozycji IME zostałoby po wstawieniu ponownie zatwierdzone przez klawiaturę (duplikat/stara lista). */
    private fun endComposing(): Boolean {
        if (BaseInputConnection.getComposingSpanStart(editor.text) < 0) return false
        BaseInputConnection.removeComposingSpans(editor.text)
        return true
    }

    private fun restartInput() =
        (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.restartInput(editor)

    private fun hide() {
        if (popup != null) editor.viewTreeObserver.removeOnGlobalLayoutListener(follow)
        popup?.dismiss()
        popup = null
        anchor = -1
        shown = emptyList(); views = emptyList(); chosen = false
    }

    // ---------------------------------------------------------------- widok

    private fun dp(v: Int) = Ui.dp(activity, v)

    private fun show(list: List<Suggestion>, wordStart: Int, cursor: Int, sign: Sign? = null) {
        if (sign?.at != signOff) signOff = -1
        val call = sign?.takeIf { signOff < 0 }
        if (list.isEmpty() && call == null || closed || activity.isFinishing) { hide(); return }
        val primary = Ui.appColor(activity, "text_primary", Ui.primary(activity))
        val secondary = Ui.appColor(activity, "text_secondary", Ui.secondary(activity))

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(INSET), 0, dp(INSET), dp(INSET))
        }
        val keep = if (chosen) shown.getOrNull(selected)?.name else null
        // nagłówek: tytuł albo parametry wywołania, ikony
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(40)
        }
        header.addView(call?.let { parameters(it, primary, secondary) } ?: TextView(activity).apply {
            text = AppUi.text(activity, "assist_title")
            textSize = 13f
            setTextColor(AppUi.fill(activity))
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(iconButton("snooze", "assist_hide") { hideForSession() })
        header.addView(iconButton("close", "assist_close") { dismissWord() })
        card.addView(header)
        val items = list.map { s -> row(s, primary, secondary).also { ListRows.card(it, s === list.first(), s === list.last(), selected = accent()) } }
        val frame = Rect()
        editor.getWindowVisibleDisplayFrame(frame)
        val width = minOf(frame.width() - dp(16), dp(560))
        limit = bottomLimit(frame); screen = frame.width()
        fun measure(v: View, w: Int): Int {
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            return v.measuredHeight
        }
        val caret = caretLine()
        var above = false   // za mało miejsca pod kursorem: lista nad jego wierszem, żeby go nie zasłaniać
        if (items.isNotEmpty()) {
            val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            for ((i, v) in items.withIndex()) column.addView(v,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (i > 0) topMargin = dp(2) })
            AppUi.applyFont(card); AppUi.applyFont(column)
            // tyle wierszy, ile mieści się pod linią kursora, od MIN_SHOWN do MAX_SHOWN; połowa następnego pokazuje, że listę można przewinąć
            val rowHeight = measure(items[0], width - 2 * dp(INSET)) + dp(2)
            val whole = measure(column, width - 2 * dp(INSET))
            val head = measure(card, width) + dp(16)
            var free = if (caret == null) whole else limit - head - caret.last
            if (caret != null && free < minOf(whole, rowHeight * MIN_SHOWN + rowHeight / 2) && caret.first - frame.top - head > free) { above = true; free = caret.first - frame.top - head }
            val fit = minOf(whole, maxOf(free, rowHeight), rowHeight * MAX_SHOWN + rowHeight / 2)
            card.addView(ScrollView(activity).apply {
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                addView(column)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, fit))
        } else AppUi.applyFont(card)
        shown = list
        views = items
        shownStart = wordStart
        val at = shown.indexOfFirst { it.name == keep }
        chosen = at >= 0
        select(maxOf(at, 0))
        measure(card, width)
        val x = frame.left + (frame.width() - width) / 2
        val y = maxOf(frame.top, (if (above) caret!!.first else limit) - card.measuredHeight - dp(8))
        anchor = cursor
        popup?.let { open ->
            if (open.isShowing) {   // to samo okno, nowa zawartość – bez znikania i animacji
                // setContentView nie działa na widocznym oknie – podmieniamy zawartość ramki
                (open.contentView as? FrameLayout)?.run { removeAllViews(); addView(card) }
                open.update(x, y, width, card.measuredHeight)
                return
            }
        }
        popup?.dismiss()
        val corner = dp(20 + INSET).toFloat()   // współśrodkowo z rogami skrajnych kart
        val holder = FrameLayout(activity).apply {
            addView(card)
            // okno nie przyjmuje klawiszy, ale po naciśnięciu klawisza system i tak zaznaczałby w nim pierwszy przycisk („Ukryj”)
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, corner)
            }
            clipToOutline = true
        }
        val window = PopupWindow(holder, width, card.measuredHeight, false).apply {
            setBackgroundDrawable(GradientDrawable().apply {
                cornerRadius = corner
                setColor(AppUi.BACK)   // jak listy wyboru: ciemniejsze od kart
                setStroke(dp(1), AppUi.CARD_FRAME)
            })
            elevation = dp(8).toFloat()
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
            animationStyle = android.R.style.Animation_Toast
            isOutsideTouchable = false
        }
        popup = window
        try {
            window.showAtLocation(editor, Gravity.TOP or Gravity.START, x, y)
            editor.viewTreeObserver.run { removeOnGlobalLayoutListener(follow); addOnGlobalLayoutListener(follow) }
        } catch (e: RuntimeException) {
            popup = null
            anchor = -1
        }
    }

    /** Lista trzyma się klawiatury: zamknięcie klawiatury albo obrót ekranu ją chowa, inna wysokość klawiatury przesuwa. */
    private fun followKeyboard() {
        val open = popup ?: return
        val frame = Rect().also(editor::getWindowVisibleDisplayFrame)
        val now = bottomLimit(frame)
        if (now == limit && frame.width() == screen) return
        if (frame.width() != screen || now - limit > dp(KEYBOARD)) {
            generation++
            handler.removeCallbacks(pending)
            hide()
            return
        }
        limit = now
        open.update(frame.left + (frame.width() - open.width) / 2, maxOf(frame.top, now - open.height - dp(8)), open.width, open.height)
    }

    /** Dolna granica paska: nad widocznym wierszem dodatkowych klawiszy i paskiem problemów. */
    private fun bottomLimit(frame: Rect): Int {
        val keys = EditorProblems.bottom(activity) ?: return frame.bottom
        if (!keys.isShown || keys.height == 0) return frame.bottom
        val at = IntArray(2)
        keys.getLocationOnScreen(at)
        return minOf(frame.bottom, at[1])
    }

    /** Przycisk nagłówka 40 dp; fala dotyku w kole tej wielkości, żeby nie wychodziła poza kartę. */
    private fun iconButton(icon: String, label: String, click: () -> Unit) =
        ListRows.iconButton(activity, icon, AppUi.text(activity, label)) { click() }.apply {
            (background as? RippleDrawable)?.radius = dp(20)
            scaleType = ImageView.ScaleType.CENTER
            tooltipText = contentDescription
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        }

    /** Wiersz listy: ikona rodzaju, nazwa i podgląd rozwinięcia albo miejsce, z którego przyjdzie import. */
    private fun row(s: Suggestion, primary: Int, secondary: Int): View {
        val (label, icon) = when {
            s.word == null -> if (s.block) "assist_snippet" to "blocks" else "assist_emmet" to "emmet"
            s.word.keyword -> "assist_keyword" to "code"
            s.kind == null -> "assist_word" to "notes"
            s.kind == "string" -> "assist_value" to "notes"
            s.kind in FILES -> "assist_file" to "file"
            else -> "assist_typed" to "pairs"
        }
        val line = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(42)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            contentDescription = AppUi.text(activity, label) + ": " + s.name
            setOnClickListener { s.apply() }
        }
        line.addView(ImageView(activity).apply {
            setImageDrawable(Icons.get(activity, icon))
            imageTintList = AppUi.tint(activity)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(10) })
        line.addView(TextView(activity).apply {
            text = s.name
            textSize = 14f
            setTextColor(primary)
            if (s.word == null) setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(12) })
        line.addView(TextView(activity).apply {
            text = s.preview
            textSize = 12f
            setTextColor(secondary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return line
    }

    /** Kolor podpowiedzi, którą zatwierdzi Tab: karta z domieszką koloru wiodącego. */
    private fun accent(): Int {
        val base = AppUi.CARD
        val tint = AppUi.fill(activity)
        fun mix(shift: Int) = ((base shr shift and 0xFF) * 7 + (tint shr shift and 0xFF) * 3) / 10 shl shift
        return 0xFF shl 24 or mix(16) or mix(8) or mix(0)
    }

    /** Parametry wywołania, bieżący wyróżniony; dotknięcie chowa je do następnego wywołania. */
    private fun parameters(s: Sign, primary: Int, secondary: Int) = TextView(activity).apply {
        // długa lista: nazwa funkcji i to, co tuż przed bieżącym
        val before = if (s.before.length > MAX_BEFORE) s.before.substringBefore('(') + "(… " + s.before.takeLast(MAX_BEFORE / 3).substringAfter(' ') else s.before
        text = SpannableStringBuilder(before).append(s.now).append(s.after).apply {
            for (span in listOf(StyleSpan(Typeface.BOLD), ForegroundColorSpan(AppUi.fill(activity)))) setSpan(span, before.length, before.length + s.now.length, 0)
            if (s.note.isNotEmpty()) append("\n" + s.note).setSpan(ForegroundColorSpan(secondary), length - s.note.length, length, 0)
        }
        textSize = 13f
        setTextColor(primary)
        maxLines = 4
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dp(8), dp(INSET + 2), dp(8), dp(2))
        setOnClickListener { signOff = s.at; generation++; if (shown.isEmpty()) hide() else request() }
    }

    /** Góra i dół wiersza z kursorem na ekranie; null, gdy tekst nie jest jeszcze ułożony. */
    private fun caretLine(): IntRange? {
        val layout = editor.layout ?: return null
        val at = IntArray(2)
        editor.getLocationOnScreen(at)
        val line = layout.getLineForOffset(maxOf(editor.selectionStart, 0))
        val top = at[1] + editor.totalPaddingTop - editor.scrollY
        return top + layout.getLineTop(line)..top + layout.getLineBottom(line)
    }

    private fun hideForSession() {
        hidden[activity] = true
        generation++
        hide()
        Notice.show(activity, AppUi.text(activity, "assist_hidden"))
    }

    companion object {
        /** Ustawienia obok „suggestions” i „pairs” ([EmmetSnippets.PREFS]). */
        const val WORDS = "words"
        const val KEYWORDS = "keywords"
        const val SPACE = "space"
        const val TYPES = "types"
        private const val MAX_TYPED = 40
        private const val MAX_BEFORE = 90
        private val FILES = setOf("script", "directory", "external module name")
        private const val DELAY = 200L
        private const val LATE = 120L
        private const val LATE_TYPES = 500L
        private const val MAX_TEXT = 524288
        private const val MAX_ROWS = 4
        /** Widoczne wiersze listy (reszta po przewinięciu). */
        private const val MIN_SHOWN = 2
        private const val MAX_SHOWN = 5
        private const val INSET = 8
        private const val OPERATORS = ":<>#+*^[]{}"
        private val SCRIPTS = setOf("jsx", "tsx")
        /** O ile dp musi się odsłonić, żeby uznać to za zamknięcie klawiatury. */
        private const val KEYBOARD = 150
        private val sessions = WeakHashMap<EditText, EditorAssist>()
        /** „Ukryj”: bez podpowiedzi do zamknięcia ekranu edytora (stały wyłącznik jest w ustawieniach snippetów). */
        private val hidden = WeakHashMap<Activity, Boolean>()

        /** Słowa innych kart: ważne dla tej wersji treści. */
        private class Indexed(val version: Long, val dash: Boolean, val words: Array<String>)
        private val indexed = WeakHashMap<Document, Indexed>()
        private val worker by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "words").apply { isDaemon = true } } }
        /** Klawisz obsłużony przez listę przy naciśnięciu – puszczenie też jest zajęte. */
        private var held = 0

        private fun anyEnabled(c: Context) = EmmetSnippets.enabled(c, "suggestions") || EmmetSnippets.enabled(c, WORDS) || EmmetSnippets.enabled(c, KEYWORDS) || EmmetSnippets.enabled(c, TYPES)

        private fun firstLine(text: String): String {
            val t = text.trim()
            val nl = t.indexOf('\n')
            return (if (nl >= 0) t.substring(0, nl).trimEnd() + " …" else t).take(120)
        }

        private fun host(editor: EditText): CodeActivity? {
            var c: Context? = editor.context
            while (c is ContextWrapper && c !is Activity) {
                val base = c.baseContext
                if (base === c) break
                c = base
            }
            return c as? CodeActivity
        }

        internal fun automatic(editor: EditText) = try { host(editor)?.compatAutomaticEdit() ?: false } catch (e: Exception) { false }
        internal fun syntax(editor: EditText): String = try { host(editor)?.emmetSyntaxName ?: "text" } catch (e: Exception) { "text" }
        internal fun indent(editor: EditText): String = try { host(editor)?.emmetIndent ?: "    " } catch (e: Exception) { "    " }

        @JvmStatic
        fun apply(editor: EditText, edit: PairRules.Edit?): Boolean {
            if (edit == null) return false
            editor.beginBatchEdit()
            try {
                editor.text.replace(edit.start, edit.end, edit.text)
                editor.setSelection(edit.start + edit.from, edit.start + edit.to)
            } finally {
                editor.endBatchEdit()
            }
            return true
        }

        private fun delete(editor: EditText): Boolean =
            EmmetSnippets.enabled(editor.context, "pairs") && editor.selectionStart == editor.selectionEnd &&
                apply(editor, PairRules.backspace(editor.text, editor.selectionStart))

        @JvmStatic
        fun dismiss(activity: Activity) {
            for (a in sessions.values) if (a.activity === activity) {
                a.generation++
                a.handler.removeCallbacks(a.pending)
                a.hide()
            }
        }

        @JvmStatic
        fun key(editor: EditText, event: KeyEvent): Boolean {
            if (event.action != KeyEvent.ACTION_DOWN || event.isCtrlPressed || event.isAltPressed) return false
            if (event.keyCode == KeyEvent.KEYCODE_DEL) return delete(editor)
            val ch = event.unicodeChar
            if (ch == ' '.code) sessions[editor]?.space()
            return ch in 1..0xFFFF && type(editor, ch.toChar().toString())
        }

        /** Klawisze otwartej listy: Tab zatwierdza, strzałki góra/dół wybierają, Esc zamyka; [plain] = bez Ctrl, Shift i Alt. */
        @JvmStatic
        fun listKey(editor: EditText, code: Int, event: KeyEvent, plain: Boolean): Boolean {
            if (event.action == KeyEvent.ACTION_UP && held == code) { held = 0; return true }
            val a = sessions[editor]?.takeIf { it.popup != null && plain && (it.shown.isNotEmpty() || code == KeyEvent.KEYCODE_ESCAPE) } ?: return false
            if (event.action == KeyEvent.ACTION_UP) return code == KeyEvent.KEYCODE_TAB && event.keyCode != code && a.accept()   // głośność jako Tab
            if (event.action != KeyEvent.ACTION_DOWN) return false
            when (code) {
                KeyEvent.KEYCODE_TAB -> if (!a.accept()) return false
                KeyEvent.KEYCODE_ESCAPE -> a.dismissWord()
                KeyEvent.KEYCODE_DPAD_UP -> a.move(-1)
                KeyEvent.KEYCODE_DPAD_DOWN -> a.move(1)
                else -> return false
            }
            held = code
            return true
        }

        /** Tab z klawiatury ekranowej: zatwierdza podpowiedź, gdy lista jest otwarta. */
        @JvmStatic
        fun accept(editor: EditText): Boolean = sessions[editor]?.accept() == true

        /** Skrót „Pokaż podpowiedzi”. */
        @JvmStatic
        fun open(editor: EditText) {
            val a = sessions[editor] ?: return
            if (!LineActions.writable(editor)) return
            a.generation++
            a.handler.removeCallbacks(a.pending)
            a.request(force = true)
        }

        @JvmStatic
        fun selection(editor: EditText) {
            sessions[editor]?.cursorMoved()
        }

        @JvmStatic
        fun start(activity: Activity, editor: EditText?) {
            stop(activity)
            if (editor == null) return
            val a = EditorAssist(activity, editor)
            sessions[editor] = a
            editor.addTextChangedListener(a)
            TagRename.start(activity, editor)
            (activity as? CodeActivity)?.let(CodeEngine::warm)
        }

        /** Zmiana [e] jako jedno cofnięcie; kursor zostaje przy tym samym kodzie. */
        fun change(editor: EditText, e: CodeEngine.Edit) {
            fun moved(at: Int) = if (at >= e.end) at + e.text.length - (e.end - e.start) else minOf(at, e.start + e.text.length)
            val from = moved(editor.selectionStart); val to = moved(editor.selectionEnd)
            editor.text.replace(e.start, e.end, e.text)
            editor.setSelection(from, to)
        }

        @JvmStatic
        fun stop(activity: Activity) {
            for (a in ArrayList(sessions.values)) if (a.activity === activity) {
                a.closed = true
                a.handler.removeCallbacks(a.pending)   // wspólny Ui.main: tylko własne zadanie
                a.hide()
                a.editor.removeTextChangedListener(a)
                TagRename.stop(a.editor)
                sessions.remove(a.editor)
            }
        }

        @JvmStatic
        fun type(editor: EditText?, text: CharSequence?): Boolean {
            if (editor == null || text == null || text.length != 1 || !editor.isEnabled ||
                !EmmetSnippets.enabled(editor.context, "pairs")) return false
            return PairRules.typeInEditor(editor, text[0], syntax(editor))
        }

        /** Wklejany tekst z wcięciami według ustawień; jedna linia i składnie z wcięciem jako treścią bez zmian. */
        @JvmStatic
        fun pasted(editor: EditText, text: CharSequence): CharSequence {
            if (text.indexOf('\n') < 0) return text
            val unit = indent(editor)
            if (!Indents.converts(syntax(editor), unit)) return text
            val plain = text.toString()
            val changed = Indents.convert(plain, unit)
            return if (changed == plain) text else changed
        }

        @JvmStatic
        fun wrap(editor: EditText, target: InputConnection?): InputConnection? {
            if (target == null) return null
            return object : InputConnectionWrapper(target, false) {
                override fun commitText(text: CharSequence?, cursor: Int): Boolean {
                    if ("\t".contentEquals(text ?: "") && EditorKeys.tabText(editor)) return true
                    if ("\t".contentEquals(text ?: "") && accept(editor)) return true
                    if (cursor == 1 && " ".contentEquals(text ?: "")) sessions[editor]?.space()
                    if (cursor == 1 && BaseInputConnection.getComposingSpanStart(editor.text) < 0 && type(editor, text)) return true
                    // schowek klawiatury ekranowej wkleja przez commitText, nie przez onReceiveContent
                    return super.commitText(if (text == null || text.length < 2) text else pasted(editor, text), cursor)
                }

                override fun finishComposingText(): Boolean {
                    val done = super.finishComposingText()
                    val a = sessions[editor]
                    if (a != null && anyEnabled(a.activity) && hidden[a.activity] != true) {
                        a.handler.removeCallbacks(a.pending)
                        a.handler.postDelayed(a.pending, DELAY)
                    }
                    return done
                }

                override fun deleteSurroundingText(before: Int, after: Int): Boolean {
                    if (before == 1 && after == 0 && BaseInputConnection.getComposingSpanStart(editor.text) < 0 && delete(editor)) return true
                    return super.deleteSurroundingText(before, after)
                }
            }
        }
    }
}
