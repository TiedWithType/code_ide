package com.code.ide.settings

import com.code.ide.ui.Ui
import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.code.ide.plugin.PluginExportActivity
import com.code.ide.plugin.Plugins
import com.code.ide.theme.EditTheme
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeCard
import com.code.ide.theme.ThemeIO
import com.code.ide.theme.ThemeFonts
import com.code.ide.theme.ThemeRef
import com.code.ide.util.CustomFonts
import com.code.ide.util.FontUtils
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows

/**
 * Motywy: jedna lista (własne, potem każdy plugin) do wyboru motywu aplikacji ([PICK]) albo do edycji ([EDIT], bez motywów tylko do odczytu),
 * a w [CREATE] od razu okno nowego motywu. Edytor jest w tym samym oknie (podgląd, tokeny, kolor w panelu pod tokenem, eksport, przywracanie,
 * Usuń / Anuluj / Zapisz). Nowy motyw powstaje dopiero po „Zapisz”; Wstecz pyta o niezapisane zmiany.
 */
open class ThemePreferences : Activity() {
    private lateinit var scroll: ScrollView
    private lateinit var root: LinearLayout
    private var theme: Theme? = null
    private var dirty = false
    /** Otwarty edytor motywu: podgląd odświeżany od razu po zmianie czcionki. */
    private var themeEditor: EditTheme? = null
    private val mode: String by lazy { intent?.getStringExtra(EXTRA_MODE) ?: PICK }

    private fun str(name: String, fallback: String): String {
        val id = resources.getIdentifier(name, "string", packageName)
        return if (id != 0) getString(id) else fallback
    }

