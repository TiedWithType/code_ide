package com.code.ide.theme

import com.code.ide.ui.Ui
import com.code.ide.ui.AppUi
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.util.Locale

/**
 * Edytor motywu (M4d): część ekranu Motywy, nie osobne okno. Podgląd kodu na żywo, tokeny w grupach,
 * kolor wybierany w panelu rozwijanym pod tokenem (odcień, nasycenie, jasność, hex) – bez osobnego okna
 * ColorPickerDialog. Zmienia przekazany obiekt [Theme]; każdą zmianę zgłasza przez [Actions.changed].
 */
class EditTheme(private val context: Context, private val theme: Theme, private val actions: Actions) {

    interface Actions {
        fun changed()
        /** „Eksportuj” (tylko motyw własny). */
        fun export()
        /** Zmiana nazwy w polu edytora (tytuł ekranu). */
        fun renamed(name: CharSequence) {}
    }

    private lateinit var nameEdit: EditText
    private lateinit var authorEdit: EditText

    /** Nazwa i autor z pól edytora (puste = brak). */
    fun name(): String? = if (theme.readonly) theme.name else ThemeIO.clean(nameEdit.text)
    fun author(): String? = if (theme.readonly) theme.author else ThemeIO.clean(authorEdit.text)

    private val swatches = HashMap<Int, View>()   // -1 = tło
    private val hexes = HashMap<Int, TextView>()
    private val rows = HashMap<Int, LinearLayout>()
    private lateinit var preview: ThemeCard
    private var open: Pair<Int, View>? = null
    private var updating = false

    /** Treść edytora (do ScrollView ekranu). */
    val view: View by lazy { build() }

    private fun str(name: String, fallback: String): String {
        val id = context.resources.getIdentifier(name, "string", context.packageName)
        return if (id != 0) context.getString(id) else fallback
    }

    private fun dp(v: Float) = Ui.dp(context, v)

