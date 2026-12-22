package com.code.ide.emmet

import com.code.ide.syntax.CompiledXml
import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.util.TypedValue
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeCard
import org.json.JSONObject
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.util.Locale
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui

/**
 * Wspólny formularz snippetu: język, grupa, skrót, treść, podgląd w karcie motywu, przyciski na dole, zapis/usuwanie,
 * ostrzeżenia i kolorowanie treści. Rodzaj wybiera się na liście snippetów, a każdy ma własną aktywność:
 * [EmmetSnippetEditActivity] (skrót Emmet, podgląd z silnika) i [CodeBlockEditActivity] (blok kodu, podgląd z szablonu).
 * Wpis z pluginu ma na górze jego nazwę i zapisuje się w stanie pluginu; tylko do odczytu – ten sam układ bez zapisu i usuwania.
 * Extras: mode, shortcut (null = nowy), group.
 */
abstract class SnippetEditActivity : Activity() {
    /** true = blok kodu, false = skrót Emmet. */
    protected abstract val isBlock: Boolean

    /** Języki do wyboru (pierwszy element listy = „*” tylko dla bloków). */
    protected abstract fun languageList(current: String): List<String>

    /** Podgląd i ostrzeżenia zależne od rodzaju; wywoływane po każdej zmianie treści/języka. */
    protected abstract fun refreshPreview(mode: String)

    /** Przyciski wstawiania pól: (napis, wstawiany tekst). */
    protected abstract fun inserts(mode: String): List<Pair<String, String>>
    /** Krótki opis „co i jak” pod polem treści (klucz napisu snip_*). */
    protected abstract fun howtoKey(mode: String): String

    protected abstract val addTitleKey: String
    /** Tytuł edycji istniejącego wpisu i przycisk usuwania (snippet / blok). */
    protected open val editTitleKey = "edit"
    protected open val deleteKey = "delete"

    /** Silnik Emmet nie rozwinął skrótu (ostrzeżenie przy treści); blok kodu: zawsze false. */
    protected open val engineFailed: Boolean get() = false

    protected lateinit var data: SnippetData
    protected lateinit var origMode: String
    protected var origKey: String? = null
    private lateinit var languages: List<String>
    private lateinit var spinner: Spinner
    protected lateinit var groupEdit: AutoCompleteTextView
    private lateinit var groupAdapter: ArrayAdapter<String>
    protected lateinit var keyEdit: EditText
    protected lateinit var bodyEdit: EditText
    private lateinit var chips: LinearLayout
    private lateinit var howto: TextView
    private lateinit var warnText: TextView
    protected lateinit var previewLabel: TextView
    protected lateinit var previewCard: ThemeCard
    protected lateinit var previewScroll: View
    private var deleteButton: Button? = null
    private lateinit var saveButton: Button
    private var readonly = false
    protected lateinit var theme: Theme
    protected val handler = com.code.ide.ui.Ui.main
    private val highlightRun = Runnable { highlightNow() }
    private var issues: List<BlockSyntax.Issue> = emptyList()
    private var confirmedLint = false
    private var initialSignature = ""
    private var warnedDiscard = false
    private var armedDelete = false

    protected fun t(key: String) = SnippetText.t(this, key)
    protected fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // wstecz zawsze przez onBackPressed (panel/podgląd/niezapisane zmiany) – też przy przewidywanym geście
        com.code.ide.ui.BackHook(this) { @Suppress("DEPRECATION") onBackPressed() }.set(true)
        val layers = EmmetSnippets.layers(this)
        data = layers.effective   // tylko do odczytu; zapis na świeżych danych (EmmetSnippets.edit)
        val m = intent.getStringExtra("mode")
        origMode = if (SnippetData.isLanguage(m) && (isBlock || SnippetData.isMode(m))) m!! else if (isBlock) SnippetData.ALL else "html"
        origKey = intent.getStringExtra("shortcut")
        val existing = origKey?.let { data[origMode, it] }
        if (existing == null) origKey = null
        readonly = existing?.readonly == true
        title = t(if (readonly) "readonly" else if (existing != null) editTitleKey else addTitleKey)
        AppUi.homeBar(this)

