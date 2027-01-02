package com.code.ide.editor

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.text.InputType
import android.text.Selection
import android.text.Spannable
import android.text.SpannableString
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.util.Linkify
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.code.ide.CodeActivity
import com.code.ide.files.AppStorageFileSystem
import com.code.ide.files.LocalFile
import com.code.ide.files.LocalFileSystem
import com.code.ide.files.UriBridge
import com.code.ide.fonts.FontsEngine
import com.code.ide.syntax.Token
import com.code.ide.termux.TermuxPane
import com.code.ide.termux.TermuxSession
import com.code.ide.theme.ThemeCard
import com.code.ide.theme.ThemeEngine
import com.code.ide.tools.BunRun
import com.code.ide.tools.RunService
import com.code.ide.tools.Terminal
import com.code.ide.ui.AppUi
import com.code.ide.ui.BackHook
import com.code.ide.ui.Dialogs
import com.code.ide.ui.KeyRow
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.PathGuard
import java.io.File
import java.io.IOException

/**
 * Karta terminala: powłoka systemowa i Bun albo, z rozszerzeniem Termux Integration, powłoka w Termuksie ([TermuxPane]); motyw, czcionka i jej rozmiar z edytora. Polecenie wpisuje się pod wyjściem, a gdy coś działa,
 * wiersz trafia na wejście programu. Terminal jest jeden i nie jest dokumentem: widok leży w miejscu pola edytora, a kartę dokłada [EditorToolbar.tabs].
 * Przejście na inną kartę nie przerywa polecenia ([BunRun], powiadomienie [RunService]); kończy je zamknięcie karty ([close]) i aplikacji ([end]).
 */
class TerminalTab(private val a: CodeActivity) {
    /** [program] – Bun, null – Termux; [file] – uruchamiany plik (null: sam folder), [command] – do wpisania albo od razu wykonania ([start]), [page] – stronę z serwera otworzyć w przeglądarce, gdy poda adres. */
    class Target(val program: File?, val dir: File, val file: File?, val command: String = "", val start: Boolean = false, var page: Boolean = false)

    /** Ostatnio wyświetlony stan: po zmianie odświeża się też nagłówek. */
    private data class State(val running: Boolean, val url: String?, val dir: File)

    private var paned = false
    private val pane: TermuxPane by lazy { paned = true; TermuxPane(a, closed = ::closed, link = ::go, page = { browse(it) }) }
    private lateinit var view: View
    private lateinit var output: TextView
    private lateinit var scroll: ScrollView
    private lateinit var prompt: TextView
    private lateinit var input: EditText
    private var colors = IntArray(0)
    private var version = -1
    private var state: State? = null
    private var at = 0   // miejsce w historii poleceń
    private var resumed = false
    private var pressed = false   // Enter wciśnięty w terminalu
    private val back = BackHook(a, ::hide)
    private val refresh = Runnable { refresh() }

    /** Terminal ma swoją kartę. */
    val open get() = session != null || termux != null
    /** Karta terminala jest wybrana. */
    val shown get() = open && Companion.shown
    private val run get() = session?.last?.takeIf { it.running }
    val running get() = run != null
    private val termux get() = TermuxSession.current
    /** Działa dłużej niż chwilę: dopiero wtedy kropka i ■, żeby nie migały przy `ls`. */
    val busy get() = (run?.ms ?: 0) >= BUSY
    /** ▶ ma co pokazać albo ■ co zatrzymać. */
    val ready get() = running || target?.let { it.file != null || BunRun.isProject(it.dir) } == true
    val url: String? get() = if (termux != null) TermuxPane.url(pane.text) else run?.url
    val name get() = (termux?.dir ?: session?.dir)?.let(Terminal::name).orEmpty()
    /** Zieleń motywu: znak działającego polecenia na karcie. */
    val green get() = colors.getOrElse(2) { AppUi.fill(a) }

    private fun t(id: String, vararg args: Any?) = AppUi.text(a, id, *args)
    private fun dp(v: Int) = Ui.dp(a, v)

