package com.code.ide.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.AttributeSet
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Side drawer replacing android.support.v4.widget.DrawerLayout (M4a): the child with layout_gravity="start"
 * (or "left") slides in from the left edge over the content. Opened by a swipe from the edge, closed by a swipe,
 * a tap on the scrim or Back. API used by the app: openDrawer(), closeDrawers().
 */
class SideDrawer @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val edge = 24 * density
    private val minFling = 400 * density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val scrim = Paint()
    private var offset = 0f            // 0 = closed, 1 = open
    private var animator: ValueAnimator? = null
    private var velocity: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var startOffset = 0f
    private var candidate = false      // touch started where a drag may begin
    private var dragging = false

    init {
        setWillNotDraw(false)
        isFocusableInTouchMode = false
    }

    private fun drawer(): View? {
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            val g = (v.layoutParams as? LayoutParams)?.gravity ?: continue
            val h = Gravity.getAbsoluteGravity(g, View.LAYOUT_DIRECTION_LTR) and Gravity.HORIZONTAL_GRAVITY_MASK
            if (g != -1 && h == Gravity.LEFT) return v
        }
        return null
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        drawer()?.let {
            it.elevation = 16 * density
            it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val d = drawer() ?: return
        val max = measuredWidth - (56 * density).roundToInt()
        if (max > 0 && d.measuredWidth > max) {
            d.measure(MeasureSpec.makeMeasureSpec(max, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(d.measuredHeight, MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        placeDrawer()
        exclude()
    }

    /** Środek lewej krawędzi (system pozwala zająć 200 dp) wysuwa szufladę zamiast gestu Wstecz. */
    private fun exclude() {
        val half = (100 * density).roundToInt()
        systemGestureExclusionRects = if (offset > 0f) emptyList() else listOf(Rect(0, height / 2 - half, edge.roundToInt(), height / 2 + half))
    }

    private fun placeDrawer() {
        val d = drawer() ?: return
        val w = d.measuredWidth
        // samo przesunięcie: layout() poza przebiegiem układania skasowałby prośbę listy o nowe wiersze (odświeżenie w trakcie wysuwania)
        d.offsetLeftAndRight((-w + w * offset).roundToInt() - d.left)
        d.visibility = if (offset > 0f) View.VISIBLE else View.INVISIBLE
    }

    /** Wstecz zamyka otwartą szufladę (przewidywany gest wstecz – [BackHook]). */
    private val back by lazy { (context as? android.app.Activity)?.let { com.code.ide.ui.BackHook(it) { goBack() } } }

    /** Wstecz najpierw dla zawartości szuflady: true = obsłużone, szuflada zostaje otwarta. */
    var onBack: () -> Boolean = { false }
    private fun goBack() { if (!onBack()) closeDrawers() }

    /** Szuflada zaczyna się wysuwać (true) albo zniknęła (false). */
    var onShown: (Boolean) -> Unit = {}

    private fun setOffset(value: Float) {
        val shown = offset > 0f
        offset = value.coerceIn(0f, 1f)
        if (shown != offset > 0f) { exclude(); onShown(!shown) }
        back?.set(offset > 0f)
        placeDrawer()
        drawer()?.importantForAccessibility = if (offset == 1f) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        invalidate()
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child === drawer() && offset > 0f) {
            scrim.color = ((0x99 * offset).toInt() shl 24)
            canvas.drawRect(child.right.toFloat(), 0f, width.toFloat(), height.toFloat(), scrim)
        }
        return super.drawChild(canvas, child, drawingTime)
    }

    private fun animateTo(target: Float) {
        animator?.cancel()
        if (offset == target) { setOffset(target); return }
        animator = ValueAnimator.ofFloat(offset, target).apply {
            duration = (250 * abs(target - offset)).toLong().coerceAtLeast(120)
            interpolator = DecelerateInterpolator()
            addUpdateListener { setOffset(it.animatedValue as Float) }
            start()
        }
    }

    fun closeDrawers() = animateTo(0f)
    fun openDrawer() = animateTo(1f)
    private fun settle() = animateTo(if (offset > 0.5f) 1f else 0f)

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        val d = drawer() ?: return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; dragging = false
                animator?.cancel()
                startOffset = offset
                candidate = (offset == 0f && ev.x <= edge) || offset > 0f
                if (offset > 0f && ev.x > d.right) { track(ev); return true }   // tap or drag on the scrim
            }
            MotionEvent.ACTION_MOVE -> if (candidate && !dragging) {
                val dx = ev.x - downX
                val dy = ev.y - downY
                val horizontal = abs(dx) > slop && abs(dx) > abs(dy)
                if (horizontal && ((offset == 0f && dx > 0) || (offset > 0f && dx < 0))) {
                    dragging = true
                    track(ev)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                candidate = false
                if (offset > 0f && offset < 1f) settle()   // dotknięcie zatrzymało animację
            }
        }
        return false
    }

    private fun track(ev: MotionEvent) {
        if (velocity == null) velocity = VelocityTracker.obtain()
        velocity!!.addMovement(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val d = drawer() ?: return false
        track(ev)
        val w = d.measuredWidth.coerceAtLeast(1)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> return offset > 0f
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                if (!dragging && abs(dx) > slop && abs(dx) > abs(ev.y - downY)) dragging = true
                if (dragging) setOffset(startOffset + dx / w)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    velocity!!.computeCurrentVelocity(1000)
                    val v = velocity!!.xVelocity
                    animateTo(when {
                        v > minFling -> 1f
                        v < -minFling -> 0f
                        else -> if (offset > 0.5f) 1f else 0f
                    })
                } else if (ev.actionMasked == MotionEvent.ACTION_UP && offset > 0f && ev.x > d.right) {
                    closeDrawers()
                } else if (offset > 0f && offset < 1f) settle()
                dragging = false
                candidate = false
                velocity?.recycle()
                velocity = null
            }
        }
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && offset > 0f) {
            if (event.action == KeyEvent.ACTION_UP) goBack()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
