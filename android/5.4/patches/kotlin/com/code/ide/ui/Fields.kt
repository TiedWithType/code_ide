package com.code.ide.ui

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/** Pola formularzy: ramka, podpis na obrysie i grupa pól. */
object Fields {
    /** Pole wyboru w ramce ([labeledBox]) ze strzałką; dotknięcie otwiera okno wyboru. */
    fun select(c: Context, label: CharSequence, value: CharSequence?, click: (TextView) -> Unit): Pair<View, TextView> {
        val v = Ui.text(c, value ?: "", 14f, false, Ui.color(c, "accent_primary")).apply {   // tekst jak w polach [outlinedField]
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = android.view.Gravity.CENTER_VERTICAL
            minHeight = Ui.dp(c, 42)
            setPadding(Ui.dp(c, 4), 0, 0, 0)
            val arrow = Icons.get(c, "expand")?.apply { setTint(Ui.color(c, "text_secondary")) }
            setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, arrow, null)
            setOnClickListener { click(this) }
        }
        return labeledBox(v, label) to v
    }

    /**
     * Pole tekstowe okna w stylu Material 3 „outlined”: zaokrąglona ramka w kolorze [AppUi.fill] (1 dp, w fokusie 2 dp),
     * bez podkreślenia (systemowe podkreślenie z kropką uchwytu wyglądało jak suwak), większy tekst.
     */
    fun outlinedField(input: TextView) {
        val c = input.context
        val d = c.resources.displayMetrics.density
        input.background = fieldFrame(c)
        input.setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
        input.minimumHeight = (48 * d).toInt()
        input.gravity = android.view.Gravity.CENTER_VERTICAL
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        input.setTextColor(Ui.color(c, "accent_primary"))
        input.setHintTextColor(Ui.color(c, "text_secondary"))
    }

    /** Ramka pola tekstowego: kolor [AppUi.fill], 1 dp, w fokusie 2 dp. */
    fun fieldFrame(c: Context): android.graphics.drawable.Drawable {
        val d = c.resources.displayMetrics.density
        val color = AppUi.fill(c)
        fun box(stroke: Float) = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = AppUi.radius(c)
            setStroke((stroke * d).toInt(), color)
        }
        return android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), box(2f))
            addState(intArrayOf(), box(1f))
        }
    }

    /**
     * Pole z etykietą na ramce (jak „Nazwa pliku” w oknie plików): ramka outlined, etykieta w kolorze akcentu przecina jej
     * górną krawędź. [background] = kolor tła pod etykietą (domyślnie tło okna dialogowego). Podpowiedź pola przechodzi do etykiety.
     */
    fun labeled(input: android.widget.EditText, label: CharSequence = input.hint ?: "", background: Int? = null): android.widget.FrameLayout {
        val c = input.context
        input.hint = null
        outlinedField(input)
        input.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.hintText = label
            }
        }
        return tagged(input, label, background ?: AppUi.BACK)
    }

    /**
     * Treść okna z polami [labeled] jedno pod drugim: 24 dp po bokach, 12 dp między polami (etykieta dodaje swoje 8 dp),
     * 8 dp pod nimi. [header] = widok nad polami.
     */
    fun fieldBox(c: Context, inputs: List<android.widget.EditText>, header: View? = null): android.widget.LinearLayout {
        val d = c.resources.displayMetrics.density
        return android.widget.LinearLayout(c).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((24 * d).toInt(), (12 * d).toInt(), (24 * d).toInt(), (8 * d).toInt())
            header?.let { addView(it) }
            for (input in inputs) addView(labeled(input), android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { if (childCount > 0) topMargin = (12 * d).toInt() })
        }
    }

    /**
     * Dowolny widok (np. lista rozwijana) w ramce jak pole tekstowe, z etykietą na ramce – ten sam wygląd co [labeled].
     * [background] = kolor tła pod etykietą (domyślnie tło ekranu).
     */
    fun labeledBox(child: View, label: CharSequence, under: Int? = null): android.widget.FrameLayout {
        val c = child.context
        val d = c.resources.displayMetrics.density
        val radius = AppUi.radius(c)
        val bg = under ?: AppUi.BACK
        child.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.contentDescription = listOfNotNull(label, info.text).joinToString()
            }
        }
        val frame = android.widget.FrameLayout(c).apply {
            minimumHeight = (48 * d).toInt()
            setPadding((8 * d).toInt(), (4 * d).toInt(), (8 * d).toInt(), (2 * d).toInt())
            this.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = radius
                setStroke((1 * d).toInt(), AppUi.fill(c))
            }
            addView(child, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER_VERTICAL))
        }
        return tagged(frame, label, bg)
    }

    /** [child] z etykietą [label] na górnej krawędzi ramki. */
    private fun tagged(child: View, label: CharSequence, bg: Int): android.widget.FrameLayout {
        val c = child.context
        val d = c.resources.displayMetrics.density
        val tag = TextView(c).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Ui.color(c, "accent_primary"))
            setBackgroundColor(bg)
            setPadding((5 * d).toInt(), 0, (5 * d).toInt(), 0)
            includeFontPadding = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO   // nazwę podaje samo pole
        }
        matchBackground(tag)
        return android.widget.FrameLayout(c).apply {
            clipChildren = false
            addView(child, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * d).toInt() })
            addView(tag, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.TOP or android.view.Gravity.START).apply { marginStart = (16 * d).toInt() })
        }
    }

    /**
     * Etykieta na ramce ma tło dokładnie takie jak to, na czym leży pole: po dołączeniu do okna szuka koloru tła
     * w rodzicach, a na końcu w tle okna (w oknach dialogowych to kształt w kolorze powierzchni, który bywa inny niż
     * atrybut motywu). Kolor wyliczony wcześniej zostaje, gdy niczego nie znajdzie.
     */
    private fun matchBackground(tag: View) {
        tag.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.post { colorUnder(v)?.let { v.setBackgroundColor(it) } }
            }
            override fun onViewDetachedFromWindow(v: View) {}
        })
    }

    private fun colorUnder(v: View): Int? {
        var p = v.parent
        while (p is View) {
            drawableColor(p.background)?.let { return it }
            p = p.parent
        }
        return drawableColor(v.rootView.background)
    }

    private fun drawableColor(d: android.graphics.drawable.Drawable?): Int? = when (d) {
        null -> null
        is android.graphics.drawable.ColorDrawable -> d.color.takeIf { android.graphics.Color.alpha(it) == 255 }
        is android.graphics.drawable.GradientDrawable -> d.color?.defaultColor?.takeIf { android.graphics.Color.alpha(it) == 255 }
        is android.graphics.drawable.DrawableWrapper -> drawableColor(d.drawable)
        is android.graphics.drawable.LayerDrawable -> (0 until d.numberOfLayers).firstNotNullOfOrNull { drawableColor(d.getDrawable(it)) }
        else -> null
    }
}
