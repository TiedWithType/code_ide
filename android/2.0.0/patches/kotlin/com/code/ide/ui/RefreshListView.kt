package com.code.ide.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.ListView
import com.code.ide.compat.AppUi

/**
 * File list of the side drawer with "pull down to reload" (M4a, replaces PullToRefreshListView: 980 lines of
 * smali, a header row and its layout). No header row – item positions are those of the adapter. While the list
 * is at its top, pulling down shows a label; releasing past the threshold calls [OnRefreshListener.onRefresh].
 */
class RefreshListView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : ListView(context, attrs) {
    fun interface OnRefreshListener {
        fun onRefresh()
    }

    private val density = resources.displayMetrics.density
    private val threshold = 72 * density
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 14 * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
    }
    private var listener: OnRefreshListener? = null
    private var refreshing = false
    private var pullStart = -1f
    private var pull = 0f

    fun setOnRefreshListener(l: OnRefreshListener?) { listener = l }

    /** Reload started (label "Loading…" until [onRefreshComplete]). */
    fun prepareForRefresh() { refreshing = true; invalidate() }

    fun onRefreshComplete() { refreshing = false; pull = 0f; invalidate() }

    private fun atTop(): Boolean = childCount == 0 || (firstVisiblePosition == 0 && getChildAt(0).top >= listPaddingTop)

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pullStart = if (atTop()) ev.y else -1f; pull = 0f }
            MotionEvent.ACTION_MOVE -> {
                if (pullStart < 0f && atTop()) pullStart = ev.y
                pull = if (pullStart >= 0f && atTop()) (ev.y - pullStart).coerceAtLeast(0f) else 0f
                if (pull > 0f) invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val go = pull >= threshold && !refreshing
                pull = 0f; pullStart = -1f; invalidate()
                if (go) listener?.let { prepareForRefresh(); it.onRefresh() }
            }
            MotionEvent.ACTION_CANCEL -> { pull = 0f; pullStart = -1f; invalidate() }
        }
        return super.onTouchEvent(ev)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!refreshing && pull <= 0f) return
        val text = AppUi.text(context, when {
            refreshing -> "pull_to_refresh_refreshing_label"
            pull >= threshold -> "pull_to_refresh_release_label"
            else -> "pull_to_refresh_pull_label"
        })
        val alpha = if (refreshing) 1f else (pull / threshold).coerceAtMost(1f)
        val band = 40 * density
        label.color = (currentTextColor() and 0x00ffffff) or ((0xff * alpha).toInt() shl 24)
        val bg = Paint().apply { color = ((0xcc * alpha).toInt() shl 24) or (backgroundColor() and 0x00ffffff) }
        canvas.drawRect(0f, 0f, width.toFloat(), band, bg)
        canvas.drawText(text, width / 2f, band / 2f - (label.descent() + label.ascent()) / 2f, label)
    }

    private fun currentTextColor(): Int = AppUi.id(context, "text_secondary", "color").let {
        if (it != 0) context.getColor(it) else 0xff888888.toInt()
    }

    private fun backgroundColor(): Int = AppUi.id(context, "app_background", "color").let {
        if (it != 0) context.getColor(it) else 0xff202020.toInt()
    }
}
