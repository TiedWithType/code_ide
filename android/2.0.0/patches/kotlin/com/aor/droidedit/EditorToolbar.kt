package com.aor.droidedit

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
import android.widget.PopupMenu
import android.widget.TextView
import com.aor.droidedit.document.Document
import com.code.ide.compat.AppUi

/**
 * Nagłówek edytora (M5d/M5e) zamiast systemowego paska akcji: rząd 1 – nowy, otwórz, zapisz, zamknij, cofnij,
 * ponów, ⋮ (menu opcji jako lista, [EditorMenu]); rząd 2 – edycja (zaznacz wszystko, wytnij, kopiuj, wklej,
 * kolor, wcięcia); pod nimi karty dokumentów. Przyciski rozłożone równo na całą szerokość; akcje przez [EditorActions].
 */
object EditorToolbar {
    private const val TAG = "code.ide.header"
    private const val MORE = "more"

    /** id akcji → ikona (drawable), podpis (napis). */
    val FILE_ROW = listOf(
        Triple("action_new", "new_file", "action_bar_new"),
        Triple("action_open", "open", "action_bar_open"),
        Triple("action_save", "save", "action_bar_save"),
        Triple("action_close", "close", "action_bar_close"),
        Triple("action_undo", "undo", "action_bar_undo"),
        Triple("action_redo", "redo", "action_bar_redo"),
        Triple(MORE, "ic_bar_more", "toolbar_more"),
    )
    val EDIT_ROW = listOf(
        Triple("action_select_all", "select_all", "action_bar_select_all"),
        Triple("action_cut", "cut", "action_bar_cut"),
        Triple("action_copy", "copy", "action_bar_copy"),
        Triple("action_paste", "paste", "action_bar_paste"),
        Triple("action_insert_color", "color", "action_bar_insert_color"),
        Triple("action_syntax", "force", "action_bar_force_syntax"),
        Triple("action_find", "find", "action_bar_find_replace"),
    )

    private fun dp(a: DroidEditActivity, v: Int) = (v * a.resources.displayMetrics.density).toInt()

    private fun color(a: DroidEditActivity, name: String, attr: Int): Int {
        val id = AppUi.id(a, name, "color")
        if (id != 0) return a.getColor(id)
        val ta = a.obtainStyledAttributes(intArrayOf(attr)); val c = ta.getColor(0, 0); ta.recycle(); return c
    }

    private fun header(a: DroidEditActivity): LinearLayout? =
        a.findViewById<ViewGroup>(android.R.id.content)?.findViewWithTag(TAG)

