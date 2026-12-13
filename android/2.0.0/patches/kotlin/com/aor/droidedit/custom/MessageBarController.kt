package com.aor.droidedit.custom

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.View
import android.widget.TextView
import com.code.ide.compat.AppUi

/** Pasek wskazówki z przyciskiem „rozumiem” (undobar): znika po 15 s albo po dotknięciu przycisku. */
class MessageBarController(private val bar: View, private val listener: MessageListener) {
    fun interface MessageListener { fun messageRead() }

    private val handler = Handler(Looper.getMainLooper())
    private val hide = Runnable { hideUndoBar(false) }
    private val animator = bar.animate()
    private val messageView: TextView = bar.findViewById(AppUi.id(bar.context, "undobar_message", "id"))
    private var message: CharSequence? = null

    init {
        bar.findViewById<View>(AppUi.id(bar.context, "undobar_button", "id")).setOnClickListener {
            hideUndoBar(false)
            listener.messageRead()
        }
        bar.bringToFront()
        hideUndoBar(true)
    }

    private val duration get() = bar.resources.getInteger(android.R.integer.config_shortAnimTime).toLong()

    fun showUndoBar(immediate: Boolean, text: CharSequence?) {
        message = text
        messageView.text = text
        handler.removeCallbacks(hide)
        handler.postDelayed(hide, 15000)
        bar.visibility = View.VISIBLE
        if (immediate) bar.alpha = 1f
        else { animator.cancel(); animator.alpha(1f).setDuration(duration).setListener(null) }
    }

    fun hideUndoBar(immediate: Boolean) {
        handler.removeCallbacks(hide)
        if (immediate) {
            bar.visibility = View.GONE
            bar.alpha = 0f
            message = null
        } else {
            animator.cancel()
            animator.alpha(0f).setDuration(duration).setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) { bar.visibility = View.GONE; message = null }
            })
        }
    }

    fun onSaveInstanceState(out: Bundle) = out.putCharSequence("undo_message", message)

    fun onRestoreInstanceState(state: Bundle?) {
        message = state?.getCharSequence("undo_message")
        if (!TextUtils.isEmpty(message)) showUndoBar(true, message)
    }
}
