package com.code.ide.editor

import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.code.ide.CodeActivity
import com.code.ide.browser.FileIcons
import com.code.ide.browser.fileIcon
import com.code.ide.document.Document
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs
import com.code.ide.ui.IconText
import com.code.ide.ui.Icons
import com.code.ide.ui.Ui
import com.code.ide.util.Prefs

/**
 * Nagłówek edytora (M5d/M5e) zamiast systemowego paska akcji: rząd 1 – nowy, otwórz, zapisz, zamknij, cofnij,
 * ponów, ⋯ (arkusz „Więcej”, [EditorMenu]); rząd 2 – kolor, składnia, szukaj, formatuj, podgląd
 * w przeglądarce, problemy, Ustawienia (zaznaczanie i schowek – systemowy pasek zaznaczenia i Ctrl+A/X/C/V); pod nimi karty dokumentów. Przyciski rozłożone równo na całą szerokość; akcje przez [EditorActions].
 */
object EditorToolbar {
    private const val TAG = "code.ide.header"
    private const val MORE = "more"

    /** id akcji → ikona (drawable), podpis (napis). */
    val FILE_ROW = listOf(
        Triple("action_new", "add", "action_bar_new"),
        Triple("action_open", "open", "action_bar_open"),
        Triple("action_save", "save", "action_bar_save"),
        Triple("action_close", "close", "action_bar_close"),
        Triple("action_undo", "undo", "action_bar_undo"),
        Triple("action_redo", "redo", "action_bar_redo"),
        Triple(MORE, "more", "toolbar_more"),
    )
    val EDIT_ROW = listOf(
        Triple("action_insert_color", "palette", "action_bar_insert_color"),
        Triple("action_syntax", "code", "action_bar_force_syntax"),
        Triple("action_find", "find", "action_bar_find_replace"),
        Triple("action_format", "indent", "format_title"),
        Triple("action_preview", "preview", "external_preview_broser"),
        Triple("action_problems", "spell", "problems_title"),
        Triple("action_settings", "settings", "action_bar_settings"),
    )

    private fun dp(a: CodeActivity, v: Int) = Ui.dp(a, v)

    private fun header(a: CodeActivity): LinearLayout? =
        a.findViewById<ViewGroup>(android.R.id.content)?.findViewWithTag(TAG)

