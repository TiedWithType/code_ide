package com.code.ide.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView

/**
 * Wspólne wiersze list ekranów ustawień (Ustawienia, Pamięć i SAF, listy snippetów): nagłówek sekcji 13 sp w akcencie,
 * notatka 13 sp, wiersz 64 dp z ikoną 24 dp, tytułem 16 sp i opisem 13 sp – te same marginesy wszędzie.
 * Wiersze i notatki między nagłówkami (albo [gap]) tworzą grupę kart – [cards] po zbudowaniu listy.
 */
object ListRows {
    private const val INSET = 16
    private const val INNER_GAP = 2
    private const val GROUP_GAP = 14

    /** Widoki, które [cards] zamienia na karty; pozostałe (nagłówki, przyciski, podglądy motywów) kończą grupę. */
    private class Line(c: Context) : LinearLayout(c) {
        var name: TextView? = null
        /** Tekst wartości z prawej: dostaje tylko miejsce, które zostaje po nazwie w jednej linii (co najmniej 72 dp). */
        var value: View? = null

        override fun measureChildWithMargins(child: View, widthSpec: Int, widthUsed: Int, heightSpec: Int, heightUsed: Int) {
            var used = widthUsed
            val n = name
            if (child === value && n != null) {
                val icon = if (getChildAt(0) is ImageView) dp(context, 48) else 0
                val free = MeasureSpec.getSize(widthSpec) - paddingLeft - paddingRight - dp(context, 16 + 72)
                used = (icon + Math.ceil(android.text.Layout.getDesiredWidth(n.text, n.paint).toDouble()).toInt() + 1).coerceIn(0, maxOf(0, free))
            }
            super.measureChildWithMargins(child, widthSpec, used, heightSpec, heightUsed)
        }
    }
    private class Note(c: Context) : TextView(c)
    private class Header(c: Context) : TextView(c)

    class Row(val view: LinearLayout, val title: TextView, val sub: TextView)

    @JvmStatic
    fun color(c: Context, name: String, attr: Int): Int {
        val id = AppUi.id(c, name, "color")
        if (id != 0) return c.getColor(id)
        val a = c.obtainStyledAttributes(intArrayOf(attr))
        return try { a.getColor(0, 0xFF888888.toInt()) } finally { a.recycle() }
    }

    private fun dp(c: Context, v: Int) = Ui.dp(c, v)

    @JvmStatic
    fun header(c: Context, text: CharSequence): TextView = Header(c).apply {
        this.text = text
        textSize = 13f
        setTextColor(AppUi.fill(c))
        setPadding(dp(c, 16), dp(c, 20), dp(c, 16), dp(c, 6))
    }

