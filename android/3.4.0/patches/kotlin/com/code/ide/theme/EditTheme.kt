package com.code.ide.theme

import com.code.ide.ui.Ui
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/**
 * Edytor motywu (M4d): część ekranu Motywy, nie osobne okno. Nad listą stoją pola i podgląd kodu na żywo ([head]), pod nimi przewijają się
 * kolory w grupach kart ([list]); kolor wybiera się w panelu rozwijanym pod grupą. [top] – widok nad polami.
 * Zmienia przekazany obiekt [Theme]; każdą zmianę zgłasza przez [Actions.changed].
 */
class EditTheme(private val context: Context, private val theme: Theme, private val actions: Actions,
                private val top: View? = null) {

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
    fun name(): String? = ThemeIO.clean(nameEdit.text)
    fun author(): String? = ThemeIO.clean(authorEdit.text)

    private val rows = HashMap<Int, View>()   // -1 = tło
    private val swatches = HashMap<Int, View>()
    private val preview = ThemeCard(context)
    private var open: Pair<Int, View>? = null

    /** Część nieprzewijana: [top], nazwa i autor obok siebie, podgląd. */
    val head: View = Head()
    /** Kolory w grupach kart (do ScrollView ekranu). */
    val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private fun str(name: String): String = AppUi.text(context, name)

    private fun dp(v: Int) = Ui.dp(context, v)

    init {
        for ((title, slots) in GROUPS) {
            list.addView(ListRows.header(context, str(title)))
            for (slot in slots) list.addView(row(slot))
        }
        val tools = LinearLayout(context).apply { gravity = Gravity.END }
        fun tool(key: String, click: () -> Unit) = tools.addView(Ui.button(context, str(key), AppUi.BTN_OUTLINED, click),
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8); topMargin = dp(12) })
        if (theme.isOwn) tool("theme_export") { actions.export() }
        ThemeIO.origin(context, theme)?.let { base -> tool("theme_restore") { restore(base) } }
        list.addView(tools, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        ListRows.cards(list)
        refresh()
        for (v in listOf(nameEdit, authorEdit)) Ui.onText(v) { refresh(); actions.renamed(name() ?: ""); actions.changed() }
    }

    private inner class Head : LinearLayout(context) {
        init {
            orientation = VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(8))
            this@EditTheme.top?.let { addView(it, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) }) }
            nameEdit = field("theme_name", theme.name)
            authorEdit = field("theme_author", theme.author)
            addView(LinearLayout(context).apply {
                isBaselineAligned = false
                addView(AppUi.labeled(nameEdit), LayoutParams(0, WRAP_CONTENT, 1f))
                addView(AppUi.labeled(authorEdit), LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
            })
            addView(preview, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
        }

        /** Podgląd zajmuje najwyżej 40% ekranu, a przy klawiaturze i w poziomie znika, żeby kolory miały miejsce. */
        override fun measureChildWithMargins(child: View, widthSpec: Int, widthUsed: Int, heightSpec: Int, heightUsed: Int) {
            if (child !== preview) return super.measureChildWithMargins(child, widthSpec, widthUsed, heightSpec, heightUsed)
            val room = MeasureSpec.getSize(heightSpec)
            child.measure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthSpec) - paddingLeft - paddingRight, MeasureSpec.EXACTLY),
                if (room < dp(480)) MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY) else MeasureSpec.makeMeasureSpec(room * 2 / 5, MeasureSpec.AT_MOST))
        }
    }

    /** Dłuższa nazwa z pliku motywu zostaje w całości, ale nie da się jej wydłużyć. */
    private fun field(hint: String, value: String?) = EditText(context).apply {
        this.hint = str(hint)
        setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        filters = arrayOf(InputFilter.LengthFilter(maxOf(MAX_NAME, value?.length ?: 0)))
        setText(value ?: "")
    }

    private fun label(slot: Int): String =
        if (slot < 0) str("token_background")
        else str("token_" + ThemeIO.tokenName(slot).lowercase(Locale.ROOT))

    private fun row(slot: Int): View {
        val swatch = View(context)
        swatches[slot] = swatch
        val row = ListRows.row(context, null, label(slot), null) { toggle(slot) }.view
        rows[slot] = row
        row.minimumHeight = dp(52)
        row.addView(swatch, 0, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(16) })
        return row
    }

    private fun color(slot: Int) = if (slot < 0) theme.getBackground() else theme.getColor(slot)

    private fun setColor(slot: Int, c: Int) {
        if (slot < 0) theme.setBackground(c) else theme.setColor(slot, c)
        refresh()
        actions.changed()
    }

    /** Wybór koloru pod grupą, edytowany wiersz podświetlony; otwarty jest najwyżej jeden. */
    private fun toggle(slot: Int) {
        val was = open?.first
        close()
        if (was == slot) return
        val c = color(slot).let { if (Color.alpha(it) == 0) it or (0xFF shl 24) else it }
        val panel = com.code.ide.util.ColorPanel(context, c, false) { setColor(slot, it) }.apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        ListRows.card(panel, first = true, last = true)
        AppUi.applyFont(panel)
        val end = GROUPS.first { slot in it.second }.second.last()
        list.addView(panel, list.indexOfChild(rows.getValue(end)) + 1,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        rows.getValue(slot).isSelected = true
        open = slot to panel
        panel.post { panel.requestRectangleOnScreen(android.graphics.Rect(0, 0, panel.width, panel.height)) }
    }

    private fun close() {
        open?.let { (slot, panel) -> list.removeView(panel); rows.getValue(slot).isSelected = false }
        open = null
    }

    private fun restore(base: ThemeJson.Data) {
        theme.setBackground(base.background)
        for (slot in 0 until ThemeIO.SLOTS) theme.setColor(slot, base.colors[slot])
        close()
        refresh()
        actions.changed()
    }

    /** Podgląd i próbki po zmianie motywu (także z zewnątrz: wybór czcionki motywu). */
    fun refresh() {
        for ((slot, v) in swatches) v.background = GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(color(slot))
            setStroke(dp(1), Color.argb(90, 128, 128, 128))
        }
        preview.bind(theme, name() ?: theme.name, showTitle = false, author = author())
    }

    companion object {
        private const val MAX_NAME = 32
        // id tokenów jEdit: 0 NULL, 1–4 COMMENT1–4, 5 DIGIT, 6 FUNCTION, 7 INVALID, 8–11 KEYWORD1–4,
        // 12 LABEL, 13–16 LITERAL1–4, 17 MARKUP, 18 OPERATOR
        private val GROUPS = listOf(
            "theme_group_base" to listOf(-1, 0),
            "theme_group_keywords" to listOf(8, 9, 10, 11),
            "theme_group_literals" to listOf(13, 14, 15, 16, 5),
            "theme_group_comments" to listOf(1, 2, 3, 4),
            "theme_group_other" to listOf(6, 18, 12, 17, 7),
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
