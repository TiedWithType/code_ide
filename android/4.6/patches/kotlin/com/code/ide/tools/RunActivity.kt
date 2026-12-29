package com.code.ide.tools

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.util.Linkify
import android.view.Menu
import android.view.MenuItem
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
import com.code.ide.ui.AppUi
import com.code.ide.ui.Icons
import com.code.ide.ui.Notice
import com.code.ide.ui.Screen
import com.code.ide.ui.Ui
import java.io.File

/**
 * „Uruchom”: pole z poleceniem Buna, wyjście na żywo, wejście programu i Uruchom/Zatrzymaj; pod strzałką test, build, install i skrypty z package.json.
 * Nic nie startuje bez dotknięcia. Wyjście z ekranu nie przerywa polecenia ([BunRun]); przypomina o nim komunikat i powiadomienie ([RunService]).
 */
class RunActivity : Screen() {
    /** [file] – uruchamiany plik (null: sam folder), [start] – od razu, [page] – stronę z serwera otworzyć w przeglądarce, gdy poda adres. */
    class Target(val program: File, val dir: File, val file: File?, var command: String, var start: Boolean, var page: Boolean)

    override val prefix = "run_"
    private lateinit var target: Target
    private lateinit var status: TextView
    private lateinit var output: TextView
    private lateinit var scroll: ScrollView
    private lateinit var command: EditText
    private lateinit var input: EditText
    private lateinit var inputBox: View
    private lateinit var bar: FrameLayout
    private var version = -1
    private var state: Any? = null
    private val refresh = Runnable { refresh() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        target = next ?: return finish()
        title = t("title")
        actionBar?.subtitle = target.dir.path
        val run = BunRun.current
        if (run?.running == true) target.command = run.command
        command = field(target.command, EditorInfo.IME_ACTION_GO) { start(command.text.toString()) }
        input = field("", EditorInfo.IME_ACTION_SEND) { BunRun.current?.send(input.text.toString()); input.setText("") }
        val background = AppUi.screenBackground(this)
        fun box(v: EditText, label: String) = AppUi.labeled(v, t(label), background).apply {
            isFocusableInTouchMode = true   // klawiatura dopiero po dotknięciu pola
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(16), dp(4), dp(16), dp(8)) }
        }
        status = Ui.text(this, "", 14f, false, Ui.appColor(this, "text_secondary", Ui.secondary(this))).apply { setPadding(dp(20), 0, dp(20), dp(8)) }
        output = Ui.text(this, "", 13f, false, Ui.appColor(this, "text_primary", Ui.primary(this))).apply {
            setPadding(dp(20), dp(4), dp(20), dp(16))
            setTextIsSelectable(true)
            setLinkTextColor(AppUi.fill(context))
        }
        scroll = ScrollView(this).apply { isFillViewport = true; addView(output) }
        inputBox = box(input, "input")
        bar = FrameLayout(this)
        setContentView(page(scroll, box(command, "command"), status).apply { AppUi.applyFont(this); addView(inputBox); addView(bar) })
        output.typeface = Typeface.MONOSPACE
        command.typeface = Typeface.MONOSPACE
        if (target.start && run?.running != true) start(target.command)
        target.start = false
    }

    private fun field(text: String, action: Int, go: () -> Unit) = EditText(this).apply {
        setText(text)
        setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        imeOptions = action or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setOnEditorActionListener { _, id, e -> if (id == action || (e != null && e.action == android.view.KeyEvent.ACTION_DOWN)) { go(); true } else e != null }
    }

    override fun onResume() { super.onResume(); shown = true; if (::bar.isInitialized) refresh() }
    override fun onPause() { shown = false; Ui.main.removeCallbacks(refresh); super.onPause() }

    override fun onDestroy() {
        val run = BunRun.current
        if (isFinishing && run?.running == true) Notice.show(this, t("still", run.command), action = t("stop"), group = GROUP) { run.stop() }
        super.onDestroy()
    }

    private fun start(line: String) {
        if (BunRun.current?.running == true || line.isBlank()) return
        target.command = line.trim()
        command.setText(line)
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(command.windowToken, 0)
        Notice.drop(GROUP)
        val app = applicationContext
        BunRun.start(app, target.program, line.trim(), target.dir) { r ->
            Ui.main.post {
                if (BunRun.current !== r) return@post
                RunService.stop(app)
                if (shown || r.stopped) return@post
                Notice.show(app, r.command, status(app, r), AppUi.text(app, "base_syntax_show"), group = GROUP) { open(app) }
            }
        }
        RunService.start(app)
        version = -1
        refresh()
    }

    /** Wyjście odświeżane tym rzadziej, im dłużej trwa ułożenie tekstu. */
    private fun refresh() {
        Ui.main.removeCallbacks(refresh)
        val run = BunRun.current?.takeIf { it.dir == target.dir && (it.running || it.command == target.command) }
        val before = System.nanoTime()
        if (run != null && run.output.version != version && !output.hasSelection()) {
            version = run.output.version
            val bottom = !scroll.canScrollVertically(1)
            output.text = run.output.text().also(run::findUrl)
            if (output.length() < MAX_LINKS) Linkify.addLinks(output, LINK, null)   // adres serwera
            if (bottom) scroll.post { scroll.scrollTo(0, output.height) }
        }
        (if (run == null) t("ready") else status(this, run)).let { if (it != status.text.toString()) status.text = it }
        val now = run?.running == true
        val url = run?.url?.takeIf { now }
        if (url != null && target.page) { target.page = false; browse(url) }
        if (state != now to url) {
            state = now to url
            command.isEnabled = !now
            inputBox.visibility = if (now) View.VISIBLE else View.GONE
            if (!now) (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
            bar.removeAllViews()
            bar.addView(buttons(now, url))
        }
        if (now || (run != null && run.output.version != version)) Ui.main.postDelayed(refresh, maxOf(REFRESH, (System.nanoTime() - before) / 1000000 * 4))
    }

    private fun buttons(running: Boolean, url: String?): View {
        val main = Ui.button(this, t(if (running) "stop" else "title"), AppUi.BTN_PRIMARY) { if (running) BunRun.current?.stop() else start(command.text.toString()) }
        val others = if (running) listOfNotNull(url?.let { AppUi.Choice(t("open")) { browse(it) } }) else lines().map { line -> AppUi.Choice(line) { start(line) } }
        return AppUi.bottomBar(this, main, *others.toTypedArray())
    }

    private fun lines() = ArrayList<String>().apply {
        target.file?.let { add(BunRun.command(it, target.dir, if (BunRun.html(it)) "--hot" else "run")); add(BunRun.command(it, target.dir, "build")) }
        add("test")
        if (File(target.dir, "package.json").isFile) add("install")
        BunRun.scripts(target.dir).mapTo(this) { "run " + BunRun.quote(it) }
    }.distinct()

    private fun browse(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)) }
        catch (e: ActivityNotFoundException) { toast(t("no_browser")) }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, COPY, 0, t("copy")).setIcon(Icons.get(this, "copy")).setIconTintList(AppUi.tint(this)).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != COPY) return super.onOptionsItemSelected(item)
        if (output.length() > 0) (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(null, output.text.toString()))
        return true
    }

    companion object {
        private const val COPY = 1
        private const val REFRESH = 150L
        private const val MAX_LINKS = 20_000
        private val LINK = java.util.regex.Pattern.compile("https?://[^\\s\"'<>)]+")
        const val GROUP = "run"
        private var next: Target? = null
        private var shown = false

        fun open(a: Activity, target: Target) { next = target; a.startActivity(Intent(a, RunActivity::class.java)) }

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