    @JvmStatic
    fun note(c: Context, text: CharSequence): TextView = Note(c).apply {
        this.text = text
        textSize = 13f
        setTextColor(color(c, "text_secondary", android.R.attr.textColorSecondary))
        setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12))
    }

    /** Odstęp między grupami kart na stronach bez nagłówków. */
    @JvmStatic
    fun gap(c: Context): View = Space(c)

    /** Karty na całej liście: skrajne rogi grupy zaokrąglone mocno, wewnętrzne lekko; [fill] – inny kolor kart ([dialog]). */
    @JvmStatic
    @JvmOverloads
    fun cards(list: LinearLayout, fill: Int? = null) {
        val c = list.context
        list.setPadding(dp(c, INSET), dp(c, 4), dp(c, INSET), dp(c, 16))
        fun card(i: Int) = list.getChildAt(i).let { it is Line || it is Note }
        for (i in 0 until list.childCount) if (card(i)) {
            val v = list.getChildAt(i)
            val first = !card(i - 1)
            card(v, first, !card(i + 1), fill = fill)
            (v.layoutParams as ViewGroup.MarginLayoutParams).topMargin = when {
                !first -> dp(c, INNER_GAP)
                i == 0 || list.getChildAt(i - 1) is Header -> 0
                else -> dp(c, GROUP_GAP)
            }
        }
    }

    /** Treść okna (setView) w kartach jak na ekranach ustawień: [build] dodaje wiersze, notatki i nagłówki. */
    fun dialog(c: Context, build: LinearLayout.() -> Unit): View {
        val list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; build() }
        cards(list, dialogFill(c))
        list.setPadding(list.paddingLeft, list.paddingTop, list.paddingRight, dp(c, 8))   // resztę odstępu daje pasek przycisków
        return ScrollView(c).apply { addView(list) }
    }

    /** Kolor kart w oknie: tło okna zależy od producenta, a karta ma się od niego odróżniać. */
    private fun dialogFill(c: Context): Int {
        val back = AppUi.dialogColors(c)[0]
        val near = c.getColor(android.R.color.system_neutral1_800)
        val same = intArrayOf(0, 8, 16).sumOf { Math.abs((back shr it and 0xFF) - (near shr it and 0xFF)) } < 24
        return if (same) c.getColor(android.R.color.system_neutral1_700) else near
    }

    /** Pozycje listy w oknie jako karty: grupy rozdzielają nagłówki ([isHeader]), widok pozycji daje [item]. */
    abstract class DialogAdapter(protected val c: Context) : BaseAdapter() {
        private val fill = dialogFill(c)

        protected abstract fun item(i: Int): View
        protected open fun isHeader(i: Int) = false
        override fun getItem(i: Int): Any = i
        override fun getItemId(i: Int) = i.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(i: Int) = !isHeader(i)
        override fun getView(i: Int, convert: View?, parent: ViewGroup?): View {
            if (isHeader(i)) return item(i)
            val first = i == 0 || isHeader(i - 1)
            return cardItem(item(i), first, i == count - 1 || isHeader(i + 1), top = first, fill = fill)
        }

        /** Pozycja z samym tekstem; [chosen] – bieżący wybór, w kolorze akcentu. */
        protected fun text(label: CharSequence, chosen: Boolean) = TextView(c).apply {
            text = label
            textSize = 16f
            setTextColor(if (chosen) color(c, "accent_primary", android.R.attr.colorAccent) else color(c, "text_primary", android.R.attr.textColorPrimary))
            if (chosen) setTypeface(null, android.graphics.Typeface.BOLD)
            isSelected = chosen
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(c, 48)
            setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8))
        }
    }

    /** Lista okna z [DialogAdapter]. */
    fun dialogList(c: Context, adapter: DialogAdapter) = ListView(c).apply {
        cardList(this)
        setPadding(paddingLeft, paddingTop, paddingRight, dp(c, 8))
        this.adapter = adapter
    }

    /** Karta elementu ListView: odstęp nad kartą jest w opakowaniu, bo elementy listy nie mają marginesów. */
    @JvmStatic
    @JvmOverloads
    fun cardItem(v: View, first: Boolean, last: Boolean, top: Boolean, fill: Int? = null): View {
        card(v, first, last, fill = fill)
        return FrameLayout(v.context).apply {
            setPadding(0, if (top) 0 else dp(context, if (first) GROUP_GAP else INNER_GAP), 0, 0)
            addView(v)
        }
    }

    /** Lista z [cardItem]: marginesy jak w [cards]; dotyk i zaznaczenie klawiaturą rysuje sama karta. */
    @JvmStatic
    fun cardList(list: ListView) {
        val c = list.context
        list.setPadding(dp(c, INSET), dp(c, 4), dp(c, INSET), dp(c, 16))
        list.clipToPadding = false
        list.scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
        list.divider = null
        list.dividerHeight = 0
        list.setSelector(android.R.color.transparent)
    }

    /** Tło karty: zaokrąglenie zależne od miejsca w grupie (także w rzędzie kart: [left], [right]); zaznaczona (isSelected) jest jaśniejsza. */
    fun card(v: View, first: Boolean, last: Boolean, left: Boolean = true, right: Boolean = true, fill: Int? = null) {
        val c = v.context
        fun corner(outer: Boolean) = dp(c, if (outer) 20 else 4).toFloat()
        val tl = corner(first && left); val tr = corner(first && right); val br = corner(last && right); val bl = corner(last && left)
        val touch = c.obtainStyledAttributes(intArrayOf(android.R.attr.colorControlHighlight)).run {
            try { getColorStateList(0) } finally { recycle() }
        } ?: ColorStateList.valueOf(0x33FFFFFF)
        val shape = GradientDrawable().apply {
            cornerRadii = floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
            color = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
                intArrayOf(if (fill == null) c.getColor(android.R.color.system_neutral1_700) else c.getColor(android.R.color.system_neutral1_600), fill ?: c.getColor(android.R.color.system_neutral1_800)))
        }
        v.background = RippleDrawable(touch, shape, null)
    }

    /** Wygaszenie nieaktywnego wiersza: tylko zawartość, karta zostaje. */
    @JvmStatic
    fun dim(row: View, on: Boolean) {
        if (row is ViewGroup) for (i in 0 until row.childCount) row.getChildAt(i).alpha = if (on) 1f else 0.4f
    }

    /**
     * Wiersz: ikona (nazwa drawable, opcjonalna), tytuł, opis (ukryty, gdy pusty), widżet z prawej (przełącznik,
     * przycisk) albo tekst wartości, który ustępuje nazwie. Tło (karta z falą dotyku) nadaje [cards] albo [cardItem].
     */
    @JvmStatic
    fun row(c: Context, icon: String?, title: CharSequence, sub: CharSequence?, widget: View? = null,
            endPadding: Int = 16, click: (() -> Unit)? = null): Row {
        val line = Line(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(c, 64)
            setPadding(dp(c, 16), dp(c, 12), dp(c, endPadding), dp(c, 12))
            if (click != null) setOnClickListener { if (isEnabled) click() }
        }
        val secondary = color(c, "text_secondary", android.R.attr.textColorSecondary)
        val res = icon?.let { AppUi.id(c, it, "drawable") } ?: 0
        if (res != 0) line.addView(ImageView(c).apply {
            setImageResource(res)
            imageTintList = AppUi.tint(c)
        }, LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)).apply { marginEnd = dp(c, 24) })
        val texts = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val titleView = TextView(c).apply {
            text = title; textSize = 16f
            setTextColor(color(c, "text_primary", android.R.attr.textColorPrimary))
        }
        texts.addView(titleView)
        line.name = titleView
        if (widget is TextView && widget !is android.widget.EditText && widget !is android.widget.Button) line.value = widget
        val subView = TextView(c).apply {
            text = sub; textSize = 13f
            setTextColor(secondary)
            visibility = if (sub.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
        texts.addView(subView)
        line.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (widget != null) line.addView(widget, (widget.layoutParams as? LinearLayout.LayoutParams)
            ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = dp(c, 16) })
        return Row(line, titleView, subView)
    }

    /** Przycisk z samą ikoną (48 dp) na końcu wiersza. */
    fun iconButton(c: Context, icon: String, label: CharSequence, click: (View) -> Unit) = ImageButton(c).apply {
        setImageResource(Ui.drawable(c, icon))
        imageTintList = AppUi.tint(c)
        background = ripple(c, true)
        contentDescription = label
        layoutParams = LinearLayout.LayoutParams(dp(c, 48), dp(c, 48))
        setOnClickListener(click)
    }

    /** Fala dotyku bez tła; [round] – okrągła, dla ikon. */
    fun ripple(c: Context, round: Boolean): Drawable? {
        val a = c.obtainStyledAttributes(intArrayOf(if (round) android.R.attr.selectableItemBackgroundBorderless else android.R.attr.selectableItemBackground))
        return a.getDrawable(0).also { a.recycle() }
    }
}
