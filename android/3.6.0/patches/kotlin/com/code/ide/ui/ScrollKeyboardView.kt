package com.code.ide.ui


import android.content.Context
import android.inputmethodservice.KeyboardView
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration
import android.widget.OverScroller
import kotlin.math.abs

/**
 * Wiersz dodatkowych klawiszy (zamiast KeyboardView w editor_view*.xml). Gdy [scrollable] (wiersz akcji włączony),
 * cały wiersz jest szerszy od ekranu i przewija się w bok przeciągnięciem palca. Klawisz dostaje dotyk dopiero po
 * chwili bez ruchu (jak elementy przewijanych list), więc przewijanie i zatrzymanie rozpędzonego wiersza go nie wciska.
 * Przewijanie przez translationX – pole i metody, których używa CodeActivity, zostają bez zmian.
 */
class ScrollKeyboardView : KeyboardView {
    // konstruktor 2-argumentowy musi wołać ten sam z KeyboardView: domyślny styl (keyboardViewStyle) daje kolor
    // tekstu klawiszy, podgląd i rozmiary – przy defStyle 0 wiersz wyglądałby inaczej
    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)
    constructor(context: Context, attrs: AttributeSet?, style: Int) : super(context, attrs, style)

    var scrollable = false
        set(v) { field = v; scroller.forceFinished(true); translationX = 0f; requestLayout() }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val scroller = OverScroller(context)
    private var velocity: VelocityTracker? = null
    private var downX = 0f
    private var startShift = 0f
    private var dragging = false
    private var ignore = false            // dotknięcie zamknęło kartę wariantów – reszta gestu bez znaczenia
    private var held: MotionEvent? = null // dotyk jeszcze nieprzekazany klawiszowi
    private var lifted: MotionEvent? = null   // puszczenie opóźnione, żeby przy szybkim dotknięciu było widać wciśnięcie
    private val press = Runnable { flushPress() }
    private val lift = Runnable { flushLift() }

    private fun flushPress() {
        removeCallbacks(press)
        val e = held ?: return
        held = null
        super.onTouchEvent(e)
        e.recycle()
    }

    private fun flushLift() {
        removeCallbacks(lift)
        val e = lifted ?: return
        lifted = null
        super.onTouchEvent(e)
        e.recycle()
    }

    private fun dropPress() { removeCallbacks(press); held?.recycle(); held = null }

    override fun onDetachedFromWindow() {
        dropPress(); removeCallbacks(lift); lifted?.recycle(); lifted = null
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        super.onMeasure(widthSpec, heightSpec)
        val kb = keyboard ?: return
        val full = kb.minWidth + paddingLeft + paddingRight
        if (scrollable && full > measuredWidth) setMeasuredDimension(full, measuredHeight)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        translationX = clamp(translationX, maxShift())
    }

    /** O ile wiersz wystaje poza rodzica (0 = mieści się). */
    private fun maxShift(): Float {
        val p = parent as? View ?: return 0f
        val side = (layoutParams as? ViewGroup.MarginLayoutParams)?.let { it.leftMargin + it.rightMargin } ?: 0
        return (width - (p.width - p.paddingLeft - p.paddingRight - side)).coerceAtLeast(0).toFloat()
    }

    private fun track(e: MotionEvent) {
        val raw = MotionEvent.obtain(e)
        raw.offsetLocation(e.rawX - e.x, e.rawY - e.y)   // współrzędne ekranu: widok przesuwa się pod palcem
        (velocity ?: VelocityTracker.obtain().also { velocity = it }).addMovement(raw)
        raw.recycle()
    }

    private fun release() { velocity?.recycle(); velocity = null; dragging = false }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            flushLift()
            ignore = handleBack()   // dotknięcie wiersza zamyka kartę z wariantami klawisza
        }
        if (ignore) return true
        if (!scrollable) return super.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val moving = !scroller.isFinished
                scroller.forceFinished(true); dropPress(); release()
                downX = e.rawX; startShift = translationX
                if (moving) dragging = true   // dotknięcie tylko zatrzymuje rozpędzony wiersz
                else { held = MotionEvent.obtain(e); postDelayed(press, ViewConfiguration.getTapTimeout().toLong()) }
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (!dragging && abs(e.rawX - downX) > slop) {
                dragging = true
                if (held != null) dropPress()
                else {
                    val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                    super.onTouchEvent(cancel)   // bez wciśniętego klawisza, podglądu i długiego naciśnięcia
                    cancel.recycle()
                }
                translationX = clamp(startShift + e.rawX - downX, maxShift())
            }
        }
        track(e)
        if (!dragging) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {}
                MotionEvent.ACTION_MOVE -> if (held == null) super.onTouchEvent(e)
                MotionEvent.ACTION_UP -> {
                    if (held != null) {
                        flushPress()
                        lifted = MotionEvent.obtain(e)
                        postDelayed(lift, ViewConfiguration.getPressedStateDuration().toLong())
                    } else super.onTouchEvent(e)
                    release()
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (held != null) dropPress() else super.onTouchEvent(e)
                    release()
                }
                else -> { flushPress(); super.onTouchEvent(e) }   // drugi palec
            }
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> translationX = clamp(startShift + e.rawX - downX, maxShift())
            MotionEvent.ACTION_UP -> {
                val vt = velocity
                vt?.computeCurrentVelocity(1000)
                val max = maxShift().toInt()
                scroller.fling((-translationX).toInt(), 0, -(vt?.xVelocity ?: 0f).toInt(), 0, 0, max, 0, 0)
                postOnAnimation(object : Runnable {
                    override fun run() {
                        if (!scroller.computeScrollOffset()) return
                        translationX = -scroller.currX.toFloat()
                        postOnAnimation(this)
                    }
                })
                release()
            }
            MotionEvent.ACTION_CANCEL -> release()
        }
        return true
    }

    companion object {
        /** Przesunięcie w zakresie [-max, 0]. */
        @JvmStatic
        fun clamp(shift: Float, max: Float): Float = shift.coerceIn(-max.coerceAtLeast(0f), 0f) + 0f   // bez -0.0
    }
}
