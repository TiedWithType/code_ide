package com.code.ide.snippets

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.text.SpannableStringBuilder
import android.util.TypedValue
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.code.ide.help.HelpLink
import com.code.ide.syntax.SyntaxPicker
import com.code.ide.text.Indents
import com.code.ide.text.TabWidth
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeCard
import com.code.ide.theme.ThemeEngine
import com.code.ide.ui.AppUi
import com.code.ide.ui.BackHook
import com.code.ide.ui.Buttons
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Fields
import com.code.ide.ui.MaxHeightScroll
import com.code.ide.ui.Screen
import com.code.ide.ui.Ui
import com.code.ide.util.Prefs
import java.io.IOException

/**
 * Wspólny formularz snippetu: język, grupa, skrót, treść, podgląd w karcie motywu, przyciski na dole, zapis/usuwanie,
 * ostrzeżenia i kolorowanie treści. Rodzaj wybiera się na liście snippetów, a każdy ma własną aktywność:
 * [EmmetSnippetEditActivity] (skrót Emmet, podgląd z silnika) i [CodeBlockEditActivity] (blok kodu, podgląd z szablonu).
 * Wpis z rozszerzenia ma na górze jego nazwę i zapisuje się w stanie rozszerzenia; tylko do odczytu – ten sam układ bez zapisu i usuwania.
 * Extras: mode, shortcut (null = nowy), group.
 */
abstract class SnippetEditActivity : Screen() {
    /** true = blok kodu, false = skrót Emmet. */
    protected abstract val isBlock: Boolean

    /** Tryby do wyboru w oknie języka, bez „*” (dla bloków jest osobno na górze). */
    protected abstract fun languageList(current: String): List<String>

    /** Podgląd i ostrzeżenia zależne od rodzaju; wywoływane po każdej zmianie treści/języka. */
    protected abstract fun refreshPreview(mode: String)

    /** Miejsce w pomocy z opisem treści tego rodzaju (ikona pomocy na pasku). */
    protected abstract val help: String

    protected abstract val addTitleKey: String
    /** Tytuł edycji istniejącego wpisu i przycisk usuwania (snippet / blok). */
    protected open val editTitleKey = "edit"
    protected open val deleteKey = "delete"

    /** Silnik Emmet nie rozwinął skrótu (ostrzeżenie przy treści); blok kodu: zawsze false. */
    protected open val engineIssue: String? get() = null

    protected lateinit var data: SnippetData
    protected lateinit var origMode: String
    protected var origKey: String? = null
    private lateinit var language: TextView
    private lateinit var mode: String
    protected lateinit var groupEdit: AutoCompleteTextView
    private lateinit var groupAdapter: ArrayAdapter<String>
    protected lateinit var keyEdit: EditText
    protected lateinit var bodyEdit: EditText
    private lateinit var warnText: TextView
    protected lateinit var previewLabel: TextView
    private lateinit var exampleEdit: EditText
    /** Jedno wcięcie podglądu, jak w ustawieniach edytora. */
    protected val indent: String by lazy { Indents.unit(Prefs.of(this)) }
    protected lateinit var previewCard: ThemeCard
    protected lateinit var previewScroll: View
    private lateinit var saveButton: Button
    private var readonly = false
    protected lateinit var theme: Theme
    protected val handler = Ui.main
    private val highlightRun = Runnable { highlightNow() }
    private var issues: List<BlockSyntax.Issue> = emptyList()
    private var confirmedLint = false
    private var initialSignature = ""
    private var warnedDiscard = false

    override val prefix = "snip_"

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // wstecz zawsze przez onBackPressed (panel/podgląd/niezapisane zmiany) – też przy przewidywanym geście
        BackHook(this) { @Suppress("DEPRECATION") onBackPressed() }.set(true)
        val layers = SnippetsEngine.layers(this)
        data = layers.effective   // tylko do odczytu; zapis na świeżych danych (SnippetsEngine.edit)
        val m = intent.getStringExtra("mode")
        origMode = if (SnippetData.isLanguage(m) && (isBlock || SnippetData.isMode(m))) m!! else if (isBlock) SnippetData.ALL else "html"
        origKey = intent.getStringExtra("shortcut")
        val existing = origKey?.let { data[origMode, it] }
        if (existing == null) origKey = null
        readonly = existing?.readonly == true
        title = t(if (readonly) "readonly" else if (existing != null) editTitleKey else addTitleKey)