    private fun dp(v: Float) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppUi.homeBar(this)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        AppUi.applyNavigationBar(this, AppUi.screenBackground(this))
        val ref = savedInstanceState?.getString(STATE_EDIT)
        when {
            mode == CREATE -> create(null)
            mode == EDIT && ref != null -> openTheme(ref)
            else -> showList()
        }
    }

    // otwarty motyw przetrwa odtworzenie aktywności
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        theme?.let { outState.putString(STATE_EDIT, it.ref) }
    }

    /** Wstecz z edytora motywu wraca do listy, a z nowego motywu zamyka ekran (z pytaniem o niezapisane zmiany). */
    private val back = com.code.ide.ui.BackHook(this) { @Suppress("DEPRECATION") onBackPressed() }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { @Suppress("DEPRECATION") onBackPressed(); return true }
        return super.onOptionsItemSelected(item)
    }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        if (theme == null) { @Suppress("DEPRECATION") super.onBackPressed(); return }
        if (!dirty) { discard(); return }
        AppUi.show(AppUi.destructive(AlertDialog.Builder(this), DialogInterface.BUTTON_POSITIVE)
            .setMessage(str("theme_discard", "Discard changes?"))
            .setNegativeButton(str("generic_cancel", "Cancel"), null)
            .setPositiveButton(str("theme_discard_yes", "Discard")) { _, _ -> discard() })
    }

    // --- lista -----------------------------------------------------------------------------------------------

    private fun showList() {
        theme = null; dirty = false; themeEditor = null
        back.set(false)
        val pick = mode == PICK
        title = str(if (pick) "theme_pick" else "theme_edit", "Themes")
        while (root.childCount > 1) root.removeViewAt(1)
        val current = Theme.current(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var selected: View? = null
        fun group(label: String, themes: List<Theme>) {
            if (themes.isEmpty()) return
            list.addView(ListRows.header(this, label))
            for (t in themes) list.addView(themeRow(t, pick && t.ref == current.ref) {
                if (pick) { ThemeRef.select(this, t.ref); finish() } else openTheme(t.ref)
            }.also { if (t.ref == current.ref) selected = it })
        }
        val own = Theme.own(this)
        val id = AppUi.id(this, "theme_your_n", "plurals")
        group(if (id != 0) resources.getQuantityString(id, own.size, own.size) else "Your themes · " + own.size, own)
        if (pick) group(str("app_name", "Code IDE"), listOf(Theme.app(this)))
        for ((plugin, themes) in Theme.plugins(this).filter { pick || !it.readonly }.groupBy { it.plugin.orEmpty() }) group(plugin, themes)
        if (list.childCount == 0) {
            list.addView(ListRows.note(this, str("theme_edit_none", "No themes to edit")))
            list.addView(ListRows.row(this, "ic_menu_add_snippet", str("theme_create", "Create Theme"), str("theme_create_summary", "")) {
                startActivity(Intent(this, ThemePreferences::class.java).putExtra(EXTRA_MODE, CREATE)); finish()
            }.view)
        }
        ListRows.cards(list)
        scroll.removeAllViews()
        scroll.addView(list)
        AppUi.applyFont(list)
        val at = selected.takeIf { pick }
        scroll.post { scroll.scrollTo(0, ((at?.top ?: 0) - dp(48f)).coerceAtLeast(0)) }
    }

    /** Wiersz listy: ta sama karta w wyborze motywu, na liście i w edytorze. */
    private fun themeRow(t: Theme, selected: Boolean = false, click: () -> Unit) = LinearLayout(this).apply {
        setPadding(0, dp(6f), 0, dp(6f))
        addView(ThemeCard(context).bind(t, t.name, selected, author = t.author).apply {
            setOnClickListener { click() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    // --- nowy motyw ------------------------------------------------------------------------------------------

    /** Edytor nowego motywu z kolorami [from] (null = pusty); wpisane [name] i [author] zostają przy zmianie podstawy. */
    private fun create(from: Theme?, name: String? = null, author: String? = null) {
        val copied = from?.let { it.name + str("theme_copy_suffix", " (copy)") }
        val named = name != null && name != str("theme_new", "My theme") && name != suggested
        if (!named) suggested = copied ?: str("theme_new", "My theme")
        val draft = ThemeIO.draft(from, if (named) name else suggested, author)
        val bases = listOf<Theme?>(null) + Theme.all(this).filterNot { it.readonly }
        val before = draft.data(null, null)
        val at = bases.indexOfFirst { it?.ref == from?.ref }
        val labels = bases.map { it?.name ?: str("theme_base_empty", "Empty") }
        val base = TextView(this).apply {
            text = labels.getOrNull(at)
            textSize = 16f
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = android.view.Gravity.CENTER_VERTICAL
            minHeight = dp(42f)
            setPadding(dp(8f), 0, dp(8f), 0)
        }
        val label = str("theme_base", "Based on")
        edit(draft, AppUi.labeledBox(base, label))
        val editor = themeEditor ?: return
        dirty = named || author != null
        base.setOnClickListener {
            AppUi.pick(this, label, labels, at) { i ->
                fun change() = create(bases[i], editor.name(), editor.author())
                val now = draft.data(null, null)
                if (now.background == before.background && now.colors.contentEquals(before.colors) && now.fonts == before.fonts) change()
                else AppUi.show(AppUi.destructive(AlertDialog.Builder(this), DialogInterface.BUTTON_POSITIVE)
                    .setMessage(str("theme_base_replace", "Replace the changed colors?"))
                    .setNegativeButton(str("generic_cancel", "Cancel"), null)
                    .setPositiveButton(str("theme_base_replace_yes", "Replace")) { _, _ -> change() })
            }
        }
    }

    /** Ostatnia nazwa wpisana przez aplikację: zmiana podstawy zmienia ją, dopóki użytkownik jej nie poprawi. */
    private var suggested: String? = null

    // --- edytor ----------------------------------------------------------------------------------------------

    /** Otwiera edytor motywu [ref] własnego albo z pluginu (brak motywu albo tylko do odczytu = lista). */
    private fun openTheme(ref: String) { Theme.find(this, ref)?.takeUnless { it.readonly }?.let { edit(it) } ?: showList() }

    private fun edit(t: Theme, top: View? = null) {
        val new = mode == CREATE
        theme = t; dirty = false
        prefetch(t.getFonts())   // lista czcionek w oknie wyboru: tylko pobrane
        back.set(true)
        title = if (new) str("theme_create", "Create Theme") else t.name
        lateinit var editor: EditTheme
        editor = EditTheme(this, t, object : EditTheme.Actions {
            override fun changed() { dirty = true }
            override fun export() = export(t, editor)
            override fun renamed(name: CharSequence) { if (!new) title = name.ifEmpty { str("theme_edit", "Edit Theme") } }
        }, top)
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
        if (!new) buttons.addView(button(str("generic_delete", "Delete"), AppUi.BTN_DESTRUCTIVE) { confirmDelete(t) }, lp())
        buttons.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        buttons.addView(button(str("generic_cancel", "Cancel"), AppUi.BTN_OUTLINED) { discard() }, lp())
        buttons.addView(button(str("generic_save", "Save"), AppUi.BTN_PRIMARY) { save(t, editor.name(), editor.author()) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        AppUi.applyFont(root)
    }

    private fun discard() {
        Theme.reload()   // zmiany w obiekcie motywu nie trafiają do pliku
        if (mode == CREATE) finish() else showList()
    }

    private fun prefetch(fonts: List<String>) =
        com.code.ide.util.GoogleFonts.prefetchSpecs(this, fonts.mapNotNull { FontUtils.spec(this, it) })

    private fun save(t: Theme, name: String?, author: String?) {
        if (mode == CREATE && ThemeIO.create(this, t, name, author) != null) { toast(str("generic_saved", "Saved")); finish() }
        else if (mode != CREATE && ThemeIO.save(this, t, name, author)) showList()
        else toast(str("theme_export_error", "Could not save the theme file"))   // edytor zostaje, zmiany nie przepadają
    }

    /**
     * TFONT1: wybór czcionki motywu – czcionki motywu „(motyw)”, ogólnodostępne (pluginy, „Własne czcionki”; wybór nie dopisuje ich
     * do czcionek motywu), „Przywróć domyślną” (czcionka edytora). Pliki czcionek dodaje tylko plugin.
     */
    private fun chooseFont(theme: Theme) {
        val fonts = theme.getFonts()
        val declared = ThemeFonts.entries(fonts)
        val owned = ThemeFonts.allOwned(this)
        val public = CustomFonts.list(this).filter { it !in owned }.map { CustomFonts.PREFIX + it } + Plugins.fonts(this).map { it.value }
        fun shared(entry: String) = ThemeFonts.shared(entry, public) { Plugins.fontNamed(this, it) }
        // na liście tylko czcionki motywu, których można użyć: niepobrane (Google) i nieistniejące wpisy są ukryte
        val own = declared.filter { shared(it) == null }.filter { entry ->
            FontUtils.spec(this, entry)?.let { com.code.ide.util.GoogleFonts.typeface(this, it) != null }
                ?: (FontUtils.themeTypeface(this, listOf(entry)) != null)
        }
        val suffix = str("theme_font_theme_suffix", "(theme)")
        prefetch(declared)   // dociągnięcie brakujących (pojawią się po ponownym otwarciu okna)
        // stała kolejność w oknie (wybór przesuwa wpis na początek listy motywu, ale nie w oknie): wg etykiety
        val ownSorted = own.sortedBy { ThemeFonts.label(it).lowercase() }
        val publicSorted = public.sortedBy { ThemeFonts.label(it).lowercase() }
        fun named(text: String, value: String) = AppUi.inFace(text, FontUtils.themeTypeface(this, listOf(value)))
        val labels = ownSorted.map { named(ThemeFonts.label(it) + " " + suffix, it) } + publicSorted.map { named(ThemeFonts.label(it), it) } +
            str("theme_font_default", "Restore default (editor font)")
        val values: List<String?> = ownSorted + publicSorted + listOf(null)
        val used = if (ThemeFonts.usesEditorFont(fonts)) null else declared.firstNotNullOfOrNull { shared(it) ?: it.takeIf { e -> e in own } }
        AppUi.pick(this, str("theme_font", "Font"), labels, values.indexOf(used)) { which ->
            theme.setFonts(ThemeFonts.choose(fonts, values[which]) { shared(it) != null })
            dirty = true
            themeEditor?.refresh()
        }
    }

    // usunięcie motywu wymaga potwierdzenia
    private fun confirmDelete(t: Theme) {
        AppUi.show(AppUi.destructive(AlertDialog.Builder(this), DialogInterface.BUTTON_POSITIVE)
            .setTitle(str("theme_delete_confirm", "Delete this theme?"))
            .setMessage(t.name)
            .setNegativeButton(str("generic_cancel", "Cancel"), null)
            .setPositiveButton(str("generic_delete", "Delete")) { _, _ ->
                ThemeIO.remove(this, t)
                showList()
            })
    }

    /** „Eksportuj jako plugin” czyta zapisany motyw, więc niezapisane zmiany wymagają najpierw zapisu. */
    private fun export(t: Theme, editor: EditTheme) {
        fun open() = startActivity(Intent(this, PluginExportActivity::class.java).putExtra(PluginExportActivity.EXTRA_ONLY, t.ref))
        if (!dirty) { open(); return }
        AppUi.show(AlertDialog.Builder(this)
            .setMessage(str("plugin_export_save_first", "Save the changes to the theme before exporting?"))
            .setNegativeButton(str("generic_cancel", "Cancel"), null)
            .setPositiveButton(str("generic_save", "Save")) { _, _ ->
                if (ThemeIO.save(this, t, editor.name(), editor.author())) { dirty = false; open() }
                else toast(str("theme_export_error", "Could not save the theme file"))
            })
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    companion object {
        const val EXTRA_MODE = "mode"
        const val PICK = "pick"
        const val CREATE = "create"
        const val EDIT = "edit"
        private const val STATE_EDIT = "editing_theme"
    }
}
