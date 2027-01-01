package com.code.ide.tools

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.Selection
import android.text.Spannable
import android.text.SpannableString
import android.text.method.LinkMovementMethod
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.util.Linkify
import android.util.TypedValue
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.code.ide.fonts.FontsEngine
import com.code.ide.syntax.Token
import com.code.ide.theme.ThemeCard
import com.code.ide.theme.ThemeEngine
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Icons
import com.code.ide.ui.KeyRow
import com.code.ide.ui.Notice
import com.code.ide.ui.Screen
import com.code.ide.ui.Ui
import java.io.File

/**
 * „Uruchom”: terminal z powłoką systemową i Bunem; motyw, czcionka i jej rozmiar z edytora. Polecenie wpisuje się pod wyjściem, a gdy coś działa,
 * wiersz trafia na wejście programu. ▶ – uruchomienie i budowanie pliku, test, install i skrypty z package.json.
 * Wyjście z ekranu nie przerywa polecenia ([BunRun]); przypomina o nim komunikat i powiadomienie ([RunService]).
 */
class RunActivity : Screen() {
    /** [file] – uruchamiany plik (null: sam folder), [command] – do wpisania albo od razu wykonania ([start]), [page] – stronę z serwera otworzyć w przeglądarce, gdy poda adres. */
    class Target(val program: File, val dir: File, val file: File?, var command: String, val start: Boolean, var page: Boolean)

    override val prefix = "run_"
    private lateinit var target: Target
    private lateinit var terminal: Terminal
    private lateinit var status: TextView
    private lateinit var output: TextView
    private lateinit var scroll: ScrollView
    private lateinit var prompt: TextView
    private lateinit var input: EditText
    private lateinit var colors: IntArray
    private var version = -1
    private var state: Any? = null
    private var at = 0   // miejsce w historii poleceń
    private val refresh = Runnable { refresh() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        target = next ?: return finish()
        title = t("title")
        val run = BunRun.current?.takeIf { it.running }
        terminal = session ?: Terminal(target.dir).also { session = it }
        at = terminal.history.size
        val theme = ThemeEngine.current(this)
        val text = theme.getColor(0)
        colors = Terminal.palette(theme.getColor(Token.COMMENT1.toInt()), text, (Token.DIGIT until Token.ID_COUNT).map(theme::getColor))
        fun part(v: TextView, color: Int) = v.apply { tag = AppUi.KEEP_FONT; setTextColor(color); background = null; setPadding(0, 0, 0, 0) }
        output = part(TextView(this), text).apply {
            setTextIsSelectable(true)
            movementMethod = LinkMovementMethod.getInstance()
            setLinkTextColor(colors[4])
            setOnClickListener { if (!hasSelection()) keyboard() }   // dotknięty odnośnik jest zaznaczony
        }
        prompt = part(TextView(this), colors[2])
        input = part(EditText(this), text) as EditText
        input.apply {
            id = android.R.id.input   // wpisany tekst przeżywa obrót ekranu
            minHeight = 0; minimumHeight = 0   // wiersz polecenia bez odstępu od wyjścia
            contentDescription = t("command")
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setOnEditorActionListener { _, _, e -> if (e == null || (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0)) enter(); true }   // klawisz Enter zgłasza się też przy puszczeniu
            setOnKeyListener { _, code, e ->
                val action = if (code == KeyEvent.KEYCODE_C && e.isCtrlPressed && !hasSelection()) STOP_KEY else KEYS[code]
                if (action != null && e.action == KeyEvent.ACTION_DOWN) key(action)
                action != null
            }
        }
        font()
        val line = LinearLayout(this).apply { addView(prompt); addView(input, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
        val all = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
            addView(output); addView(line)
            setOnClickListener { keyboard() }
        }
        scroll = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(theme.getBackground()); addView(all) }
        status = Ui.text(this, "", 14f, false, Ui.color(this, "text_secondary")).apply { setPadding(dp(16), dp(6), dp(16), dp(6)) }
        val keys = KeyRow(this, null).apply {
            setPadding(0, 0, dp(4), dp(6))
            onKey = { k -> k.action?.let(::key) ?: input.text.replace(input.selectionStart, input.selectionEnd, k.text!!) }
            show(ROW, true)
        }
        setContentView(page(scroll).apply { addView(status); addView(keys); AppUi.applyFont(this) })
        val command = target.command
        target.command = ""
        if (run == null && command.isNotEmpty()) {
            if (target.start) start(command, target.dir) else { input.setText(command); input.setSelection(command.length) }
        }
    }

