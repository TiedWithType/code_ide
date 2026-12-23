package com.code.ide.settings

import com.code.ide.ui.Screen
import com.code.ide.ui.Ui
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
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
import com.code.ide.ui.BackHook
import com.code.ide.ui.ListRows

/**
 * Motywy: jedna lista (własne, potem każdy plugin) do wyboru motywu aplikacji ([PICK]) albo do edycji ([EDIT], bez motywów tylko do odczytu),
 * a w [CREATE] od razu okno nowego motywu. Edytor jest w tym samym oknie (podgląd, tokeny, kolor w panelu pod tokenem, eksport, przywracanie,
 * Usuń / Anuluj / Zapisz). Nowy motyw powstaje dopiero po „Zapisz”; Wstecz pyta o niezapisane zmiany.
 */
open class ThemePreferences : Screen() {
    private lateinit var scroll: ScrollView
    private lateinit var root: LinearLayout
    private var theme: Theme? = null
    private var dirty = false
    /** Otwarty edytor motywu: podgląd odświeżany od razu po zmianie czcionki. */
    private var themeEditor: EditTheme? = null
    private val mode: String by lazy { intent?.getStringExtra(EXTRA_MODE) ?: PICK }

    private fun dp(v: Float) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scroll = ScrollView(this)
        root = page(scroll)
        setContentView(root)
        val ref = savedInstanceState?.getString(STATE_EDIT)
        when {
            mode == CREATE -> create(null)
            mode == EDIT && ref != null -> openTheme(ref)
            else -> showThemes()
        }
    }

    // otwarty motyw przetrwa odtworzenie aktywności
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        theme?.let { outState.putString(STATE_EDIT, it.ref) }
    }

    /** Wstecz z edytora motywu wraca do listy, a z nowego motywu zamyka ekran (z pytaniem o niezapisane zmiany). */
    private val back = BackHook(this) { @Suppress("DEPRECATION") onBackPressed() }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        if (theme == null) { @Suppress("DEPRECATION") super.onBackPressed(); return }
        if (!dirty) { discard(); return }
        AppUi.confirm(this, null, t("theme_discard"), t("theme_discard_yes")) { discard() }
    }

    // --- lista -----------------------------------------------------------------------------------------------

    private fun showThemes() {
        theme = null; dirty = false; themeEditor = null
        back.set(false)
        val pick = mode == PICK
        title = t(if (pick) "theme_pick" else "theme_edit")
        onlyList()
        val current = Theme.current(this)
        list.removeAllViews()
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
        if (pick) group("Code IDE", listOf(Theme.app(this)))
        for ((plugin, themes) in Theme.plugins(this).filter { pick || !it.readonly }.groupBy { it.plugin.orEmpty() }) group(plugin, themes)
        if (list.childCount == 0) {
            list.addView(ListRows.note(this, t("theme_edit_none")))
            row("ic_menu_add_snippet", t("theme_create"), t("theme_create_summary")) {
                startActivity(Intent(this, ThemePreferences::class.java).putExtra(EXTRA_MODE, CREATE)); finish()
            }
        }
        styleList()
        scroll.removeAllViews()
        scroll.addView(list)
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
        val copied = from?.let { it.name + t("theme_copy_suffix") }
        val named = name != null && name != t("theme_new") && name != suggested
        if (!named) suggested = copied ?: t("theme_new")
        val draft = ThemeIO.draft(from, if (named) name else suggested, author)
        val bases = listOf<Theme?>(null) + Theme.all(this).filterNot { it.readonly }
        val before = draft.data(null, null)
        val at = bases.indexOfFirst { it?.ref == from?.ref }
        val labels = bases.map { it?.name ?: t("theme_base_empty") }
        val (box, base) = AppUi.select(this, t("theme_base"), labels.getOrNull(at)) {}
        edit(draft, box)
        val editor = themeEditor ?: return
        dirty = named || author != null
        base.setOnClickListener {
            AppUi.pick(this, t("theme_base"), labels, at) { i ->
                fun change() = create(bases[i], editor.name(), editor.author())
                val now = draft.data(null, null)
                if (now.background == before.background && now.colors.contentEquals(before.colors) && now.fonts == before.fonts) change()
                else AppUi.confirm(this, null, t("theme_base_replace"), t("theme_base_replace_yes")) { change() }
            }
        }
    }

    /** Ostatnia nazwa wpisana przez aplikację: zmiana podstawy zmienia ją, dopóki użytkownik jej nie poprawi. */
    private var suggested: String? = null

    // --- edytor ----------------------------------------------------------------------------------------------

    /** Otwiera edytor motywu [ref] własnego albo z pluginu (brak motywu albo tylko do odczytu = lista). */
    private fun openTheme(ref: String) { Theme.find(this, ref)?.takeUnless { it.readonly }?.let { edit(it) } ?: showThemes() }

    /** [base] = pole „Na podstawie” nowego motywu, obok niego czcionka; przy edycji sama czcionka. */
    private fun edit(t: Theme, base: View? = null) {
        val new = mode == CREATE
        theme = t; dirty = false
        prefetch(t.getFonts())   // lista czcionek w oknie wyboru: tylko pobrane
        back.set(true)
        title = if (new) t("theme_create") else t.name
        lateinit var font: TextView
        val (fontBox, fontText) = AppUi.select(this, t("theme_font"), fontChoices(t).shown()) { chooseFont(t) { font.text = it } }
        font = fontText
        val top = LinearLayout(this).apply {
            isBaselineAligned = false
            base?.let { addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(12f) }) }
            addView(fontBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        lateinit var editor: EditTheme
        editor = EditTheme(this, t, object : EditTheme.Actions {
            override fun changed() { dirty = true }
            override fun export() = export(t, editor)
            override fun renamed(name: CharSequence) { if (!new) title = name.ifEmpty { t("theme_edit") } }
        }, top)
        themeEditor = editor
        scroll.removeAllViews()
        scroll.addView(editor.list)
        scroll.scrollTo(0, 0)
        onlyList()
        root.addView(editor.head, 0)
        root.addView(AppUi.bottomBar(this, Ui.button(this, t("generic_save"), AppUi.BTN_PRIMARY) { save(t, editor.name(), editor.author()) }, *listOfNotNull(
            if (new) null else AppUi.Choice(t("generic_delete"), danger = true) { confirmDelete(t) },
            AppUi.Choice(t("generic_cancel")) { discard() }).toTypedArray()))
        AppUi.applyFont(root)
    }

    /** Zdejmuje pola i przyciski edytora, zostaje sama lista. */
    private fun onlyList() { root.removeAllViews(); root.addView(scroll) }

    private fun discard() {
        Theme.reload()   // zmiany w obiekcie motywu nie trafiają do pliku
        if (mode == CREATE) finish() else showThemes()
    }

    private fun prefetch(fonts: List<String>) =
        com.code.ide.util.GoogleFonts.prefetchSpecs(this, fonts.mapNotNull { FontUtils.spec(this, it) })

    private fun save(t: Theme, name: String?, author: String?) {
        if (mode == CREATE && ThemeIO.create(this, t, name, author) != null) { toast(t("generic_saved")); finish() }
        else if (mode != CREATE && ThemeIO.save(this, t, name, author)) showThemes()
        else toast(t("theme_export_error"))   // edytor zostaje, zmiany nie przepadają
    }

    /**
     * TFONT1: wybór czcionki motywu – czcionki motywu „(motyw)”, ogólnodostępne (pluginy, „Własne czcionki”; wybór nie dopisuje ich
     * do czcionek motywu), „Przywróć domyślną” (czcionka edytora). Pliki czcionek dodaje tylko plugin.
     */
    private fun chooseFont(theme: Theme, done: (CharSequence) -> Unit) {
        prefetch(theme.getFonts())   // dociągnięcie brakujących (pojawią się po ponownym otwarciu okna)
        val c = fontChoices(theme)
        AppUi.pick(this, t("theme_font"), c.labels, c.used) { which ->
            theme.setFonts(c.choose(which))
            dirty = true
            themeEditor?.refresh()
            done(fontChoices(theme).shown())
        }
    }

    /** Pozycje okna wyboru czcionki; [used] = bieżąca (−1, gdy czcionki motywu nie da się użyć). */
    private inner class FontChoices(val labels: List<CharSequence>, val used: Int, val choose: (Int) -> List<String>) {
        /** Tekst pola; ostatnia pozycja to czcionka edytora. */
        fun shown(): CharSequence = labels.getOrNull(used)?.takeIf { used < labels.size - 1 } ?: t("theme_font_editor")
    }

    private fun fontChoices(theme: Theme): FontChoices {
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
        val suffix = t("theme_font_theme_suffix")
        // stała kolejność w oknie (wybór przesuwa wpis na początek listy motywu, ale nie w oknie): wg etykiety
        val ownSorted = own.sortedBy { ThemeFonts.label(it).lowercase() }
        val publicSorted = public.sortedBy { ThemeFonts.label(it).lowercase() }
        fun named(text: String, value: String) = AppUi.inFace(text, FontUtils.themeTypeface(this, listOf(value)))
        val labels = ownSorted.map { named(ThemeFonts.label(it) + " " + suffix, it) } + publicSorted.map { named(ThemeFonts.label(it), it) } +
            t("theme_font_default")
        val values: List<String?> = ownSorted + publicSorted + listOf(null)
        val used = if (ThemeFonts.usesEditorFont(fonts)) null else declared.firstNotNullOfOrNull { shared(it) ?: it.takeIf { e -> e in own } }
        return FontChoices(labels, values.indexOf(used)) { which -> ThemeFonts.choose(fonts, values[which]) { shared(it) != null } }
    }

    // usunięcie motywu wymaga potwierdzenia
    private fun confirmDelete(t: Theme) {
        AppUi.confirmDelete(this, t("theme_delete_title"), t.name, t("theme_delete_confirm")) {
            ThemeIO.remove(this, t)
            showThemes()
        }
    }

    /** „Eksportuj jako plugin” czyta zapisany motyw, więc niezapisane zmiany wymagają najpierw zapisu. */
    private fun export(t: Theme, editor: EditTheme) {
        fun open() = startActivity(Intent(this, PluginExportActivity::class.java).putExtra(PluginExportActivity.EXTRA_ONLY, t.ref))
        if (!dirty) { open(); return }
        AppUi.confirm(this, null, t("plugin_export_save_first"), t("generic_save"), danger = false) {
            if (ThemeIO.save(this, t, editor.name(), editor.author())) { dirty = false; open() }
            else toast(t("theme_export_error"))
        }
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val PICK = "pick"
        const val CREATE = "create"
        const val EDIT = "edit"
        private const val STATE_EDIT = "editing_theme"
    }
}