    private fun build() {
        if (::view.isInitialized) return
        fun part(v: TextView) = v.apply { tag = AppUi.KEEP_FONT; background = null; setPadding(0, 0, 0, 0) }
        output = part(TextView(a)).apply {
            setTextIsSelectable(true)
            movementMethod = LinkMovementMethod.getInstance()
            setOnClickListener { if (!hasSelection()) keyboard() }   // dotknięty odnośnik jest zaznaczony
        }
        prompt = part(TextView(a))
        input = part(EditText(a)) as EditText
        input.apply {
            minHeight = 0; minimumHeight = 0   // wiersz polecenia bez odstępu od wyjścia
            contentDescription = t("run_command")
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS   // bez „widocznego hasła”: klawiatura dodaje mu rząd cyfr
            imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setOnEditorActionListener { _, _, e -> if (e == null) enter(); true }   // klawiatura ekranowa; klawisz niżej
            setOnKeyListener { _, code, e ->
                if (a.keys.terminal(code, e)) return@setOnKeyListener true
                if ((code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) && e.hasNoModifiers()) {   // przy puszczeniu: po `exit` nie trafia już do dokumentu
                    if (e.action == KeyEvent.ACTION_DOWN) pressed = true else if (pressed) { pressed = false; enter() }
                    return@setOnKeyListener true
                }
                val action = if (code == KeyEvent.KEYCODE_C && e.isCtrlPressed && !hasSelection()) STOP_KEY else if (e.hasNoModifiers()) KEYS[code] else null
                if (action != null && e.action == KeyEvent.ACTION_DOWN) key(action)
                action != null
            }
        }
        val line = LinearLayout(a).apply { addView(prompt); addView(input, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
        val all = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
            addView(output); addView(line)
            setOnClickListener { keyboard() }
        }
        scroll = ScrollView(a).apply { isFillViewport = true; addView(all) }
        val keys = KeyRow(a, null).apply {
            tag = KEYS_TAG
            setPadding(0, dp(4), dp(4), dp(6))
            onKey = { k -> k.action?.let(::key) ?: input.text.replace(input.selectionStart, input.selectionEnd, k.text!!) }
            show(ROW, true)
        }
        view = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            isClickable = true
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)); addView(keys)
        }
        a.editorOuterLayout.addView(view, 1, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))   // nad polem edytora, pod paskiem postępu
        at = session?.history?.size ?: 0
        style()
    }

    /** Motyw i czcionka jak w edytorze; po powrocie z Ustawień od nowa. */
    fun style() {
        if (!::view.isInitialized && termux == null) return
        val theme = ThemeEngine.current(a)
        val text = theme.getColor(0)
        colors = Terminal.palette(theme.getColor(Token.COMMENT1.toInt()), text, (Token.DIGIT until Token.ID_COUNT).map(theme::getColor))
        val (editor, size) = ThemeCard.editorFont(a)
        val face = FontsEngine.themeTypeface(a, theme.getFonts()) { if (!a.isDestroyed) style() } ?: editor
        if (termux != null) pane.style(text, theme.getBackground(), colors, face, size)
        if (!::view.isInitialized) return
        output.setTextColor(text); input.setTextColor(text); prompt.setTextColor(green)
        output.setLinkTextColor(colors[4])
        view.setBackgroundColor(theme.getBackground())
        for (v in listOf(output, prompt, input)) { v.typeface = face; v.setTextSize(TypedValue.COMPLEX_UNIT_SP, size) }
        version = -1
    }

    /** Terminal zaczyna w folderze roboczym [target], niezależnie od wcześniejszego `cd`; w innym projekcie od pustego ekranu. Gdy coś działa, tylko pokazuje kartę. */
    fun open(target: Target) {
        if (target.program == null) return termux(target)
        termux?.end()
        val old = session
        if (!running) {
            if (old != null && old.home == target.dir) old.start(target.dir) else session = Terminal(target.dir, saved(a).load(target.dir)).also { at = it.history.size }
            Companion.target = target
        }
        show()
        if (running) return
        if (target.start) start(target.command, target.dir)
        else { input.setText(target.command); input.setSelection(input.length()); if (target.command.isEmpty()) keyboard() }
    }

    /** Terminal w Termuksie: trwająca powłoka zostaje, a polecenie czeka na zgodę, gdy coś w niej działa. */
    private fun termux(target: Target) {
        session?.last?.stop()
        session = null
        if (::view.isInitialized) view.visibility = View.GONE
        Companion.target = target
        val now = termux ?: TermuxSession(a, target.dir).also { TermuxSession.current = it; style() }
        show()
        if (target.command.isNotEmpty()) command(now, target.command, target) else pane.keyboard()
    }

    private fun command(now: TermuxSession, command: String, target: Target) = now.ask { _, program ->
        fun type(s: TermuxSession) { s.type(command, target.dir, target.start, target.page); if (!target.start) pane.keyboard() }
        if (program.isEmpty()) type(now)
        else Dialogs.confirm(a, t("run_busy"), program, t("run_stop")) {
            now.send("\u0003")
            Ui.main.postDelayed({ if (termux === now) now.ask { _, still -> if (still.isEmpty()) type(now) else { now.end(); termux(target) } } }, STOPPING)   // nie każdy program kończy Ctrl+C
        }
    }

    /** Terminal w Termuksie skończył się sam. */
    private fun closed() { target = null; if (Companion.shown) hide() else header() }

    fun show() {
        if (!open) return
        if (termux == null) build()
        EditorAssist.dismiss(a)
        Companion.shown = true
        if (termux != null) { style(); pane.show() } else view.visibility = View.VISIBLE
        a.keyboardLayout.visibility = View.GONE
        a.textInfo.visibility = View.GONE
        if (termux == null) input.requestFocus()
        back.set(true)
        Notice.drop(GROUP)
        RunService.clear(a)
        if (termux != null) return header()
        state = null
        (output.text as? Spannable)?.let(Selection::removeSelection)   // zaznaczony odnośnik wstrzymywałby odświeżanie
        refresh()
    }

    /** Wraca do bieżącego dokumentu; polecenie działa dalej. */
    fun hide() {
        if (!Companion.shown) return
        Companion.shown = false
        Ui.main.removeCallbacks(refresh)
        back.set(false)
        if (::view.isInitialized) view.visibility = View.GONE
        if (paned) pane.hide()
        a.keyboardLayout.visibility = View.VISIBLE
        a.textInfo.visibility = if (a.mTextInfo) View.VISIBLE else View.GONE
        a.textEditor.requestFocus()
        header()
        FileActions.verifyChanges(a)
    }

    /** ✕ na karcie terminala: działające polecenie kończy dopiero po pytaniu. */
    fun close() {
        fun now() { end(); hide(); header() }
        fun ask(command: String) = Dialogs.confirm(a, t("terminal_close"), t("terminal_close_msg", command), t("terminal_stop_close"), danger = false) { now() }
        termux?.let { s -> return s.ask { _, program -> if (program.isEmpty()) now() else ask(program) } }
        ask((run ?: return now()).command)
    }

    private fun header() { EditorToolbar.update(a); EditorToolbar.tabs(a) }

    fun resume() {
        resumed = true
        current = this
        if (shown) show()
    }

    fun pause() { resumed = false; Ui.main.removeCallbacks(refresh) }

    /** Zamknięcie ekranu edytora (nie obrót ani odtworzenie) zamyka też terminal. */
    fun destroy() {
        pause()
        if (current != null && current !== this) return   // nowy ekran edytora przejął już terminal
        current = null
        if (a.isFinishing) end()
    }

    private fun keyboard() { input.requestFocus(); input.post { a.getSystemService(InputMethodManager::class.java).showSoftInput(input, 0) } }

    private fun key(action: String) {
        val run = run
        when (action) {
            STOP_KEY -> if (run != null) run.stop() else input.setText("")
            TAB -> if (run == null) complete()
            else -> {
                val history = session?.history ?: return
                at = (at + if (action == UP) -1 else 1).coerceIn(0, history.size)
                input.setText(history.getOrElse(at) { "" })
                input.setSelection(input.length())
            }
        }
    }

    private fun complete() {
        val terminal = session ?: return
        val end = input.selectionEnd
        val found = terminal.complete(input.text.substring(0, end)) ?: return
        input.text.replace(end - found.cut, end, found.insert)
        if (found.names.isEmpty()) return
        terminal.echo(input.text.toString())
        terminal.output.add(found.names.joinToString("  ") + "\n")
        latest()
    }

    private fun enter() {
        val terminal = session ?: return
        val line = input.text.toString()
        input.setText("")
        val run = run ?: return start(line, terminal.dir)
        terminal.output.add(line + "\n")
        run.send(line)
        latest()
    }

    /** Po własnym wpisie widać koniec, także gdy wyjście było przewinięte. */
    private fun latest() { refresh(); bottom() }
    private fun bottom() = scroll.post { scroll.scrollTo(0, scroll.getChildAt(0).height) }

    private fun start(text: String, dir: File) {
        val terminal = session ?: return
        val program = target?.program ?: return
        BunRun.current?.takeIf { it.running }?.let { old ->   // polecenie z zamkniętej karty jeszcze się kończy
            if (old !== terminal.last) Ui.main.postDelayed({ if (session === terminal) start(text, dir) }, RETRY)
            return
        }
        val line = text.trim()
        if (Terminal.EXIT.matches(line)) return close()
        if (line == "clear") { terminal.output.clear(); return latest() }
        if (dir != terminal.dir) terminal.start(dir)   // plik z edytora: znów folder projektu
        terminal.echo(line)
        if (line.isEmpty()) return latest()
        if (!text.startsWith(" ")) {   // jak w bashu: wiersz od spacji nie zostaje w historii
            terminal.remember(line)
            try { saved(a).save(terminal.home, terminal.history) } catch (e: IOException) { AppLog.w("CodeIDE", "history", e) }
        }
        at = terminal.history.size
        terminal.cd(line)?.let { (id, name) ->
            if (id.isNotEmpty()) terminal.output.note(t(id, name))
            return latest()
        }
        terminal.open(line)?.let { (place, note) ->
            if (place != null) go(place) else terminal.output.note(t(note.first, note.second))
            return latest()
        }
        terminal.start(dir)
        Notice.drop(GROUP)
        RunService.clear(a)
        val app = a.applicationContext
        terminal.last = BunRun.start(app, program, line, t("terminal_shell"), dir, terminal.home, terminal.output) { r ->
            Ui.main.post {
                if (BunRun.current !== r) return@post
                RunService.stop(app)
                val hint = if (r.code == MISSING) terminal.hint(line) else null
                if (r.code != 0 || r.stopped) terminal.output.note(status(app, r))
                if (hint != null) terminal.output.note(AppUi.text(app, hint.first, *hint.second.toTypedArray()))
                if (session !== terminal) return@post
                val tab = current
                val seen = tab != null && tab.shown && tab.resumed
                if (seen) tab.refresh() else tab?.header()
                if (seen || r.stopped) return@post
                if (!Notice.background || !RunService.result(app, r.command, status(app, r))) Notice.show(app, r.command, status(app, r), AppUi.text(app, "base_syntax_show"), group = GROUP) { app.startActivity(intent(app)) }
            }
        }
        RunService.start(app)
        Ui.main.postDelayed({ current?.header() }, BUSY + 20)
        latest()
    }

    /** Wyjście odświeżane tym rzadziej, im dłużej trwa ułożenie tekstu. */
    private fun refresh() {
        Ui.main.removeCallbacks(refresh)
        val terminal = session ?: return
        val run = run
        val before = System.nanoTime()
        if (terminal.output.version != version && !output.hasSelection()) {
            version = terminal.output.version
            val bottom = !scroll.canScrollVertically(1)
            output.text = styled(terminal)
            if (bottom) bottom()
        }
        run?.findUrl()
        val now = State(run != null, run?.url, terminal.dir)
        if (state != now) {
            state = now
            prompt.text = if (now.running) "" else terminal.prompt
            header()
        }
        val target = target
        if (now.url != null && target?.page == true) { target.page = false; browse() }
        if (now.running || terminal.output.version != version) Ui.main.postDelayed(refresh, maxOf(REFRESH, (System.nanoTime() - before) / 1000000 * 4))
    }

    /** Wyjście z barwami motywu; bez ostatniego końca wiersza, bo dalej jest wiersz polecenia. */
    private fun styled(terminal: Terminal): SpannableString {
        val (all, runs) = terminal.output.text()
        val text = SpannableString(all.removeSuffix("\n"))
        for ((i, r) in runs.withIndex()) {
            val end = minOf(runs.getOrNull(i + 1)?.at ?: text.length, text.length)
            if (end <= r.at) continue
            if (r.color >= 0 || r.dim) text.setSpan(ForegroundColorSpan(colors[maxOf(r.color, 0)]), r.at, end, 0)
            if (r.bold) text.setSpan(StyleSpan(Typeface.BOLD), r.at, end, 0)
        }
        if (text.length < MAX_LINKS) Linkify.addLinks(text, LINK, null)   // adres serwera
        val near = maxOf(0, text.length - MAX_LINKS)
        for (l in terminal.links(text.toString(), text.indexOf('\n', near).let { if (near == 0 || it < 0) near else it }))
            if (text.getSpans(l.start, l.end, ClickableSpan::class.java).isEmpty()) text.setSpan(Jump(l.place), l.start, l.end, 0)
        output.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        return text
    }

    /** Miejsce w pliku wskazane w wyjściu programu. */
    private inner class Jump(private val place: Terminal.Place) : ClickableSpan() {
        override fun onClick(v: View) = go(place)
    }

    /** Otwiera plik w karcie edytora; terminal zostaje w swojej. */
    private fun go(p: Terminal.Place) {
        val file = try { p.file.canonicalFile } catch (e: IOException) { p.file }
        val fs = when {
            UriBridge.allowedLocation(a, file) -> LocalFileSystem()
            PathGuard.contains(file.path, a.filesDir.canonicalPath) -> AppStorageFileSystem.of(a)
            else -> return Notice.show(a, t("terminal_no_access", p.file.name))
        }
        // adres, pod którym plik mógł już zostać otwarty
        FileActions.open(a, fs, LocalFile(if (p.file.path.startsWith("/sdcard")) file else p.file)) {
            val lines = a.textEditor.index
            val line = p.line.coerceAtMost(lines.count() - 1)
            if (p.line > 0 || p.column > 0) EditCommands.select(a, line, p.column.coerceAtMost(lines.length(line)), 0)
        }
    }

    /** ▶ / ■ nagłówka: polecenia projektu na liście pod [anchor] albo zatrzymanie działającego. */
    fun run(anchor: View) {
        run?.let { return it.stop() }
        val target = target ?: return
        termux?.let { s ->
            return Dialogs.dropdown(anchor, BunRun.commands(target.dir, target.file).map { line -> Dialogs.Choice(line) { command(s, line, Target(null, target.dir, target.file, line, start = true)) } })
        }
        Dialogs.dropdown(anchor, BunRun.commands(target.dir, target.file).map { line -> Dialogs.Choice(line) { start(line, target.dir) } })
    }

    /** Strona serwera w przeglądarce. */
    fun browse() { url?.let(::browse) }
    private fun browse(url: String) {
        try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)) }
        catch (e: ActivityNotFoundException) { Notice.show(a, t("run_no_browser")) }
    }

    val text: CharSequence get() = if (termux != null) pane.text else if (::output.isInitialized) output.text else ""
    fun copy() = a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, text.toString()))

    companion object {
        private const val TAB = "tab"
        private const val STOP_KEY = "stop"
        private const val UP = "up"
        private const val DOWN = "down"
        private val KEYS = mapOf(KeyEvent.KEYCODE_TAB to TAB, KeyEvent.KEYCODE_DPAD_UP to UP, KeyEvent.KEYCODE_DPAD_DOWN to DOWN)
        private val ROW = listOf(KeyRow.Key("Tab", action = TAB, title = "run_key_tab"), KeyRow.Key("^C", action = STOP_KEY, title = "run_stop"),
            KeyRow.Key("↑", action = UP, title = "run_key_up"), KeyRow.Key("↓", action = DOWN, title = "run_key_down")) + "/-.|&\"'$*~<>".map { KeyRow.Key(it.toString(), it.toString()) }
        private const val REFRESH = 150L
        private const val RETRY = 100L
        private const val BUSY = 500L   // ms
        private const val STOPPING = 400L
        private const val MISSING = 127   // kod powłoki: nie ma takiego polecenia
        private const val MAX_LINKS = 20_000
        private val LINK = java.util.regex.Pattern.compile("https?://[^\\s\"'<>)]+")
        const val GROUP = "run"
        /** Wiersz klawiszy terminala: komunikaty są nad nim. */
        const val KEYS_TAG = "code.ide.terminal.keys"
        const val ACTION = "com.code.ide.TERMINAL"

        // Żyją tak długo jak proces aplikacji, więc odtworzony ekran pokazuje ten sam terminal.
        private var session: Terminal? = null
        private var target: Target? = null
        private var shown = false
        /** Karta bieżącego ekranu edytora. */
        private var current: TerminalTab? = null

        private fun saved(c: Context) = Terminal.History(File(c.filesDir, ".terminal"))

        init { RunService.screen = ::intent; RunService.closed = ::end }

        /** Koniec terminala razem z działającym poleceniem. */
        fun end() {
            session?.last?.stop()
            session = null
            TermuxSession.current?.end()
            target = null
        }

        /** Edytor z kartą terminala na wierzchu ([IntentOpen]). */
        private fun intent(c: Context): Intent = Intent(c, CodeActivity::class.java).setAction(ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        private fun status(c: Context, r: BunRun): String {
            val time = AppUi.text(c, "run_time", r.ms / 1000.0)
            return when {
                r.failed -> AppUi.text(c, "run_failed")
                r.stopped -> AppUi.text(c, "run_stopped", time)
                r.code == 0 -> AppUi.text(c, "run_done", time)
                else -> AppUi.text(c, "run_code", r.code, time)
            }
        }
    }
}
