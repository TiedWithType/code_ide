package com.code.ide.editor

import android.graphics.drawable.GradientDrawable
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui

/**
 * Przeciąganie karty po przytrzymaniu: karta idzie za palcem, sąsiednie się rozsuwają, przy brzegu pasek się przewija.
 * Zmienia miejsca tylko pierwszych [count] kart (dokumenty; terminal zostaje na końcu). [done] dostaje stare i nowe miejsce.
 */
class TabDrag private constructor(private val scroll: HorizontalScrollView, private val strip: ViewGroup, private val tab: View, private val count: Int,
    private val finger: Float, private val done: (Int, Int) -> Unit) {
    private val from = strip.indexOfChild(tab)
    private val startScroll = scroll.scrollX
    private val targets = FloatArray(count)
    private var to = from
    private var x = finger

    private val edge = object : Runnable {
        override fun run() {
            if (active !== this@TabDrag) return
            val at = IntArray(2).also(scroll::getLocationOnScreen)[0]
            val zone = Ui.dp(tab.context, 32)
            val step = Ui.dp(tab.context, 5) * if (x < at + zone) -1 else if (x > at + scroll.width - zone) 1 else 0
            if (step != 0) { scroll.scrollBy(step, 0); follow() }
            tab.postOnAnimation(this)
        }
    }

    private fun start() {
        active = this
        tab.parent.requestDisallowInterceptTouchEvent(true)
        tab.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        tab.background = GradientDrawable().apply { setColor(AppUi.CARD); cornerRadius = Ui.dp(tab.context, 12).toFloat() }
        tab.translationZ = Ui.dp(tab.context, 4).toFloat()
        tab.postOnAnimation(edge)
    }

    private fun follow() {
        val wanted = x - finger + scroll.scrollX - startScroll
        tab.translationX = wanted.coerceIn(strip.getChildAt(0).left - tab.left.toFloat(), strip.getChildAt(count - 1).right - tab.right.toFloat())
        to = place(from, tab.left + tab.translationX, tab.width, List(count) { strip.getChildAt(it).run { left + width / 2f } })
        for (i in 0 until count) if (i != from) {
            val shift = if (i in from + 1..to) -tab.width.toFloat() else if (i in to until from) tab.width.toFloat() else 0f
            if (targets[i] != shift) { targets[i] = shift; strip.getChildAt(i).animate().translationX(shift).setDuration(150).start() }
        }
    }

    private fun end(keep: Boolean) {
        active = null
        tab.removeCallbacks(edge)
        if (!keep) to = from
        // nowe miejsce karty, zanim pasek ułoży się na nowo: stąd dojeżdża do końca
        val rest = strip.getChildAt(to).let { if (to > from) it.right - tab.width else it.left }
        val off = tab.left + tab.translationX - rest
        for (i in 0 until count) strip.getChildAt(i).run { animate().cancel(); translationX = 0f; translationZ = 0f }
        done(from, to)
        strip.getChildAt(to)?.run { translationX = off; animate().translationX(0f).setDuration(150).start() }
    }

    companion object {
        private var active: TabDrag? = null

        /** Trwa przeciąganie na pasku [strip]: pasek czeka z odświeżeniem do końca. */
        fun on(strip: View) = active?.strip === strip

        /** Miejsce karty [from] o lewym brzegu [left]: mija sąsiada, gdy jej brzeg przejdzie jego środek ([centers]). */
        fun place(from: Int, left: Float, width: Int, centers: List<Float>): Int =
            from - centers.take(from).count { left < it } + centers.drop(from + 1).count { left + width > it }

        /** [list] po przesunięciu pozycji z miejsca [from] na [to] w obrębie miejsc [slots]; pozostałe pozycje zostają. */
        fun <T> move(list: List<T>, slots: List<Int>, from: Int, to: Int): List<T> {
            val order = slots.toMutableList().apply { add(to, removeAt(from)) }
            return list.toMutableList().also { for ((k, slot) in slots.withIndex()) it[slot] = list[order[k]] }
        }

        fun attach(scroll: HorizontalScrollView, strip: ViewGroup, tab: View, count: Int, done: (Int, Int) -> Unit) {
            var finger: Float? = null   // null – karty nie dotyka palec
            tab.setOnTouchListener { v, e ->   // tylko podgląda: kliknięcie i przytrzymanie rozpoznaje sama karta
                val drag = active?.takeIf { it.tab === v }
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> finger = e.rawX
                    MotionEvent.ACTION_MOVE -> drag?.run { x = e.rawX; follow() }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { finger = null; drag?.end(e.actionMasked == MotionEvent.ACTION_UP) }
                }
                false
            }
            // przytrzymanie z TalkBack albo klawiatury nie ma palca, który zakończyłby przeciąganie
            tab.setOnLongClickListener { finger?.let { TabDrag(scroll, strip, tab, count, it, done).start() } != null }
        }
    }
}