    /** Nagłówek nad układem edytora (raz na setContentView). */
    private fun install(a: CodeActivity): LinearLayout? {
        header(a)?.let { return it }
        val content = a.findViewById<FrameLayout>(android.R.id.content) ?: return null
        val root = content.getChildAt(0) ?: return null
        val head = LinearLayout(a).apply {
            tag = TAG; orientation = LinearLayout.VERTICAL
            background = ColorDrawable(AppUi.BACK)
            elevation = dp(a, 4).toFloat()
        }
        head.addView(row(a, FILE_ROW), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 48)))
        head.addView(row(a, EDIT_ROW), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 44)))
        val tabs = HorizontalScrollView(a).apply {
            tag = "tabs"; isHorizontalScrollBarEnabled = false; isFillViewport = true
            addView(LinearLayout(a).apply { tag = "strip"; orientation = LinearLayout.HORIZONTAL })
        }
        val rest = TextView(a).apply {
            tag = "rest"; visibility = View.GONE
            gravity = Gravity.CENTER
            setPadding(dp(a, 12), 0, dp(a, 8), 0)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(AppUi.fill(a))
            compoundDrawableTintList = AppUi.tint(a)
            setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, Icons.get(a, "expand"), null)
            val ta2 = a.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            background = ta2.getDrawable(0); ta2.recycle()
        }
        head.addView(LinearLayout(a).apply {
            addView(tabs, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            addView(rest, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 48)))
        // obrót / zmiana rozmiaru okna: równe karty liczone od nowa (CR7)
        tabs.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or_, _ -> if (r - l != or_ - ol) tabs.post { tabs(a) } }
        val column = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        content.removeView(root)
        column.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(root, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        content.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        AppUi.fitBars(a) { b ->   // tło nagłówka także pod paskiem stanu
            head.setPadding(b.left, b.top, b.right, 0)
            (root.layoutParams as LinearLayout.LayoutParams).setMargins(b.left, 0, b.right, b.bottom)
            root.requestLayout()
        }
        return head
    }

    private fun row(a: CodeActivity, items: List<Triple<String, String, String>>): LinearLayout {
        val bg = a.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackgroundBorderless))
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        for ((id, icon, label) in items) {
            val b = ImageButton(a).apply {
                tag = id
                setImageDrawable(Icons.get(a, icon))
                background = bg.getDrawable(0)
                contentDescription = AppUi.text(a, label)
                tooltipText = contentDescription
                setOnClickListener { if (id == MORE) more(a) else EditorActions.run(a, id) }
            }
            row.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        bg.recycle()
        return row
    }

    /** Stan przycisków (wołane zamiast invalidateOptionsMenu). */
    fun update(a: CodeActivity) {
        val head = install(a) ?: return
        closable(a)
        val d = a.compatDocument() ?: return
        val document = !a.terminal.shown
        state(head, "action_save", document && d.changed())
        state(head, "action_undo", document && d.canUndo())
        state(head, "action_redo", document && d.canRedo())
        for (id in listOf("action_insert_color", "action_syntax", "action_find")) state(head, id, document)
        preview(a, d)
    }

    /** Zamknij: nieaktywne, gdy edytor jest pusty; także po każdej zmianie tekstu. */
    fun closable(a: CodeActivity) {
        state(install(a) ?: return, "action_close", a.terminal.shown || !FileActions.empty(a))
    }

    /** Przyciski zależne od składni: formatowanie, problemy i podgląd, w JavaScripcie i TypeScripcie „Uruchom”; tryb zgadnięty z treści zmienia się dopiero przy kolorowaniu, po [update]. */
    fun preview(a: CodeActivity, d: Document) {
        val head = install(a) ?: return
        val terminal = a.terminal.shown
        val run = terminal || RunAction.button(a, d)
        state(head, "action_preview", if (terminal) a.terminal.ready else run || EditorMenu.canPreview(a, d))
        state(head, "action_format", !terminal && FormatAction.suits(a, d))
        state(head, "action_problems", !terminal && EditorProblems.suits(a, d))
        val b = head.findViewWithTag<ImageButton>("action_preview") ?: return
        val label = AppUi.text(a, if (terminal && a.terminal.busy) "run_stop" else if (terminal) "run_commands" else if (run) "run_title" else "external_preview_broser")
        if (b.contentDescription == label) return
        b.setImageDrawable(Icons.get(a, if (terminal && a.terminal.busy) "stop" else if (run) "play" else "preview"))
        b.contentDescription = label
        b.tooltipText = label
    }

    /** ▶ / ■ na karcie terminala. */
    fun terminal(a: CodeActivity) { a.terminal.run(header(a)?.findViewWithTag("action_preview") ?: return) }

    private fun state(head: View, id: String, on: Boolean) {
        val b = head.findViewWithTag<ImageButton>(id) ?: return
        if (b.isEnabled == on && b.imageAlpha == (if (on) 255 else 96)) return
        b.isEnabled = on
        b.imageAlpha = if (on) 255 else 96
    }

    /** „Więcej” (⋯, także klawisz Menu): dolny arkusz [EditorMenu]. */
    fun more(a: CodeActivity) = EditorMenu.show(a)

    /** Ustawienie „Kompaktowa lista plików”: tyle kart widać na pasku, dalsze są na liście za ostatnią; 0 = wszystkie na pasku. */
    const val SHOWN = "tabsShown"
    const val SHOWN_DEFAULT = "4"
    /** Dokument z listy, który zajmuje ostatnie widoczne miejsce, także po przejściu na wcześniejszą kartę. */
    private var last = java.lang.ref.WeakReference<Any>(null)

    /** Numery dokumentów na pasku: pierwsze [limit] − 1 i jeden z pozostałych – bieżący, a gdy bieżący jest wcześniej, ostatnio wybrany ([kept]; −1 = brak). */
    fun onBar(count: Int, current: Int, kept: Int, limit: Int): List<Int> = if (limit < 1 || count <= limit) (0 until count).toList() else
        (0 until limit - 1) + (if (current >= limit - 1) current else if (kept in limit - 1 until count) kept else limit - 1)

    /**
     * Karty dokumentów jak systemowe karty paska akcji: gdy się mieszczą – równa szerokość
     * na cały pasek, inaczej przewijane; tekst wyśrodkowany, bieżąca karta podkreślona kolorem wiodącym. Ponad
     * liczbę z ustawień ([SHOWN]) reszta jest na rozwijanej liście, a wybrany z niej zajmuje ostatnie miejsce (kolejność dokumentów bez zmian, [onBar]).
     * Przytrzymaną kartę można przeciągnąć ([TabDrag]). [follow]: pasek przewija się do bieżącej karty.
     */
    fun tabs(a: CodeActivity, follow: Boolean = true) {
        val head = install(a) ?: return
        val scroll = head.findViewWithTag<HorizontalScrollView>("tabs") ?: return
        val strip = scroll.findViewWithTag<LinearLayout>("strip") ?: return
        if (TabDrag.on(strip)) return
        val icons = FileIcons.of(a)
        val docs = a.openDocuments
        val accent = AppUi.fill(a)
        val limit = Prefs.of(a.baseContext).getString(SHOWN, SHOWN_DEFAULT)?.toIntOrNull() ?: SHOWN_DEFAULT.toInt()
        val shown = onBar(docs.size, a.currentDocument, docs.indexOfFirst { it === last.get() }, limit)
        last = java.lang.ref.WeakReference<Any>(docs.getOrNull(shown.lastOrNull() ?: -1))
        head.findViewWithTag<TextView>("rest")?.let { rest ->
            val hidden = docs.indices - shown.toSet()
            rest.visibility = if (hidden.isEmpty()) View.GONE else View.VISIBLE
            rest.text = "+" + hidden.size
            rest.contentDescription = AppUi.text(a, "tabs_rest", hidden.size)
            rest.setOnClickListener {
                Dialogs.dropdown(rest, hidden.mapNotNull { i -> docs.getOrNull(i)?.let { d ->
                    Dialogs.Choice(IconText.of(a, fileIcon(a, icons, d.getName(), Ui.color(a, "text_primary")), d.getName() + d.getChangedMark())) { a.openDocuments.indexOf(d).let { at -> if (at >= 0) EditorDocs.change(a, at, true) } }
                } })
            }
        }
        val primary = Ui.color(a, "text_primary")
        val secondary = Ui.color(a, "text_secondary")
        val count = shown.size + if (a.terminal.open) 1 else 0
        while (strip.childCount > count) strip.removeViewAt(strip.childCount - 1)
        while (strip.childCount < count) {
            strip.addView(TextView(a).apply {
                gravity = Gravity.CENTER
                setPadding(dp(a, 12), 0, dp(a, 12), 0)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                isAllCaps = false; maxWidth = dp(a, 240); maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
            })
        }
        val ripple = a.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        var total = 0
        var widest = 0
        for (at in 0 until count) {
            val i = shown.getOrElse(at) { docs.size }   // za dokumentami terminal
            val d = docs.getOrNull(i)
            val tv = strip.getChildAt(at) as TextView
            tv.setOnClickListener { EditorDocs.tab(a, i) }
            if (d != null && shown.size > 1) TabDrag.attach(scroll, strip, tv, shown.size) { from, to -> move(a, shown, from, to) }
            else { tv.setOnTouchListener(null); tv.setOnLongClickListener(null); tv.isLongClickable = false }
            val selected = if (d == null) a.terminal.shown else i == a.currentDocument && !a.terminal.shown
            val color = if (selected) primary else secondary
            tv.text = if (d == null) IconText.of(a, Icons.get(a, "terminal")?.apply { setTint(color) }, AppUi.text(a, "terminal_title"), if (a.terminal.busy) a.terminal.green else null)
                else IconText.of(a, fileIcon(a, icons, d.getName(), color), d.getName() + d.getChangedMark())
            tv.contentDescription = if (d == null) AppUi.text(a, "terminal_title") + ": " + if (a.terminal.running) AppUi.text(a, "terminal_running", a.terminal.name) else a.terminal.name else null
            tv.setTextColor(color)
            val layers = mutableListOf<Drawable>()
            ripple.getDrawable(0)?.let { layers += it }
            if (selected) layers += GradientDrawable().apply { setColor(accent) }
            tv.background = LayerDrawable(layers.toTypedArray()).apply {
                if (selected) { setLayerGravity(layers.size - 1, Gravity.BOTTOM or Gravity.FILL_HORIZONTAL); setLayerHeight(layers.size - 1, dp(a, 2)) }
            }
            tv.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            total += tv.measuredWidth
            widest = maxOf(widest, tv.measuredWidth)
        }
        ripple.recycle()
        val width = scroll.width.takeIf { it > 0 } ?: a.resources.displayMetrics.widthPixels
        val fit = total <= width   // jak ScrollingTabContainerView: mieszczą się → równe części paska, a gdy najdłuższa nazwa się w takiej nie mieści – każda o tyle samo szersza
        for (v in (0 until strip.childCount).map(strip::getChildAt)) v.layoutParams = if (fit)
            LinearLayout.LayoutParams(if (widest * count <= width) 0 else v.measuredWidth, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        else LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        if (!fit && follow) strip.getChildAt(if (a.terminal.shown) count - 1 else shown.indexOf(a.currentDocument))?.let { v ->
            scroll.post { scroll.smoothScrollTo(v.left - (scroll.width - v.width) / 2, 0) }
        }
    }

    /** Karta przeciągnięta z miejsca [from] na [to] wśród widocznych [shown]; bieżący dokument i karty z listy zostają bez zmian. */
    private fun move(a: CodeActivity, shown: List<Int>, from: Int, to: Int) {
        synchronized(a) {
            val docs = a.openDocuments
            if (from != to && shown.all { it in docs.indices }) {
                val current = docs.getOrNull(a.currentDocument)
                val next = TabDrag.move(docs, shown, from, to)
                a.openDocuments = ArrayList(next)
                a.currentDocument = next.indexOfFirst { it === current }.coerceAtLeast(0)
                last = java.lang.ref.WeakReference<Any>(next[shown.last()])
                FileActions.saveState(a)
            }
        }
        tabs(a, follow = false)
    }
}