    private fun build(): View {
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
        }
        preview = ThemeCard(context)
        if (theme.readonly) {   // motyw z pluginu tylko do odczytu: podgląd i wybór czcionki na pasku ekranu
            body.addView(preview, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8f) })
            body.addView(TextView(context).apply {
                text = AppUi.text(context, "theme_readonly")
                setTextColor(Ui.secondary(context))
                setPadding(0, dp(12f), 0, 0)
            })
            refresh()
            return body
        }
        fun field(hint: String, value: CharSequence?) = EditText(context).apply {
            this.hint = hint
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            filters = arrayOf(InputFilter.LengthFilter(80))
            setText(value ?: "")
        }
        nameEdit = field(str("theme_name", "Name"), theme.name)
        body.addView(AppUi.labeled(nameEdit), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        authorEdit = field(str("theme_author", "Author"), theme.author)
        body.addView(AppUi.labeled(authorEdit), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8f) })
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                refresh()
                actions.renamed(name() ?: "")
                actions.changed()
            }
        }
        body.addView(header(str("theme_preview", "Preview") + " · " + SAMPLE_SYNTAX))
        body.addView(preview, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        nameEdit.addTextChangedListener(watcher)
        authorEdit.addTextChangedListener(watcher)

        for ((title, slots) in GROUPS) {
            body.addView(header(str(title.first, title.second)))
            for (slot in slots) {
                val row = row(slot)
                rows[slot] = row
                body.addView(row)
            }
        }

        val tools = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        if (theme.isOwn) tools.addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
            text = str("theme_export", "Export")
            setTextColor(AppUi.fill(context))
            setOnClickListener { actions.export() }
        })
        val base = ThemeIO.origin(context, theme)
        if (base != null) tools.addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
            text = str("theme_restore", "Restore colors")
            setTextColor(AppUi.fill(context))
            setOnClickListener { restore(base) }
        })
        body.addView(tools, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        refresh()
        return body
    }

    private fun header(text: String) = TextView(context).apply {
        this.text = text
        setTextColor(AppUi.fill(context))
        setTypeface(typeface, Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setPadding(0, dp(14f), 0, dp(6f))
    }

    private fun label(slot: Int): String =
        if (slot < 0) str("token_background", "Background")
        else str("token_" + ThemeIO.tokenName(slot).lowercase(Locale.ROOT), ThemeIO.tokenName(slot))

    private fun row(slot: Int): LinearLayout {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6f), 0, dp(6f))
            isClickable = true
            val a = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            background = a.getDrawable(0); a.recycle()
        }
        val swatch = View(context)
        swatches[slot] = swatch
        row.addView(swatch, LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { marginEnd = dp(12f) })
        row.addView(TextView(context).apply { text = label(slot); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f) },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val hex = TextView(context).apply { typeface = Typeface.MONOSPACE; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); alpha = 0.7f }
        hexes[slot] = hex
        row.addView(hex)
        row.setOnClickListener { toggle(slot) }
        box.addView(row)
        return box
    }

    private fun color(slot: Int) = if (slot < 0) theme.getBackground() else theme.getColor(slot)

    private fun setColor(slot: Int, c: Int) {
        if (slot < 0) theme.setBackground(c) else theme.setColor(slot, c)
        refresh()
        actions.changed()
    }

    /** Panel koloru pod tokenem: otwarty jest najwyżej jeden. */
    private fun toggle(slot: Int) {
        val was = open
        was?.let { (s, panel) -> rows[s]?.removeView(panel) }
        open = null
        if (was?.first == slot) return
        val panel = picker(slot)
        rows[slot]?.addView(panel)
        open = slot to panel
    }

    private fun picker(slot: Int): View {
        val hsv = FloatArray(3)
        Color.colorToHSV(color(slot), hsv)
        val opacity = Color.alpha(color(slot)).let { if (it == 0) 0xFF else it }
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8f), dp(4f), dp(8f), dp(12f))
        }
        val hexEdit = EditText(context).apply {
            typeface = Typeface.MONOSPACE
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            filters = arrayOf(InputFilter.LengthFilter(7))
            setText(ThemeIO.hex(color(slot)))
        }
        val bars = ArrayList<SeekBar>()
        fun apply() {
            val c = Color.HSVToColor(opacity, hsv)
            setColor(slot, c)
            updating = true
            hexEdit.setText(ThemeIO.hex(c))
            updating = false
        }
        for ((i, spec) in listOf(Triple("theme_hue", "Hue", 360), Triple("theme_saturation", "Saturation", 100),
            Triple("theme_brightness", "Brightness", 100)).withIndex()) {
            panel.addView(TextView(context).apply {
                text = str(spec.first, spec.second); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); alpha = 0.7f
            })
            val bar = SeekBar(context).apply {
                max = spec.third
                progress = if (i == 0) hsv[0].toInt() else (hsv[i] * 100).toInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(b: SeekBar, p: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        hsv[i] = if (i == 0) p.toFloat() else p / 100f
                        apply()
                    }
                    override fun onStartTrackingTouch(b: SeekBar) {}
                    override fun onStopTrackingTouch(b: SeekBar) {}
                })
            }
            bars.add(bar)
            panel.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        hexEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (updating) return
                val c = ThemeIO.parse(s?.toString()?.let { if (it.startsWith("#")) it else "#$it" }) ?: return
                if (s.toString().trimStart('#').length != 6) return
                Color.colorToHSV(c, hsv)
                bars[0].progress = hsv[0].toInt(); bars[1].progress = (hsv[1] * 100).toInt(); bars[2].progress = (hsv[2] * 100).toInt()
                setColor(slot, (c and 0xFFFFFF) or (opacity shl 24))
            }
        })
        hexEdit.hint = "HEX"
        panel.addView(AppUi.labeled(hexEdit), LinearLayout.LayoutParams(dp(140f), WRAP_CONTENT))
        return panel
    }

    private fun restore(base: ThemeJson.Data) {
        theme.setBackground(base.background)
        for (slot in 0 until ThemeIO.SLOTS) theme.setColor(slot, base.colors[slot])
        open?.let { (s, panel) -> rows[s]?.removeView(panel) }
        open = null
        refresh()
        actions.changed()
    }

    /** Podgląd i pola po zmianie motywu (także z zewnątrz: wybór czcionki motywu). */
    fun refresh() {
        for ((slot, v) in swatches) {
            v.background = GradientDrawable().apply {
                cornerRadius = dp(6f).toFloat()
                setColor(color(slot))
                setStroke(dp(1f), Color.argb(90, 128, 128, 128))
            }
            hexes[slot]?.text = ThemeIO.hex(color(slot))
        }
        preview.bind(theme, name() ?: theme.name, author = author())
    }

    companion object {
        // id tokenów jEdit: 0 NULL, 1–4 COMMENT1–4, 5 DIGIT, 6 FUNCTION, 7 INVALID, 8–11 KEYWORD1–4,
        // 12 LABEL, 13–16 LITERAL1–4, 17 MARKUP, 18 OPERATOR
        private val GROUPS = listOf(
            ("theme_group_base" to "Background & text") to listOf(-1, 0),
            ("theme_group_keywords" to "Keywords") to listOf(8, 9, 10, 11),
            ("theme_group_literals" to "Literals & numbers") to listOf(13, 14, 15, 16, 5),
            ("theme_group_comments" to "Comments") to listOf(1, 2, 3, 4),
            ("theme_group_other" to "Other") to listOf(6, 18, 12, 17, 7),
        )
        private val SAMPLE = listOf(
            "/** " to 3, "@param" to 4, " name */\n" to 3,
            "@Inject" to 12, "\n" to 0,
            "export" to 8, " " to 0, "function" to 8, " " to 0, "greet" to 6, "(" to 18, "name" to 0, ": " to 18,
            "string" to 10, ") {\n" to 18,
            "  " to 0, "const" to 8, " re " to 0, "= " to 18, "/\\w+/g" to 15, ";\n" to 18,
            "  " to 0, "if" to 8, " (" to 18, "name" to 0, " === " to 18, "null" to 11, ") " to 18,
            "return" to 8, " " to 0, "false" to 14, ";\n" to 18,
            "  " to 0, "return" to 8, " " to 0, "Math" to 9, "." to 18, "max" to 6, "(" to 18, "42" to 5, ", " to 18,
            "3.5" to 5, ") + " to 18, "\"Hi " to 13, "\\n" to 16, "\"" to 13, ";" to 18, " // " to 1, "done\n" to 1,
            "}" to 18, " /* block */\n" to 2,
            "<div" to 17, " class=" to 17, "\"card\"" to 13, ">" to 17, "text" to 0, "</div>" to 17, "\n" to 0,
            "@@ broken" to 7,
        )
        private val SHORT = SAMPLE.subList(5, 14)

        /** Przykład w TypeScript kolorowany prawdziwym silnikiem składni (ten sam co w edytorze). */
        private const val CODE = "/** @param name greeting target */\n" +
            "@Inject\n" +
            "export function greet(name: string): string {\n" +
            "  const re = /\\w+/g;\n" +
            "  if (name === null) return \"\";\n" +
            "  return Math.max(42, 3.5) + `Hi \${name}\\n`; // done\n" +
            "} /* block */"
        private const val CODE_SHORT = "export function greet(name: string) {\n  return `Hi \${name}`; // 42\n}"
        const val SAMPLE_SYNTAX = "TypeScript"
        private var marker: com.code.ide.syntax.TokenMarker? = null
        private var markerTried = false

        private fun marker(context: Context): com.code.ide.syntax.TokenMarker? {
            if (!markerTried) {
                markerTried = true
                marker = try {
                    if (com.code.ide.syntax.ModeProvider.instance.getModes().isEmpty()) Theme.loadModeCatalog(context)
                    com.code.ide.syntax.ModeProvider.instance.getModeForFile("sample.ts", null)?.getTokenMarker(context)
                } catch (e: Exception) { null }
            }
            return marker
        }

        /** Pokolorowany przykład kodu w barwach motywu (pełny albo krótki – do listy motywów). */
        fun sample(context: Context, theme: Theme, short: Boolean = false): CharSequence {
            val m = marker(context) ?: return sample(theme, short)
            val code = if (short) CODE_SHORT else CODE
            val text = SpannableStringBuilder(code)
            text.setSpan(ForegroundColorSpan(theme.getColor(0)), 0, code.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            for ((id, from, to) in com.code.ide.syntax.SyntaxPreview.spans(m, code)) {
                if (id in 1 until ThemeIO.SLOTS) {
                    text.setSpan(ForegroundColorSpan(theme.getColor(id)), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            return text
        }

        /** Zapasowy przykład z ręcznie przypisanymi kolorami (gdy tryb składni nie wczytał się). */
        fun sample(theme: Theme, short: Boolean = false): CharSequence {
            val text = SpannableStringBuilder()
            for ((part, slot) in if (short) SHORT else SAMPLE) {
                val start = text.length
                text.append(part)
                text.setSpan(ForegroundColorSpan(theme.getColor(slot)), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return text
        }
    }
}
