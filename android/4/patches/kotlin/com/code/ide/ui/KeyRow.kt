package com.code.ide.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

/**
 * Wiersz klawiszy nad klawiaturą ekranową (zamiast przestarzałego KeyboardView): każdy klawisz jest zwykłym TextView, więc przewijanie,
 * opóźnione wciśnięcie, długie przytrzymanie i czytnik ekranu daje system. Klawisze i ich działanie: [com.code.ide.editor.ExtraKeys].
 */
class KeyRow(context: Context, attrs: AttributeSet?) : HorizontalScrollView(context, attrs) {
    /** [text] trafia do edytora (null = akcja [action]); [title] – napis dla czytnika ekranu; [variants] – karta po przytrzymaniu. */
    class Key(val label: String, val text: String? = null, val action: String? = null, val title: String? = null, val variants: List<Key> = emptyList())

    /** Dotknięty klawisz, także z karty wariantów. */
    var onKey: (Key) -> Unit = {}

    private val row = LinearLayout(context)
    private var keys = emptyList<Key>()
    private var scrolling = false
    private var card: PopupWindow? = null       // warianty
    private var bubble: PopupWindow? = null     // powiększony znak nad palcem
    private var swallow = false                 // dotknięcie zamknęło kartę wariantów – reszta gestu bez znaczenia

    init {
        isHorizontalScrollBarEnabled = false
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    /** Pokazuje [keys]; [scroll] – klawisze po 1/10 szerokości przewijane w bok, inaczej wszystkie mieszczą się w wierszu. */
    fun show(keys: List<Key>, scroll: Boolean) {
        if (keys === this.keys && scroll == scrolling) return
        this.keys = keys; scrolling = scroll
        close(); scrollTo(0, 0); row.removeAllViews()
        for (k in keys) row.addView(KeyView(k, NORMAL, zoom = true), keyParams(0))
    }

    private fun dp(v: Int) = Ui.dp(context, v)
    private fun keyParams(width: Int) = LinearLayout.LayoutParams(width, dp(HEIGHT)).apply { marginStart = dp(GAP) }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val full = MeasureSpec.getSize(widthSpec) - paddingLeft - paddingRight
        val width = keyWidth(full, keys.size, dp(GAP), scrolling)
        for (i in 0 until row.childCount) row.getChildAt(i).layoutParams.width = width
        super.onMeasure(widthSpec, heightSpec)
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { swallow = card != null; closeCard() }
        return swallow || super.dispatchTouchEvent(e)
    }

    override fun onVisibilityAggregated(visible: Boolean) {
        super.onVisibilityAggregated(visible)
        if (!visible) close()
    }

    override fun onDetachedFromWindow() { close(); super.onDetachedFromWindow() }

    private fun closeCard() { card?.dismiss(); card = null }
    private fun close() { closeCard(); bubble?.dismiss() }

    private fun shape(color: Int, corner: Int = 8) = GradientDrawable().apply { setColor(color); cornerRadius = dp(corner).toFloat() }
    private fun cardShape() = shape(context.getColor(android.R.color.system_neutral1_800), 12).apply { setStroke(dp(1), AppUi.CARD_FRAME) }

    /** Lewy górny róg okna nad klawiszem [anchor]: karta wyrównana do prawej krawędzi klawisza ([center] – do środka), w granicach ekranu. */
    private fun place(anchor: View, w: Int, h: Int, center: Boolean): IntArray {
        val at = IntArray(2).also(anchor::getLocationInWindow)
        val x = at[0] + (anchor.width - w) / if (center) 2 else 1
        return intArrayOf(x.coerceIn(dp(GAP), maxOf(dp(GAP), rootView.width - w - dp(GAP))), at[1] - h)
    }

