package com.code.ide.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.code.ide.CodeActivity
import com.code.ide.termux.TermuxActivity
import com.code.ide.termux.TermuxSession
import com.code.ide.termux.TermuxView
import com.code.ide.tools.BunRun
import com.code.ide.tools.Terminal
import com.code.ide.ui.AppUi
import com.code.ide.ui.KeyRow
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.termux.terminal.TerminalColors
import com.termux.terminal.TextStyle

/** Terminal Termuksa w karcie: ekran i wiersz klawiszy; [closed] zamyka kartę, [link] otwiera miejsce w pliku, [page] – stronę. */
class TermuxPane(private val a: CodeActivity, private val closed: () -> Unit, private val link: (Terminal.Place) -> Unit, private val page: (String) -> Unit) : TermuxSession.Screen {
    private val screen = TermuxView(a)
    private val keys = KeyRow(a, null)
    val view: View = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        addView(screen, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)); addView(keys)
    }

    init {
        screen.contentDescription = t("terminal_title")
        screen.shortcut = { code, e -> a.keys.terminal(code, e) }
        screen.tapped = ::tapped
        screen.controlChanged = { keys.mark(CTRL, it) }
        keys.tag = TerminalTab.KEYS_TAG
        keys.setPadding(0, Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 6))
        keys.onKey = { k ->
            if (k.action == null) screen.type(k.text!!)
            else if (k.action == CTRL) screen.control = !screen.control
            else screen.key(k.action.toInt())
        }
        keys.show(ROW, true)
        a.editorOuterLayout.addView(view, 1, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun t(id: String, vararg args: Any?) = AppUi.text(a, id, *args)

    /** Motyw i czcionka edytora; [colors] jak w [Terminal.palette]. */
    fun style(text: Int, background: Int, colors: IntArray, face: Typeface, size: Float) {
        val scheme = TerminalColors.COLOR_SCHEME.mDefaultColors
        // tło i tekst zastępują czerń i biel, więc program na jasnym motywie też jest czytelny
        for (i in 0..7) { scheme[i] = if (i == 0) background else if (i == 7) text else colors[i]; scheme[i + 8] = if (i == 0) colors[0] else scheme[i] }
        scheme[TextStyle.COLOR_INDEX_FOREGROUND] = text; scheme[TextStyle.COLOR_INDEX_BACKGROUND] = background; scheme[TextStyle.COLOR_INDEX_CURSOR] = text
        TermuxSession.current?.emulator?.mColors?.reset()
        view.setBackgroundColor(background)
        screen.font(face, size)
    }

    fun show() {
        val session = TermuxSession.current ?: return
        session.screen = this
        if (screen.session !== session) { session.emulator.mColors.reset(); screen.session = session }
        view.visibility = View.VISIBLE
        screen.requestFocus()
        screen.changed()
    }

    fun hide() { view.visibility = View.GONE }
    fun keyboard() = screen.keyboard()

    val text: String get() = TermuxSession.current?.emulator?.screen?.transcriptText.orEmpty()
    fun copy() = a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, text))

    /** Adres strony albo plik z numerem wiersza pod palcem. */
    private fun tapped(line: String, at: Int): Boolean {
        LINK.findAll(line).firstOrNull { at in it.range }?.let { page(it.value); return true }
        val dir = TermuxSession.current?.dir ?: return false
        return Terminal(dir).links(line).firstOrNull { at >= it.start && at < it.end }?.let { link(it.place) } != null
    }

    override fun changed() { if (view.visibility == View.VISIBLE) screen.changed() }
    override fun copied(text: String) = a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, text))
    override fun page(url: String) = page.invoke(url)
    override fun noAccess() = Notice.show(a, t("termux_no_access"), action = t("termux_allow"), group = TerminalTab.GROUP) { TermuxSession.current?.send("termux-setup-storage\r") }

    override fun ended(text: String?, lost: Boolean) {
        closed()
        if (text != null) Notice.show(a, text.ifEmpty { t("termux_failed_note") }, t("termux_failed"), t("termux_setup"), group = TerminalTab.GROUP) { a.startActivity(Intent(a, TermuxActivity::class.java)) }
        else if (lost) Notice.show(a, t("termux_lost"), group = TerminalTab.GROUP)
    }

    companion object {
        private const val CTRL = "ctrl"
        private val LINK = Regex("https?://[^\\s\"'<>)]+")
        private fun key(label: String, code: Int, title: String? = null) = KeyRow.Key(label, action = code.toString(), title = title)
        private val ROW = listOf(key("Esc", KeyEvent.KEYCODE_ESCAPE), key("Tab", KeyEvent.KEYCODE_TAB, "run_key_tab"), KeyRow.Key("Ctrl", action = CTRL),
            key("←", KeyEvent.KEYCODE_DPAD_LEFT, "termux_left"), key("↑", KeyEvent.KEYCODE_DPAD_UP, "run_key_up"), key("↓", KeyEvent.KEYCODE_DPAD_DOWN, "run_key_down"), key("→", KeyEvent.KEYCODE_DPAD_RIGHT, "termux_right")) +
            "/-.|&\"'$*~<>".map { KeyRow.Key(it.toString(), it.toString()) } +
            listOf(key("Home", KeyEvent.KEYCODE_MOVE_HOME), key("End", KeyEvent.KEYCODE_MOVE_END), key("PgUp", KeyEvent.KEYCODE_PAGE_UP), key("PgDn", KeyEvent.KEYCODE_PAGE_DOWN))

        /** Ostatni adres serwera na ekranie. */
        fun url(text: String): String? = text.lines().asReversed().firstNotNullOfOrNull(BunRun::pageUrl)
    }
}
