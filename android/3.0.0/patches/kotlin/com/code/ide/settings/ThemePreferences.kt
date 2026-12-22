package com.code.ide.settings

import com.code.ide.ui.Ui
import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.code.ide.plugin.Plugins
import com.code.ide.theme.EditTheme
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeCard
import com.code.ide.theme.ThemeIO
import com.code.ide.theme.ThemeJson
import com.code.ide.theme.ThemeFonts
import com.code.ide.theme.ThemeRef
import com.code.ide.util.CustomFonts
import com.code.ide.ui.AppUi

/**
 * Motywy (M4d): lista własnych i z pluginów z podglądem i akcjami (nowy, kopia), a po wybraniu motywu jego edytor w tym samym
 * oknie (podgląd, tokeny, kolor w panelu pod tokenem, eksport, przywracanie, Usuń / Anuluj / Zapisz). W motywie z pluginu tylko
 * do odczytu działa wybór czcionki. Wstecz w edytorze wraca do listy (pyta o niezapisane zmiany).
 */
open class ThemePreferences : com.code.ide.storage.FileTransferActivity() {
    private lateinit var scroll: ScrollView
    private lateinit var root: LinearLayout
    private var editing: String? = null
    private var theme: Theme? = null
    private var dirty = false
    /** Otwarty edytor motywu: podgląd odświeżany od razu po zmianie czcionki. */
    private var themeEditor: EditTheme? = null
    private var copying = false
    private var pendingExport: String? = null

    private fun str(name: String, fallback: String): String {
        val id = resources.getIdentifier(name, "string", packageName)
        return if (id != 0) getString(id) else fallback
    }