    /** Nagłówek nad układem edytora (raz na setContentView). */
    private fun install(a: DroidEditActivity): LinearLayout? {
        header(a)?.let { return it }
        val content = a.findViewById<FrameLayout>(android.R.id.content) ?: return null
        val root = content.getChildAt(0) ?: return null
        val ta = a.obtainStyledAttributes(null, intArrayOf(android.R.attr.background), android.R.attr.actionBarStyle, 0)
        val bg: Drawable? = ta.getDrawable(0); ta.recycle()
        val head = LinearLayout(a).apply {
            tag = TAG; orientation = LinearLayout.VERTICAL
            background = bg ?: ColorDrawable(color(a, "app_background", android.R.attr.colorBackground))
            elevation = dp(a, 4).toFloat()
        }
        head.addView(row(a, FILE_ROW), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 48)))
        head.addView(row(a, EDIT_ROW), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 44)))
        val tabs = HorizontalScrollView(a).apply {
            tag = "tabs"; isHorizontalScrollBarEnabled = false; isFillViewport = true
            addView(LinearLayout(a).apply { tag = "strip"; orientation = LinearLayout.HORIZONTAL })
        }
        head.addView(tabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 48)))
        // obrót / zmiana rozmiaru okna: równe karty liczone od nowa (CR7)
        tabs.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or_, _ -> if (r - l != or_ - ol) tabs.post { tabs(a) } }
        val column = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        content.removeView(root)
        column.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(root, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        content.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return head
    }

    private fun row(a: DroidEditActivity, items: List<Triple<String, String, String>>): LinearLayout {
        val bg = a.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackgroundBorderless))
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        for ((id, icon, label) in items) {
            val b = ImageButton(a).apply {
                tag = id
                setImageResource(AppUi.id(a, icon, "drawable"))
                background = bg.getDrawable(0)
                contentDescription = AppUi.text(a, label)
                tooltipText = contentDescription
                setOnClickListener { v -> if (id == MORE) more(a, v) else EditorActions.run(a, id) }
            }
            row.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        bg.recycle()
        return row
    }

    /** Stan przycisków (wołane zamiast invalidateOptionsMenu). */
    @JvmStatic
    fun update(a: DroidEditActivity) {
        val head = install(a) ?: return
        val d = a.compatDocument() as? Document ?: return
        state(head, "action_save", d.changed())
        state(head, "action_undo", d.canUndo())
        state(head, "action_redo", d.canRedo())
        selection(a)
    }

    /** Rząd edycji: wytnij/kopiuj tylko z zaznaczeniem, wklej tylko z tekstem w schowku (CR6; z onSelectionChanged). */
    @JvmStatic
    fun selection(a: DroidEditActivity) {
        val head = header(a) ?: return
        val e = a.textEditor ?: return
        val sel = e.selectionStart != e.selectionEnd
        state(head, "action_cut", sel)
        state(head, "action_copy", sel)
        val cm = a.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val desc = if (cm?.hasPrimaryClip() == true) cm.primaryClipDescription else null   // bez odczytu treści (brak komunikatu systemu)
        state(head, "action_paste", desc != null && (desc.hasMimeType("text/*") || desc.hasMimeType("text/html")))
    }

    private fun state(head: View, id: String, on: Boolean) {
        val b = head.findViewWithTag<ImageButton>(id) ?: return
        b.isEnabled = on
        b.imageAlpha = if (on) 255 else 96
    }

    /** Menu opcji (⋮, także klawisz Menu): lista z menu paska, stan jak w onPrepareOptionsMenu. */
    @JvmStatic
    fun more(a: DroidEditActivity, anchor: View? = header(a)?.findViewWithTag(MORE)) {
        val popup = PopupMenu(a, anchor ?: return, Gravity.END)
        a.menuInflater.inflate(AppUi.id(a, "alternative_action_bar", "menu"), popup.menu)
        EditorMenu.prepare(a, popup.menu)
        popup.setOnMenuItemClickListener { item ->
            if (item.hasSubMenu()) false else { EditorMenu.selected(a, item); true }
        }
        popup.show()
    }

    /**
     * Karty dokumentów jak systemowe karty paska akcji (dawniej updateTabs): gdy się mieszczą – równa szerokość
     * na cały pasek, inaczej przewijane; tekst wyśrodkowany, bieżąca karta podkreślona kolorem akcentu.
     */
    @JvmStatic
    fun tabs(a: DroidEditActivity) {
        val head = install(a) ?: return
        val scroll = head.findViewWithTag<HorizontalScrollView>("tabs") ?: return
        val strip = scroll.findViewWithTag<LinearLayout>("strip") ?: return
        val docs = a.openDocuments ?: return
        val accent = color(a, "accent_primary", android.R.attr.colorAccent)
        val primary = color(a, "text_primary", android.R.attr.textColorPrimary)
        val secondary = color(a, "text_secondary", android.R.attr.textColorSecondary)
        while (strip.childCount > docs.size) strip.removeViewAt(strip.childCount - 1)
        while (strip.childCount < docs.size) {
            val i = strip.childCount
            strip.addView(TextView(a).apply {
                gravity = Gravity.CENTER
                setPadding(dp(a, 16), 0, dp(a, 16), 0)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                isAllCaps = false; maxWidth = dp(a, 240); maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
                setOnClickListener { if (i != a.currentDocument) a.changeDocument(i, true) }
            })
        }
        val ripple = a.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        var total = 0
        for (i in docs.indices) {
            val d = docs[i] as? Document ?: continue
            val tv = strip.getChildAt(i) as TextView
            val selected = i == a.currentDocument
            tv.text = d.getName() + d.getChangedMark()
            tv.setTextColor(if (selected) primary else secondary)
            val layers = mutableListOf<Drawable>()
            ripple.getDrawable(0)?.let { layers += it }
            if (selected) layers += GradientDrawable().apply { setColor(accent) }
            tv.background = LayerDrawable(layers.toTypedArray()).apply {
                if (selected) { setLayerGravity(layers.size - 1, Gravity.BOTTOM or Gravity.FILL_HORIZONTAL); setLayerHeight(layers.size - 1, dp(a, 2)) }
            }
            tv.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            total += tv.measuredWidth
        }
        ripple.recycle()
        val width = scroll.width.takeIf { it > 0 } ?: a.resources.displayMetrics.widthPixels
        val fit = total <= width   // jak ScrollingTabContainerView: mieszczą się → równe części paska
        for (i in 0 until strip.childCount) strip.getChildAt(i).layoutParams = if (fit)
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        else LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        if (!fit) strip.getChildAt(a.currentDocument)?.let { v ->
            scroll.post { scroll.smoothScrollTo(v.left - (scroll.width - v.width) / 2, 0) }
        }
    }
}