        val secondary = Ui.color(this, "text_secondary")
        theme = ThemeEngine.current(this)
        val p = dp(16)
        val gap = dp(14)
        val screenBg = AppUi.BACK
        val (editorFace, _) = ThemeCard.editorFont(this)
        EmmetEngine.warm(this)   // silnik Emmet startuje od razu – podgląd skrótu nie czeka na pierwsze użycie
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(p, p, p, p) }
        fun add(v: View, top: Int = gap) = box.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = top })

        val extension = origKey?.let { layers.origin(origMode, it) }
        if (extension != null) add(Ui.text(this, t(if (readonly) "from_extension" else "from_extension_edit", extension.name), 13f, false, secondary), 0)

        mode = origMode
        val (languageBox, languageText) = Fields.select(this, t("language"), SnippetText.language(this, mode)) { pickLanguage() }
        language = languageText
        // język i grupa obok siebie
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(languageBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        groupEdit = AutoCompleteTextView(this).apply {
            setSingleLine()
            hint = t("group_label")
            threshold = 0
            filters = arrayOf(android.text.InputFilter.LengthFilter(SnippetData.MAX_GROUP_INPUT))
            setOnClickListener { showDropDown() }
        }
        groupAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, ArrayList())
        groupEdit.setAdapter(groupAdapter)
        groupEdit.setText(existing?.let { SnippetText.groupLabel(this, it.group) } ?: intent.getStringExtra("group") ?: "")
        top.addView(Fields.labeled(groupEdit, background = screenBg),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) })
        add(top, if (extension != null) gap else 0)

        keyEdit = EditText(this).apply {
            setSingleLine()
            hint = t("shortcut_label")
            setText(origKey ?: "")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        add(Fields.labeled(keyEdit, background = screenBg).also {
            keyEdit.tag = AppUi.KEEP_FONT; keyEdit.typeface = editorFace
        })

        bodyEdit = EditText(this).apply {
            minLines = 2
            maxLines = 10   // dłuższa treść przewija się w polu
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setHorizontallyScrolling(false)
            setText(existing?.body ?: "")
        }
        codeBox(bodyEdit)
        bodyEdit.setHintTextColor((theme.getColor(0) and 0x00FFFFFF) or 0x66000000)
        add(bodyEdit)

        warnText = Ui.text(this, t("warn_fields"), 13f, false, WARNING).apply { visibility = View.GONE }
        add(warnText, dp(10))
        // wpisany przykład (`a:main.js`) rozwija się w podglądzie prawdziwym dopasowaniem
        exampleEdit = EditText(this).apply {
            setSingleLine()
            hint = t("example")
            filters = arrayOf(android.text.InputFilter.LengthFilter(MAX_EXAMPLE))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            tag = AppUi.KEEP_FONT; typeface = editorFace
        }
        add(Fields.labeled(exampleEdit, background = screenBg))
        previewLabel = Ui.text(this, t("preview"), 13f, true, secondary)
        add(previewLabel, gap + dp(6))
        // podgląd w tej samej karcie co podgląd motywu; wysokość ograniczona, dłuższy wynik przewijany
        previewCard = ThemeCard(this)
        previewScroll = MaxHeightScroll(this, 220).apply { addView(previewCard) }
        add(previewScroll, dp(6))

        saveButton = Ui.button(this, t("save"), AppUi.BTN_PRIMARY) { save() }

        if (readonly) {
            language.setOnClickListener(null); language.isClickable = false
            language.setCompoundDrawablesRelative(null, null, null, null)
            for (v in listOf(groupEdit, keyEdit, bodyEdit)) {
                v.keyListener = null
                v.setOnClickListener(null)
                v.setTextIsSelectable(true)   // kopiowanie działa, klawiatura się nie otwiera
            }
        }

        val scroll = ScrollView(this).apply { isFillViewport = true; addView(box) }
        val root = page(scroll)
        if (!readonly) root.addView(Buttons.bottomBar(this, saveButton, *listOfNotNull(
            if (existing != null) Dialogs.Choice(t(deleteKey), danger = true) { Dialogs.confirmDelete(this, t(deleteKey)) { delete() } } else null,
            Dialogs.Choice(t("cancel")) { finish() }).toTypedArray()))
        setContentView(root)
        AppUi.applyFont(root)

        refreshGroups()
        refresh()
        initialSignature = signature()
        state?.getStringArray(STATE)?.takeIf { !readonly }?.let { (mode, group, key, body, example) ->
            switchLanguage(mode)
            groupEdit.setText(group); keyEdit.setText(key); bodyEdit.setText(body); exampleEdit.setText(example)
            refresh()
        }
        Ui.onText(exampleEdit) { refreshPreview(selectedMode()) }
        for (v in listOf(keyEdit, bodyEdit)) Ui.onText(v) { warnedDiscard = false; resetConfirm(); refresh() }
    }

    /** Niezapisany formularz: system odtwarza ekran po zmianie wielkości czcionki albo języka i po zamknięciu procesu. */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArray(STATE, arrayOf(mode) + listOf(groupEdit, keyEdit, bodyEdit, exampleEdit).map { it.text.toString() })
    }

    private fun switchLanguage(name: String) { mode = name; language.text = SnippetText.language(this, name); refreshGroups() }

    /** Podgląd wpisu, którego już nie ma (rozszerzenie wyłączone albo usunięte), się zamyka; zaczęta edycja zostaje i zapisze się jako własna. */
    override fun onResume() {
        super.onResume()
        if (readonly && SnippetsEngine.layers(this).effective[origMode, origKey ?: ""]?.readonly != true) finish()
    }

    protected fun selectedMode(): String = mode

    protected fun selectedKind(): String = if (isBlock) SnippetData.KIND_TEXT else SnippetData.KIND_EMMET

    /** To samo okno co „Zmień składnię”; bloki mają na górze „Wszystkie języki”. */
    private fun pickLanguage() = SyntaxPicker.show(this, mode, t("language"), SnippetText.languages(this, languageList(origMode)),
        if (isBlock) SnippetData.ALL to t("all_languages") else null) { name, label ->
        mode = name ?: return@show
        language.text = label
        warnedDiscard = false
        resetConfirm(); refreshGroups(); refresh()
    }

    private fun refreshGroups() {
        groupAdapter.clear()
        groupAdapter.addAll(data.sections(selectedMode(), selectedKind()).map { SnippetText.groupLabel(this, it) })
        groupAdapter.notifyDataSetChanged()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean { HelpLink.action(this, menu, help); return true }

    /** Przyciski wstawiania, podpowiedzi, ostrzeżenia i podgląd zależne od języka i treści. */
    protected fun refresh() {
        val mode = selectedMode()
        bodyEdit.hint = t(if (isBlock) "body_block" else "body")
        updateIssues()
        scheduleHighlight()
        previewLabel.text = t("preview")
        refreshPreview(mode)
    }

    protected fun exampleText(): String = exampleEdit.text.toString().trim()

    /**
     * Wartości zmiennych z pola przykładu, z opisem przy podglądzie (`x = main, y = js`); null = pole puste albo przykład nie pasuje.
     * Skrót bez zmiennych ([p] == null) pasuje tylko w całości.
     */
    protected fun example(p: CodeBlocks.Pattern?, heads: Boolean = false): List<String?>? {
        val text = exampleText()
        val values = when {
            text.isEmpty() -> null
            p == null -> if (text == keyEdit.text.toString().trim()) emptyList() else null
            else -> CodeBlocks.example(p, text, heads)
        }
        previewLabel.text = when {
            text.isEmpty() -> t("preview")
            values != null && p == null -> t("preview")
            values != null && p != null -> t("preview") + ": " + p.names.indices.joinToString { p.names[it] + " = " + (values[it] ?: "…") }
            // dłuższy skrót Emmet (`div>a:x*2`) rozwija silnik; pojedyncza nazwa musi pasować
            heads && text.any { it in ">+^*()[{" } -> t("preview")
            else -> t("example_none")
        }
        return values
    }

    /** Ostrzeżenia z [BlockSyntax.lint] (i z podglądu silnika Emmet) pod polem treści. */
    protected fun updateIssues() {
        issues = if (readonly) emptyList() else BlockSyntax.lint(bodyEdit.text.toString(), keyEdit.text.toString(), selectedKind(), selectedMode()) +
            listOfNotNull(engineIssue?.let { BlockSyntax.Issue(it) })
        warnText.text = issues.joinToString("\n") { message(it) }
        warnText.visibility = if (issues.isEmpty()) View.GONE else View.VISIBLE
    }

    /** Pole kodu w barwach bieżącego motywu i czcionce edytora – jak w edytorze plików. */
    protected fun codeBox(v: TextView) {
        val (face, size) = ThemeCard.editorFont(this)
        v.tag = AppUi.KEEP_FONT   // AppUi.applyFont zostawia czcionkę edytora
        v.typeface = face
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        v.setTextColor(theme.getColor(0))
        v.setPadding(dp(12), dp(10), dp(12), dp(10))
        v.background = GradientDrawable().apply {
            cornerRadius = AppUi.radius(this@SnippetEditActivity)
            setColor(theme.getBackground())
            setStroke(dp(1), AppUi.DIVIDER)
        }
    }

    private fun message(i: BlockSyntax.Issue): String = i.arg?.let { t(i.key, it) } ?: t(i.key)

    protected fun vars(): List<String> = CodeBlocks.pattern(keyEdit.text.toString().trim())?.names ?: emptyList()

    /** Język kolorowania treści: tryb snippetu (rodzaj „blok kodu”); skrót Emmet – tylko znaczniki pól. */
    protected fun language(): String? = if (selectedKind() == SnippetData.KIND_TEXT) selectedMode() else null

    protected fun accent() = Ui.color(this, "accent_primary")

    protected fun scheduleHighlight() {
        handler.removeCallbacks(highlightRun)
        if (bodyEdit.length() < 2000) highlightNow() else handler.postDelayed(highlightRun, 200)
    }

    private fun highlightNow() {
        BlockHighlighter.apply(this, bodyEdit.text, language(), theme, vars(), issues, accent(), ERROR_MARK)
        TabWidth.typed(bodyEdit, Indents.size(Prefs.of(this)))
    }

    /** Brak treści do pokazania: karta podglądu zostaje (pusta), żeby układ nie skakał. */
    protected fun hidePreview() = showPreview("", selectedMode(), emptyList())

    /** Podgląd bez pustych linii na początku i końcu (pozycje pól przesunięte razem z tekstem). */
    protected fun showPreview(raw: String, mode: String, rawFields: List<IntArray>) {
        val u = BlockSyntax.unmark(raw, rawFields)
        var from = 0
        while (true) { val nl = u.text.indexOf('\n', from); if (nl >= 0 && u.text.substring(from, nl).isBlank()) from = nl + 1 else break }
        val trimmed = u.text.substring(from).trimEnd()
        val shift = { r: IntArray -> intArrayOf((r[0] - from).coerceAtLeast(0), (r[1] - from).coerceIn(0, trimmed.length)) }
        val span = SpannableStringBuilder(trimmed.ifEmpty { " " })
        BlockHighlighter.apply(this, span, mode, theme, emptyList(), emptyList(), accent(), ERROR_MARK, fields = false,
            ranges = u.fields.map(shift), varRanges = u.vars.map(shift))
        previewLabel.visibility = View.VISIBLE
        previewScroll.visibility = View.VISIBLE
        previewCard.bindCode(theme, span)
    }

    /** Zmiana treści/ustawień unieważnia potwierdzenie „Zapisz mimo to”. */
    protected fun resetConfirm() {
        if (!confirmedLint) return
        confirmedLint = false
        saveButton.text = t("save")
    }

    protected fun groupValue() = SnippetText.groupValue(this, groupEdit.text.toString())

    private fun signature() = selectedMode() + "\u0000" + selectedKind() + "\u0000" + groupValue() +
        "\u0000" + keyEdit.text.toString().trim() + "\u0000" + bodyEdit.text.toString()

    private fun save() {
        val mode = selectedMode()
        val kind = selectedKind()
        val key = keyEdit.text.toString().trim()
        val body = bodyEdit.text.toString().replace("\r\n", "\n").replace('\r', '\n')
        val group = groupValue()
        SnippetData.validateShortcut(key)?.let { keyEdit.error = t(it); keyEdit.requestFocus(); return }
        SnippetData.validateBody(body, kind)?.let { bodyEdit.error = t(it); bodyEdit.requestFocus(); return }
        SnippetData.validateGroup(group)?.let { groupEdit.error = t(it); groupEdit.requestFocus(); return }
        updateIssues()
        if (issues.isNotEmpty() && !confirmedLint) {
            confirmedLint = true
            saveButton.text = t("save_anyway")
            toast(t("lint_review"))
            return
        }
        val sameSlot = origKey != null && mode == origMode && key == origKey
        val now = SnippetsEngine.layers(this)
        if (now.effective[mode, key] != null && !sameSlot) {
            keyEdit.error = now.origin(mode, key)?.let { t("err_dup_extension", it.name) } ?: t("err_dup")
            keyEdit.requestFocus(); return
        }
        val old = origKey
        try {
            val e = SnippetsEngine.edit(this, if (old == null || sameSlot) null else SnippetLayers.Move(origMode, old, mode, key)) {
                if (old != null) it.remove(origMode, old)
                it.put(mode, key, body, group, kind)
            }
            if (e.rejected.isNotEmpty()) { bodyEdit.error = t("readonly_kept"); return }
        } catch (e: IOException) {
            bodyEdit.error = t(e.message ?: "err_save"); return
        }
        toast(t("saved"))
        finish()
    }

    private fun delete() {
        val key = origKey ?: return
        try {
            if (SnippetsEngine.edit(this) { it.remove(origMode, key) }.rejected.isNotEmpty()) {
                toast(t("readonly_kept")); return
            }
        } catch (e: IOException) {
            toast(t(e.message ?: "err_save")); return
        }
        toast(SnippetText.deleted(this, origMode, key))
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(highlightRun)
        super.onDestroy()
    }

    protected companion object {
        private const val STATE = "form"
        private const val WARNING = 0xFFC25E00.toInt()
        /** Tło zakresów z błędami w treści (czerwień z przezroczystością – czytelna na jasnym i ciemnym motywie). */
        const val ERROR_MARK = 0x66E53935
        const val MAX_EXAMPLE = 128
    }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        if (signature() != initialSignature && !warnedDiscard) {
            warnedDiscard = true
            toast(t("discard_hint"))
            return
        }
        @Suppress("DEPRECATION") super.onBackPressed()
    }
}