    /** Czcionka i jej rozmiar jak w edytorze. */
    private fun font() {
        val (editor, size) = ThemeCard.editorFont(this)
        val face = FontsEngine.themeTypeface(this, ThemeEngine.current(this).getFonts()) { if (!isDestroyed) font() } ?: editor
        for (v in listOf(output, prompt, input)) { v.typeface = face; v.setTextSize(TypedValue.COMPLEX_UNIT_SP, size) }
    }

    private fun keyboard() { input.requestFocus(); (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, 0) }

    private fun key(action: String) {
        val run = BunRun.current?.takeIf { it.running }
        when (action) {
            STOP_KEY -> if (run != null) run.stop() else input.setText("")
            TAB -> if (run == null) complete()
            else -> {
                at = (at + if (action == UP) -1 else 1).coerceIn(0, terminal.history.size)
                input.setText(terminal.history.getOrElse(at) { "" })
                input.setSelection(input.length())
            }
        }
    }

    private fun complete() {
        val end = input.selectionEnd
        val found = terminal.complete(input.text.substring(0, end)) ?: return
        input.text.replace(end - found.cut, end, found.insert)
        if (found.names.isEmpty()) return
        terminal.echo(input.text.toString())
        terminal.output.add(found.names.joinToString("  ") + "\n")
        show()
    }

    private fun enter() {
        val line = input.text.toString()
        input.setText("")
        val run = BunRun.current?.takeIf { it.running } ?: return start(line, terminal.dir)
        terminal.output.add(line + "\n")
        run.send(line)
        show()
    }

    /** Po własnym wpisie widać koniec, także gdy wyjście było przewinięte. */
    private fun show() { refresh(); bottom() }
    private fun bottom() = scroll.post { scroll.scrollTo(0, scroll.getChildAt(0).height) }

    override fun onResume() {
        super.onResume()
        screen = this
        RunService.clear(this)
        if (!::scroll.isInitialized) return
        (output.text as? Spannable)?.let(Selection::removeSelection)   // zaznaczony odnośnik wstrzymywałby odświeżanie
        refresh()
    }

    override fun onPause() { if (screen === this) screen = null; Ui.main.removeCallbacks(refresh); super.onPause() }

    override fun onDestroy() {
        val run = BunRun.current
        if (isFinishing && run?.running == true) Notice.show(this, t("still", run.command), action = t("stop"), group = GROUP) { run.stop() }
        super.onDestroy()
    }

    private fun start(text: String, dir: File) {
        if (BunRun.current?.running == true) return
        val line = text.trim()
        if (Terminal.EXIT.matches(line)) { session = Terminal(target.dir, terminal.history); return finish() }
        if (line == "clear") { terminal.output.clear(); return show() }
        if (dir != terminal.dir) terminal.last = null   // plik z edytora: znów folder projektu
        terminal.echo(line)
        if (line.isEmpty()) return show()
        terminal.remember(line)
        at = terminal.history.size
        Notice.drop(GROUP)
        RunService.clear(this)
        val app = applicationContext
        terminal.last = BunRun.start(app, target.program, line, dir, terminal.home, terminal.output) { r ->
            Ui.main.post {
                if (BunRun.current !== r) return@post
                RunService.stop(app)
                screen?.refresh()
                if (screen != null || r.stopped) return@post
                if (!Notice.background || !RunService.result(app, r.command, status(app, r))) Notice.show(app, r.command, status(app, r), AppUi.text(app, "base_syntax_show"), group = GROUP) { open(app) }
            }
        }
        RunService.start(app)
        show()
    }

    /** Wyjście odświeżane tym rzadziej, im dłużej trwa ułożenie tekstu. */
    private fun refresh() {
        Ui.main.removeCallbacks(refresh)
        val run = terminal.last
        val now = run?.running == true
        val before = System.nanoTime()
        if (terminal.output.version != version && !output.hasSelection()) {
            version = terminal.output.version
            val bottom = !scroll.canScrollVertically(1)
            output.text = styled()
            if (bottom) bottom()
        }
        if (now) run.findUrl()
        (run?.let { status(this, it) } ?: t("ready")).let { if (it != status.text.toString()) status.text = it }
        val url = run?.url?.takeIf { now }
        if (url != null && target.page) { target.page = false; browse(url) }
        val dir = terminal.dir
        if (state != Triple(now, url, dir)) {
            state = Triple(now, url, dir)
            prompt.text = if (now) "" else terminal.prompt
            actionBar?.subtitle = dir.path
            invalidateOptionsMenu()
        }
        if (now || terminal.output.version != version) Ui.main.postDelayed(refresh, maxOf(REFRESH, (System.nanoTime() - before) / 1000000 * 4))
    }