        val secondary = Ui.appColor(this, "text_secondary", Ui.secondary(this))
        theme = Theme.current(this)
        val p = dp(16)
        val gap = dp(14)
        val screenBg = AppUi.screenBackground(this)
        val (editorFace, editorSize) = ThemeCard.editorFont(this)
        EmmetBridge.warm(this)   // silnik Emmet startuje od razu – podgląd skrótu nie czeka na pierwsze użycie
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(p, p, p, p) }
        fun add(v: View, top: Int = gap) = box.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = top })

        val plugin = origKey?.let { layers.origin(origMode, it) }
        if (plugin != null) add(Ui.text(this, SnippetText.f(this, if (readonly) "from_plugin" else "from_plugin_edit", plugin.name), 13f, false, secondary), 0)

        languages = languageList(origMode)
        spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, languages.map { SnippetText.language(this, it) })
            .apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        spinner.setSelection(languages.indexOf(origMode).coerceAtLeast(0))
        spinner.background = null   // bez własnej kreski i wcięcia – ramka z etykietą jak w polach
        spinner.setPadding(dp(4), 0, 0, 0)
        // język i grupa obok siebie
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(AppUi.labeledBox(spinner, t("language"), screenBg), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        groupEdit = AutoCompleteTextView(this).apply {
            setSingleLine()
            hint = t("group_label")
            threshold = 0
            filters = arrayOf(android.text.InputFilter.LengthFilter(SnippetData.MAX_GROUP_INPUT))
            setOnClickListener { showDropDown() }
        }
        groupAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, ArrayList())
        groupEdit.setAdapter(groupAdapter)
        groupEdit.setText(existing?.group ?: intent.getStringExtra("group") ?: "")
        top.addView(AppUi.labeled(groupEdit, background = screenBg).also { groupEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, editorSize) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) })
        add(top, if (plugin != null) gap else 0)

        keyEdit = EditText(this).apply {
            setSingleLine()
            hint = t("shortcut_label")
            setText(origKey ?: "")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        add(AppUi.labeled(keyEdit, background = screenBg).also {
            keyEdit.tag = AppUi.KEEP_FONT; keyEdit.typeface = editorFace; keyEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, editorSize)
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

        warnText = Ui.text(this, t("warn_fields"), 13f, false, Ui.appColor(this, "warning", -0x3da200)).apply { visibility = View.GONE }
        add(warnText, dp(10))
        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        add(chips, dp(10))
        howto = Ui.text(this, "", 13f, false, secondary)
        add(howto, dp(6))
        previewLabel = Ui.text(this, t("preview"), 13f, true, secondary)
        add(previewLabel, gap + dp(6))
        // podgląd w tej samej karcie co podgląd motywu; wysokość ograniczona, dłuższy wynik przewijany
        previewCard = ThemeCard(this)
        previewScroll = com.code.ide.ui.MaxHeightScroll(this, 220).apply { addView(previewCard) }
        add(previewScroll, dp(6))

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(p, dp(6), p, dp(6))
            setBackgroundColor(screenBg)
            isBaselineAligned = false   // BTN1d: przyciski w jednej linii (wyrównanie do linii bazowej przesuwało „Usuń”)
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val weight = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(6); marginEnd = dp(6) } }
        // BTN1e: kolejność jak w oknach i edytorze motywu – Anuluj, (Usuń), główny po prawej
        bar.addView(Ui.button(this, t("cancel"), AppUi.BTN_OUTLINED) { finish() }, weight())
        if (existing != null) {
            deleteButton = Ui.button(this, t(deleteKey), AppUi.BTN_DESTRUCTIVE) { delete() }
            bar.addView(deleteButton, weight())
        }
        saveButton = Ui.button(this, t("save"), AppUi.BTN_PRIMARY) { save() }
        bar.addView(saveButton, weight())

        if (readonly) {
            spinner.isEnabled = false
            for (v in listOf(groupEdit, keyEdit, bodyEdit)) {
                v.keyListener = null
                v.setOnClickListener(null)
                v.setTextIsSelectable(true)   // kopiowanie działa, klawiatura się nie otwiera
            }
        }

        val scroll = ScrollView(this).apply { isFillViewport = true; addView(box) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            if (readonly) return@apply   // podgląd bez paska przycisków
            addView(View(this@SnippetEditActivity).apply { setBackgroundColor(AppUi.DIVIDER) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
            addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))   // przyciski na dole ekranu
        }
        setContentView(root)
        AppUi.applyFont(root)

        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, position: Int, id: Long) { resetConfirm(); refreshGroups(); refresh() }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        refreshGroups()
        refresh()
        initialSignature = signature()
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                warnedDiscard = false
                resetConfirm()
                refresh()
            }
        }
        keyEdit.addTextChangedListener(watcher)
        bodyEdit.addTextChangedListener(watcher)
    }

    /** Podgląd wpisu, którego już nie ma (plugin wyłączony albo usunięty), się zamyka; zaczęta edycja zostaje i zapisze się jako własna. */
    override fun onResume() {
        super.onResume()
        if (readonly && EmmetSnippets.layers(this).effective[origMode, origKey ?: ""]?.readonly != true) finish()
    }

    protected fun selectedMode(): String = languages[spinner.selectedItemPosition.coerceIn(0, languages.size - 1)]

    protected fun selectedKind(): String = if (isBlock) SnippetData.KIND_TEXT else SnippetData.KIND_EMMET

    private fun refreshGroups() {
        groupAdapter.clear()
        groupAdapter.addAll(data.groupNames(selectedMode(), selectedKind()))
        groupAdapter.notifyDataSetChanged()
    }

    /** Przyciski wstawiania, podpowiedzi, ostrzeżenia i podgląd zależne od języka i treści. */
    protected fun refresh() {
        val mode = selectedMode()
        chips.removeAllViews()
        for ((label, value) in inserts(mode)) chips.addView(Ui.button(this, label) { insert(value) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        chips.visibility = if (chips.childCount == 0) View.GONE else View.VISIBLE
        howto.text = t(howtoKey(mode))
        howto.visibility = if (readonly) View.GONE else View.VISIBLE
        bodyEdit.hint = t(if (isBlock) "body_block" else "body")
        updateIssues()
        scheduleHighlight()
        refreshPreview(mode)
    }

    /** Ostrzeżenia z [BlockSyntax.lint] (i z podglądu silnika Emmet) pod polem treści. */
    protected fun updateIssues() {
        issues = if (readonly) emptyList() else BlockSyntax.lint(bodyEdit.text.toString(), keyEdit.text.toString(), selectedKind(), selectedMode()) +
            (if (engineFailed) listOf(BlockSyntax.Issue("lint_emmet_fail")) else emptyList())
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

    private fun message(i: BlockSyntax.Issue): String = i.arg?.let { SnippetText.f(this, i.key, it) } ?: t(i.key)

    protected fun vars(): List<String> = CodeBlocks.pattern(keyEdit.text.toString().trim())?.names ?: emptyList()

    /** Język kolorowania treści: tryb snippetu (rodzaj „blok kodu”); skrót Emmet – tylko znaczniki pól. */
    protected fun language(): String? = if (selectedKind() == SnippetData.KIND_TEXT) selectedMode() else null

    protected fun accent() = Ui.appColor(this, "accent_primary", Ui.accent(this))

    protected fun scheduleHighlight() {
        handler.removeCallbacks(highlightRun)
        if (bodyEdit.length() < 2000) highlightNow() else handler.postDelayed(highlightRun, 200)
    }

    private fun highlightNow() {
        BlockHighlighter.apply(this, bodyEdit.text, language(), theme, vars(), issues, accent(), ERROR_MARK)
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

    private fun insert(value: String) {
        val a = maxOf(0, bodyEdit.selectionStart)
        val b = maxOf(0, bodyEdit.selectionEnd)
        bodyEdit.text.replace(minOf(a, b), maxOf(a, b), value)
        bodyEdit.requestFocus()
    }

    private fun signature() = selectedMode() + "\u0000" + selectedKind() + "\u0000" + SnippetData.cleanGroup(groupEdit.text.toString()) +
        "\u0000" + keyEdit.text.toString().trim() + "\u0000" + bodyEdit.text.toString()

    private fun save() {
        val mode = selectedMode()
        val kind = selectedKind()
        val key = keyEdit.text.toString().trim()
        val body = bodyEdit.text.toString().replace("\r\n", "\n").replace('\r', '\n')
        val group = SnippetData.cleanGroup(groupEdit.text.toString())
        SnippetData.validateShortcut(key)?.let { keyEdit.error = t(it); keyEdit.requestFocus(); return }
        SnippetData.validateBody(body, kind)?.let { bodyEdit.error = t(it); bodyEdit.requestFocus(); return }
        SnippetData.validateGroup(group)?.let { groupEdit.error = t(it); groupEdit.requestFocus(); return }
        updateIssues()
        if (issues.isNotEmpty() && !confirmedLint) {
            confirmedLint = true
            saveButton.text = t("save_anyway")
            Toast.makeText(this, t("lint_review"), Toast.LENGTH_LONG).show()
            return
        }
        val sameSlot = origKey != null && mode == origMode && key == origKey
        val now = EmmetSnippets.layers(this)
        if (now.effective[mode, key] != null && !sameSlot) {
            keyEdit.error = now.origin(mode, key)?.let { SnippetText.f(this, "err_dup_plugin", it.name) } ?: t("err_dup")
            keyEdit.requestFocus(); return
        }
        val old = origKey
        try {
            val e = EmmetSnippets.edit(this, if (old == null || sameSlot) null else SnippetLayers.Move(origMode, old, mode, key)) {
                if (old != null) it.remove(origMode, old)
                it.put(mode, key, body, group, kind)
            }
            if (e.rejected.isNotEmpty()) { bodyEdit.error = t("readonly_kept"); return }
        } catch (e: IOException) {
            bodyEdit.error = t(e.message ?: "err_save"); return
        }
        Toast.makeText(this, t("saved"), Toast.LENGTH_SHORT).show()
        finish()
    }

    /** Dwa dotknięcia zamiast okna potwierdzenia. */
    private fun delete() {
        val key = origKey ?: return
        if (!armedDelete) {
            armedDelete = true
            deleteButton?.text = t("delete_again")
            return
        }
        try {
            if (EmmetSnippets.edit(this) { it.remove(origMode, key) }.rejected.isNotEmpty()) {
                Toast.makeText(this, t("readonly_kept"), Toast.LENGTH_LONG).show(); return
            }
        } catch (e: IOException) {
            Toast.makeText(this, t(e.message ?: "err_save"), Toast.LENGTH_LONG).show(); return
        }
        Toast.makeText(this, SnippetText.deleted(this, origMode, key), Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(highlightRun)
        super.onDestroy()
    }

    protected companion object {
        /** Tło zakresów z błędami w treści (czerwień z przezroczystością – czytelna na jasnym i ciemnym motywie). */
        const val ERROR_MARK = 0x66E53935
    }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        if (signature() != initialSignature && !warnedDiscard) {
            warnedDiscard = true
            Toast.makeText(this, t("discard_hint"), Toast.LENGTH_SHORT).show()
            return
        }
        @Suppress("DEPRECATION") super.onBackPressed()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> @Suppress("DEPRECATION") onBackPressed()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }
}