    private fun dp(v: Float) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingExport = savedInstanceState?.getString(STATE_EXPORT)
        AppUi.homeBar(this)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        AppUi.applyNavigationBar(this, AppUi.screenBackground(this))
        val ref = savedInstanceState?.getString(STATE_EDIT)
        if (intent?.getBooleanExtra(EXTRA_PICK, false) == true) showThemes(false)
        else if (ref != null) openTheme(ref) else showList()
    }

    /**
     * Lista kart motywów tylko do wyboru. [copy] = false: wybór motywu aplikacji (wszystkie), klik zapisuje i zamyka;
     * [copy] = true: motywy, które wolno kopiować (bez readonly), klik robi kopię i otwiera ją w edytorze (Wstecz wraca do listy).
     */
    private fun showThemes(copy: Boolean) {
        copying = copy; editing = null; theme = null; dirty = false
        back.set(copy)
        title = if (copy) str("theme_copy_builtin", "Copy theme…") else str("pref_theme", "Theme")
        while (root.childCount > 1) root.removeViewAt(1)
        val current = Theme.current(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8f), 0, dp(8f)) }
        var selected: View? = null
        for (t in Theme.all(this)) {
            if (copy && t.readonly) continue
            val row = themeRow(t, t.ref == current.ref) {
                if (!copy) { ThemeRef.select(this, t.ref); finish() }
                else ThemeIO.copy(this, t, str("theme_copy_suffix", " (copy)"))?.let { ref -> copying = false; openTheme(ref) }
            }
            if (t.ref == current.ref) selected = row
            list.addView(row)
        }
        scroll.removeAllViews()
        scroll.addView(list)
        AppUi.applyFont(list)
        scroll.post { scroll.scrollTo(0, ((selected?.top ?: 0) - dp(8f)).coerceAtLeast(0)) }
    }

    // JSON czekający na wybór pliku eksportu i otwarty motyw przetrwają odtworzenie aktywności
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingExport?.let { outState.putString(STATE_EXPORT, it) }
        editing?.let { outState.putString(STATE_EDIT, it) }
    }

    /** Wstecz z edytora motywu wraca do listy (z pytaniem o niezapisane zmiany). */
    private val back = com.code.ide.ui.BackHook(this) { @Suppress("DEPRECATION") onBackPressed() }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { @Suppress("DEPRECATION") onBackPressed(); return true }
        return super.onOptionsItemSelected(item)
    }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        if (copying) { showList(); return }
        if (editing == null) { @Suppress("DEPRECATION") super.onBackPressed(); return }
        if (!dirty) { discard(); return }
        AppUi.show(AppUi.destructive(AlertDialog.Builder(this), DialogInterface.BUTTON_POSITIVE)
            .setMessage(str("theme_discard", "Discard changes?"))
            .setNegativeButton(str("generic_cancel", "Cancel"), null)
            .setPositiveButton(str("theme_discard_yes", "Discard")) { _, _ -> discard() })
    }

    // --- lista -----------------------------------------------------------------------------------------------

    private fun showList() {
        editing = null; theme = null; dirty = false; copying = false; themeEditor = null
        back.set(false)
        title = str("pref_custom_theme", "Custom themes")
        while (root.childCount > 1) root.removeViewAt(1)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4f), 0, dp(8f)) }
        list.addView(action(str("theme_create", "Create Theme"), null) { create() })
        list.addView(action(str("theme_copy_builtin", "Copy theme…"), str("theme_copy_builtin_summary", "")) { showThemes(true) })
        val own = Theme.own(this)
        val id = AppUi.id(this, "theme_your_n", "plurals")
        list.addView(header(if (id != 0) resources.getQuantityString(id, own.size, own.size) else "Your themes · " + own.size))
        for (t in own) list.addView(themeRow(t) { openTheme(t.ref) })
        for ((plugin, themes) in Theme.plugins(this).groupBy { it.plugin.orEmpty() }) {
            list.addView(header(plugin))
            for (t in themes) list.addView(themeRow(t) { openTheme(t.ref) })
        }
        scroll.removeAllViews()
        scroll.addView(list)
        scroll.scrollTo(0, 0)
        AppUi.applyFont(list)
    }

    /** Kolory jak w Ustawieniach (kolory aplikacji, a nie domyślne z motywu systemowego). */
    private fun color(name: String, attr: Int): Int {
        val id = AppUi.id(this, name, "color")
        if (id != 0) return getColor(id)
        val a = obtainStyledAttributes(intArrayOf(attr))
        return try { a.getColor(0, 0xFF888888.toInt()) } finally { a.recycle() }
    }

    private fun primary() = color("text_primary", android.R.attr.textColorPrimary)
    private fun secondary() = color("text_secondary", android.R.attr.textColorSecondary)

    private fun selectable(v: View) {
        val a = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        v.background = a.getDrawable(0); a.recycle()
        v.isClickable = true
    }

    private fun action(title: String, summary: String?, run: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        minimumHeight = dp(56f)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
        selectable(this)
        setOnClickListener { run() }
        addView(TextView(context).apply { text = title; setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); setTextColor(primary()) })
        if (!summary.isNullOrEmpty()) addView(TextView(context).apply {
            text = summary; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setTextColor(secondary())
        })
    }

    private fun header(label: String) = TextView(this).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(AppUi.fill(context))   // jak nagłówki w Ustawieniach
        setPadding(dp(16f), dp(20f), dp(16f), dp(6f))
    }

    /** Wiersz listy: ta sama karta w wyborze motywu, na liście i w edytorze. */
    private fun themeRow(t: Theme, selected: Boolean = false, click: () -> Unit) = LinearLayout(this).apply {
        setPadding(dp(16f), dp(6f), dp(16f), dp(6f))
        addView(ThemeCard(context).bind(t, t.name, selected, author = t.author).apply {
            setOnClickListener { click() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun create() {
        val colors = IntArray(ThemeIO.SLOTS) { 0xFFFFFFFF.toInt() }
        colors[7] = 0xFFFF0000.toInt() // INVALID
        ThemeIO.create(this, ThemeJson.Data(str("theme_new", "My theme"), -1, 0xFF000000.toInt(), colors))?.let { openTheme(it) }
    }

    // --- edytor ----------------------------------------------------------------------------------------------

    /** Otwiera edytor motywu [ref] własnego albo z pluginu (brak motywu = lista). */
    private fun openTheme(ref: String) { Theme.find(this, ref)?.let { edit(it) } ?: showList() }

    private fun edit(t: Theme) {
        editing = t.ref; theme = t; dirty = false
        prefetch(t.getFonts())   // lista czcionek w oknie wyboru: tylko pobrane
        back.set(true)
        title = t.name
        lateinit var editor: EditTheme
        editor = EditTheme(this, t, object : EditTheme.Actions {
            override fun changed() { dirty = true }
            override fun exportTheme(theme: Theme) = export(theme, editor.name(), editor.author())
            override fun renamed(name: CharSequence) { title = name.ifEmpty { str("theme_edit", "Edit Theme") } }
        })
        themeEditor = editor
        scroll.removeAllViews()
        scroll.addView(editor.view)
        scroll.scrollTo(0, 0)
        while (root.childCount > 1) root.removeViewAt(1)
        // TFONT1: pasek w stylu Material 3 – po lewej czcionka i usunięcie (kolor błędu), po prawej Anuluj i wypełnione Zapisz
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            setPadding(dp(12f), dp(8f), dp(12f), dp(12f))
        }
        fun button(label: String, kind: Int, action: () -> Unit) = Ui.button(this, label, kind, action).apply { setPadding(dp(16f), 0, dp(16f), 0) }
        fun lp() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8f) }
        buttons.addView(button(str("theme_font", "Font"), AppUi.BTN_OUTLINED) { chooseFont(t) }, lp())
        if (!t.readonly) buttons.addView(button(str("generic_delete", "Delete"), AppUi.BTN_DESTRUCTIVE) { confirmDelete(t) }, lp())
        buttons.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        buttons.addView(button(str("generic_cancel", "Cancel"), AppUi.BTN_OUTLINED) { discard() }, lp())
        buttons.addView(button(str("generic_save", "Save"), AppUi.BTN_PRIMARY) { save(t, editor.name(), editor.author()) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        AppUi.applyFont(root)
    }

    private fun discard() {
        Theme.reload()   // zmiany w obiekcie motywu nie trafiają do pliku
        showList()
    }

    private fun prefetch(fonts: List<String>) =
        com.code.ide.util.GoogleFonts.prefetchSpecs(this, fonts.mapNotNull { com.code.ide.util.FontUtils.spec(this, it) })

    private fun save(t: Theme, name: String?, author: String?) {
        ThemeIO.save(this, t, name, author)
        showList()
    }

    /**
     * TFONT1: wybór czcionki motywu wg hierarchii – czcionki motywu „(motyw)”, czcionki z „Własnych czcionek”,
     * „Przywróć domyślną” (czcionka edytora). Pliki czcionek dodaje tylko plugin.
     */
    private fun chooseFont(theme: Theme) {
        val fonts = theme.getFonts()
        val declared = ThemeFonts.entries(fonts)
        // na liście tylko czcionki, których można użyć: niepobrane (Google) i nieistniejące wpisy są ukryte
        val own = declared.filter { entry ->
            com.code.ide.util.FontUtils.spec(this, entry)?.let { com.code.ide.util.GoogleFonts.typeface(this, it) != null }
                ?: (com.code.ide.util.FontUtils.themeTypeface(this, listOf(entry)) != null)
        }
        val owned = ThemeFonts.allOwned(this)
        val user = CustomFonts.list(this).filter { it !in owned }.map { CustomFonts.PREFIX + it }.plus(Plugins.fonts(this).map { it.value }).filter { it !in own && it !in declared }
        val suffix = str("theme_font_theme_suffix", "(theme)")
        prefetch(declared)   // dociągnięcie brakujących (pojawią się po ponownym otwarciu okna)
        // stała kolejność w oknie (wybór przesuwa wpis na początek listy motywu, ale nie w oknie): wg etykiety
        val ownSorted = own.sortedBy { ThemeFonts.label(it).lowercase() }
        val userSorted = user.sortedBy { ThemeFonts.label(it).lowercase() }
        val labels = ownSorted.map { ThemeFonts.label(it) + " " + suffix } + userSorted.map { ThemeFonts.label(it) } + str("theme_font_default", "Restore default (editor font)")
        val values: List<String?> = ownSorted + userSorted + listOf(null)
        val checked = if (ThemeFonts.usesEditorFont(fonts) || own.isEmpty()) values.size - 1 else values.indexOf(own.first()).coerceAtLeast(0)
        AppUi.show(AlertDialog.Builder(this)
            .setTitle(str("theme_font", "Font"))
            .setSingleChoiceItems(labels.toTypedArray<CharSequence>(), checked) { d, which ->
                theme.setFonts(if (values[which] == null && declared.isEmpty()) emptyList() else ThemeFonts.choose(fonts, values[which]))
                dirty = true
                themeEditor?.refresh()
                d.dismiss()
            }.setNegativeButton(android.R.string.cancel, null))
    }

    // usunięcie motywu wymaga potwierdzenia
    private fun confirmDelete(t: Theme) {
        AppUi.show(AppUi.destructive(AlertDialog.Builder(this), DialogInterface.BUTTON_POSITIVE)
            .setMessage(str("theme_delete_confirm", "Delete this theme?"))
            .setNegativeButton(str("generic_cancel", "Cancel"), null)
            .setPositiveButton(str("generic_delete", "Delete")) { _, _ ->
                ThemeIO.remove(this, t)
                showList()
            })
    }

    /** Eksport z nazwą i autorem z pól edytora; nazwa pliku = nazwa motywu. */
    private fun export(t: Theme, themeName: String?, author: String?) {
        pendingExport = ThemeJson.toJson(t.data(themeName, author))
        val name = (themeName ?: "theme")
            .replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifEmpty { "theme" }
        createFile(REQUEST_EXPORT, "$name.json")
    }

    override fun onTransferCancelled(request: Int) { pendingExport = null }

    override fun onCreated(request: Int, uri: android.net.Uri) {
        val json = pendingExport ?: return
        pendingExport = null
        writeAsync(uri, json.toByteArray(Charsets.UTF_8)) { ok ->
            toast(if (ok) str("theme_exported", "Theme exported") else str("theme_export_error", "Could not save the theme file"))
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    companion object {
        /** Intencja do wyboru motywu (lista kart bez edycji): [Preferences] → Motyw. */
        const val EXTRA_PICK = "pick_theme"
        private const val REQUEST_EXPORT = 0x7e01
        private const val STATE_EXPORT = "pending_export"
        private const val STATE_EDIT = "editing_theme"
    }
}
