package com.code.ide.emmet

import com.code.ide.syntax.CompiledXml
import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
 * Formularz snippetu: język (tryby Emmet, „Wszystkie języki” albo dowolny tryb składni), rodzaj
 * (skrót Emmet / blok kodu), grupa, skrót i treść; dla bloków kodu podgląd rozwinięcia z polami.
 * Extras: mode, shortcut (null = nowy), group, kind.
 */
class EmmetSnippetEditActivity : Activity() {
    private lateinit var data: SnippetData
    private lateinit var origMode: String
    private var origKey: String? = null
    private lateinit var languages: List<String>
    private lateinit var spinner: Spinner
    private lateinit var kindEmmet: TextView
    private lateinit var kindText: TextView
    private lateinit var kindRow: LinearLayout
    private var kindIsText = false
    private lateinit var groupEdit: AutoCompleteTextView
    private lateinit var groupAdapter: ArrayAdapter<String>
    private lateinit var keyEdit: EditText
    private lateinit var bodyEdit: EditText
    private lateinit var chips: LinearLayout
    private lateinit var helpText: TextView
    private lateinit var warnText: TextView
    private lateinit var previewLabel: TextView
    private lateinit var previewCard: ThemeCard
    private lateinit var previewScroll: View
    private var deleteButton: Button? = null
    private lateinit var saveButton: Button
    private lateinit var theme: Theme
    private val handler = Handler(Looper.getMainLooper())
    private val highlightRun = Runnable { highlightNow() }
    private val previewRun = Runnable { runEmmetPreview() }
    private var firstPreview = true
    private var issues: List<BlockSyntax.Issue> = emptyList()
    private var emmetFail = false
    private var previewSeq = 0
    private var confirmedLint = false
    private var initialSignature = ""
    private var warnedDiscard = false
    private var armedDelete = false

    private fun t(key: String) = SnippetText.t(this, key)
    private fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // wstecz zawsze przez onBackPressed (panel/podgląd/niezapisane zmiany) – też przy przewidywanym geście
        com.code.ide.ui.BackHook(this) { @Suppress("DEPRECATION") onBackPressed() }.set(true)
        data = EmmetSnippets.load(this).copy()
        val m = intent.getStringExtra("mode")
        origMode = if (SnippetData.isLanguage(m)) m!! else "html"
        origKey = intent.getStringExtra("shortcut")
        val existing = origKey?.let { data[origMode, it] }
        if (existing == null) origKey = null
        val kind = existing?.kind ?: intent.getStringExtra("kind") ?: SnippetData.defaultKind(origMode)
        title = t(if (existing != null) "edit" else "add")
        actionBar?.setDisplayHomeAsUpEnabled(true)

