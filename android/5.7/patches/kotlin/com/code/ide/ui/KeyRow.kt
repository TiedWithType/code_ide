package com.code.ide.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

/**
 * Wiersz klawiszy nad klawiaturą ekranową (zamiast przestarzałego KeyboardView): każdy klawisz jest zwykłym TextView, więc przewijanie,
 * opóźnione wciśnięcie i czytnik ekranu daje system. Klawisze i ich działanie: [com.code.ide.editor.ExtraKeys].
 */
class KeyRow(context: Context, attrs: AttributeSet?) : HorizontalScrollView(context, attrs) {
    /** [text] trafia do edytora (null = akcja [action]); [title] – napis dla czytnika ekranu. */
    class Key(val label: String, val text: String? = null, val action: String? = null, val title: String? = null)

    /** Dotknięty klawisz. */
    var onKey: (Key) -> Unit = {}

    private val row = LinearLayout(context)
    private var keys = emptyList<Key>()
    private var scrolling = false
    private var bubble: PopupWindow? = null   // powiększony znak nad palcem

    init {
        isHorizontalScrollBarEnabled = false
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    /** Klawisz [action] zostaje wciśnięty, na przykład Ctrl czekający na literę. */
    fun mark(action: String, on: Boolean) { keys.indexOfFirst { it.action == action }.takeIf { it >= 0 }?.let { row.getChildAt(it).isSelected = on } }

    /** Pokazuje [keys]; [scroll] – klawisze po 1/10 szerokości przewijane w bok, inaczej wszystkie mieszczą się w wierszu. */
    fun show(keys: List<Key>, scroll: Boolean) {
        if (keys === this.keys && scroll == scrolling) return
        this.keys = keys; scrolling = scroll
        close(); scrollTo(0, 0); row.removeAllViews()
        for (k in keys) row.addView(KeyView(k), LinearLayout.LayoutParams(0, dp(HEIGHT)).apply { marginStart = dp(GAP) })
    }

    private fun dp(v: Int) = Ui.dp(context, v)

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val full = MeasureSpec.getSize(widthSpec) - paddingLeft - paddingRight
        val width = keyWidth(full, keys.size, dp(GAP), scrolling)
        for (i in 0 until row.childCount) row.getChildAt(i).layoutParams.width = width
        super.onMeasure(widthSpec, heightSpec)
    }

    override fun onVisibilityAggregated(visible: Boolean) {
        super.onVisibilityAggregated(visible)
        if (!visible) close()
    }

    override fun onDetachedFromWindow() { close(); super.onDetachedFromWindow() }

    private fun close() { bubble?.dismiss() }

    private fun shape(color: Int, corner: Int = 8) = GradientDrawable().apply { setColor(color); cornerRadius = dp(corner).toFloat() }
    private fun cardShape() = shape(AppUi.CARD, 12).apply { setStroke(dp(1), AppUi.CARD_FRAME) }

    private fun openBubble(anchor: View, key: Key) {
        val w = maxOf(anchor.width, dp(48))
        val h = dp(52)
        val window = bubble ?: PopupWindow(TextView(context).apply { gravity = Gravity.CENTER; background = cardShape(); setTextColor(TEXT) }, w, h, false).apply {
            isTouchable = false
            animationStyle = 0
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
        }.also { bubble = it }
        (window.contentView as TextView).apply { text = key.label; typeface = typeface(key); textSize = if (key.label.length > 1) 18f else 24f }
        val at = IntArray(2).also(anchor::getLocationInWindow)
        val x = (at[0] + (anchor.width - w) / 2).coerceIn(0, maxOf(0, rootView.width - w))
        val y = at[1] - h - dp(4)
        if (window.isShowing) window.update(x, y, w, h)
        else { window.width = w; window.height = h; window.showAtLocation(this, Gravity.NO_GRAVITY, x, y) }
    }

    private fun typeface(key: Key): Typeface = if (key.label.length > 1) Typeface.DEFAULT_BOLD else Typeface.DEFAULT

    private inner class KeyView(private val key: Key) : TextView(context) {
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
                for (state in intArrayOf(android.R.attr.state_pressed, android.R.attr.state_selected)) addState(intArrayOf(state), shape(context.getColor(android.R.color.system_accent1_700)))
                addState(intArrayOf(), shape(AppUi.CARD))
            }
            isSoundEffectsEnabled = false
            setOnClickListener { onKey(key) }
            isFocusable = false     // klawiatura fizyczna: Tab i strzałki zostają w edytorze
        }

        override fun setPressed(pressed: Boolean) {
            val before = isPressed
            super.setPressed(pressed)
            if (before == isPressed) return
            if (isPressed && isAttachedToWindow) openBubble(this, key) else bubble?.dismiss()
        }
    }

    companion object {
        private const val HEIGHT = 40
        private const val GAP = 4
        private const val TEXT = -1

        /** Szerokość klawisza przy [count] klawiszach z odstępem [gap] w wierszu [full]; [scroll] – stałe 1/10 wiersza. */
        fun keyWidth(full: Int, count: Int, gap: Int, scroll: Boolean): Int =
            if (count == 0) 0 else if (scroll) full / 10 else ((full - gap * count) / count).coerceAtLeast(0)
    }
}