    private fun openCard(anchor: View, key: Key) {
        close()
        val screen = rootView.width
        val width = if (key.variants.size == 1) screen / 4 else minOf(screen / 8, keyWidth(screen - dp(CLOSE), key.variants.size, dp(GAP), false))
        val box = LinearLayout(context).apply {
            background = cardShape()
            setPadding(0, dp(4), 0, dp(4))
            for (k in key.variants) addView(KeyView(k, VARIANT, zoom = false), keyParams(width))
            addView(ImageView(context).apply {
                setImageDrawable(Icons.get(context, "close"))
                scaleType = ImageView.ScaleType.CENTER
                contentDescription = AppUi.text(context, "action_bar_close")
                setOnClickListener { closeCard() }
            }, LinearLayout.LayoutParams(dp(CLOSE), dp(HEIGHT)))
        }
        val w = key.variants.size * (width + dp(GAP)) + dp(CLOSE)
        val h = dp(HEIGHT + 8)
        val (x, y) = place(anchor, w, h, center = false)
        card = PopupWindow(box, w, h, false).apply {
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
            showAtLocation(this@KeyRow, Gravity.NO_GRAVITY, x, y)
        }
    }

    private fun openBubble(anchor: View, key: Key) {
        val w = maxOf(anchor.width, dp(48))
        val h = dp(52)
        val window = bubble ?: PopupWindow(TextView(context).apply { gravity = Gravity.CENTER; background = cardShape(); setTextColor(TEXT) }, w, h, false).apply {
            isTouchable = false
            animationStyle = 0
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
        }.also { bubble = it }
        (window.contentView as TextView).apply { text = key.label; typeface = typeface(key); textSize = if (key.label.length > 1) 18f else 24f }
        val (x, y) = place(anchor, w, h, center = true)
        if (window.isShowing) window.update(x, y - dp(4), w, h)
        else { window.width = w; window.height = h; window.showAtLocation(this, Gravity.NO_GRAVITY, x, y - dp(4)) }
    }

    private fun typeface(key: Key): Typeface = if (key.label.length > 1) Typeface.DEFAULT_BOLD else Typeface.DEFAULT

    private inner class KeyView(private val key: Key, color: Int, private val zoom: Boolean) : TextView(context) {
        init {
            text = key.label
            contentDescription = key.title?.let { AppUi.text(context, it) }
            typeface = typeface(key)
            gravity = Gravity.CENTER
            maxLines = 1
            setTextColor(TEXT)
            // przy dużej czcionce systemu napis zmniejsza się do szerokości klawisza
            setAutoSizeTextTypeUniformWithConfiguration(8, if (key.label.length > 1) 15 else 18, 1, TypedValue.COMPLEX_UNIT_SP)
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), shape(context.getColor(android.R.color.system_accent1_700)))
                addState(intArrayOf(), shape(context.getColor(color)))
            }
            isSoundEffectsEnabled = false
            setOnClickListener { closeCard(); onKey(key) }
            if (key.variants.isNotEmpty()) setOnLongClickListener { openCard(this, key); true }
            isFocusable = false     // klawiatura fizyczna: Tab i strzałki zostają w edytorze
        }

        override fun setPressed(pressed: Boolean) {
            val before = isPressed
            super.setPressed(pressed)
            if (!zoom || before == isPressed) return
            if (isPressed && isAttachedToWindow) openBubble(this, key) else bubble?.dismiss()
        }
    }

    companion object {
        private const val HEIGHT = 40
        private const val GAP = 4
        private const val CLOSE = 40
        private const val TEXT = -1
        private val NORMAL = android.R.color.system_neutral2_800
        private val VARIANT = android.R.color.system_neutral1_700

        /** Szerokość klawisza przy [count] klawiszach z odstępem [gap] w wierszu [full]; [scroll] – stałe 1/10 wiersza. */
        fun keyWidth(full: Int, count: Int, gap: Int, scroll: Boolean): Int =
            if (count == 0) 0 else if (scroll) full / 10 else ((full - gap * count) / count).coerceAtLeast(0)
    }
}