        val secondary = Ui.appColor(this, "text_secondary", Ui.secondary(this))
        theme = Theme.getTheme(android.preference.PreferenceManager.getDefaultSharedPreferences(this)
            .getString("themePrefId", "0")?.toIntOrNull() ?: 0, this)
        val p = dp(16)
        val gap = dp(14)
        val screenBg = AppUi.screenBackground(this)
        val (editorFace, editorSize) = ThemeCard.editorFont(this)
        EmmetBridge.warm(this)   // silnik Emmet startuje od razu – podgląd skrótu nie czeka na pierwsze użycie
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(p, p, p, p) }
        fun add(v: View, top: Int = gap) = box.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = top })

        languages = languageList(origMode)
        spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, languages.map { SnippetText.language(this, it) })
            .apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        spinner.setSelection(languages.indexOf(origMode).coerceAtLeast(0))
        spinner.background = null   // bez własnej kreski i wcięcia – ramka z etykietą jak w polach
        spinner.setPadding(dp(4), 0, 0, 0)
        add(AppUi.labeledBox(spinner, t("language"), screenBg), 0)

        // rodzaj jako dwie karty obok siebie (zaznaczona: obwódka i tło w kolorze akcentu)
        kindEmmet = kindCard(t("kind_emmet")) { setKind(false) }
        kindText = kindCard(t("kind_text")) { setKind(true) }
        kindRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(kindEmmet, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) })
            addView(kindText, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(6) })
        }
        kindIsText = kind == SnippetData.KIND_TEXT
        styleKinds()
        add(kindRow)

        groupEdit = AutoCompleteTextView(this).apply {
            setSingleLine()
            hint = t("group")
            threshold = 0
            setOnClickListener { showDropDown() }
        }
        groupAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, ArrayList())
        groupEdit.setAdapter(groupAdapter)
        groupEdit.setText(existing?.group ?: intent.getStringExtra("group") ?: "")
        add(AppUi.labeled(groupEdit, background = screenBg).also { groupEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, editorSize) })

        keyEdit = EditText(this).apply {
            setSingleLine()
            hint = t("shortcut")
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
        helpText = Ui.text(this, "", 13f, false, secondary)
        add(helpText, dp(6))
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
        }
        val weight = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        saveButton = Ui.button(this, t("save")) { save() }.apply { setTextColor(accent()) }
        bar.addView(saveButton, weight())
        if (existing != null) {
            deleteButton = Ui.button(this, t("delete")) { delete() }.apply { setTextColor(AppUi.ERROR) }   // jak „Nie zapisuj”
            bar.addView(deleteButton, weight())
        }
        bar.addView(Ui.button(this, t("cancel")) { finish() }.apply { setTextColor(accent()) }, weight())

        val scroll = ScrollView(this).apply { isFillViewport = true; addView(box) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(View(this@EmmetSnippetEditActivity).apply { setBackgroundColor(0x33808080) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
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

    /** Karta rodzaju snippetu: zaokrąglona ramka, zaznaczona w kolorze akcentu (obwódka 2 dp i lekkie tło). */
    private fun kindCard(label: String, click: () -> Unit) = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        isClickable = true
        setOnClickListener { click() }
    }

    private fun styleKinds() {
        val accent = accent()
        val line = Ui.appColor(this, "text_secondary", Ui.secondary(this))
        val plain = Ui.appColor(this, "text_primary", Ui.primary(this))
        fun style(v: TextView, on: Boolean) {
            v.background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(if (on) (accent and 0x00FFFFFF) or 0x33000000 else 0)
                setStroke(dp(if (on) 2 else 1), if (on) accent else line)
            }
            v.setTextColor(if (on) accent else plain)
            v.isSelected = on
        }
        style(kindEmmet, !kindIsText); style(kindText, kindIsText)
    }

    private fun setKind(text: Boolean) {
        if (kindIsText == text) return
        kindIsText = text
        styleKinds(); resetConfirm(); refresh()
    }

    /** „*”, tryby Emmet, potem tryby składni z katalogu edytora (małymi literami). */
    private fun languageList(current: String): List<String> {
        val out = ArrayList<String>()
        out.add(SnippetData.ALL)
        out.addAll(SnippetData.MODES)
        val others = sortedSetOf<String>()
        try {
            val catalog = CompiledXml.assetText(assets.open("syntax/modes/catalog"))
            Regex("<MODE\\s+NAME=\"([^\"]+)\"").findAll(catalog).forEach {
                val name = it.groupValues[1].lowercase(Locale.ROOT)
                if (!name.startsWith("common") && SnippetData.isLanguage(name) && !SnippetData.isMode(name)) others.add(name)
            }
        } catch (e: Exception) {
        }
        others.addAll(data.snippets.keys.filter { it != SnippetData.ALL && !SnippetData.isMode(it) })
        if (current != SnippetData.ALL && !SnippetData.isMode(current)) others.add(current)
        out.addAll(others)
        return out
    }

    private fun selectedMode(): String = languages[spinner.selectedItemPosition.coerceIn(0, languages.size - 1)]

    private fun selectedKind(): String =
        if (!SnippetData.isMode(selectedMode()) || kindIsText) SnippetData.KIND_TEXT else SnippetData.KIND_EMMET

    private fun refreshGroups() {
        groupAdapter.clear()
        groupAdapter.addAll(data.groupNames(selectedMode()))
        groupAdapter.notifyDataSetChanged()
    }

    /** Rodzaj, przyciski wstawiania, podpowiedź, ostrzeżenie i podgląd zależne od języka i treści. */
    private fun refresh() {
        val mode = selectedMode()
        val emmetMode = SnippetData.isMode(mode)
        kindRow.visibility = if (emmetMode) View.VISIBLE else View.GONE
        val kind = selectedKind()
        val text = kind == SnippetData.KIND_TEXT
        val field = t("field_word")
        chips.removeAllViews()
        val inserts = when {
            text -> listOf("\${1:$field}" to "\${1:$field}", "\${0}" to "\${0}", "Tab ⇥" to "\t")
            SnippetData.isMarkup(mode) -> listOf("{\${1:$field}}" to "{\${1:$field}}", "{\${0}}" to "{\${0}}")
            else -> listOf("\${1:$field}" to "\${1:$field}", "\${0}" to "\${0}")
        }
        for ((label, value) in inserts) chips.addView(Ui.button(this, label) { insert(value) }.apply {
            typeface = Typeface.MONOSPACE
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        keyEdit.hint = t(if (text) "shortcut_block" else "shortcut")
        bodyEdit.hint = t(if (text) "body_block" else "body")
        helpText.text = t(when {
            text -> "field_help_block"
            SnippetData.isMarkup(mode) -> "field_help_markup"
            else -> "field_help_style"
        })
        updateIssues()
        scheduleHighlight()
        if (text) textPreview(bodyEdit.text.toString(), mode) else scheduleEmmetPreview()
    }

    /** Ostrzeżenia z [BlockSyntax.lint] (i z podglądu silnika Emmet) pod polem treści. */
    private fun updateIssues() {
        issues = BlockSyntax.lint(bodyEdit.text.toString(), keyEdit.text.toString(), selectedKind(), selectedMode()) +
            (if (emmetFail && selectedKind() != SnippetData.KIND_TEXT) listOf(BlockSyntax.Issue("lint_emmet_fail")) else emptyList())
        warnText.text = issues.joinToString("\n") { message(it) }
        warnText.visibility = if (issues.isEmpty()) View.GONE else View.VISIBLE
    }

    /** Pole kodu w barwach bieżącego motywu i czcionce edytora – jak w edytorze plików. */
    private fun codeBox(v: TextView) {
        val (face, size) = ThemeCard.editorFont(this)
        v.tag = AppUi.KEEP_FONT   // AppUi.applyFont zostawia czcionkę edytora
        v.typeface = face
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        v.setTextColor(theme.getColor(0))
        v.setPadding(dp(12), dp(10), dp(12), dp(10))
        v.background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(theme.getBackground())
            setStroke(dp(1), 0x33808080)
        }
    }

    private fun message(i: BlockSyntax.Issue): String = i.arg?.let { SnippetText.f(this, i.key, it) } ?: t(i.key)

    private fun vars(): List<String> = CodeBlocks.pattern(keyEdit.text.toString().trim())?.names ?: emptyList()

    /** Język kolorowania treści: tryb snippetu (rodzaj „blok kodu”); skrót Emmet – tylko znaczniki pól. */
    private fun language(): String? = if (selectedKind() == SnippetData.KIND_TEXT) selectedMode() else null

    private fun accent() = Ui.appColor(this, "accent_primary", Ui.accent(this))

    private fun scheduleHighlight() {
        handler.removeCallbacks(highlightRun)
        if (bodyEdit.length() < 2000) highlightNow() else handler.postDelayed(highlightRun, 200)
    }

    private fun highlightNow() {
        BlockHighlighter.apply(this, bodyEdit.text, language(), theme, vars(), issues, accent(), ERROR_MARK)
    }

    /** Podgląd bloku kodu: treść z polami wyrenderowana jak w edytorze, kolorowana językiem snippetu. */
    private fun textPreview(raw: String, mode: String) {
        val body = CodeBlocks.pattern(keyEdit.text.toString().trim())?.let { CodeBlocks.bind(raw, it.names, null) } ?: raw
        if (body.isEmpty()) { hidePreview(); return }
        val r = CodeBlocks.render(body, "", "    ")
        showPreview(r.text, mode, r.fields + r.mirrors.flatten())
    }

    private fun hidePreview() {
        previewLabel.visibility = View.GONE
        previewScroll.visibility = View.GONE
    }

    /** Podgląd bez pustych linii na początku i końcu (pozycje pól przesunięte razem z tekstem). */
    private fun showPreview(raw: String, mode: String, rawFields: List<IntArray>) {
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

    private fun scheduleEmmetPreview() {
        handler.removeCallbacks(previewRun)
        handler.postDelayed(previewRun, if (firstPreview) 0L else 120L)
        firstPreview = false
    }

    /**
     * Podgląd skrótu Emmet: silnik rozwija nazwę skrótu (zmienne `<x>` jako ich nazwy) z treścią z formularza, jeszcze
     * niezapisaną. Brak rozwinięcia = ostrzeżenie przed zapisem (skrót nie zadziała albo treść jest niepoprawna).
     */
    private fun runEmmetPreview() {
        val mode = selectedMode()
        val key = keyEdit.text.toString().trim()
        val body = bodyEdit.text.toString().replace("\r\n", "\n").replace('\r', '\n')
        if (selectedKind() == SnippetData.KIND_TEXT || !SnippetData.isMode(mode) || key.isEmpty() || body.isEmpty() ||
            body.length > SnippetData.MAX_BODY || SnippetData.validateShortcut(key) != null) {
            previewSeq++
            hidePreview()
            setEmmetFail(false)
            return
        }
        val seq = ++previewSeq
        val next = data.copy()
        origKey?.let { next.remove(origMode, it) }
        next.put(mode, key, body, SnippetData.cleanGroup(groupEdit.text.toString()), SnippetData.KIND_EMMET)
        val names = CodeBlocks.pattern(key)?.names ?: emptyList()
        val abbr = if (names.isEmpty()) key else CodeBlocks.bind(key, names, names.map { BlockSyntax.VAR_OPEN + it + BlockSyntax.VAR_CLOSE })
        EmmetBridge.preview(this, mode, abbr, next.toEngine()) { result ->
            if (seq != previewSeq || isFinishing || isDestroyed) return@preview
            val v = try { JSONObject(result ?: "null") } catch (e: Exception) { null }
            when {
                v == null -> { hidePreview(); setEmmetFail(false) }   // silnik niedostępny
                v.optBoolean("ok") -> {
                    val fields = ArrayList<IntArray>()
                    v.optJSONArray("fields")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { fields.add(intArrayOf(it.optInt("start"), it.optInt("end"))) } }
                    showPreview(v.optString("text"), mode, fields)
                    setEmmetFail(false)
                }
                else -> { hidePreview(); setEmmetFail(true) }
            }
        }
    }

    private fun setEmmetFail(fail: Boolean) {
        if (fail == emmetFail) return
        emmetFail = fail
        resetConfirm()
        updateIssues()
        scheduleHighlight()
    }

    /** Zmiana treści/ustawień unieważnia potwierdzenie „Zapisz mimo to”. */
    private fun resetConfirm() {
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
        if (data[mode, key] != null && !sameSlot) { keyEdit.error = t("err_dup"); keyEdit.requestFocus(); return }
        val next = data.copy()
        origKey?.let { next.remove(origMode, it) }
        next.put(mode, key, body, group, kind)
        if (group.isNotEmpty()) next.addGroup(mode, group)
        try {
            EmmetSnippets.save(this, next)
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
        val next = data.copy()
        next.remove(origMode, key)
        try {
            EmmetSnippets.save(this, next)
        } catch (e: IOException) {
            Toast.makeText(this, t(e.message ?: "err_save"), Toast.LENGTH_LONG).show(); return
        }
        Toast.makeText(this, t("deleted"), Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        previewSeq++
        super.onDestroy()
    }

    private companion object {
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

    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        menu.add(0, 4, 0, t("help")).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            4 -> EmmetSnippets.openHelp(this, if (selectedKind() == SnippetData.KIND_TEXT) "blocks" else "custom")
            android.R.id.home -> @Suppress("DEPRECATION") onBackPressed()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }
}