    /** Wyjście z barwami motywu; bez ostatniego końca wiersza, bo dalej jest wiersz polecenia. */
    private fun styled(): SpannableString {
        val (all, runs) = terminal.output.text()
        val text = SpannableString(all.removeSuffix("\n"))
        for ((i, r) in runs.withIndex()) {
            val end = minOf(runs.getOrNull(i + 1)?.at ?: text.length, text.length)
            if (end <= r.at) continue
            if (r.color >= 0 || r.dim) text.setSpan(ForegroundColorSpan(colors[maxOf(r.color, 0)]), r.at, end, 0)
            if (r.bold) text.setSpan(StyleSpan(Typeface.BOLD), r.at, end, 0)
        }
        if (text.length < MAX_LINKS) Linkify.addLinks(text, LINK, null)   // adres serwera
        output.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        return text
    }

    /** Polecenia pod ▶; ścieżki od folderu projektu. */
    private fun lines() = ArrayList<String>().apply {
        target.file?.let { add(BunRun.command(it, target.dir, if (BunRun.html(it)) "--hot" else "run")); add(BunRun.command(it, target.dir, "build")) }
        add("test")
        if (File(target.dir, "package.json").isFile) add("install")
        BunRun.scripts(target.dir).mapTo(this) { "run " + BunRun.quote(it) }
    }.distinct().map { "bun $it" }

    private fun browse(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)) }
        catch (e: ActivityNotFoundException) { toast(t("no_browser")) }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val run = BunRun.current?.takeIf { it.running }
        fun item(id: Int, title: String, icon: Drawable?) = menu.add(0, id, 0, t(title)).setIcon(icon).setIconTintList(AppUi.tint(this)).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        if (run?.url != null) item(OPEN, "open", Icons.get(this, "launch"))
        if (run != null) item(STOP, "stop", Icons.get(this, "close")) else item(RUN, "commands", Icons.get(this, "play"))
        item(COPY, "copy", Icons.get(this, "copy"))
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            OPEN -> BunRun.current?.url?.let(::browse)
            STOP -> BunRun.current?.stop()
            RUN -> Dialogs.dropdown(findViewById(RUN) ?: scroll, lines().map { line -> Dialogs.Choice(line) { start(line, target.dir) } })
            COPY -> if (output.length() > 0) (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(null, output.text.toString()))
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    companion object {
        private const val COPY = 1
        private const val STOP = 2
        private const val OPEN = 3
        private const val RUN = 4
        private const val TAB = "tab"
        private const val STOP_KEY = "stop"
        private const val UP = "up"
        private const val DOWN = "down"
        private val KEYS = mapOf(KeyEvent.KEYCODE_TAB to TAB, KeyEvent.KEYCODE_DPAD_UP to UP, KeyEvent.KEYCODE_DPAD_DOWN to DOWN)
        private val ROW = listOf(KeyRow.Key("Tab", action = TAB, title = "run_key_tab"), KeyRow.Key("^C", action = STOP_KEY, title = "run_stop"),
            KeyRow.Key("↑", action = UP, title = "run_key_up"), KeyRow.Key("↓", action = DOWN, title = "run_key_down")) + "/-.|&\"'$*~<>".map { KeyRow.Key(it.toString(), it.toString()) }
        private const val REFRESH = 150L
        private const val MAX_LINKS = 20_000
        private val LINK = java.util.regex.Pattern.compile("https?://[^\\s\"'<>)]+")
        const val GROUP = "run"
        private var next: Target? = null
        /** Widoczny ekran. */
        private var screen: RunActivity? = null
        private var session: Terminal? = null

        /** Terminal zaczyna w folderze roboczym [target], niezależnie od wcześniejszego `cd`; w innym projekcie od pustego ekranu. */
        fun open(a: Activity, target: Target) {
            next = target
            val old = session
            if (old != null && BunRun.current?.running != true) { if (old.home == target.dir) old.last = null else session = Terminal(target.dir, old.history) }
            a.startActivity(Intent(a, RunActivity::class.java))
        }

        /** Ekran ostatniego polecenia. */
        fun open(c: Context) { if (next != null) c.startActivity(Intent(c, RunActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

        private fun status(c: Context, r: BunRun): String {
            if (r.running) return AppUi.text(c, "run_running", AppUi.text(c, "run_seconds", r.ms / 1000))   // rzadsza zmiana, bo czytnik ekranu czeka na spokój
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
