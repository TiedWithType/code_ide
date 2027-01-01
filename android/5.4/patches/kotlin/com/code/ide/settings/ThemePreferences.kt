package com.code.ide.settings

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import com.code.ide.extension.ExtensionExportActivity
import com.code.ide.extension.ExtensionsEngine
import com.code.ide.fonts.FontsEngine
import com.code.ide.theme.EditTheme
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeCard
import com.code.ide.theme.ThemeEngine
import com.code.ide.theme.ThemeFonts
import com.code.ide.theme.ThemeIO
import com.code.ide.theme.ThemeJson
import com.code.ide.theme.ThemeRef
import com.code.ide.ui.AppUi
import com.code.ide.ui.BackHook
import com.code.ide.ui.Buttons
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Fields
import com.code.ide.ui.ListRows
import com.code.ide.ui.Screen
import com.code.ide.ui.Ui

/**
 * Motywy: jedna lista (własne, potem każde rozszerzenie) do wyboru motywu aplikacji ([PICK]) albo do edycji ([EDIT], tylko [Theme.allowEdit]),
 * a w [CREATE] od razu okno nowego motywu. Edytor jest w tym samym oknie (podgląd, tokeny, kolor w panelu pod tokenem, eksport; pod nim
 * Zapisz i lista: Przywróć kolory / Usuń / Anuluj). Nowy motyw powstaje dopiero po „Zapisz”; Wstecz pyta o niezapisane zmiany.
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

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        scroll = ScrollView(this)
        root = page(scroll)
        setContentView(root)
        val ref = state?.getString(STATE_EDIT)
        val draft = state?.getString(STATE_DRAFT)?.let(ThemeJson::parse)
        when {
            mode == CREATE -> { create(state?.getString(STATE_BASE)?.let { ThemeEngine.find(this, it) }, draft = draft); state?.getString(STATE_SUGGESTED)?.let { suggested = it } }
            mode == EDIT && ref != null -> openTheme(ref, draft)
            else -> showThemes()
        }
        if (draft != null && theme != null) dirty = state.getBoolean(STATE_DIRTY)
        if (mode != CREATE) ExtensionsEngine.watch(this) { if (theme == null) showThemes() }   // otwarty edytor zostaje
    }

    // otwarty motyw i jego niezapisane zmiany przetrwają odtworzenie aktywności
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val t = theme ?: return
        outState.putString(STATE_EDIT, t.ref)
        themeEditor?.let { outState.putString(STATE_DRAFT, ThemeJson.toJson(t.data(it.name(), it.author()))) }
        outState.putString(STATE_BASE, basedOn)
        outState.putString(STATE_SUGGESTED, suggested)
        outState.putBoolean(STATE_DIRTY, dirty)
    }

    /** Wstecz z edytora motywu wraca do listy, a z nowego motywu zamyka ekran (z pytaniem o niezapisane zmiany). */
    private val back = BackHook(this) { @Suppress("DEPRECATION") onBackPressed() }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        if (theme == null) { @Suppress("DEPRECATION") super.onBackPressed(); return }
        if (!dirty) { discard(); return }
        Dialogs.confirm(this, null, t("theme_discard"), t("theme_discard_yes")) { discard() }
    }

    // --- lista -----------------------------------------------------------------------------------------------

    private fun showThemes() {
        theme = null; dirty = false; themeEditor = null
        back.set(false)
        val pick = mode == PICK
        title = t(if (pick) "theme_pick" else "theme_edit")
        onlyList()
        val current = ThemeEngine.current(this)
        list.removeAllViews()
        var selected: View? = null
        fun group(label: String, themes: List<Theme>) {
            if (themes.isEmpty()) return
            list.addView(ListRows.header(this, label))
            for (t in themes) list.addView(themeRow(t, pick && t.ref == current.ref) {
                if (pick) { ThemeRef.select(this, t.ref); finish() } else openTheme(t.ref)
            }.also { if (t.ref == current.ref) selected = it })
        }
        fun List<Theme>.usable() = filter { pick || it.allowEdit }
        group(t("theme_your"), ThemeEngine.own(this).usable())
        val bad = ThemeEngine.bad(this)
        if (bad.isNotEmpty() && list.childCount == 0) list.addView(ListRows.header(this, t("theme_your")))
        for ((file, line) in bad) list.addView(ListRows.note(this, if (line > 0) AppUi.text(this, "theme_bad_line", file, line) else AppUi.text(this, "theme_bad", file)))
        for ((extension, themes) in ThemeEngine.extensions(this).usable().groupBy { it.extension.orEmpty() }) group(extension, themes)
        if (list.childCount == 0) {
            list.addView(ListRows.note(this, t("theme_edit_none")))
            row("add", t("theme_create"), t("theme_create_summary")) {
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
    private fun create(from: Theme?, name: String? = null, author: String? = null, draft: ThemeJson.Data? = null) {
        val restored = draft
        basedOn = from?.ref
        val copied = from?.let { it.name + t("theme_copy_suffix") }
        val named = name != null && name != t("theme_new") && name != suggested
        if (!named) suggested = copied ?: t("theme_new")
        val draft = ThemeIO.draft(from, if (named) name else suggested, author)
        val bases = listOf<Theme?>(null) + ThemeEngine.all(this)
        val before = draft.data(null, null)
        val at = bases.indexOfFirst { it?.ref == from?.ref }
        val labels = bases.map { it?.name ?: t("theme_base_empty") }
        val (box, base) = Fields.select(this, t("theme_base"), labels.getOrNull(at)) {}
        edit(draft, box, restored)
        val editor = themeEditor ?: return
        dirty = named || author != null
        base.setOnClickListener {
            Dialogs.pick(this, t("theme_base"), labels, at) { i ->
                fun change() = create(bases[i], editor.name(), editor.author())
                val now = draft.data(null, null)
                if (now.background == before.background && now.colors.contentEquals(before.colors) && now.fonts == before.fonts) change()
                else Dialogs.confirm(this, null, t("theme_base_replace"), t("theme_base_replace_yes")) { change() }
            }
        }
    }

    /** Ostatnia nazwa wpisana przez aplikację: zmiana podstawy zmienia ją, dopóki użytkownik jej nie poprawi. */
    private var suggested: String? = null
    /** Motyw wybrany w „Na podstawie”. */
    private var basedOn: String? = null

    // --- edytor ----------------------------------------------------------------------------------------------

    /** Otwiera edytor motywu [ref] własnego albo z rozszerzenia (brak motywu albo bez edycji = lista). */
    private fun openTheme(ref: String, draft: ThemeJson.Data? = null) { ThemeEngine.find(this, ref)?.takeIf { it.allowEdit }?.let { edit(it, draft = draft) } ?: showThemes() }

    /** [base] = pole „Na podstawie” nowego motywu, obok niego czcionka; przy edycji sama czcionka. [draft] = niezapisane zmiany sprzed odtworzenia ekranu. */
    private fun edit(t: Theme, base: View? = null, draft: ThemeJson.Data? = null) {
        draft?.let { t.setFonts(it.fonts) }
        val new = mode == CREATE
        theme = t; dirty = false
        prefetch(t.getFonts())   // lista czcionek w oknie wyboru: tylko pobrane
        back.set(true)
        title = if (new) t("theme_create") else t.name
        val (fontBox, fontText) = Fields.select(this, t("theme_font"), fontChoices(t).shown()) { text -> chooseFont(t) { text.text = it } }
        val top = LinearLayout(this).apply {
            isBaselineAligned = false
            base?.let { addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(12f) }) }
            addView(fontBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        val editor = EditTheme(this, t, object : EditTheme.Actions {
            override fun changed() { dirty = true }
            override fun export(editor: EditTheme) = export(t, editor)
            override fun renamed(name: CharSequence) { if (!new) title = name.ifEmpty { t("theme_edit") } }
        }, top)
        themeEditor = editor
        draft?.let { editor.restore(it, fields = true) }
        scroll.removeAllViews()
        scroll.addView(editor.list)
        scroll.scrollTo(0, 0)
        onlyList()
        root.addView(editor.head, 0)
        root.addView(Buttons.bottomBar(this, Ui.button(this, t("generic_save"), AppUi.BTN_PRIMARY) { save(t, editor.name(), editor.author()) }, *listOfNotNull(
            ThemeIO.origin(this, t)?.let { Dialogs.Choice(t("theme_restore")) { editor.restore(it) } },
            if (new) null else Dialogs.Choice(t("generic_delete"), danger = true) { confirmDelete(t) },
            Dialogs.Choice(t("generic_cancel")) { discard() }).toTypedArray()))
        AppUi.applyFont(root)
    }

    /** Zdejmuje pola i przyciski edytora, zostaje sama lista. */
    private fun onlyList() { root.removeAllViews(); root.addView(scroll) }

    private fun discard() {
        ThemeEngine.reload()   // zmiany w obiekcie motywu nie trafiają do pliku
        if (mode == CREATE) finish() else showThemes()
    }

    private fun prefetch(fonts: List<String>) =
        com.code.ide.fonts.GoogleFonts.prefetchSpecs(this, fonts.mapNotNull { FontsEngine.spec(this, it) })

    private fun save(t: Theme, name: String?, author: String?) {
        if (mode == CREATE && ThemeIO.create(this, t, name, author) != null) { toast(t("generic_saved")); finish() }
        else if (mode != CREATE && ThemeIO.save(this, t, name, author)) showThemes()
        else toast(t("theme_export_error"))   // edytor zostaje, zmiany nie przepadają
    }

    /**
     * TFONT1: wybór czcionki motywu – czcionka edytora, czcionki motywu „(motyw)” i dostępne wszędzie (wybór nie dopisuje ich do czcionek motywu).
     * Pliki czcionek dodaje tylko rozszerzenie.
     */
    private fun chooseFont(theme: Theme, done: (CharSequence) -> Unit) {
        prefetch(theme.getFonts())   // dociągnięcie brakujących (pojawią się po ponownym otwarciu okna)
        val c = fontChoices(theme)
        c.picker.show(c.used) { value ->
            if (this.theme !== theme || isDestroyed) return@show   // czcionka pobrana już po zamknięciu edytora
            theme.setFonts(ThemeFonts.choose(theme.getFonts(), value, c.shared))
            dirty = true
            themeEditor?.refresh()
            done(fontChoices(theme).shown())
        }
    }

    /** [used] = bieżąca czcionka (null – czcionka edytora, też gdy czcionki motywu nie da się użyć). */
    private class FontChoices(val picker: FontPicker, val used: String?, val shared: (String) -> Boolean) {
        fun shown(): CharSequence = picker.shown(used)
    }

    private fun fontChoices(theme: Theme): FontChoices {
        val fonts = theme.getFonts()
        val declared = ThemeFonts.entries(fonts)
        val public = FontPicker.shared(this)
        val values = public.mapNotNull { it.value }
        fun shared(entry: String) = ThemeFonts.shared(entry, values) { ExtensionsEngine.fontNamed(this, it) }
        // na liście tylko czcionki motywu, których można użyć: niepobrane (Google) i nieistniejące wpisy są ukryte
        val own = declared.filter { shared(it) == null }.filter { entry ->
            FontsEngine.spec(this, entry)?.let { com.code.ide.fonts.GoogleFonts.typeface(this, it) != null }
                ?: (FontsEngine.themeTypeface(this, listOf(entry)) != null)
        }
        val used = if (ThemeFonts.usesEditorFont(fonts)) null else declared.firstNotNullOfOrNull { shared(it) ?: it.takeIf { e -> e in own } }
        return FontChoices(FontPicker(this, t("theme_font"), FontPicker.Item(null, t("theme_font_editor")),
            own.map { FontPicker.Item(it, ThemeFonts.label(it), " " + t("theme_font_theme_suffix")) } + public), used) { shared(it) != null }
    }

    // usunięcie motywu wymaga potwierdzenia
    private fun confirmDelete(t: Theme) {
        Dialogs.confirmDelete(this, t("theme_delete_title")) {
            ThemeIO.remove(this, t)
            showThemes()
        }
    }

    /** „Eksportuj jako rozszerzenie” czyta zapisany motyw, więc niezapisane zmiany wymagają najpierw zapisu. */
    private fun export(t: Theme, editor: EditTheme) {
        fun open() = startActivity(Intent(this, ExtensionExportActivity::class.java).putExtra(ExtensionExportActivity.EXTRA_ONLY, t.ref))
        if (!dirty) { open(); return }
        Dialogs.confirm(this, null, t("extension_export_save_first"), t("generic_save"), danger = false) {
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
        private const val STATE_DRAFT = "draft"
        private const val STATE_BASE = "base"
        private const val STATE_SUGGESTED = "suggested"
        private const val STATE_DIRTY = "dirty"
    }
}
