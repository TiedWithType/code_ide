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
import android.widget.RadioButton
import android.widget.RadioGroup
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
    private lateinit var kindGroup: RadioGroup
    private lateinit var kindEmmet: RadioButton
    private lateinit var kindText: RadioButton
    private lateinit var groupEdit: AutoCompleteTextView
    private lateinit var groupAdapter: ArrayAdapter<String>
    private lateinit var keyEdit: EditText
    private lateinit var bodyEdit: EditText
    private lateinit var chips: LinearLayout
    private lateinit var helpText: TextView
    private lateinit var warnText: TextView
    private lateinit var previewLabel: TextView
    private lateinit var previewText: TextView
    private var deleteButton: Button? = null
    private lateinit var saveButton: Button
    private lateinit var theme: Theme
    private val handler = Handler(Looper.getMainLooper())
    private val highlightRun = Runnable { highlightNow() }
    private val previewRun = Runnable { runEmmetPreview() }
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
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(p, p, p, p) }

        box.addView(Ui.text(this, t("language"), 13f, true, secondary))
        languages = languageList(origMode)
        spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, languages.map { SnippetText.language(this, it) })
            .apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        spinner.setSelection(languages.indexOf(origMode).coerceAtLeast(0))
        box.addView(spinner)

        kindGroup = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        kindEmmet = RadioButton(this).apply { id = View.generateViewId(); text = t("kind_emmet") }
        kindText = RadioButton(this).apply { id = View.generateViewId(); text = t("kind_text") }
        kindGroup.addView(kindEmmet)
        kindGroup.addView(kindText)
        (if (kind == SnippetData.KIND_TEXT) kindText else kindEmmet).isChecked = true
        box.addView(kindGroup)

        groupEdit = AutoCompleteTextView(this).apply {
            setSingleLine()
            hint = t("group")
            threshold = 0
            setOnClickListener { showDropDown() }
        }
        groupAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, ArrayList())
        groupEdit.setAdapter(groupAdapter)
        groupEdit.setText(existing?.group ?: intent.getStringExtra("group") ?: "")
        box.addView(com.code.ide.ui.AppUi.labeled(groupEdit, background = com.code.ide.ui.AppUi.screenBackground(this)))

        keyEdit = EditText(this).apply {
            setSingleLine()
            hint = t("shortcut")
            setText(origKey ?: "")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        box.addView(com.code.ide.ui.AppUi.labeled(keyEdit, background = com.code.ide.ui.AppUi.screenBackground(this)))

        bodyEdit = EditText(this).apply {
            minLines = 6
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setHorizontallyScrolling(false)
            setText(existing?.body ?: "")
        }
        codeBox(bodyEdit)
        bodyEdit.setHintTextColor((theme.getColor(0) and 0x00FFFFFF) or 0x66000000)
        box.addView(bodyEdit)

        warnText = Ui.text(this, t("warn_fields"), 13f, false, Ui.appColor(this, "warning", -0x3da200)).apply { visibility = View.GONE }
        box.addView(warnText)
        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        box.addView(chips)
        helpText = Ui.text(this, "", 13f, false, secondary)
        box.addView(helpText)
        previewLabel = Ui.text(this, t("preview"), 13f, true, secondary).apply { setPadding(0, dp(12), 0, dp(4)) }
        box.addView(previewLabel)
        previewText = Ui.text(this, "", 13f, false, Ui.appColor(this, "text_primary", Ui.primary(this)))
        codeBox(previewText)
        box.addView(previewText)

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, p, 0, 0) }
        val weight = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        saveButton = Ui.button(this, t("save")) { save() }
        actions.addView(saveButton, weight())
        if (existing != null) {
            deleteButton = Ui.button(this, t("delete")) { delete() }
            actions.addView(deleteButton, weight())
        }
        actions.addView(Ui.button(this, t("cancel")) { finish() }, weight())
        box.addView(actions)

        val scroll = ScrollView(this).apply { isFillViewport = true; addView(box) }
        setContentView(scroll)
        AppUi.applyFont(scroll)

        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, position: Int, id: Long) { resetConfirm(); refreshGroups(); refresh() }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        kindGroup.setOnCheckedChangeListener { _, _ -> resetConfirm(); refresh() }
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
        if (!SnippetData.isMode(selectedMode()) || kindText.isChecked) SnippetData.KIND_TEXT else SnippetData.KIND_EMMET

    private fun refreshGroups() {
        groupAdapter.clear()
        groupAdapter.addAll(data.groupNames(selectedMode()))
        groupAdapter.notifyDataSetChanged()
    }

    /** Rodzaj, przyciski wstawiania, podpowiedź, ostrzeżenie i podgląd zależne od języka i treści. */
    private fun refresh() {
        val mode = selectedMode()
        val emmetMode = SnippetData.isMode(mode)
        kindGroup.visibility = if (emmetMode) View.VISIBLE else View.GONE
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
        previewLabel.visibility = if (body.isNotEmpty()) View.VISIBLE else View.GONE
        previewText.visibility = previewLabel.visibility
        if (body.isEmpty()) return
        val r = CodeBlocks.render(body, "", "    ")
        showPreview(r.text, mode, r.fields + r.mirrors.flatten())
    }

    private fun showPreview(raw: String, mode: String, rawFields: List<IntArray>) {
        val u = BlockSyntax.unmark(raw, rawFields)
        val span = SpannableStringBuilder(u.text.ifEmpty { " " })
        BlockHighlighter.apply(this, span, mode, theme, emptyList(), emptyList(), accent(), ERROR_MARK, fields = false, ranges = u.fields, varRanges = u.vars)
        previewLabel.visibility = View.VISIBLE
        previewText.visibility = View.VISIBLE
        previewText.text = span
    }

    private fun scheduleEmmetPreview() {
        handler.removeCallbacks(previewRun)
        handler.postDelayed(previewRun, 250)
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
            previewLabel.visibility = View.GONE; previewText.visibility = View.GONE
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
                v == null -> { previewLabel.visibility = View.GONE; previewText.visibility = View.GONE; setEmmetFail(false) }   // silnik niedostępny
                v.optBoolean("ok") -> {
                    val fields = ArrayList<IntArray>()
                    v.optJSONArray("fields")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { fields.add(intArrayOf(it.optInt("start"), it.optInt("end"))) } }
                    showPreview(v.optString("text"), mode, fields)
                    setEmmetFail(false)
                }
                else -> { previewLabel.visibility = View.GONE; previewText.visibility = View.GONE; setEmmetFail(true) }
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
