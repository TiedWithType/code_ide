package com.code.ide.ui

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/** Przyciski aplikacji: rodzaje, przycisk dzielony z listą, dolny pasek ekranu, przełącznik i znaczniki. */
object Buttons {
    /**
     * Pasek na dole ekranu, oddzielony kreską: sam [main] na całą szerokość; z jedną akcją oba przyciski połączone, [main] po prawej;
     * z większą liczbą – [main] ze strzałką i listą. [main] wypełniony akcentem.
     */
    fun bottomBar(c: Context, main: TextView, vararg others: Dialogs.Choice): View {
        val gap = Ui.dp(c, 4)
        val row = android.widget.LinearLayout(c).apply {
            isBaselineAligned = false   // wyrównanie do linii bazowej przesuwało jeden z przycisków
            gravity = android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END
            setPadding(3 * gap, 2 * gap - Ui.dp(c, INSET), 3 * gap, 3 * gap - Ui.dp(c, INSET))
        }
        fun part(v: View) = row.addView(v, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { if (row.childCount > 0) marginStart = Ui.dp(c, 2) })
        when (others.size) {
            0 -> row.addView(main, android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            1 -> {
                val other = Ui.button(c, others[0].text, others[0].click)
                part(other); styleButton(other, AppUi.BTN_TONAL, right = false)
                part(main); styleButton(main, AppUi.BTN_PRIMARY, left = false)
                AppUi.applyFont(row)
                even(other, main)
            }
            else -> {
                part(main); styleButton(main, AppUi.BTN_PRIMARY, right = false)
                row.addView(chevron(c, AppUi.BTN_PRIMARY) { others.toList() })
            }
        }
        return android.widget.LinearLayout(c).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(View(c).apply { setBackgroundColor(AppUi.DIVIDER) }, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
            addView(row)
        }
    }

    /** Obie części równej szerokości – krótszy napis nie robi mniejszego przycisku. Razem najwyżej 260 dp: przy napisie szerszym niż 130 dp drugi przycisk jest węższy, bo w za ciasnym rzędzie system ustawia przyciski jeden pod drugim. */
    internal fun even(a: TextView, b: TextView) {
        val any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val widest = listOf(a, b).maxOf { it.measure(any, any); it.measuredWidth }
        val width = minOf(widest, Ui.dp(a.context, 260) - widest).coerceAtLeast(0)
        for (v in listOf(a, b)) { v.minWidth = width; v.minimumWidth = width }
    }

    /** Prawa część przycisku dzielonego: strzałka, która rozwija listę pozostałych akcji. */
    internal fun chevron(c: Context, kind: Int, choices: () -> List<Dialogs.Choice>) = android.widget.ImageButton(c).apply {
        background = buttonShape(c, kind, left = false, right = true)
        val icon = android.graphics.drawable.RotateDrawable().apply {   // obraca się sama strzałka, nie tło z różnymi narożnikami
            drawable = Icons.get(c, "expand")
            fromDegrees = 0f; toDegrees = 180f
        }
        setImageDrawable(icon)
        imageTintList = android.content.res.ColorStateList.valueOf(if (kind == AppUi.BTN_DESTRUCTIVE) AppUi.ON_ERROR else Color.WHITE)
        scaleType = android.widget.ImageView.ScaleType.CENTER
        setPadding(0, 0, 0, 0)
        contentDescription = AppUi.text(c, "toolbar_more")
        layoutParams = android.widget.LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, TOUCH)).apply { marginStart = Ui.dp(c, 2) }
        fun turn(to: Int) = android.animation.ValueAnimator.ofInt(icon.level, to).apply {
            duration = 150
            addUpdateListener { icon.level = it.animatedValue as Int }
        }.start()
        setOnClickListener { turn(10000); Dialogs.dropdown(this, choices().sortedByDescending { it.danger }) { turn(0) } }
    }

    /** Przycisk dzielony w wierszu listy: ikona [icon] = główna akcja, strzałka rozwija [choices]. */
    fun iconSplit(c: Context, icon: String, label: String, click: () -> Unit, choices: () -> List<Dialogs.Choice>) = android.widget.LinearLayout(c).apply {
        addView(android.widget.ImageButton(c).apply {
            background = buttonShape(c, AppUi.BTN_PRIMARY, left = true, right = false)
            setImageDrawable(Icons.get(c, icon))
            imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            scaleType = android.widget.ImageView.ScaleType.CENTER
            setPadding(0, 0, 0, 0)
            contentDescription = label
            setOnClickListener { click() }
        }, android.widget.LinearLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, TOUCH)))
        addView(chevron(c, AppUi.BTN_PRIMARY, choices))
        for (i in 0 until childCount) getChildAt(i).isFocusable = false   // w ListView przycisk z fokusem blokuje dotknięcie wiersza
    }

    /**
     * SW1: przełącznik jak w ustawieniach systemu telefonu: pełny tor 44×24 dp z białą gałką 18 dp w środku. Włączony tor
     * w odcieniu akcentu systemu ([AppUi.vivid]: paleta dla aplikacji jest bledsza niż kolor w ustawieniach), wyłączony neutralny;
     * kolory zmieniają się razem z motywem systemu. Widget z frameworka bez tych zmian rysuje stary wygląd, a przełącznik
     * ustawień należy do nakładki producenta.
     */
    fun switch(c: Context): android.widget.Switch = android.widget.Switch(c).apply {
        fun px(v: Int) = Ui.dp(c, v)
        fun faded(color: Int) = (color and 0x00FFFFFF) or 0x61000000   // wyłączone okno: 38 %
        val on = AppUi.fill(c)
        val off = AppUi.CARD_ON
        val states = arrayOf(intArrayOf(-android.R.attr.state_enabled, android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf())
        val track = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = px(12).toFloat()
            color = android.content.res.ColorStateList(states, intArrayOf(faded(on), faded(off), on, off))
            setSize(px(44), px(24))
            setPadding(px(2), 0, px(2), 0)   // z marginesem gałki 1 dp: 3 dp odstępu od brzegu toru
        }
        val oval = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(android.graphics.Color.WHITE)
            setSize(px(18), px(18))
        }
        splitTrack = false
        showText = false
        thumbTintList = null
        trackTintList = null
        trackDrawable = track
        thumbDrawable = android.graphics.drawable.LayerDrawable(arrayOf(oval)).apply { setLayerInset(0, px(1), px(3), px(1), px(3)) }
        switchMinWidth = px(44)
    }

    /** Pasek ekranu ze strzałką wstecz; strzałka i „⋮” w kolorze [AppUi.fill] (systemowe ikony paska, więc po każdym układzie). */
    fun homeBar(activity: android.app.Activity) {
        activity.actionBar?.setDisplayHomeAsUpEnabled(true) ?: return
        val id = activity.resources.getIdentifier("action_bar", "id", "android")
        val bar = activity.window.decorView.findViewById<View>(id) as? android.widget.Toolbar ?: return
        val color = AppUi.fill(activity)
        bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            bar.navigationIcon?.mutate()?.setTint(color)
            bar.overflowIcon?.mutate()?.setTint(color)
        }
    }

    /**
     * BTN1: wspólny wygląd przycisków okien i ekranów edycji: [AppUi.BTN_PRIMARY] – tło [AppUi.fill] i biały tekst (jak „Utwórz” w oknie plików),
     * [AppUi.BTN_DESTRUCTIVE] – tło w kolorze błędu („Usuń”, „Nie zapisuj”), [AppUi.BTN_OUTLINED] – ramka 1 dp, tekst w kolorze akcentu,
     * [AppUi.BTN_TONAL] – ciemne tło („Anuluj”, lewa strona przycisku dzielonego). [left]/[right] = false: bok przylega do sąsiedniej części.
     */
    fun styleButton(b: TextView, kind: Int, left: Boolean = true, right: Boolean = true) {
        val c = b.context
        b.background = buttonShape(c, kind, left, right)
        b.isAllCaps = false
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        b.setTextColor(when (kind) { AppUi.BTN_OUTLINED -> AppUi.fill(c); AppUi.BTN_TONAL -> c.getColor(android.R.color.system_accent1_200); AppUi.BTN_DESTRUCTIVE -> AppUi.ON_ERROR; else -> Color.WHITE })
        b.minWidth = 0; b.minimumWidth = 0
        b.minHeight = Ui.dp(c, TOUCH); b.minimumHeight = b.minHeight
        b.setPadding(Ui.dp(c, 16), 0, Ui.dp(c, 16), 0)
        b.maxLines = 1
    }

    /** Wysokość celu dotyku; widoczny przycisk ma 40 dp, po [INSET] dp mniej z góry i z dołu. */
    private const val TOUCH = 48
    const val INSET = 4

    /** Tło przycisku z falą dotyku; część przycisku dzielonego ma od strony sąsiada narożniki 4 dp. */
    private fun buttonShape(c: Context, kind: Int, left: Boolean, right: Boolean): android.graphics.drawable.Drawable {
        val l = Ui.dp(c, if (left) 20 else 4).toFloat()
        val r = Ui.dp(c, if (right) 20 else 4).toFloat()
        fun shape() = android.graphics.drawable.GradientDrawable().apply { cornerRadii = floatArrayOf(l, l, r, r, r, r, l, l) }
        val back = shape().apply {
            when (kind) {
                AppUi.BTN_PRIMARY -> setColor(AppUi.fill(c))
                AppUi.BTN_DESTRUCTIVE -> setColor(AppUi.ERROR)
                AppUi.BTN_TONAL -> setColor(AppUi.CARD)
                else -> setStroke(Ui.dp(c, 1).coerceAtLeast(1), Ui.color(c, "text_secondary"))
            }
        }
        val wave = if (kind == AppUi.BTN_DESTRUCTIVE) (AppUi.ON_ERROR and 0xFFFFFF) or 0x40000000 else 0x40FFFFFF
        return android.graphics.drawable.InsetDrawable(android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(wave), back, shape().apply { setColor(Color.WHITE) }),
            0, Ui.dp(c, INSET), 0, Ui.dp(c, INSET))
    }

    /** Przycisk filtra: wybrany wypełniony kolorem [AppUi.fill], pozostałe z ramką. */
    fun styleChip(v: TextView, on: Boolean) {
        val c = v.context
        val d = c.resources.displayMetrics.density
        v.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 8 * d
            if (on) setColor(AppUi.fill(c)) else setStroke(d.toInt().coerceAtLeast(1), Ui.color(c, "text_secondary"))
        }
        v.setTextColor(if (on) Color.WHITE else Ui.color(c, "text_primary"))
    }
}
