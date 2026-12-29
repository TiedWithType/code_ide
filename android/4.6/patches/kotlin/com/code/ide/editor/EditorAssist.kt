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
import android.text.TextUtils
import android.text.TextWatcher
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
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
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
import com.code.ide.tools.Members
import com.code.ide.tools.ToolHost
import com.code.ide.tools.Tools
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
 * 4.2: pod listą bloków i Emmet (albo zamiast niej) rząd słów z otwartych kart i słów kluczowych składni ([Words]);
 * 4.3: po kropce w JS/TS w tym rzędzie są pola i metody z typów, które podaje Bun ([Members]).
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

    /** Podpowiedź listy (blok, Emmet) albo rzędu słów ([word]); [apply] zwraca false, gdy tekst zmienił się od pokazania. */
    private class Suggestion(val name: String, val preview: String, val block: Boolean, val word: Words.Item? = null, val apply: () -> Boolean) {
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
        val member = member(text, cursor)
        if (member < 0 && asked?.names == null) { asked?.job?.cancel(); asked = null }   // kursor już nie po kropce
        if (prefix.isEmpty() && found == null && query == null && member < 0) { dismissedAt = -1; hide(); return }
        val wordStart = found?.first ?: if (prefix.isNotEmpty() || query == null && member < 0) cursor - prefix.length else query?.start ?: member
        if (wordStart == dismissedAt && !force) { hide(); return }
        dismissedAt = -1
        val indent = indent(editor)
        val gen = generation
        val list = ArrayList<Suggestion>()
        var words = emptyList<Suggestion>()
        var members: List<Suggestion>? = null   // null = nieznane; znane zastępują słowa
        var waiting = 1
        // lista i słowa liczą się osobno: jedno odświeżenie, gdy gotowe są oba, a gdy jedno się spóźnia – to, co już jest
        // Emmet dla nieznanej właściwości CSS dokleja tylko „: ;” – niedokończone słowo („backgr”) uzupełniają wtedy słowa
        fun ready() { if (gen == generation) {
            val line = members?.let { m -> m + words.filter { w -> m.none { it.word!!.word == w.word!!.word } } } ?: words
            show((if (line.isEmpty() || complete) list else list.filterNot { it.echo() }) + line, wordStart, cursor)
        } }
        fun done() { if (--waiting == 0) ready() }
        handler.postDelayed({ if (waiting > 0 && list.size + words.size + (members?.size ?: 0) > 0) ready() }, LATE)
        if (query != null) {
            waiting++
            search(query, cursor) { result ->
                if (gen != generation) return@search
                val sure = members != null
                if (!sure) complete = result.complete
                words = if (sure && !memberPartial) emptyList() else result.items.map { item -> Suggestion(item.word, "", false, item) { applyWord(item) } }
                done()
            }
        }
        if (member >= 0) {
            waiting++
            members(member, cursor) { all, partial ->
                if (gen != generation) return@members
                val typed = editor.text.subSequence(member, cursor).toString()
                if (all.isNotEmpty()) {
                    complete = all.any { it.name == typed }
                    if (!partial) words = emptyList()
                    members = Members.filter(all, typed, MAX_MEMBERS).filter { it.name != typed }
                        .map { n -> Words.Item(n.name, member, false, true).let { Suggestion(if (n.method) n.name + "()" else n.name, "", false, it) { applyWord(it) } } }
                }
                done()
            }
        }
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

    // ---------------------------------------------------------------- pola i metody

    /** Odpowiedź Buna dla jednej kropki: [base] – tekst bez pisanej nazwy, więc kolejne litery tylko zawężają listę. */
    private class Asked(val base: String, val doc: Document) {
        var job: ToolHost.Job? = null
        var names: List<Members.Name>? = null
        var wait: ((List<Members.Name>, Boolean) -> Unit)? = null
    }
    private var asked: Asked? = null
    private var memberPartial = false

    /** Narzędzie z programem, które zna typy składni pliku. */
    private fun typeTool(doc: Document) = Tools.language(doc, activity).takeIf { it in Tools.SCRIPTS }?.let { l -> Tools.checkers(activity, l).firstOrNull { it.tool.program != null } }

    /** Początek nazwy po kropce; -1 = nie po kropce, wyłączone albo bez Buna. */
    private fun member(text: CharSequence, cursor: Int): Int {
        if (!EmmetSnippets.enabled(activity, TYPES)) return -1
        val start = Members.nameStart(text, cursor)
        return if (start >= 0 && host(editor)?.compatDocument()?.let(::typeTool) != null) start else -1
    }

    private fun members(start: Int, cursor: Int, done: (List<Members.Name>, Boolean) -> Unit) {
        val a = host(editor)!!; val doc = a.compatDocument()!!; val tool = typeTool(doc)!!
        val text = editor.text.toString()
        val base = text.substring(0, start) + text.substring(cursor)
        asked?.let { old ->
            if (old.base == base && old.doc === doc) { old.names?.let { done(it, memberPartial) } ?: run { old.wait = done }; return }
            old.job?.cancel()
        }
        val now = Asked(base, doc).also { asked = it; it.wait = done }
        val language = Tools.language(doc, activity)
        val name = doc.getName().orEmpty(); val path = if (doc.isLocal()) doc.getPath() else null
        now.job = ToolHost.run(activity, tool, "members", language, TYPES_LIMIT, { Tools.request(tool, base, language, name, path, "", 4, start, start) }) { r ->
            if (asked !== now) return@run
            val o = r.value as? JSONObject
            if (o == null) asked = null   // następna litera spróbuje ponownie
            val list = o?.optJSONArray("names")
            val names = List(list?.length() ?: 0) { i -> list!!.getString(i).let { Members.Name(it.removeSuffix("()"), it.endsWith("()")) } }
            memberPartial = o?.optBoolean("partial") != false
            now.names = names
            now.wait?.invoke(names, memberPartial)
            now.wait = null
        }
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
            !(if (item.member) Members.nameStart(editor.text, cursor) == item.start && item.word.contains(editor.text.subSequence(item.start, cursor), ignoreCase = true)
            else item.word.startsWith(editor.text.subSequence(item.start, cursor).toString(), ignoreCase = true))) return false
        generation++
        handler.removeCallbacks(pending)
        dismissedAt = shownStart   // dłuższe słowa z tym początkiem nie wracają od razu na listę
        hide()
        val composing = endComposing()
        busy = true
        try {
            editor.text.replace(item.start, cursor, item.word)
            editor.setSelection(item.start + item.word.length)
        } finally {
            busy = false
            if (composing) restartInput()
        }
        return true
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
        val scroll = v.parent?.parent as? HorizontalScrollView ?: return
        scroll.post { v.requestRectangleOnScreen(Rect(0, 0, v.width, v.height), false) }
    }

    private fun dismissWord() {
        dismissedAt = shownStart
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

    private fun show(list: List<Suggestion>, wordStart: Int, cursor: Int) {
        if (list.isEmpty() || closed || activity.isFinishing) { hide(); return }
        val primary = Ui.appColor(activity, "text_primary", Ui.primary(activity))
        val secondary = Ui.appColor(activity, "text_secondary", Ui.secondary(activity))

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(INSET), 0, dp(INSET), dp(INSET))
        }
        val keep = if (chosen) shown.getOrNull(selected)?.name else null
        val rows = list.filter { it.word == null }
        val words = list.filter { it.word != null }
        val items = rows.map { s -> row(s, primary, secondary).also { ListRows.card(it, s === rows.first(), s === rows.last(), selected = accent()) } }
        val chips = words.map { s -> chip(s, primary).also { ListRows.card(it, true, true, s === words.first(), s === words.last(), selected = accent()) } }
        if (rows.isNotEmpty()) {
            // nagłówek: tytuł + ikony
            val header = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), 0, 0, 0)
            }
            header.addView(TextView(activity).apply {
                text = AppUi.text(activity, "assist_title")
                textSize = 13f
                setTextColor(AppUi.fill(activity))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            header.addView(iconButton("snooze", "assist_hide") { hideForSession() })
            header.addView(iconButton("close", "assist_close") { dismissWord() })
            card.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
        }
        for ((i, v) in items.withIndex()) card.addView(v,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (i > 0) topMargin = dp(2) })
        if (chips.isNotEmpty()) {
            val line = LinearLayout(activity)
            for ((i, v) in chips.withIndex()) line.addView(v,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (i > 0) marginStart = dp(2) })
            card.addView(HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(line)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(INSET) })
        }
        shown = rows + words
        views = items + chips
        shownStart = wordStart
        val at = shown.indexOfFirst { it.name == keep }
        chosen = at >= 0
        select(maxOf(at, 0))
        AppUi.applyFont(card)

        val frame = Rect()
        editor.getWindowVisibleDisplayFrame(frame)
        val width = minOf(frame.width() - dp(16), dp(560))
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dp(340), View.MeasureSpec.AT_MOST))
        val x = frame.left + (frame.width() - width) / 2
        limit = bottomLimit(frame); screen = frame.width()
        val y = maxOf(frame.top, limit - card.measuredHeight - dp(8))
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
                setColor(activity.getColor(android.R.color.system_neutral1_900))   // jak listy wyboru: ciemniejsze od kart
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

    private fun row(s: Suggestion, primary: Int, secondary: Int): View {
        val line = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(44)
            setPadding(dp(16), dp(4), dp(16), dp(4))
            contentDescription = AppUi.text(activity, if (s.block) "assist_snippet" else "assist_emmet") + ": " + s.name
            setOnClickListener { s.apply() }
        }
        line.addView(ImageView(activity).apply {
            setImageDrawable(Icons.get(activity, if (s.block) "blocks" else "emmet"))
            imageTintList = AppUi.tint(activity)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(12) })
        line.addView(TextView(activity).apply {
            text = s.name
            textSize = 14f
            setTextColor(primary)
            setTypeface(typeface, Typeface.BOLD)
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
        val base = activity.getColor(android.R.color.system_neutral1_800)
        val tint = AppUi.fill(activity)
        fun mix(shift: Int) = ((base shr shift and 0xFF) * 7 + (tint shr shift and 0xFF) * 3) / 10 shl shift
        return 0xFF shl 24 or mix(16) or mix(8) or mix(0)
    }

    /** Słowo w rzędzie: ikona rodzaju i nazwa. */
    private fun chip(s: Suggestion, primary: Int): View {
        val (label, icon) = if (s.word!!.member) "assist_member" to "pairs" else if (s.word.keyword) "assist_keyword" to "code" else "assist_word" to "notes"
        return LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(44)
            setPadding(dp(12), 0, dp(14), 0)
            contentDescription = AppUi.text(activity, label) + ": " + s.name
            setOnClickListener { s.apply() }
            addView(ImageView(activity).apply {
                setImageDrawable(Icons.get(activity, icon))
                imageTintList = AppUi.tint(activity)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(8) })
            addView(TextView(activity).apply {
                text = s.name
                textSize = 14f
                setTextColor(primary)
                maxLines = 1
            })
        }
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
        private const val TYPES_LIMIT = 15_000L
        private const val MAX_MEMBERS = 50
        private const val DELAY = 200L
        private const val LATE = 120L
        private const val MAX_TEXT = 524288
        private const val MAX_ROWS = 4
        private const val INSET = 8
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
            val a = sessions[editor]?.takeIf { it.popup != null && plain } ?: return false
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
        }

        @JvmStatic
        fun stop(activity: Activity) {
            for (a in ArrayList(sessions.values)) if (a.activity === activity) {
                a.closed = true
                a.asked?.job?.cancel()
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
